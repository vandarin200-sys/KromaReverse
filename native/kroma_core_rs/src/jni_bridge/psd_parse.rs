use super::*;

// ============================================================================
// PSD parsing helpers (channel plane decode, pixel composition)
// ============================================================================

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdDecodeChannelPlane(
    env: JNIEnv,
    _class: JClass,
    compression: jint,
    payload_arr: JByteArray,
    width: jint,
    height: jint,
) -> jbyteArray {
    if payload_arr.is_null() || width < 0 || height < 0 {
        return ptr::null_mut();
    }
    let w = width as usize;
    let h = height as usize;
    let total = match w.checked_mul(h) {
        Some(t) if t <= i32::MAX as usize => t,
        _ => return ptr::null_mut(),
    };
    let out_arr = match env.new_byte_array(total as i32) {
        Ok(a) => a,
        Err(_) => return ptr::null_mut(),
    };
    if total == 0 {
        return out_arr.into_raw();
    }
    match compression {
        0 => {
            let mut buf = vec![0u8; JNI_CHUNK_BYTES.min(total)];
            let mut pos = 0usize;
            while pos < total {
                let n = (total - pos).min(buf.len());
                let got = read_byte_chunk(&env, &payload_arr, pos, &mut buf[..n]);
                if got == 0 {
                    break;
                }
                if env
                    .set_byte_array_region(&out_arr, pos as i32, byte_slice_as_i8(&buf[..got]))
                    .is_err()
                {
                    return ptr::null_mut();
                }
                pos += got;
                if got < n {
                    break;
                }
            }
        }
        1 => {
            let plen = env.get_array_length(&payload_arr).unwrap_or(0).max(0) as usize;
            let row_table = h.saturating_mul(2);
            if plen >= row_table {
                let mut table = vec![0u8; row_table];
                let table_i8 = unsafe {
                    std::slice::from_raw_parts_mut(table.as_mut_ptr() as *mut i8, row_table)
                };
                if env.get_byte_array_region(&payload_arr, 0, table_i8).is_ok() {
                    let mut cursor = row_table;
                    let mut comp = Vec::new();
                    for y in 0..h {
                        let raw_len = u16::from_be_bytes([table[y * 2], table[y * 2 + 1]]) as usize;
                        let remaining = plen.saturating_sub(cursor);
                        let row_len = raw_len.min(remaining);
                        if comp.len() < row_len {
                            comp.resize(row_len, 0);
                        }
                        let got = read_byte_chunk(&env, &payload_arr, cursor, &mut comp[..row_len]);
                        let decoded = decode_packbits(&comp[..got], w);
                        let copy_len = decoded.len().min(w);
                        if copy_len > 0
                            && env
                                .set_byte_array_region(
                                    &out_arr,
                                    (y * w) as i32,
                                    byte_slice_as_i8(&decoded[..copy_len]),
                                )
                                .is_err()
                        {
                            return ptr::null_mut();
                        }
                        cursor += row_len;
                    }
                }
            }
        }
        _ => {}
    }
    out_arr.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdBuildBitmapPixels(
    env: JNIEnv,
    _class: JClass,
    r_arr: JByteArray,
    g_arr: JByteArray,
    b_arr: JByteArray,
    a_arr: JByteArray,
    width: jint,
    height: jint,
) -> jintArray {
    if r_arr.is_null() || width <= 0 || height <= 0 {
        return ptr::null_mut();
    }
    let wu = width as usize;
    let hu = height as usize;
    let total = match wu.checked_mul(hu) {
        Some(t) if t <= i32::MAX as usize => t,
        _ => return ptr::null_mut(),
    };
    if total == 0 {
        return ptr::null_mut();
    }
    let out_arr = match env.new_int_array(total as i32) {
        Ok(a) => a,
        Err(_) => return ptr::null_mut(),
    };
    let cap = JNI_CHUNK_PIXELS.min(total);
    let mut r_buf = vec![0u8; cap];
    let mut g_buf = vec![0u8; cap];
    let mut b_buf = vec![0u8; cap];
    let mut a_buf = vec![0u8; cap];
    let mut out_buf = vec![0i32; cap];
    let mut pos = 0usize;
    while pos < total {
        let n = (total - pos).min(cap);
        let rn = read_byte_chunk(&env, &r_arr, pos, &mut r_buf[..n]);
        let gn = if g_arr.is_null() {
            0
        } else {
            read_byte_chunk(&env, &g_arr, pos, &mut g_buf[..n])
        };
        let bn = if b_arr.is_null() {
            0
        } else {
            read_byte_chunk(&env, &b_arr, pos, &mut b_buf[..n])
        };
        let an = if a_arr.is_null() {
            0
        } else {
            read_byte_chunk(&env, &a_arr, pos, &mut a_buf[..n])
        };
        for j in 0..n {
            let a = if j < an { a_buf[j] as u32 } else { 255 };
            let rr = if j < rn { r_buf[j] as u32 } else { 0 };
            let gg = if j < gn { g_buf[j] as u32 } else { rr };
            let bb = if j < bn { b_buf[j] as u32 } else { rr };
            out_buf[j] = ((a << 24) | (rr << 16) | (gg << 8) | bb) as i32;
        }
        if env
            .set_int_array_region(&out_arr, pos as i32, &out_buf[..n])
            .is_err()
        {
            return ptr::null_mut();
        }
        pos += n;
    }
    out_arr.into_raw()
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdBuildMaskPixels(
    env: JNIEnv,
    _class: JClass,
    mask_arr: JByteArray,
    mw: jint,
    mh: jint,
    mask_left: jint,
    mask_top: jint,
    default_color: jint,
    doc_w: jint,
    doc_h: jint,
) -> jintArray {
    if mask_arr.is_null() || doc_w <= 0 || doc_h <= 0 {
        return ptr::null_mut();
    }
    let dw = doc_w as usize;
    let dh = doc_h as usize;
    let total = match dw.checked_mul(dh) {
        Some(t) if t <= i32::MAX as usize => t,
        _ => return ptr::null_mut(),
    };
    let out_arr = match env.new_int_array(total as i32) {
        Ok(a) => a,
        Err(_) => return ptr::null_mut(),
    };
    let def = default_color.clamp(0, 255) as u32;
    let def_argb = (0xFF00_0000u32 | (def << 16) | (def << 8) | def) as i32;
    let cap = JNI_CHUNK_PIXELS.min(total.max(1));
    let mut out_buf = vec![0i32; cap];
    let mut mask_buf = vec![0u8; cap];
    let mut pos = 0usize;
    while pos < total {
        let n = (total - pos).min(cap);
        out_buf[..n].fill(def_argb);
        if env
            .set_int_array_region(&out_arr, pos as i32, &out_buf[..n])
            .is_err()
        {
            return ptr::null_mut();
        }
        pos += n;
    }
    if mw > 0 && mh > 0 {
        let mwi = mw as i64;
        let mhi = mh as i64;
        let x_start = (-(mask_left as i64)).max(0).min(mwi);
        let x_end = (doc_w as i64 - mask_left as i64).min(mwi).max(x_start);
        if x_start < x_end {
            let count = (x_end - x_start) as usize;
            let src_x = x_start as usize;
            let dst_x = (mask_left as i64 + x_start) as usize;
            for y in 0..mhi {
                let dy = mask_top as i64 + y;
                if dy < 0 || dy >= doc_h as i64 {
                    continue;
                }
                let src_base = y as usize * mw as usize + src_x;
                let dst_base = dy as usize * dw + dst_x;
                let mut off = 0usize;
                while off < count {
                    let n = (count - off).min(cap);
                    let mn = read_byte_chunk(
                        &env,
                        &mask_arr,
                        src_base + off,
                        &mut mask_buf[..n],
                    );
                    for j in 0..n {
                        let v = if j < mn { mask_buf[j] as u32 } else { 0 };
                        out_buf[j] =
                            (0xFF00_0000u32 | (v << 16) | (v << 8) | v) as i32;
                    }
                    if env
                        .set_int_array_region(
                            &out_arr,
                            (dst_base + off) as i32,
                            &out_buf[..n],
                        )
                        .is_err()
                    {
                        return ptr::null_mut();
                    }
                    off += n;
                }
            }
        }
    }
    out_arr.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdParseHeader(
    env: JNIEnv,
    _class: JClass,
    bytes_arr: JByteArray,
) -> jlongArray {
    let Some(bytes) = read_byte_array_u8(&env, &bytes_arr) else {
        return ptr::null_mut();
    };
    let Some(h) = crate::psd_bin::parse_psd_header(&bytes) else {
        return ptr::null_mut();
    };
    let out = match env.new_long_array(6) {
        Ok(a) => a,
        Err(_) => return ptr::null_mut(),
    };
    let vals: [jlong; 6] = [
        h.version as jlong,
        h.channels as jlong,
        h.height as jlong,
        h.width as jlong,
        h.depth as jlong,
        h.color_mode as jlong,
    ];
    if env.set_long_array_region(&out, 0, &vals).is_err() {
        return ptr::null_mut();
    }
    out.into_raw()
}
