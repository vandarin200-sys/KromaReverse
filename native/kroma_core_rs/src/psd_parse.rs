//! Pure PSD layer/mask decoding helpers. Mirrors private helpers in `PsdParser.kt`.

use crate::psd_bin::decode_packbits;

/// Decodes one 8-bit channel plane from raw or PackBits payload.
/// Mirrors `PsdParser.decodeChannelPlane`.
pub fn decode_channel_plane(
    compression: i32,
    payload: &[u8],
    width: i32,
    height: i32,
) -> Vec<u8> {
    let w = width.max(0) as usize;
    let h = height.max(0) as usize;
    let pixel_count = w.saturating_mul(h);
    let mut out = vec![0u8; pixel_count];
    match compression {
        0 => {
            let n = payload.len().min(pixel_count);
            out[..n].copy_from_slice(&payload[..n]);
        }
        1 => {
            let row_table_size = h.saturating_mul(2);
            if payload.len() < row_table_size {
                return out;
            }
            let mut cursor = row_table_size;
            for y in 0..h {
                let raw_len = u16::from_be_bytes([payload[y * 2], payload[y * 2 + 1]]) as usize;
                let remaining = payload.len().saturating_sub(cursor);
                let row_len = raw_len.min(remaining);
                let decoded = decode_packbits(&payload[cursor..cursor + row_len], w);
                let dst_start = y * w;
                let copy_len = decoded.len().min(w);
                out[dst_start..dst_start + copy_len].copy_from_slice(&decoded[..copy_len]);
                cursor += row_len;
            }
        }
        _ => {}
    }
    out
}

/// Composes ARGB pixels from R/G/B/A planes. Mirrors `PsdParser.buildBitmapFromPlanes`
/// pixel loop (scaling is still done by the caller with Android Bitmap).
pub fn build_bitmap_pixels(
    r_plane: &[u8],
    g_plane: Option<&[u8]>,
    b_plane: Option<&[u8]>,
    a_plane: Option<&[u8]>,
    width: i32,
    height: i32,
) -> Vec<i32> {
    if width <= 0 || height <= 0 {
        return Vec::new();
    }
    let count = (width as usize).saturating_mul(height as usize);
    let mut pixels = vec![0i32; count];
    for (i, slot) in pixels.iter_mut().enumerate() {
        let a = match a_plane {
            Some(ap) if i < ap.len() => ap[i] as u32,
            _ => 255,
        };
        let rr = r_plane.get(i).copied().unwrap_or(0) as u32;
        let gg = match g_plane {
            Some(gp) if i < gp.len() => gp[i] as u32,
            _ => rr,
        };
        let bb = match b_plane {
            Some(bp) if i < bp.len() => bp[i] as u32,
            _ => rr,
        };
        *slot = ((a << 24) | (rr << 16) | (gg << 8) | bb) as i32;
    }
    pixels
}

/// Builds grayscale ARGB pixels for a layer mask placed on the document canvas.
/// Mirrors `PsdParser.buildMaskBitmap` pixel placement (before any downscale).
#[allow(clippy::too_many_arguments)]
pub fn build_mask_pixels(
    mask_plane: &[u8],
    mw: i32,
    mh: i32,
    mask_left: i32,
    mask_top: i32,
    default_color: i32,
    doc_w: i32,
    doc_h: i32,
) -> Vec<i32> {
    if doc_w <= 0 || doc_h <= 0 {
        return Vec::new();
    }
    let dw = doc_w as usize;
    let dh = doc_h as usize;
    let def_v = default_color.clamp(0, 255) as u32;
    let def_argb = (0xFF00_0000u32 | (def_v << 16) | (def_v << 8) | def_v) as i32;
    let mut out = vec![def_argb; dw.saturating_mul(dh)];
    if mw <= 0 || mh <= 0 {
        return out;
    }
    let mwu = mw as usize;
    for y in 0..mh {
        let dy = mask_top + y;
        if dy < 0 || dy >= doc_h {
            continue;
        }
        let dst_row = dy as usize * dw;
        let src_row = y as usize * mwu;
        for x in 0..mw {
            let dx = mask_left + x;
            if dx < 0 || dx >= doc_w {
                continue;
            }
            let v = mask_plane.get(src_row + x as usize).copied().unwrap_or(0) as u32;
            out[dst_row + dx as usize] = (0xFF00_0000u32 | (v << 16) | (v << 8) | v) as i32;
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn hex_bytes(s: &str) -> Vec<u8> {
        let cleaned: String = s.chars().filter(|c| !c.is_whitespace()).collect();
        (0..cleaned.len())
            .step_by(2)
            .map(|i| u8::from_str_radix(&cleaned[i..i + 2], 16).unwrap())
            .collect()
    }

    #[test]
    fn decode_channel_plane_raw_matches_kotlin_fixture() {
        // width=3,height=2 raw plane bytes 10 20 30 40 50; padded to 6.
        let got = decode_channel_plane(0, &[0x10, 0x20, 0x30, 0x40, 0x50], 3, 2);
        assert_eq!(got, vec![0x10, 0x20, 0x30, 0x40, 0x50, 0x00]);
        // Longer payload truncates to pixel count.
        let got2 = decode_channel_plane(0, &[1, 2, 3, 4, 5, 6, 7], 3, 2);
        assert_eq!(got2, vec![1, 2, 3, 4, 5, 6]);
        // Unknown compression returns zeroed plane.
        assert_eq!(decode_channel_plane(2, &[1, 2, 3], 3, 1), vec![0, 0, 0]);
    }

    #[test]
    fn decode_channel_plane_packbits_matches_kotlin_fixture() {
        // 4x2: row0 literal 01 02 03 04 -> PackBits 03 01 02 03 04 (len 5)
        // row1 repeat 09 x4 -> 82 09? PackBits: n=2 -> 3 copies after header byte, so FC 09 = 4 copies. len 2.
        let fixture = include_str!("../testdata/psd_channel_plane.txt");
        let mut lines = fixture.lines();
        let payload = hex_bytes(lines.next().unwrap());
        let expected = hex_bytes(lines.next().unwrap());
        let got = decode_channel_plane(1, &payload, 4, 2);
        assert_eq!(got, expected);
        // Short payload (row table missing) returns zeros.
        assert_eq!(decode_channel_plane(1, &[0, 5], 4, 2), vec![0u8; 8]);
    }

    #[test]
    fn build_bitmap_pixels_matches_kotlin_fixture() {
        let r = [0x10u8, 0x80, 0xFF];
        let g = [0x20u8, 0x40];
        let b = [0x30u8, 0x60, 0x90];
        let a = [0xFFu8, 0x80, 0x00];
        let got = build_bitmap_pixels(&r, Some(&g), Some(&b), Some(&a), 3, 1);
        let expected = [
            0xFF10_2030u32 as i32,
            0x8080_4060u32 as i32,
            0x00FF_FF90u32 as i32,
        ];
        assert_eq!(got, expected);
        // Missing G/B planes fall back to R, missing alpha to 255.
        let got2 = build_bitmap_pixels(&[7u8, 8], None, None, None, 2, 1);
        assert_eq!(got2, [0xFF07_0707u32 as i32, 0xFF08_0808u32 as i32]);
        assert!(build_bitmap_pixels(&[], None, None, None, 0, 5).is_empty());
    }

    #[test]
    fn build_mask_pixels_matches_kotlin_fixture() {
        // doc 4x3, mask 2x1 at (-1, 1), default 32, values 100 200 -> x=0 clipped, x=1 lands at dx=0 with value 200.
        let mask = [100u8, 200u8];
        let got = build_mask_pixels(&mask, 2, 1, -1, 1, 32, 4, 3);
        let def = 0xFF20_2020u32 as i32;
        let v200 = 0xFFC8_C8C8u32 as i32;
        let expected = [
            def,
            def,
            def,
            def,
            v200,
            def,
            def,
            def,
            def,
            def,
            def,
            def,
        ];
        assert_eq!(got, expected);
        // defaultColor clamps to 0..255 and out-of-canvas mask is skipped.
        let got2 = build_mask_pixels(&[9u8], 1, 1, 10, 10, 300, 1, 1);
        assert_eq!(got2, [0xFFFF_FFFFu32 as i32]);
        assert!(build_mask_pixels(&[1u8], 1, 1, 0, 0, 0, 0, 0).is_empty());
    }
}
