use super::*;

// ============================================================================
// Compositing / layer styles / action masks (bridged through NativeRustCore)
// ============================================================================

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeCurveLut256(
    env: JNIEnv,
    _class: JClass,
    xs_arr: JFloatArray,
    ys_arr: JFloatArray,
) -> jfloatArray {
    let xs = read_float_array(&env, &xs_arr).unwrap_or_default();
    let ys = read_float_array(&env, &ys_arr).unwrap_or_default();
    let lut = curve_lut_256(&xs, &ys);
    make_float_array(&env, &lut)
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeBlendIfAlpha(
    _env: JNIEnv,
    _class: JClass,
    src_luma: jfloat,
    dst_luma: jfloat,
    this_black: jfloat,
    this_white: jfloat,
    under_black: jfloat,
    under_white: jfloat,
    feather: jfloat,
) -> jfloat {
    blend_if_alpha(
        src_luma,
        dst_luma,
        this_black,
        this_white,
        under_black,
        under_white,
        feather,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeMaskMorph(
    env: JNIEnv,
    _class: JClass,
    mask_arr: JByteArray,
    w: jint,
    h: jint,
    radius: jint,
    dilate: jboolean,
) -> jbyteArray {
    if w <= 0 || h <= 0 || mask_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(mask) = read_byte_array_u8(&env, &mask_arr) else {
        return ptr::null_mut();
    };
    let out = morph_mask(&mask, w, h, radius, dilate != JNI_FALSE);
    env.byte_array_from_slice(&out)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeMaskDownsampleAnyHit(
    env: JNIEnv,
    _class: JClass,
    mask_arr: JByteArray,
    src_w: jint,
    src_h: jint,
    dst_w: jint,
    dst_h: jint,
) -> jbyteArray {
    if src_w <= 0 || src_h <= 0 || dst_w <= 0 || dst_h <= 0 || mask_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(mask) = read_byte_array_u8(&env, &mask_arr) else {
        return ptr::null_mut();
    };
    let out = downsample_mask_any_hit(&mask, src_w, src_h, dst_w, dst_h);
    env.byte_array_from_slice(&out)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeApplyContourAlpha(
    env: JNIEnv,
    _class: JClass,
    pixels_arr: JIntArray,
    lut_arr: JIntArray,
) -> jboolean {
    if pixels_arr.is_null() || lut_arr.is_null() {
        return JNI_FALSE;
    }
    let Some(lut) = read_int_array(&env, &lut_arr) else {
        return JNI_FALSE;
    };
    let total = env.get_array_length(&pixels_arr).unwrap_or(0).max(0) as usize;
    if total == 0 || lut.len() < 256 {
        return JNI_TRUE;
    }
    let mut buf = vec![0i32; JNI_CHUNK_PIXELS.min(total)];
    let mut pos = 0usize;
    while pos < total {
        let n = (total - pos).min(buf.len());
        if env.get_int_array_region(&pixels_arr, pos as i32, &mut buf[..n]).is_err() {
            return JNI_FALSE;
        }
        apply_contour_alpha(&mut buf[..n], &lut);
        if env.set_int_array_region(&pixels_arr, pos as i32, &buf[..n]).is_err() {
            return JNI_FALSE;
        }
        pos += n;
    }
    JNI_TRUE
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeApplyNoiseAlpha(
    env: JNIEnv,
    _class: JClass,
    pixels_arr: JIntArray,
    noise: jfloat,
) -> jboolean {
    if pixels_arr.is_null() {
        return JNI_FALSE;
    }
    let total = env.get_array_length(&pixels_arr).unwrap_or(0).max(0) as usize;
    if total == 0 {
        return JNI_TRUE;
    }
    let mut buf = vec![0i32; JNI_CHUNK_PIXELS.min(total)];
    let mut pos = 0usize;
    while pos < total {
        let n = (total - pos).min(buf.len());
        if env.get_int_array_region(&pixels_arr, pos as i32, &mut buf[..n]).is_err() {
            return JNI_FALSE;
        }
        apply_noise_alpha_range(&mut buf[..n], pos, noise);
        if env.set_int_array_region(&pixels_arr, pos as i32, &buf[..n]).is_err() {
            return JNI_FALSE;
        }
        pos += n;
    }
    JNI_TRUE
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeLinearGradient(
    env: JNIEnv,
    _class: JClass,
    w: jint,
    h: jint,
    colors_arr: JIntArray,
    angle_deg: jfloat,
) -> jintArray {
    if w <= 0 || h <= 0 || colors_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(colors) = read_int_array(&env, &colors_arr) else {
        return ptr::null_mut();
    };
    let wu = w as usize;
    let hu = h as usize;
    let total = match wu.checked_mul(hu) {
        Some(t) if t <= i32::MAX as usize => t,
        _ => return ptr::null_mut(),
    };
    let safe = linear_gradient_colors(&colors);
    let out_arr = match env.new_int_array(total as i32) {
        Ok(a) => a,
        Err(_) => return ptr::null_mut(),
    };
    let chunk_rows = (JNI_CHUNK_PIXELS / wu.max(1)).max(1);
    let mut buf = vec![0i32; chunk_rows.saturating_mul(wu)];
    let mut y = 0usize;
    while y < hu {
        let rows = (hu - y).min(chunk_rows);
        for r in 0..rows {
            let start = r * wu;
            linear_gradient_row_argb(
                w,
                h,
                (y + r) as i32,
                &safe,
                angle_deg,
                &mut buf[start..start + wu],
            );
        }
        if env
            .set_int_array_region(&out_arr, (y * wu) as i32, &buf[..rows * wu])
            .is_err()
        {
            return ptr::null_mut();
        }
        y += rows;
    }
    out_arr.into_raw()
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeBlendPixel(
    env: JNIEnv,
    _class: JClass,
    br: jfloat,
    bg: jfloat,
    bb: jfloat,
    sr: jfloat,
    sg: jfloat,
    sb: jfloat,
    mode_ordinal: jint,
    pixel_seed: jint,
) -> jfloatArray {
    let (r, g, b) = blend_pixel(br, bg, bb, sr, sg, sb, mode_ordinal, pixel_seed);
    make_float_array(&env, &[r, g, b])
}

