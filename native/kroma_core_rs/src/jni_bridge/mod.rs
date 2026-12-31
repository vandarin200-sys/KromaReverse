//! Android JNI bridge exposing the unified Rust core (`kroma_core_rs`) to:
//! - `com.example.engine.shader.NativePixelEngine` (drop-in replacement for C++20 `kroma_native`)
//! - `com.example.engine.core.NativeRustCore` (filters, retouch geometry, brush stabilizer,
//!   PackBits/DiffValidator, and TypeR-inspired text script helpers).

use std::cell::RefCell;
use std::ptr;

use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JObject, JString, JValue};
use jni::sys::{
    jboolean, jbyteArray, jdoubleArray, jfloat, jfloatArray, jint, jintArray, jlong, jlongArray, jstring,
    JNI_FALSE, JNI_TRUE,
};
use jni::JNIEnv;

use crate::adjust::{apply_adjustment, compute_histogram, AdjustmentConfig};
use crate::blend::{apply_blend as blend_pixel, blend_bitmap, blend_constant};
use crate::motion_predictor::predict as predict_motion;
use crate::brush::{advance_stabilizer, start_fade_factor, symmetric_fade_factor};
use crate::engine_version;
use crate::filters::apply_filter;
use crate::gif_encode::{build_palette, encode_indexed_frames, quantize_argb};
use crate::inpaint_core::{
    adaptive_dilate_px, components as inpaint_components, inpaint as inpaint_run,
    plan_windows as inpaint_plan_windows,
};
use crate::shader_ops::{
    apply_contour_alpha, apply_noise_alpha_range, blend_if_alpha, curve_lut_256,
    downsample_mask_any_hit, linear_gradient_colors, linear_gradient_row_argb, morph_mask,
};
use crate::psd_bin::{
    compare_images, decode_packbits, encode_packbits, encode_packbits_merged,
    encode_packbits_plane,
};
use crate::retouch::{
    compute_smart_preview_scale, flood_fill, interpolate_quad, is_convex_quad, normalize_angle_deg,
    point_in_polygon, rotate_point, snap_canvas_rotation,
};
use crate::text_script::{detect_page_header, find_and_replace};

// Soft cap per thread-local scratch vector (4,194,304 elements = 16MB per buffer) so oversized
// one-off exports don't permanently pin memory on low-RAM Android devices.
const MAX_SCRATCH_INTS: usize = 4_194_304;
const MAX_SCRATCH_FLOATS: usize = 4_194_304;
// Chunk sizes for streaming JNI array transfers. Keeps Rust heap peak small on large images.
const JNI_CHUNK_PIXELS: usize = 16_384;
const JNI_CHUNK_BYTES: usize = 65_536;

thread_local! {
    static SCRATCH_ACCUM: RefCell<Vec<i32>> = const { RefCell::new(Vec::new()) };
    static SCRATCH_SRC: RefCell<Vec<i32>> = const { RefCell::new(Vec::new()) };
    static SCRATCH_MASK: RefCell<Vec<f32>> = const { RefCell::new(Vec::new()) };
    static SCRATCH_LUT3D: RefCell<Vec<f32>> = const { RefCell::new(Vec::new()) };
}

fn with_int_buffer_in<R>(
    key: &'static std::thread::LocalKey<RefCell<Vec<i32>>>,
    env: &JNIEnv<'_>,
    arr: &JIntArray<'_>,
    max_len: Option<usize>,
    f: impl FnOnce(&mut [i32]) -> R,
) -> Option<R> {
    if arr.is_null() {
        return None;
    }
    let arr_len = env.get_array_length(arr).ok()?;
    let raw_len = arr_len.max(0) as usize;
    let len = max_len.map_or(raw_len, |m| raw_len.min(m));
    key.with(|cell| {
        let mut buf = cell.borrow_mut();
        if buf.len() < len {
            buf.resize(len, 0);
        }
        if len > 0 && env.get_int_array_region(arr, 0, &mut buf[..len]).is_err() {
            return None;
        }
        let res = f(&mut buf[..len]);
        if buf.capacity() > MAX_SCRATCH_INTS {
            buf.shrink_to(0);
        }
        Some(res)
    })
}

fn with_int_buffer<R>(
    env: &JNIEnv<'_>,
    arr: &JIntArray<'_>,
    max_len: Option<usize>,
    f: impl FnOnce(&mut [i32]) -> R,
) -> Option<R> {
    with_int_buffer_in(&SCRATCH_ACCUM, env, arr, max_len, f)
}

fn with_float_buffer_in<R>(
    key: &'static std::thread::LocalKey<RefCell<Vec<f32>>>,
    env: &JNIEnv<'_>,
    arr: &JFloatArray<'_>,
    f: impl FnOnce(Option<&[f32]>) -> R,
) -> R {
    if arr.is_null() {
        return f(None);
    }
    let Ok(raw_len) = env.get_array_length(arr) else {
        return f(None);
    };
    let len = raw_len.max(0) as usize;
    key.with(|cell| {
        let mut buf = cell.borrow_mut();
        if buf.len() < len {
            buf.resize(len, 0.0);
        }
        if len > 0 && env.get_float_array_region(arr, 0, &mut buf[..len]).is_err() {
            return f(None);
        }
        let res = f(Some(&buf[..len]));
        if buf.capacity() > MAX_SCRATCH_FLOATS {
            buf.shrink_to(0);
        }
        res
    })
}

fn with_float_buffer<R>(
    env: &JNIEnv<'_>,
    arr: &JFloatArray<'_>,
    f: impl FnOnce(Option<&[f32]>) -> R,
) -> R {
    with_float_buffer_in(&SCRATCH_MASK, env, arr, f)
}

fn read_int_array(env: &JNIEnv<'_>, arr: &JIntArray<'_>) -> Option<Vec<i32>> {
    if arr.is_null() {
        return None;
    }
    let raw_len = env.get_array_length(arr).ok()?;
    let len = raw_len.max(0) as usize;
    let mut buf = vec![0i32; len];
    if len > 0 {
        env.get_int_array_region(arr, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn read_float_array(env: &JNIEnv<'_>, arr: &JFloatArray<'_>) -> Option<Vec<f32>> {
    if arr.is_null() {
        return None;
    }
    let raw_len = env.get_array_length(arr).ok()?;
    let len = raw_len.max(0) as usize;
    let mut buf = vec![0f32; len];
    if len > 0 {
        env.get_float_array_region(arr, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn read_byte_array_u8(env: &JNIEnv<'_>, arr: &JByteArray<'_>) -> Option<Vec<u8>> {
    if arr.is_null() {
        return None;
    }
    let raw_len = env.get_array_length(arr).ok()?;
    let len = raw_len.max(0) as usize;
    // Single allocation: read JVM bytes directly into the u8 buffer (same layout as i8).
    let mut raw = vec![0u8; len];
    if len > 0 {
        let slice = unsafe { std::slice::from_raw_parts_mut(raw.as_mut_ptr() as *mut i8, len) };
        env.get_byte_array_region(arr, 0, slice).ok()?;
    }
    Some(raw)
}

#[inline]
fn byte_slice_as_i8(src: &[u8]) -> &[i8] {
    unsafe { std::slice::from_raw_parts(src.as_ptr() as *const i8, src.len()) }
}

/// Reads up to `dst.len()` bytes starting at `pos` from a JVM byte array. Returns bytes read.
fn read_byte_chunk(
    env: &JNIEnv<'_>,
    arr: &JByteArray<'_>,
    pos: usize,
    dst: &mut [u8],
) -> usize {
    if arr.is_null() || dst.is_empty() {
        return 0;
    }
    let total = env.get_array_length(arr).unwrap_or(0).max(0) as usize;
    let n = total.saturating_sub(pos).min(dst.len());
    if n == 0 {
        return 0;
    }
    let slice = unsafe { std::slice::from_raw_parts_mut(dst.as_mut_ptr() as *mut i8, n) };
    if env.get_byte_array_region(arr, pos as i32, slice).is_err() {
        return 0;
    }
    n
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


mod core;
mod gif_psd;
mod inpaint;
mod pixel;
mod psd_parse;
mod psd_text;
mod shader_ops;
