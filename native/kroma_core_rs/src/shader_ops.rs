//! Pure pixel/math helpers for compositing, layer styles, and action masks.
//! Mirrors fallback code in `CompositorEngine.kt`, `LayerStyleRenderer.kt`, `ActionRunner.kt`.

#[inline]
fn round_half_up(v: f32) -> i32 {
    (v + 0.5).floor() as i32
}

#[inline]
fn color_mix(c0: i32, c1: i32, t: f32, shift: i32) -> i32 {
    let a = ((c0 as u32 >> shift) & 0xFF) as f32;
    let b = ((c1 as u32 >> shift) & 0xFF) as f32;
    round_half_up(a + (b - a) * t).clamp(0, 255)
}

fn default_curve() -> [(f32, f32); 5] {
    [
        (0.0, 0.0),
        (0.25, 0.25),
        (0.5, 0.5),
        (0.75, 0.75),
        (1.0, 1.0),
    ]
}

/// Piecewise monotone smooth interpolation producing a 256-entry 0..1 LUT from curve points.
pub fn curve_lut_256(xs: &[f32], ys: &[f32]) -> Vec<f32> {
    let mut pts: Vec<(f32, f32)> = Vec::with_capacity(xs.len());
    let n = xs.len().min(ys.len());
    for i in 0..n {
        pts.push((xs[i], ys[i]));
    }
    if pts.is_empty() {
        pts = default_curve().to_vec();
    }
    pts.sort_by(|a, b| a.0.partial_cmp(&b.0).unwrap_or(std::cmp::Ordering::Equal));
    let last = pts.len() - 1;
    let mut lut = vec![0.0f32; 256];
    for (i, slot) in lut.iter_mut().enumerate() {
        let t = i as f32 / 255.0;
        if t <= pts[0].0 {
            *slot = pts[0].1.clamp(0.0, 1.0);
        } else if t >= pts[last].0 {
            *slot = pts[last].1.clamp(0.0, 1.0);
        } else {
            let mut seg = 0usize;
            for k in 0..last {
                if t >= pts[k].0 && t <= pts[k + 1].0 {
                    seg = k;
                    break;
                }
            }
            let p0 = pts[seg.saturating_sub(1)];
            let p1 = pts[seg];
            let p2 = pts[seg + 1];
            let p3 = pts[(seg + 2).min(last)];
            let span = (p2.0 - p1.0).max(1e-4);
            let u = ((t - p1.0) / span).clamp(0.0, 1.0);
            let u2 = u * u;
            let u3 = u2 * u;
            let y = 0.5
                * (2.0 * p1.1
                    + (-p0.1 + p2.1) * u
                    + (2.0 * p0.1 - 5.0 * p1.1 + 4.0 * p2.1 - p3.1) * u2
                    + (-p0.1 + 3.0 * p1.1 - 3.0 * p2.1 + p3.1) * u3);
            *slot = y.clamp(0.0, 1.0);
        }
    }
    lut
}

/// Photoshop Blend If alpha multiplier. Mirrors `LayerStyleRenderer.computeBlendIfAlpha`.
pub fn blend_if_alpha(
    src_luma: f32,
    dst_luma: f32,
    this_black: f32,
    this_white: f32,
    under_black: f32,
    under_white: f32,
    feather: f32,
) -> f32 {
    if !(this_black > 0.005 || this_white < 0.995 || under_black > 0.005 || under_white < 0.995) {
        return 1.0;
    }
    let f = feather.max(0.01);
    let mut a = 1.0f32;
    if this_black > 0.005 {
        a *= ((src_luma - this_black) / f).clamp(0.0, 1.0);
    }
    if this_white < 0.995 {
        a *= ((this_white - src_luma) / f).clamp(0.0, 1.0);
    }
    if under_black > 0.005 {
        a *= ((dst_luma - under_black) / f).clamp(0.0, 1.0);
    }
    if under_white < 0.995 {
        a *= ((under_white - dst_luma) / f).clamp(0.0, 1.0);
    }
    a.clamp(0.0, 1.0)
}

/// Separable binary mask dilate/erode. Mirrors `ActionRunner.morphMask`.
pub fn morph_mask(src: &[u8], w: i32, h: i32, radius: i32, dilate: bool) -> Vec<u8> {
    if w <= 0 || h <= 0 {
        return Vec::new();
    }
    let wu = w as usize;
    let hu = h as usize;
    let n = wu.saturating_mul(hu);
    if src.len() < n {
        return Vec::new();
    }
    let r = radius.clamp(1, 32);
    let mut tmp = vec![0u8; n];
    let mut out = vec![0u8; n];

    for y in 0..h {
        let row = y as usize * wu;
        let mut count = 0i32;
        for x in 0..w.min(r) {
            if src[row + x as usize] != 0 {
                count += 1;
            }
        }
        for x in 0..w {
            let add_idx = x + r;
            if add_idx < w && src[row + add_idx as usize] != 0 {
                count += 1;
            }
            let sub_idx = x - r - 1;
            if sub_idx >= 0 && src[row + sub_idx as usize] != 0 {
                count -= 1;
            }
            let win_len = (w - 1).min(x + r) - 0.max(x - r) + 1;
            tmp[row + x as usize] = if dilate {
                if count > 0 { 1 } else { 0 }
            } else if count == win_len {
                1
            } else {
                0
            };
        }
    }
    for x in 0..w {
        let mut count = 0i32;
        for y in 0..h.min(r) {
            if tmp[y as usize * wu + x as usize] != 0 {
                count += 1;
            }
        }
        for y in 0..h {
            let add_idx = y + r;
            if add_idx < h && tmp[add_idx as usize * wu + x as usize] != 0 {
                count += 1;
            }
            let sub_idx = y - r - 1;
            if sub_idx >= 0 && tmp[sub_idx as usize * wu + x as usize] != 0 {
                count -= 1;
            }
            let win_len = (h - 1).min(y + r) - 0.max(y - r) + 1;
            out[y as usize * wu + x as usize] = if dilate {
                if count > 0 { 1 } else { 0 }
            } else if count == win_len {
                1
            } else {
                0
            };
        }
    }
    out
}

/// Downsamples a boolean mask; any source hit marks the destination cell.
/// Mirrors `ActionRunner.downsampleMaskAnyHit`.
pub fn downsample_mask_any_hit(
    src_mask: &[u8],
    src_w: i32,
    src_h: i32,
    dst_w: i32,
    dst_h: i32,
) -> Vec<u8> {
    if src_w <= 0 || src_h <= 0 || dst_w <= 0 || dst_h <= 0 {
        return Vec::new();
    }
    let sw = src_w as usize;
    let sh = src_h as usize;
    let dw = dst_w as usize;
    let dh = dst_h as usize;
    if src_mask.len() < sw.saturating_mul(sh) {
        return Vec::new();
    }
    let mut out = vec![0u8; dw.saturating_mul(dh)];
    for y in 0..dst_h {
        let y0 = ((y as i64 * src_h as i64 / dst_h as i64) as i32).clamp(0, src_h - 1);
        let y1 = (((y + 1) as i64 * src_h as i64 / dst_h as i64) as i32).clamp(y0 + 1, src_h);
        for x in 0..dst_w {
            let x0 = ((x as i64 * src_w as i64 / dst_w as i64) as i32).clamp(0, src_w - 1);
            let x1 = (((x + 1) as i64 * src_w as i64 / dst_w as i64) as i32).clamp(x0 + 1, src_w);
            let mut hit = false;
            'rows: for sy in y0..y1 {
                let row_src = sy as usize * sw;
                for sx in x0..x1 {
                    if src_mask[row_src + sx as usize] != 0 {
                        hit = true;
                        break 'rows;
                    }
                }
            }
            out[y as usize * dw + x as usize] = if hit { 1 } else { 0 };
        }
    }
    out
}

/// Applies a 256-entry alpha LUT to ARGB pixels. Mirrors `LayerStyleRenderer.applyContourToAlpha`.
pub fn apply_contour_alpha(px: &mut [i32], lut: &[i32]) {
    if lut.len() < 256 {
        return;
    }
    for p in px.iter_mut() {
        let a = ((*p as u32) >> 24) & 0xFF;
        if a == 0 {
            continue;
        }
        let na = lut[a as usize].clamp(0, 255);
        *p = (na << 24) | (*p & 0x00FF_FFFF);
    }
}

/// Applies deterministic monochrome noise to ARGB alpha. Mirrors `LayerStyleRenderer.applyNoiseToAlpha`.
pub fn apply_noise_alpha(px: &mut [i32], noise: f32) {
    apply_noise_alpha_range(px, 0, noise);
}

/// Same as `apply_noise_alpha`, but pixel indices start at `base_index`.
/// Lets JNI process large pixel arrays in chunks without changing noise output.
pub fn apply_noise_alpha_range(px: &mut [i32], base_index: usize, noise: f32) {
    for (j, p) in px.iter_mut().enumerate() {
        let a = ((*p as u32) >> 24) & 0xFF;
        if a == 0 {
            continue;
        }
        let i = base_index.wrapping_add(j) as i32;
        let mut h = i.wrapping_mul(374_761_393);
        h = (h ^ ((h as u32 >> 13) as i32)).wrapping_mul(1_274_126_177);
        let n = ((((h as u32 >> 16) & 0xFF) as f32) / 255.0 - 0.5) * 2.0 * noise;
        let na = ((a as f32) * (1.0 + n)) as i32;
        let na = na.clamp(0, 255);
        *p = (na << 24) | (*p & 0x00FF_FFFF);
    }
}

/// Resolves the gradient color list (black->white fallback when fewer than 2 colors).
pub fn linear_gradient_colors(colors: &[i32]) -> Vec<i32> {
    if colors.len() >= 2 {
        colors.to_vec()
    } else {
        vec![0xFF00_0000u32 as i32, 0xFFFF_FFFFu32 as i32]
    }
}

/// Fills one row (`out[..w]`) of the linear gradient.
pub fn linear_gradient_row_argb(
    w: i32,
    h: i32,
    y: i32,
    safe: &[i32],
    angle_deg: f32,
    out: &mut [i32],
) {
    if w <= 0 || h <= 0 || y < 0 || y >= h || safe.len() < 2 {
        return;
    }
    let rad = angle_deg * std::f32::consts::PI / 180.0;
    let cx = w as f32 * 0.5;
    let cy = h as f32 * 0.5;
    let len = (((w as f64) * (w as f64) + (h as f64) * (h as f64)).sqrt() * 0.5) as f32;
    let dx = rad.cos() * len;
    let dy = rad.sin() * len;
    let sx = cx - dx;
    let sy = cy - dy;
    let d2 = dx * dx + dy * dy;
    let segments = (safe.len() - 1) as f32;
    let py = y as f32 + 0.5;
    let count = (w as usize).min(out.len());
    for (x, slot) in out[..count].iter_mut().enumerate() {
        let px = x as f32 + 0.5;
        let t = if d2 > 1e-12 {
            (((px - sx) * dx + (py - sy) * dy) / d2).clamp(0.0, 1.0)
        } else {
            0.0
        };
        let scaled = t * segments;
        let idx = (scaled.floor() as usize).min(safe.len() - 2);
        let local = scaled - idx as f32;
        let c0 = safe[idx];
        let c1 = safe[idx + 1];
        let a = color_mix(c0, c1, local, 24);
        let r = color_mix(c0, c1, local, 16);
        let g = color_mix(c0, c1, local, 8);
        let b = color_mix(c0, c1, local, 0);
        *slot = (a << 24) | (r << 16) | (g << 8) | b;
    }
}

/// Linear gradient fill on ARGB pixels. Mirrors `CompositorEngine.renderGradientLayer` geometry.
pub fn linear_gradient_argb(w: i32, h: i32, colors: &[i32], angle_deg: f32) -> Vec<i32> {
    if w <= 0 || h <= 0 {
        return Vec::new();
    }
    let safe = linear_gradient_colors(colors);
    let wu = w as usize;
    let hu = h as usize;
    let mut out = vec![0i32; wu.saturating_mul(hu)];
    for y in 0..h {
        let start = y as usize * wu;
        linear_gradient_row_argb(w, h, y, &safe, angle_deg, &mut out[start..start + wu]);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn parse_floats(s: &str) -> Vec<f32> {
        s.split(',')
            .filter(|x| !x.trim().is_empty())
            .map(|x| x.trim().parse::<f32>().unwrap())
            .collect()
    }

    #[test]
    fn curve_lut_matches_kotlin_fixtures() {
        let default_lut = curve_lut_256(&[], &[]);
        let expected_default = parse_floats(include_str!("../testdata/curve_default.txt"));
        assert_eq!(default_lut.len(), 256);
        for i in 0..256 {
            assert!(
                (default_lut[i] - expected_default[i]).abs() < 2e-6,
                "default[{i}] {} vs {}",
                default_lut[i],
                expected_default[i]
            );
        }
        let xs = [0.0f32, 0.3, 0.7, 1.0];
        let ys = [0.0f32, 0.15, 0.9, 1.0];
        let lut = curve_lut_256(&xs, &ys);
        let expected = parse_floats(include_str!("../testdata/curve_custom.txt"));
        for i in 0..256 {
            assert!(
                (lut[i] - expected[i]).abs() < 2e-6,
                "custom[{i}] {} vs {}",
                lut[i],
                expected[i]
            );
        }
    }

    #[test]
    fn blend_if_alpha_matches_kotlin_fixture() {
        let pairs = [
            (0.05f32, 0.5f32),
            (0.3, 0.5),
            (0.6, 0.2),
            (0.95, 0.95),
            (0.5, 0.1),
            (0.5, 0.85),
        ];
        let expected = [0.0f32, 1.0, 1.0, 0.0, 0.0, 0.5];
        for (i, (s, d)) in pairs.iter().enumerate() {
            let v = blend_if_alpha(*s, *d, 0.2, 0.85, 0.1, 0.9, 0.1);
            assert!((v - expected[i]).abs() < 1e-6, "blendif[{i}] {v}");
        }
        // Inactive style returns 1.
        assert_eq!(blend_if_alpha(0.1, 0.9, 0.0, 1.0, 0.0, 1.0, 0.08), 1.0);
    }

    #[test]
    fn morph_mask_matches_kotlin_fixtures() {
        let (w, h) = (7i32, 5i32);
        let mask: Vec<u8> = (0..w * h)
            .map(|i| {
                let x = i % w;
                let y = i / w;
                if (x == 3 && y == 2) || (x == 1 && y == 1) || (x == 5 && y == 3) {
                    1
                } else {
                    0
                }
            })
            .collect();
        let dil = morph_mask(&mask, w, h, 1, true);
        let exp_dil: Vec<u8> = "11100001111100111111100111110000111"
            .chars()
            .map(|c| if c == '1' { 1 } else { 0 })
            .collect();
        assert_eq!(dil, exp_dil);
        let ero = morph_mask(&mask, w, h, 1, false);
        assert!(ero.iter().all(|v| *v == 0));
    }

    #[test]
    fn downsample_mask_matches_kotlin_fixture() {
        let (sw, sh, dw, dh) = (6i32, 4i32, 3i32, 2i32);
        let src: Vec<u8> = (0..sw * sh)
            .map(|i| if i == 0 || i == 7 || i == 15 || i == 22 { 1 } else { 0 })
            .collect();
        let down = downsample_mask_any_hit(&src, sw, sh, dw, dh);
        let expected: Vec<u8> = "100011"
            .chars()
            .map(|c| if c == '1' { 1 } else { 0 })
            .collect();
        assert_eq!(down, expected);
    }

    #[test]
    fn contour_and_noise_alpha_match_kotlin_fixtures() {
        let orig = [
            0xFF33_6699u32 as i32,
            0x80AA_BBCCu32 as i32,
            0x0000_0000,
            0xFF01_0203u32 as i32,
            0xFFFF_FFFFu32 as i32,
            0xFF10_2030u32 as i32,
        ];
        let mut noise_px = orig;
        apply_noise_alpha(&mut noise_px, 0.25);
        let expected_noise = [
            0xBF33_6699u32 as i32,
            0x65AA_BBCCu32 as i32,
            0x0000_0000,
            0xC901_0203u32 as i32,
            0xE8FF_FFFFu32 as i32,
            0xFF10_2030u32 as i32,
        ];
        assert_eq!(noise_px, expected_noise);

        let mut lut = [0i32; 256];
        for i in 0..256 {
            let x = i as f32 / 255.0;
            let v = if x <= 0.5 { x * 2.0 } else { (1.0 - x) * 2.0 };
            lut[i] = round_half_up(v.clamp(0.0, 1.0) * 255.0);
        }
        let mut contour_px = orig;
        apply_contour_alpha(&mut contour_px, &lut);
        let expected_contour = [
            0x0033_6699u32 as i32,
            0xFEAA_BBCCu32 as i32,
            0x0000_0000,
            0x0001_0203u32 as i32,
            0x00FF_FFFFu32 as i32,
            0x0010_2030u32 as i32,
        ];
        assert_eq!(contour_px, expected_contour);
    }

    #[test]
    fn blend_modes_match_kotlin_fixture() {
        let raw = include_str!("../testdata/blend_modes.txt");
        let triples: Vec<(f32, f32, f32)> = raw
            .split(';')
            .filter(|x| !x.trim().is_empty())
            .map(|t| {
                let v: Vec<f32> = t.split(',').map(|x| x.trim().parse().unwrap()).collect();
                (v[0], v[1], v[2])
            })
            .collect();
        let args = [
            [0.5f32, 0.4, 0.2, 0.5, 0.5, 0.5],
            [0.8, 0.8, 0.8, 0.3, 0.3, 0.3],
            [0.2, 0.6, 0.9, 0.7, 0.1, 0.4],
        ];
        assert_eq!(triples.len(), args.len() * 28);
        for (ai, a) in args.iter().enumerate() {
            for mode in 0..28i32 {
                let got = crate::blend::apply_blend(a[0], a[1], a[2], a[3], a[4], a[5], mode, 0);
                let exp = triples[ai * 28 + mode as usize];
                assert!(
                    (got.0 - exp.0).abs() < 2e-6
                        && (got.1 - exp.1).abs() < 2e-6
                        && (got.2 - exp.2).abs() < 2e-6,
                    "arg {ai} mode {mode}: {got:?} vs {exp:?}"
                );
            }
        }
    }

    #[test]
    fn chunked_helpers_match_full_functions() {
        let red = 0xFFFF_0000u32 as i32;
        let blue = 0xFF00_00FFu32 as i32;
        let full = linear_gradient_argb(7, 5, &[red, blue], 33.0);
        let safe = linear_gradient_colors(&[red, blue]);
        let mut rows = vec![0i32; 35];
        for y in 0..5 {
            linear_gradient_row_argb(7, 5, y, &safe, 33.0, &mut rows[y as usize * 7..(y as usize + 1) * 7]);
        }
        assert_eq!(full, rows);

        let orig = [
            0xFF33_6699u32 as i32,
            0x80AA_BBCCu32 as i32,
            0x0000_0000,
            0xFF01_0203u32 as i32,
            0xFFFF_FFFFu32 as i32,
            0xFF10_2030u32 as i32,
            0xFF44_5566u32 as i32,
            0x1022_3344u32 as i32,
        ];
        let mut whole = orig;
        apply_noise_alpha(&mut whole, 0.25);
        let mut chunked = orig;
        apply_noise_alpha_range(&mut chunked[..3], 0, 0.25);
        apply_noise_alpha_range(&mut chunked[3..6], 3, 0.25);
        apply_noise_alpha_range(&mut chunked[6..], 6, 0.25);
        assert_eq!(whole, chunked);
    }

    #[test]
    fn linear_gradient_spans_colors_and_clamps() {
        let red = 0xFFFF_0000u32 as i32;
        let blue = 0xFF00_00FFu32 as i32;
        let px = linear_gradient_argb(5, 2, &[red, blue], 0.0);
        assert_eq!(px.len(), 10);
        // Horizontal gradient: red decreases, blue increases left to right.
        let row0_r = ((px[0] as u32 >> 16) & 0xFF) as i32;
        let row0_b = (px[0] as u32 & 0xFF) as i32;
        let row4_r = ((px[4] as u32 >> 16) & 0xFF) as i32;
        let row4_b = (px[4] as u32 & 0xFF) as i32;
        assert!(row0_r > row4_r && row0_b < row4_b);
        assert_eq!(((px[0] as u32) >> 24) & 0xFF, 0xFF);
        // Vertical angle swaps direction.
        let pv = linear_gradient_argb(2, 5, &[red, blue], 90.0);
        let top_r = ((pv[0] as u32 >> 16) & 0xFF) as i32;
        let bottom_r = ((pv[4 * 2] as u32 >> 16) & 0xFF) as i32;
        assert!(top_r > bottom_r);
        // Single color falls back to black -> white.
        let fallback = linear_gradient_argb(1, 1, &[], 0.0);
        assert_eq!(fallback.len(), 1);
    }
}
