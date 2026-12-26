//! Android JNI bridge exposing the unified Rust core (`kroma_core_rs`) to:
//! - `com.example.engine.shader.NativePixelEngine` (drop-in replacement for C++20 `kroma_native`)
//! - `com.example.engine.core.NativeRustCore` (filters, retouch geometry, brush stabilizer,
//!   PackBits/DiffValidator, and TypeR-inspired text script helpers).

use std::ptr;

use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JString};
use jni::sys::{
    jboolean, jbyteArray, jdoubleArray, jfloat, jfloatArray, jint, jintArray, jlong, jstring,
    JNI_FALSE, JNI_TRUE,
};
use jni::JNIEnv;

use crate::adjust::{apply_adjustment, compute_histogram, AdjustmentConfig};
use crate::blend::{blend_bitmap, blend_constant};
use crate::brush::{advance_stabilizer, start_fade_factor, symmetric_fade_factor};
use crate::engine_version;
use crate::filters::apply_filter;
use crate::psd_bin::{compare_images, decode_packbits, encode_packbits};
use crate::retouch::{
    compute_smart_preview_scale, flood_fill, interpolate_quad, is_convex_quad, normalize_angle_deg,
    point_in_polygon, rotate_point, snap_canvas_rotation,
};
use crate::text_script::{detect_page_header, find_and_replace};

fn read_int_array(env: &JNIEnv, arr: &JIntArray) -> Option<Vec<i32>> {
    if arr.is_null() {
        return None;
    }
    let len = env.get_array_length(arr).ok()?.max(0) as usize;
    let mut buf = vec![0i32; len];
    if len > 0 {
        env.get_int_array_region(arr, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn read_float_array(env: &JNIEnv, arr: &JFloatArray) -> Option<Vec<f32>> {
    if arr.is_null() {
        return None;
    }
    let len = env.get_array_length(arr).ok()?.max(0) as usize;
    let mut buf = vec![0f32; len];
    if len > 0 {
        env.get_float_array_region(arr, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn read_byte_array_u8(env: &JNIEnv, arr: &JByteArray) -> Option<Vec<u8>> {
    if arr.is_null() {
        return None;
    }
    let len = env.get_array_length(arr).ok()?.max(0) as usize;
    let mut raw = vec![0i8; len];
    if len > 0 {
        env.get_byte_array_region(arr, 0, &mut raw).ok()?;
    }
    Some(raw.into_iter().map(|b| b as u8).collect())
}

fn read_lut256(env: &JNIEnv, arr: &JFloatArray) -> [f32; 256] {
    let mut lut = [0f32; 256];
    for (i, slot) in lut.iter_mut().enumerate() {
        *slot = i as f32 / 255.0;
    }
    if let Some(src) = read_float_array(env, arr) {
        let take = src.len().min(256);
        lut[..take].copy_from_slice(&src[..take]);
    }
    lut
}

fn make_float_array(env: &JNIEnv, values: &[f32]) -> jfloatArray {
    match env.new_float_array(values.len() as i32) {
        Ok(arr) => {
            if env.set_float_array_region(&arr, 0, values).is_ok() {
                arr.into_raw()
            } else {
                ptr::null_mut()
            }
        }
        Err(_) => ptr::null_mut(),
    }
}

fn make_int_array(env: &JNIEnv, values: &[i32]) -> jintArray {
    match env.new_int_array(values.len() as i32) {
        Ok(arr) => {
            if env.set_int_array_region(&arr, 0, values).is_ok() {
                arr.into_raw()
            } else {
                ptr::null_mut()
            }
        }
        Err(_) => ptr::null_mut(),
    }
}

fn make_double_array(env: &JNIEnv, values: &[f64]) -> jdoubleArray {
    match env.new_double_array(values.len() as i32) {
        Ok(arr) => {
            if env.set_double_array_region(&arr, 0, values).is_ok() {
                arr.into_raw()
            } else {
                ptr::null_mut()
            }
        }
        Err(_) => ptr::null_mut(),
    }
}

// ============================================================================
// com.example.engine.shader.NativePixelEngine (replaces C++20 libkroma_native)
// ============================================================================

#[no_mangle]
pub extern "system" fn Java_com_example_engine_shader_NativePixelEngine_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    env.new_string(engine_version())
        .map(|s| s.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_shader_NativePixelEngine_nativeBlendConstant(
    env: JNIEnv,
    _class: JClass,
    accum_arr: JIntArray,
    count: jint,
    sr: jfloat,
    sg: jfloat,
    sb: jfloat,
    opacity: jfloat,
    blend_mode_ordinal: jint,
    mask_arr: JFloatArray,
) {
    if count <= 0 || accum_arr.is_null() {
        return;
    }
    let Some(mut accum) = read_int_array(&env, &accum_arr) else {
        return;
    };
    let n = (count as usize).min(accum.len());
    let mask = read_float_array(&env, &mask_arr);
    blend_constant(
        &mut accum[..n],
        sr,
        sg,
        sb,
        opacity,
        blend_mode_ordinal,
        mask.as_deref(),
    );
    let _ = env.set_int_array_region(&accum_arr, 0, &accum[..n]);
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_shader_NativePixelEngine_nativeBlendBitmap(
    env: JNIEnv,
    _class: JClass,
    accum_arr: JIntArray,
    w: jint,
    h: jint,
    src_arr: JIntArray,
    src_w: jint,
    src_h: jint,
    ox: jint,
    oy: jint,
    opacity: jfloat,
    blend_mode_ordinal: jint,
    mask_arr: JFloatArray,
    clipped_to_below: jboolean,
    has_blend_if: jboolean,
    this_black: jfloat,
    this_white: jfloat,
    under_black: jfloat,
    under_white: jfloat,
    feather: jfloat,
) {
    if w <= 0 || h <= 0 || src_w <= 0 || src_h <= 0 || accum_arr.is_null() || src_arr.is_null() {
        return;
    }
    let Some(mut accum) = read_int_array(&env, &accum_arr) else {
        return;
    };
    let Some(src) = read_int_array(&env, &src_arr) else {
        return;
    };
    let mask = read_float_array(&env, &mask_arr);
    blend_bitmap(
        &mut accum,
        w as usize,
        h as usize,
        &src,
        src_w as usize,
        src_h as usize,
        ox,
        oy,
        opacity,
        blend_mode_ordinal,
        mask.as_deref(),
        clipped_to_below != JNI_FALSE,
        has_blend_if != JNI_FALSE,
        this_black,
        this_white,
        under_black,
        under_white,
        feather,
    );
    let _ = env.set_int_array_region(&accum_arr, 0, &accum);
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_shader_NativePixelEngine_nativeApplyAdjustment(
    env: JNIEnv,
    _class: JClass,
    accum_arr: JIntArray,
    w: jint,
    h: jint,
    rgb_lut_arr: JFloatArray,
    r_lut_arr: JFloatArray,
    g_lut_arr: JFloatArray,
    b_lut_arr: JFloatArray,
    layer_opacity: jfloat,
    exp_gain: jfloat,
    contrast: jfloat,
    contrast_factor: jfloat,
    shadows: jfloat,
    highlights: jfloat,
    temperature: jfloat,
    tint: jfloat,
    vibrance: jfloat,
    saturation: jfloat,
    black_and_white: jboolean,
    invert: jboolean,
    grain: jfloat,
    vignette: jfloat,
    mask_arr: JFloatArray,
    lut3d_data_arr: JFloatArray,
    lut3d_size: jint,
    lut_min_r: jfloat,
    lut_min_g: jfloat,
    lut_min_b: jfloat,
    lut_max_r: jfloat,
    lut_max_g: jfloat,
    lut_max_b: jfloat,
    lut_intensity: jfloat,
) {
    if w <= 0 || h <= 0 || accum_arr.is_null() {
        return;
    }
    let Some(mut accum) = read_int_array(&env, &accum_arr) else {
        return;
    };
    let rgb_lut = read_lut256(&env, &rgb_lut_arr);
    let r_lut = read_lut256(&env, &r_lut_arr);
    let g_lut = read_lut256(&env, &g_lut_arr);
    let b_lut = read_lut256(&env, &b_lut_arr);
    let mask = read_float_array(&env, &mask_arr);
    let lut3d = read_float_array(&env, &lut3d_data_arr);

    let cfg = AdjustmentConfig {
        layer_opacity,
        exp_gain,
        contrast,
        contrast_factor,
        shadows,
        highlights,
        temperature,
        tint,
        vibrance,
        saturation,
        black_and_white: black_and_white != JNI_FALSE,
        invert: invert != JNI_FALSE,
        grain,
        vignette,
        lut_intensity,
        lut_size: lut3d_size.max(0) as usize,
        lut_min: [lut_min_r, lut_min_g, lut_min_b],
        lut_max: [lut_max_r, lut_max_g, lut_max_b],
    };

    apply_adjustment(
        &mut accum,
        w as usize,
        h as usize,
        &rgb_lut,
        &r_lut,
        &g_lut,
        &b_lut,
        cfg,
        mask.as_deref(),
        lut3d.as_deref(),
    );
    let _ = env.set_int_array_region(&accum_arr, 0, &accum);
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_shader_NativePixelEngine_nativeComputeHistogram(
    env: JNIEnv,
    _class: JClass,
    pixels_arr: JIntArray,
    count: jint,
    step: jint,
    out_bins_arr: JFloatArray,
    bins: jint,
) {
    if count <= 0 || bins <= 0 || pixels_arr.is_null() || out_bins_arr.is_null() {
        return;
    }
    let Some(pixels) = read_int_array(&env, &pixels_arr) else {
        return;
    };
    let n = (count as usize).min(pixels.len());
    let bin_len = bins as usize;
    let mut out_bins = vec![0f32; bin_len];
    compute_histogram(&pixels[..n], step.max(1) as usize, &mut out_bins);
    let _ = env.set_float_array_region(&out_bins_arr, 0, &out_bins);
}

// ============================================================================
// com.example.engine.core.NativeRustCore
// ============================================================================

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeCoreVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    env.new_string(engine_version())
        .map(|s| s.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeApplyFilter(
    env: JNIEnv,
    _class: JClass,
    src_arr: JIntArray,
    w: jint,
    h: jint,
    kind_ordinal: jint,
    p1: jfloat,
    p2: jfloat,
    p3: jfloat,
    mask_bytes: JByteArray,
) -> jintArray {
    if w <= 0 || h <= 0 || src_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(src) = read_int_array(&env, &src_arr) else {
        return ptr::null_mut();
    };
    let mask = read_byte_array_u8(&env, &mask_bytes);
    let out = apply_filter(
        &src,
        w as usize,
        h as usize,
        kind_ordinal,
        p1,
        p2,
        p3,
        mask.as_deref(),
    );
    make_int_array(&env, &out)
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeFloodFill(
    env: JNIEnv,
    _class: JClass,
    pixels_arr: JIntArray,
    w: jint,
    h: jint,
    sx: jint,
    sy: jint,
    fill_argb: jint,
    tolerance: jint,
    contiguous: jboolean,
) -> jint {
    if w <= 0 || h <= 0 || sx < 0 || sy < 0 || pixels_arr.is_null() {
        return 0;
    }
    let Some(mut pixels) = read_int_array(&env, &pixels_arr) else {
        return 0;
    };
    let filled = flood_fill(
        &mut pixels,
        w as usize,
        h as usize,
        sx as usize,
        sy as usize,
        fill_argb,
        tolerance,
        contiguous != JNI_FALSE,
    );
    let _ = env.set_int_array_region(&pixels_arr, 0, &pixels);
    filled as jint
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePointInPolygon(
    env: JNIEnv,
    _class: JClass,
    x: jfloat,
    y: jfloat,
    poly_xy: JFloatArray,
) -> jboolean {
    let Some(pts) = read_float_array(&env, &poly_xy) else {
        return JNI_FALSE;
    };
    if point_in_polygon(x, y, &pts) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeNormalizeAngle(
    _env: JNIEnv,
    _class: JClass,
    deg: jfloat,
) -> jfloat {
    normalize_angle_deg(deg)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeSnapRotation(
    env: JNIEnv,
    _class: JClass,
    deg: jfloat,
    threshold: jfloat,
) -> jfloatArray {
    let (snapped, hit) = snap_canvas_rotation(deg, threshold);
    make_float_array(&env, &[snapped, if hit { 1.0 } else { 0.0 }])
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeRotatePoint(
    env: JNIEnv,
    _class: JClass,
    px: jfloat,
    py: jfloat,
    pivot_x: jfloat,
    pivot_y: jfloat,
    deg: jfloat,
) -> jfloatArray {
    let (rx, ry) = rotate_point(px, py, pivot_x, pivot_y, deg);
    make_float_array(&env, &[rx, ry])
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeSmartPreviewScale(
    _env: JNIEnv,
    _class: JClass,
    doc_w: jint,
    doc_h: jint,
    max_dim: jint,
    max_pixels: jlong,
) -> jfloat {
    compute_smart_preview_scale(doc_w, doc_h, max_dim, max_pixels)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeIsConvexQuad(
    env: JNIEnv,
    _class: JClass,
    pts8: JFloatArray,
) -> jboolean {
    let Some(v) = read_float_array(&env, &pts8) else {
        return JNI_FALSE;
    };
    if v.len() < 8 {
        return JNI_FALSE;
    }
    let arr: [f32; 8] = [v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7]];
    if is_convex_quad(&arr) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeInterpolateQuad(
    env: JNIEnv,
    _class: JClass,
    pts8: JFloatArray,
    u: jfloat,
    v: jfloat,
) -> jfloatArray {
    let Some(data) = read_float_array(&env, &pts8) else {
        return ptr::null_mut();
    };
    if data.len() < 8 {
        return ptr::null_mut();
    }
    let arr: [f32; 8] = [
        data[0], data[1], data[2], data[3], data[4], data[5], data[6], data[7],
    ];
    let (x, y) = interpolate_quad(&arr, u, v);
    make_float_array(&env, &[x, y])
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeAdvanceStabilizer(
    env: JNIEnv,
    _class: JClass,
    ax: jfloat,
    ay: jfloat,
    traveled: jfloat,
    raw_x: jfloat,
    raw_y: jfloat,
    strength: jfloat,
    lazy_string: jfloat,
) -> jfloatArray {
    match advance_stabilizer(ax, ay, traveled, raw_x, raw_y, strength, lazy_string) {
        Some((nx, ny, nt)) => make_float_array(&env, &[nx, ny, nt]),
        None => ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeStartFadeFactor(
    _env: JNIEnv,
    _class: JClass,
    traveled: jfloat,
    enabled: jboolean,
    fade_len: jfloat,
) -> jfloat {
    start_fade_factor(traveled, enabled != JNI_FALSE, fade_len)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeSymmetricFadeFactor(
    _env: JNIEnv,
    _class: JClass,
    progress: jfloat,
    fade_len: jfloat,
) -> jfloat {
    symmetric_fade_factor(progress, fade_len)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeDecodePackBits(
    env: JNIEnv,
    _class: JClass,
    src_arr: JByteArray,
    dest_len: jint,
) -> jbyteArray {
    if dest_len < 0 || src_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(src) = read_byte_array_u8(&env, &src_arr) else {
        return ptr::null_mut();
    };
    let decoded = decode_packbits(&src, dest_len as usize);
    env.byte_array_from_slice(&decoded)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeEncodePackBits(
    env: JNIEnv,
    _class: JClass,
    src_arr: JByteArray,
) -> jbyteArray {
    if src_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(src) = read_byte_array_u8(&env, &src_arr) else {
        return ptr::null_mut();
    };
    let encoded = encode_packbits(&src);
    env.byte_array_from_slice(&encoded)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeCompareImages(
    env: JNIEnv,
    _class: JClass,
    rendered_arr: JIntArray,
    reference_arr: JIntArray,
    out_heat_arr: JIntArray,
) -> jdoubleArray {
    if rendered_arr.is_null() || reference_arr.is_null() || out_heat_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(rendered) = read_int_array(&env, &rendered_arr) else {
        return ptr::null_mut();
    };
    let Some(reference) = read_int_array(&env, &reference_arr) else {
        return ptr::null_mut();
    };
    let heat_len = env.get_array_length(&out_heat_arr).unwrap_or(0).max(0) as usize;
    let mut heat = vec![0i32; heat_len];
    let m = compare_images(&rendered, &reference, &mut heat);
    let _ = env.set_int_array_region(&out_heat_arr, 0, &heat);
    make_double_array(
        &env,
        &[
            m.psnr_db,
            m.rmse,
            m.mean_delta_e,
            m.max_channel_delta as f64,
            m.match_percent,
        ],
    )
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeDetectPageHeader(
    mut env: JNIEnv,
    _class: JClass,
    line: JString,
) -> jstring {
    if line.is_null() {
        return ptr::null_mut();
    }
    let Ok(java_line) = env.get_string(&line) else {
        return ptr::null_mut();
    };
    let rust_line = java_line.to_string_lossy();
    match detect_page_header(&rust_line) {
        Some((num, label)) => env
            .new_string(format!("{num}\t{label}"))
            .map(|s| s.into_raw())
            .unwrap_or(ptr::null_mut()),
        None => ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeFindAndReplace(
    mut env: JNIEnv,
    _class: JClass,
    script: JString,
    query: JString,
    replacement: JString,
    case_sensitive: jboolean,
) -> jstring {
    if script.is_null() || query.is_null() || replacement.is_null() {
        return ptr::null_mut();
    }
    let Ok(s) = env.get_string(&script) else {
        return ptr::null_mut();
    };
    let Ok(q) = env.get_string(&query) else {
        return ptr::null_mut();
    };
    let Ok(r) = env.get_string(&replacement) else {
        return ptr::null_mut();
    };
    let (replaced, count) = find_and_replace(
        &s.to_string_lossy(),
        &q.to_string_lossy(),
        &r.to_string_lossy(),
        case_sensitive != JNI_FALSE,
    );
    env.new_string(format!("{count}\n{replaced}"))
        .map(|st| st.into_raw())
        .unwrap_or(ptr::null_mut())
}
