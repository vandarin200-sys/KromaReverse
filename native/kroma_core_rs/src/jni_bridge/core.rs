use super::*;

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
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeDetectPageHeader<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    line: JString<'local>,
) -> jstring {
    if line.is_null() {
        return ptr::null_mut();
    }
    let rust_line: String = match env.get_string(&line) {
        Ok(js) => js.into(),
        Err(_) => return ptr::null_mut(),
    };
    match detect_page_header(&rust_line) {
        Some((num, label)) => env
            .new_string(format!("{num}\t{label}"))
            .map(|s| s.into_raw())
            .unwrap_or(ptr::null_mut()),
        None => ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeFindAndReplace<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    script: JString<'local>,
    query: JString<'local>,
    replacement: JString<'local>,
    case_sensitive: jboolean,
) -> jstring {
    if script.is_null() || query.is_null() || replacement.is_null() {
        return ptr::null_mut();
    }
    let s: String = match env.get_string(&script) {
        Ok(js) => js.into(),
        Err(_) => return ptr::null_mut(),
    };
    let q: String = match env.get_string(&query) {
        Ok(js) => js.into(),
        Err(_) => return ptr::null_mut(),
    };
    let r: String = match env.get_string(&replacement) {
        Ok(js) => js.into(),
        Err(_) => return ptr::null_mut(),
    };
    let (replaced, count) = find_and_replace(&s, &q, &r, case_sensitive != JNI_FALSE);
    env.new_string(format!("{count}\n{replaced}"))
        .map(|st| st.into_raw())
        .unwrap_or(ptr::null_mut())
}


#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePredictMotion(
    env: JNIEnv,
    _class: JClass,
    last_x: jfloat,
    last_y: jfloat,
    vx: jfloat,
    vy: jfloat,
    ax: jfloat,
    ay: jfloat,
    history_count: jint,
    invalidated: jboolean,
    horizon_ms: jlong,
    max_horizon_ms: jlong,
) -> jfloatArray {
    match predict_motion(
        last_x,
        last_y,
        vx,
        vy,
        ax,
        ay,
        history_count as usize,
        invalidated != JNI_FALSE,
        horizon_ms,
        max_horizon_ms,
    ) {
        Some((px, py)) => make_float_array(&env, &[px, py]),
        None => ptr::null_mut(),
    }
}
