//! GIF89a encoder: deterministic 256-color palette, ARGB quantization and LZW frames.
//! Mirrors `app/src/main/java/com/example/engine/export/GifEncoder.kt`.

const COLOR_DEPTH: u8 = 8;
const PALETTE_SIZE: usize = 256;

#[inline]
fn round_half_up(v: f32) -> i32 {
    (v + 0.5).floor() as i32
}

/// Builds the 216-color web cube + 40-step grayscale palette (768 bytes).
pub fn build_palette() -> Vec<u8> {
    let mut pal = vec![0u8; PALETTE_SIZE * 3];
    let mut idx = 0usize;
    let levels = [0u8, 51, 102, 153, 204, 255];
    for &r in &levels {
        for &g in &levels {
            for &b in &levels {
                pal[idx] = r;
                pal[idx + 1] = g;
                pal[idx + 2] = b;
                idx += 3;
            }
        }
    }
    for i in 0..40 {
        let v = round_half_up(i as f32 * 255.0 / 39.0).clamp(0, 255) as u8;
        pal[idx] = v;
        pal[idx + 1] = v;
        pal[idx + 2] = v;
        idx += 3;
    }
    pal
}

/// Maps an ARGB pixel to the nearest palette index.
pub fn quantize_argb(argb: i32) -> i32 {
    let u = argb as u32;
    let r = ((u >> 16) & 0xFF) as i32;
    let g = ((u >> 8) & 0xFF) as i32;
    let b = (u & 0xFF) as i32;
    let max_c = r.max(g).max(b);
    let min_c = r.min(g).min(b);
    if max_c - min_c <= 10 {
        let gray_idx = round_half_up(((r + g + b) as f32 / 3.0) * 39.0 / 255.0).clamp(0, 39);
        return 216 + gray_idx;
    }
    let rq = round_half_up(r as f32 * 5.0 / 255.0).clamp(0, 5);
    let gq = round_half_up(g as f32 * 5.0 / 255.0).clamp(0, 5);
    let bq = round_half_up(b as f32 * 5.0 / 255.0).clamp(0, 5);
    rq * 36 + gq * 6 + bq
}

/// Quantizes a whole ARGB frame; transparent pixels (alpha < 128) become white first.
pub fn quantize_argb_frame(pixels: &[i32]) -> Vec<u8> {
    pixels
        .iter()
        .map(|&p| {
            let a = ((p as u32) >> 24) & 0xFF;
            let opaque = if a < 128 { 0xFFFF_FFFFu32 as i32 } else { p };
            quantize_argb(opaque) as u8
        })
        .collect()
}

fn write_short_le(out: &mut Vec<u8>, value: i32) {
    out.push((value & 0xFF) as u8);
    out.push(((value >> 8) & 0xFF) as u8);
}

fn write_lzw_stream(pixels: &[u8], min_code_size: u8, out: &mut Vec<u8>) {
    out.push(min_code_size);
    if pixels.is_empty() {
        out.push(0);
        return;
    }
    let clear_code = 1i32 << min_code_size;
    let eoi_code = clear_code + 1;
    let mut code_size = min_code_size as i32 + 1;
    let mut next_code = eoi_code + 1;
    let max_table_size = 4096i32;

    let mut sub_block = [0u8; 255];
    let mut sub_len = 0usize;
    let mut bit_buf = 0u32;
    let mut bit_count = 0u32;

    let flush_sub_block = |sub_block: &[u8; 255], sub_len: &mut usize, out: &mut Vec<u8>| {
        if *sub_len > 0 {
            out.push(*sub_len as u8);
            out.extend_from_slice(&sub_block[..*sub_len]);
            *sub_len = 0;
        }
    };

    let emit_code = |code: i32,
                         code_size: i32,
                         bit_buf: &mut u32,
                         bit_count: &mut u32,
                         sub_block: &mut [u8; 255],
                         sub_len: &mut usize,
                         out: &mut Vec<u8>| {
        *bit_buf |= (code as u32) << (*bit_count as u32);
        *bit_count += code_size as u32;
        while *bit_count >= 8 {
            sub_block[*sub_len] = (*bit_buf & 0xFF) as u8;
            *sub_len += 1;
            if *sub_len == 255 {
                flush_sub_block(sub_block, sub_len, out);
            }
            *bit_buf >>= 8;
            *bit_count -= 8;
        }
    };

    let mut table_keys = [-1i32; 8192];
    let mut table_vals = [0i32; 8192];

    let find_slot = |keys: &[i32; 8192], key: i32| -> usize {
        let mut h = (((key as u32).wrapping_mul(0x9E37_79B1u32)) >> 19) as usize & 8191;
        while keys[h] != -1 && keys[h] != key {
            h = (h + 1) & 8191;
        }
        h
    };

    emit_code(
        clear_code,
        code_size,
        &mut bit_buf,
        &mut bit_count,
        &mut sub_block,
        &mut sub_len,
        out,
    );
    let mut prefix = pixels[0] as i32;

    for &px in &pixels[1..] {
        let k = px as i32;
        let key = (prefix << 8) | k;
        let slot = find_slot(&table_keys, key);
        if table_keys[slot] == key {
            prefix = table_vals[slot];
        } else {
            emit_code(
                prefix,
                code_size,
                &mut bit_buf,
                &mut bit_count,
                &mut sub_block,
                &mut sub_len,
                out,
            );
            if next_code < max_table_size {
                table_keys[slot] = key;
                table_vals[slot] = next_code;
                next_code += 1;
                if next_code > (1 << code_size) && code_size < 12 {
                    code_size += 1;
                }
            } else {
                emit_code(
                    clear_code,
                    code_size,
                    &mut bit_buf,
                    &mut bit_count,
                    &mut sub_block,
                    &mut sub_len,
                    out,
                );
                table_keys.fill(-1);
                next_code = eoi_code + 1;
                code_size = min_code_size as i32 + 1;
            }
            prefix = k;
        }
    }

    emit_code(
        prefix,
        code_size,
        &mut bit_buf,
        &mut bit_count,
        &mut sub_block,
        &mut sub_len,
        out,
    );
    emit_code(
        eoi_code,
        code_size,
        &mut bit_buf,
        &mut bit_count,
        &mut sub_block,
        &mut sub_len,
        out,
    );

    if bit_count > 0 {
        sub_block[sub_len] = (bit_buf & 0xFF) as u8;
        sub_len += 1;
    }
    flush_sub_block(&sub_block, &mut sub_len, out);
    out.push(0);
}

/// Encodes indexed pixel frames into a complete GIF89a byte stream.
pub fn encode_indexed_frames(
    width: i32,
    height: i32,
    frames: &[&[u8]],
    delay_cs: i32,
    loop_forever: bool,
) -> Option<Vec<u8>> {
    if width <= 0 || height <= 0 || frames.is_empty() {
        return None;
    }
    let w = width.min(0xFFFF);
    let h = height.min(0xFFFF);
    let palette = build_palette();

    let mut out = Vec::new();
    out.extend_from_slice(b"GIF89a");
    write_short_le(&mut out, w);
    write_short_le(&mut out, h);
    out.push(0xF7);
    out.push(0);
    out.push(0);
    out.extend_from_slice(&palette);

    if loop_forever && frames.len() > 1 {
        out.extend_from_slice(&[0x21, 0xFF, 11]);
        out.extend_from_slice(b"NETSCAPE2.0");
        out.push(3);
        out.push(1);
        write_short_le(&mut out, 0);
        out.push(0);
    }

    let clamped_delay = delay_cs.clamp(2, 600);
    for indices in frames {
        out.extend_from_slice(&[0x21, 0xF9, 4, 0x04]);
        write_short_le(&mut out, clamped_delay);
        out.push(0);
        out.push(0);
        out.push(0x2C);
        write_short_le(&mut out, 0);
        write_short_le(&mut out, 0);
        write_short_le(&mut out, w);
        write_short_le(&mut out, h);
        out.push(0);
        write_lzw_stream(indices, COLOR_DEPTH, &mut out);
    }
    out.push(0x3B);
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn from_hex(s: &str) -> Vec<u8> {
        let clean: String = s.chars().filter(|c| !c.is_whitespace()).collect();
        (0..clean.len())
            .step_by(2)
            .map(|i| u8::from_str_radix(&clean[i..i + 2], 16).unwrap())
            .collect()
    }

    #[test]
    fn palette_tail_matches_kotlin_fixture() {
        let pal = build_palette();
        assert_eq!(pal.len(), 768);
        assert_eq!(&pal[..18], &from_hex("0000000000330000660000990000cc0000ff")[..]);
        assert_eq!(
            &pal[768 - 18..],
            &from_hex("dededee5e5e5ebebebf2f2f2f8f8f8ffffff")[..]
        );
    }

    #[test]
    fn quantize_matches_kotlin_fixture() {
        let argbs: [u32; 8] = [
            0xFFFFFFFF,
            0xFF000000,
            0xFF808080,
            0xFF123456,
            0x80FF8000,
            0xFFFE0001,
            0xFF7F7F7F,
            0xFF08F8F8,
        ];
        let expected = [255, 216, 236, 8, 198, 180, 235, 35];
        for (i, a) in argbs.iter().enumerate() {
            assert_eq!(quantize_argb(*a as i32), expected[i], "argb[{i}]");
        }
    }

    #[test]
    fn encoded_frames_match_kotlin_bytes_exactly() {
        let f1 = [0u8, 1, 2, 3, 3, 3, 4, 5, 1, 0, 2, 2];
        let f2 = [10u8, 10, 10, 10, 10, 20, 20, 20, 30, 30, 30, 30];
        let multi = encode_indexed_frames(4, 3, &[&f1, &f2], 20, true).unwrap();
        let expected_multi = from_hex(concat!(
            "47494638396104000300f700000000000000330000660000990000cc0000ff",
            "0033000033330033660033990033cc0033ff0066000066330066660066990066cc0066ff",
            "0099000099330099660099990099cc0099ff00cc0000cc3300cc6600cc9900cccc00ccff",
            "00ff0000ff3300ff6600ff9900ffcc00ffff3300003300333300663300993300cc3300ff",
            "3333003333333333663333993333cc3333ff3366003366333366663366993366cc3366ff",
            "3399003399333399663399993399cc3399ff33cc0033cc3333cc6633cc9933cccc33ccff",
            "33ff0033ff3333ff6633ff9933ffcc33ffff6600006600336600666600996600cc6600ff",
            "6633006633336633666633996633cc6633ff6666006666336666666666996666cc6666ff",
            "6699006699336699666699996699cc6699ff66cc0066cc3366cc6666cc9966cccc66ccff",
            "66ff0066ff3366ff6666ff9966ffcc66ffff9900009900339900669900999900cc9900ff",
            "9933009933339933669933999933cc9933ff9966009966339966669966999966cc9966ff",
            "9999009999339999669999999999cc9999ff99cc0099cc3399cc6699cc9999cccc99ccff",
            "99ff0099ff3399ff6699ff9999ffcc99ffffcc0000cc0033cc0066cc0099cc00cccc00ff",
            "cc3300cc3333cc3366cc3399cc33cccc33ffcc6600cc6633cc6666cc6699cc66cccc66ff",
            "cc9900cc9933cc9966cc9999cc99cccc99ffcccc00cccc33cccc66cccc99ccccccccccff",
            "ccff00ccff33ccff66ccff99ccffccccffffff0000ff0033ff0066ff0099ff00ccff00ff",
            "ff3300ff3333ff3366ff3399ff33ccff33ffff6600ff6633ff6666ff6699ff66ccff66ff",
            "ff9900ff9933ff9966ff9999ff99ccff99ffffcc00ffcc33ffcc66ffcc99ffccccffccff",
            "ffff00ffff33ffff66ffff99ffffccffffff0000000707070d0d0d1414141a1a1a212121272727",
            "2e2e2e3434343b3b3b4141414848484e4e4e5555555c5c5c6262626969696f6f6f7676767c7c7c",
            "8383838989899090909696969d9d9da3a3a3aaaaaab1b1b1b7b7b7bebebec4c4c4cbcbcbd1d1d1",
            "d8d8d8dededee5e5e5ebebebf2f2f2f8f8f8ffffff21ff0b4e45545343415045322e300301000000",
            "21f90404140000002c000000000400030000080f0001041030a020810201000810101000",
            "21f90404140000002c000000000400030000080c0015081448a1a087831e0202003b"
        ));
        assert_eq!(multi, expected_multi);

        let single = encode_indexed_frames(4, 3, &[&f1], 1, false).unwrap();
        let expected_single = from_hex(concat!(
            "47494638396104000300f700000000000000330000660000990000cc0000ff",
            "0033000033330033660033990033cc0033ff0066000066330066660066990066cc0066ff",
            "0099000099330099660099990099cc0099ff00cc0000cc3300cc6600cc9900cccc00ccff",
            "00ff0000ff3300ff6600ff9900ffcc00ffff3300003300333300663300993300cc3300ff",
            "3333003333333333663333993333cc3333ff3366003366333366663366993366cc3366ff",
            "3399003399333399663399993399cc3399ff33cc0033cc3333cc6633cc9933cccc33ccff",
            "33ff0033ff3333ff6633ff9933ffcc33ffff6600006600336600666600996600cc6600ff",
            "6633006633336633666633996633cc6633ff6666006666336666666666996666cc6666ff",
            "6699006699336699666699996699cc6699ff66cc0066cc3366cc6666cc9966cccc66ccff",
            "66ff0066ff3366ff6666ff9966ffcc66ffff9900009900339900669900999900cc9900ff",
            "9933009933339933669933999933cc9933ff9966009966339966669966999966cc9966ff",
            "9999009999339999669999999999cc9999ff99cc0099cc3399cc6699cc9999cccc99ccff",
            "99ff0099ff3399ff6699ff9999ffcc99ffffcc0000cc0033cc0066cc0099cc00cccc00ff",
            "cc3300cc3333cc3366cc3399cc33cccc33ffcc6600cc6633cc6666cc6699cc66cccc66ff",
            "cc9900cc9933cc9966cc9999cc99cccc99ffcccc00cccc33cccc66cccc99ccccccccccff",
            "ccff00ccff33ccff66ccff99ccffccccffffff0000ff0033ff0066ff0099ff00ccff00ff",
            "ff3300ff3333ff3366ff3399ff33ccff33ffff6600ff6633ff6666ff6699ff66ccff66ff",
            "ff9900ff9933ff9966ff9999ff99ccff99ffffcc00ffcc33ffcc66ffcc99ffccccffccff",
            "ffff00ffff33ffff66ffff99ffffccffffff0000000707070d0d0d1414141a1a1a212121272727",
            "2e2e2e3434343b3b3b4141414848484e4e4e5555555c5c5c6262626969696f6f6f7676767c7c7c",
            "8383838989899090909696969d9d9da3a3a3aaaaaab1b1b1b7b7b7bebebec4c4c4cbcbcbd1d1d1",
            "d8d8d8dededee5e5e5ebebebf2f2f2f8f8f8ffffff21f90404020000002c0000000004000300",
            "00080f0001041030a0208102010008101010003b"
        ));
        assert_eq!(single, expected_single);
    }

    #[test]
    fn quantize_frame_treats_low_alpha_as_white() {
        let frame = [0x00FF0000i32, 0x80FF8000u32 as i32, 0xFFFFFFFFu32 as i32];
        let out = quantize_argb_frame(&frame);
        assert_eq!(out[0], quantize_argb(0xFFFFFFFFu32 as i32) as u8);
        assert_eq!(out[1], quantize_argb(0x80FF8000u32 as i32) as u8);
        assert_eq!(out[2], 255);
    }

    #[test]
    fn rejects_empty_inputs() {
        assert!(encode_indexed_frames(0, 4, &[&[0u8; 4]], 10, false).is_none());
        assert!(encode_indexed_frames(4, 4, &[], 10, false).is_none());
    }
}
