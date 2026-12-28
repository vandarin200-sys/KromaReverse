use super::*;

// ============================================================================
// GifEncoder + PSD PackBits export (bridged through NativeRustCore)
// ============================================================================

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeGifBuildPalette(
    env: JNIEnv,
    _class: JClass,
) -> jbyteArray {
    let palette = build_palette();
    env.byte_array_from_slice(&palette)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeGifQuantize(
    _env: JNIEnv,
    _class: JClass,
    argb: jint,
) -> jint {
    quantize_argb(argb)
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeGifEncodeIndexed(
    env: JNIEnv,
    _class: JClass,
    width: jint,
    height: jint,
    frame_data: JByteArray,
    frame_count: jint,
    delay_cs: jint,
    loop_forever: jboolean,
) -> jbyteArray {
    if width <= 0 || height <= 0 || frame_count <= 0 || frame_data.is_null() {
        return ptr::null_mut();
    }
    let Some(data) = read_byte_array_u8(&env, &frame_data) else {
        return ptr::null_mut();
    };
    let frame_len = match (width as usize).checked_mul(height as usize) {
        Some(v) => v,
        None => return ptr::null_mut(),
    };
    let need = match frame_len.checked_mul(frame_count as usize) {
        Some(v) => v,
        None => return ptr::null_mut(),
    };
    if data.len() < need {
        return ptr::null_mut();
    }
    let mut frames: Vec<&[u8]> = Vec::with_capacity(frame_count as usize);
    for i in 0..frame_count as usize {
        frames.push(&data[i * frame_len..(i + 1) * frame_len]);
    }
    let Some(gif) = encode_indexed_frames(
        width,
        height,
        &frames,
        delay_cs,
        loop_forever != JNI_FALSE,
    ) else {
        return ptr::null_mut();
    };
    env.byte_array_from_slice(&gif)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdEncodePackBitsPlane(
    env: JNIEnv,
    _class: JClass,
    plane_arr: JByteArray,
    width: jint,
    height: jint,
) -> jbyteArray {
    if width < 0 || height < 0 || plane_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(plane) = read_byte_array_u8(&env, &plane_arr) else {
        return ptr::null_mut();
    };
    let encoded = encode_packbits_plane(&plane, width as usize, height as usize);
    env.byte_array_from_slice(&encoded)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdEncodePackBitsMerged(
    env: JNIEnv,
    _class: JClass,
    planes_arr: JByteArray,
    plane_count: jint,
    width: jint,
    height: jint,
) -> jbyteArray {
    if plane_count <= 0 || width < 0 || height < 0 || planes_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(planes_data) = read_byte_array_u8(&env, &planes_arr) else {
        return ptr::null_mut();
    };
    let encoded = encode_packbits_merged(
        &planes_data,
        plane_count as usize,
        width as usize,
        height as usize,
    );
    env.byte_array_from_slice(&encoded)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeGifQuantizeFrame(
    env: JNIEnv,
    _class: JClass,
    argb_arr: JIntArray,
) -> jbyteArray {
    if argb_arr.is_null() {
        return ptr::null_mut();
    }
    let total = env.get_array_length(&argb_arr).unwrap_or(0).max(0) as usize;
    if total > i32::MAX as usize {
        return ptr::null_mut();
    }
    let out_arr = match env.new_byte_array(total as i32) {
        Ok(a) => a,
        Err(_) => return ptr::null_mut(),
    };
    if total == 0 {
        return out_arr.into_raw();
    }
    let cap = JNI_CHUNK_PIXELS.min(total);
    let mut in_buf = vec![0i32; cap];
    let mut out_buf = vec![0u8; cap];
    let mut pos = 0usize;
    while pos < total {
        let n = (total - pos).min(cap);
        if env.get_int_array_region(&argb_arr, pos as i32, &mut in_buf[..n]).is_err() {
            return ptr::null_mut();
        }
        for j in 0..n {
            let p = in_buf[j];
            let a = ((p as u32) >> 24) & 0xFF;
            let opaque = if a < 128 { 0xFFFF_FFFFu32 as i32 } else { p };
            out_buf[j] = quantize_argb(opaque) as u8;
        }
        if env
            .set_byte_array_region(&out_arr, pos as i32, byte_slice_as_i8(&out_buf[..n]))
            .is_err()
        {
            return ptr::null_mut();
        }
        pos += n;
    }
    out_arr.into_raw()
}

