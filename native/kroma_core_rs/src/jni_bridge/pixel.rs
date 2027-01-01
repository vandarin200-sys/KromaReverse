use super::*;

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
pub extern "system" fn Java_com_example_engine_shader_NativePixelEngine_nativeSetCancelToken(
    _env: JNIEnv,
    _class: JClass,
    token: jlong,
) {
    crate::blend::set_cancel_token(token.max(0) as u64);
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_shader_NativePixelEngine_nativeBlendBitmapCancellable(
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
    token: jlong,
) {
    if w <= 0 || h <= 0 || src_w <= 0 || src_h <= 0 || accum_arr.is_null() || src_arr.is_null() {
        return;
    }
    let accum_len = (w as usize).saturating_mul(h as usize);
    let src_len = (src_w as usize).saturating_mul(src_h as usize);
    let cancel = token.max(0) as u64;
    with_int_buffer_in(&SCRATCH_ACCUM, &env, &accum_arr, Some(accum_len), |accum| {
        with_int_buffer_in(&SCRATCH_SRC, &env, &src_arr, Some(src_len), |src| {
            with_float_buffer(&env, &mask_arr, |mask| {
                blend_bitmap(
                    accum,
                    w as usize,
                    h as usize,
                    src,
                    src_w as usize,
                    src_h as usize,
                    ox,
                    oy,
                    opacity,
                    blend_mode_ordinal,
                    mask,
                    clipped_to_below != JNI_FALSE,
                    has_blend_if != JNI_FALSE,
                    this_black,
                    this_white,
                    under_black,
                    under_white,
                    feather,
                    cancel,
                );
            });
        });
        // Only write back a complete result; an aborted blend must not corrupt the accumulator.
        if cancel == 0 || crate::blend::cancel_token(cancel) == cancel {
            let _ = env.set_int_array_region(&accum_arr, 0, accum);
        }
    });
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
    let n = count as usize;
    with_int_buffer(&env, &accum_arr, Some(n), |accum| {
        with_float_buffer(&env, &mask_arr, |mask| {
            blend_constant(accum, sr, sg, sb, opacity, blend_mode_ordinal, mask);
        });
        let _ = env.set_int_array_region(&accum_arr, 0, accum);
    });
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
    let accum_len = (w as usize).saturating_mul(h as usize);
    let src_len = (src_w as usize).saturating_mul(src_h as usize);
    with_int_buffer_in(&SCRATCH_ACCUM, &env, &accum_arr, Some(accum_len), |accum| {
        with_int_buffer_in(&SCRATCH_SRC, &env, &src_arr, Some(src_len), |src| {
            with_float_buffer(&env, &mask_arr, |mask| {
                blend_bitmap(
                    accum,
                    w as usize,
                    h as usize,
                    src,
                    src_w as usize,
                    src_h as usize,
                    ox,
                    oy,
                    opacity,
                    blend_mode_ordinal,
                    mask,
                    clipped_to_below != JNI_FALSE,
                    has_blend_if != JNI_FALSE,
                    this_black,
                    this_white,
                    under_black,
                    under_white,
                    feather,
                    0,
                );
            });
        });
        let _ = env.set_int_array_region(&accum_arr, 0, accum);
    });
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
    let accum_len = (w as usize).saturating_mul(h as usize);
    let rgb_lut = read_lut256(&env, &rgb_lut_arr);
    let r_lut = read_lut256(&env, &r_lut_arr);
    let g_lut = read_lut256(&env, &g_lut_arr);
    let b_lut = read_lut256(&env, &b_lut_arr);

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

    with_int_buffer(&env, &accum_arr, Some(accum_len), |accum| {
        with_float_buffer_in(&SCRATCH_MASK, &env, &mask_arr, |mask| {
            with_float_buffer_in(&SCRATCH_LUT3D, &env, &lut3d_data_arr, |lut3d| {
                apply_adjustment(
                    accum,
                    w as usize,
                    h as usize,
                    &rgb_lut,
                    &r_lut,
                    &g_lut,
                    &b_lut,
                    cfg,
                    mask,
                    lut3d,
                );
            });
        });
        let _ = env.set_int_array_region(&accum_arr, 0, accum);
    });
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
    let n = count as usize;
    let bin_len = bins as usize;
    with_int_buffer(&env, &pixels_arr, Some(n), |pixels| {
        SCRATCH_MASK.with(|cell| {
            let mut out_bins = cell.borrow_mut();
            if out_bins.len() < bin_len {
                out_bins.resize(bin_len, 0.0);
            }
            out_bins[..bin_len].fill(0.0);
            compute_histogram(pixels, step.max(1) as usize, &mut out_bins[..bin_len]);
            let _ = env.set_float_array_region(&out_bins_arr, 0, &out_bins[..bin_len]);
            if out_bins.capacity() > MAX_SCRATCH_FLOATS {
                out_bins.shrink_to(0);
            }
        });
    });
}

