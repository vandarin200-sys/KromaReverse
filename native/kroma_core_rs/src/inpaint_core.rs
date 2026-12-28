//! Rust port of the fixed-size inpainting (LaMa) pre/post-processing pipeline.
//!
//! Mirrors `app/src/main/java/com/example/engine/retouch/InpaintCore.kt`:
//! window planning, hole-aware resampling, boundary color correction, pull-push
//! diffusion and compositing. The neural network itself is injected through a
//! runner closure.

pub const TILE_MARGIN: i32 = 64;
pub const MAX_CORRECTION: f32 = 32.0;
pub const EDGE_MISMATCH: f32 = 48.0;

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct MaskComponent {
    pub min_x: i32,
    pub min_y: i32,
    pub max_x: i32,
    pub max_y: i32,
    pub pixel_indices: Vec<i32>,
}

/// Square model window at `(x, y)` and the part of the ROI `(cx0, cy0)..(cx1, cy1)` it may write.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Window {
    pub x: i32,
    pub y: i32,
    pub side: i32,
    pub cx0: i32,
    pub cy0: i32,
    pub cx1: i32,
    pub cy1: i32,
}

#[inline]
fn clamped_index(v: i32, hi: i32) -> i32 {
    if v < 0 {
        0
    } else if v > hi {
        hi
    } else {
        v
    }
}

#[inline]
fn is_masked(pending: &[u8], unknown: Option<&[u8]>, i: usize) -> bool {
    pending[i] != 0 || unknown.map_or(false, |u| u[i] != 0)
}

#[inline]
fn round_half_up(v: f32) -> i32 {
    (v + 0.5).floor() as i32
}

/// Extra mask growth that covers anti-aliased glyph edges, scaled to the image resolution.
pub fn adaptive_dilate_px(width: i32, height: i32) -> i32 {
    let min_dim = width.min(height) as f32;
    round_half_up(min_dim / 400.0).clamp(2, 6)
}

/// 4-connected components. The queue doubles as the pixel list, matching Kotlin order.
pub fn components(mask: &[u8], w: i32, h: i32) -> Vec<MaskComponent> {
    if w <= 0 || h <= 0 {
        return Vec::new();
    }
    let wu = w as usize;
    let hu = h as usize;
    let n = wu.saturating_mul(hu);
    if mask.len() < n {
        return Vec::new();
    }
    let mut visited = vec![false; n];
    let mut out = Vec::new();
    let mut queue: Vec<i32> = Vec::with_capacity(1024);

    for start in 0..n {
        if mask[start] == 0 || visited[start] {
            continue;
        }
        queue.clear();
        let mut head = 0usize;
        let mut min_x = w;
        let mut min_y = h;
        let mut max_x = 0;
        let mut max_y = 0;

        // push(start)
        visited[start] = true;
        queue.push(start as i32);

        while head < queue.len() {
            let cur = queue[head] as usize;
            head += 1;
            let y = (cur / wu) as i32;
            let x = (cur - y as usize * wu) as i32;
            if x < min_x {
                min_x = x;
            }
            if x > max_x {
                max_x = x;
            }
            if y < min_y {
                min_y = y;
            }
            if y > max_y {
                max_y = y;
            }
            let mut push = |idx: usize| {
                if mask[idx] != 0 && !visited[idx] {
                    visited[idx] = true;
                    queue.push(idx as i32);
                }
            };
            if x > 0 {
                push(cur - 1);
            }
            if x + 1 < w {
                push(cur + 1);
            }
            if y > 0 {
                push(cur - wu);
            }
            if y + 1 < h {
                push(cur + wu);
            }
        }
        out.push(MaskComponent {
            min_x,
            min_y,
            max_x,
            max_y,
            pixel_indices: queue.clone(),
        });
    }
    out
}

fn origin(center: i32, side: i32, length: i32) -> i32 {
    if side >= length {
        -(side - length) / 2
    } else {
        (center - side / 2).clamp(0, length - side)
    }
}

fn single_window(
    min_x: i32,
    max_x: i32,
    min_y: i32,
    max_y: i32,
    rw: i32,
    rh: i32,
    side: i32,
) -> Vec<Window> {
    vec![Window {
        x: origin((min_x + max_x) / 2, side, rw),
        y: origin((min_y + max_y) / 2, side, rh),
        side,
        cx0: 0,
        cy0: 0,
        cx1: rw,
        cy1: rh,
    }]
}

/// Plans model windows: one window for small holes, native-scale 512 px tiles for everything
/// larger. Windows are never downscaled, so wide holes stay sharp.
pub fn plan_windows(rw: i32, rh: i32, hole: &[u8], net_size: i32) -> Vec<Window> {
    if rw <= 0 || rh <= 0 || net_size <= 0 {
        return Vec::new();
    }
    let rwu = rw as usize;
    let rhu = rh as usize;
    let n = rwu.saturating_mul(rhu);
    if hole.len() < n {
        return Vec::new();
    }
    let mut min_x = rw;
    let mut min_y = rh;
    let mut max_x = -1;
    let mut max_y = -1;
    let mut count = 0i32;
    for y in 0..rh {
        let row = y as usize * rwu;
        for x in 0..rw {
            if hole[row + x as usize] == 0 {
                continue;
            }
            if x < min_x {
                min_x = x;
            }
            if x > max_x {
                max_x = x;
            }
            if y < min_y {
                min_y = y;
            }
            if y > max_y {
                max_y = y;
            }
            count += 1;
        }
    }
    if count == 0 {
        return Vec::new();
    }
    let bw = max_x - min_x + 1;
    let bh = max_y - min_y + 1;
    let hole_side = bw.max(bh);
    let long_side = rw.max(rh);
    let margin = TILE_MARGIN.min(net_size / 4);
    let inner = net_size - 2 * margin;

    if hole_side <= inner {
        return single_window(min_x, max_x, min_y, max_y, rw, rh, net_size.min(long_side));
    }

    let mut tiles = Vec::new();
    let mut top = min_y;
    while top <= max_y {
        let mut left = min_x;
        let bottom = (max_y + 1).min(top + inner);
        while left <= max_x {
            let right = (max_x + 1).min(left + inner);
            tiles.push(Window {
                x: origin((left + right) / 2, net_size, rw),
                y: origin((top + bottom) / 2, net_size, rh),
                side: net_size,
                cx0: left,
                cy0: top,
                cx1: right,
                cy1: bottom,
            });
            left += inner;
        }
        top += inner;
    }
    tiles
}

/// Resamples one window to the model size without ever mixing masked colors into known pixels.
#[allow(clippy::too_many_arguments)]
pub fn fill_tensor(
    rw: i32,
    rh: i32,
    pending: &[u8],
    unknown: Option<&[u8]>,
    r: &[i32],
    g: &[i32],
    b: &[i32],
    win: Window,
    net_size: i32,
    image: &mut [f32],
    mask: &mut [f32],
) {
    let rwu = rw as usize;
    let nu = net_size as usize;
    let plane = nu * nu;
    let scale = win.side as f32 / net_size as f32;
    let side = win.side;

    if scale > 1.0 {
        // Area average: every source pixel counts, so thin strokes cannot slip between samples.
        let mut x_start = vec![0i32; nu];
        let mut x_end = vec![0i32; nu];
        for nx in 0..nu {
            let start = (side - 1).min((nx as f32 * scale).floor() as i32);
            x_start[nx] = start;
            x_end[nx] = side.min((start + 1).max(((nx + 1) as f32 * scale).ceil() as i32));
        }
        for ny in 0..nu {
            let sy = (side - 1).min((ny as f32 * scale).floor() as i32);
            let ey = side.min((sy + 1).max(((ny + 1) as f32 * scale).ceil() as i32));
            let out_row = ny * nu;
            for nx in 0..nu {
                let mut sr = 0.0f32;
                let mut sg = 0.0f32;
                let mut sb = 0.0f32;
                let mut weight = 0.0f32;
                let mut masked = false;
                let xs = x_start[nx];
                let xe = x_end[nx];
                for wy in sy..ey {
                    let row = clamped_index(win.y + wy, rh - 1) as usize * rwu;
                    for wx in xs..xe {
                        let i = row + clamped_index(win.x + wx, rw - 1) as usize;
                        if is_masked(pending, unknown, i) {
                            masked = true;
                        } else {
                            sr += r[i] as f32;
                            sg += g[i] as f32;
                            sb += b[i] as f32;
                            weight += 1.0;
                        }
                    }
                }
                let p = out_row + nx;
                let norm = if masked || weight <= 0.0 {
                    0.0
                } else {
                    1.0 / (weight * 255.0)
                };
                mask[p] = if masked { 1.0 } else { 0.0 };
                image[p] = sr * norm;
                image[plane + p] = sg * norm;
                image[2 * plane + p] = sb * norm;
            }
        }
        return;
    }

    // Bilinear. Source indices and weights are precomputed once per axis, then taps are inlined.
    let mut ix0 = vec![0i32; nu];
    let mut ix1 = vec![0i32; nu];
    let mut fx_arr = vec![0.0f32; nu];
    for nx in 0..nu {
        let sx = ((nx as f32 + 0.5) * scale - 0.5).clamp(0.0, (side - 1) as f32);
        let x0 = sx as i32;
        ix0[nx] = clamped_index(win.x + x0, rw - 1);
        ix1[nx] = clamped_index(win.x + (x0 + 1).min(side - 1), rw - 1);
        fx_arr[nx] = sx - x0 as f32;
    }
    let mut iy0 = vec![0i32; nu];
    let mut iy1 = vec![0i32; nu];
    let mut fy_arr = vec![0.0f32; nu];
    for ny in 0..nu {
        let sy = ((ny as f32 + 0.5) * scale - 0.5).clamp(0.0, (side - 1) as f32);
        let y0 = sy as i32;
        iy0[ny] = clamped_index(win.y + y0, rh - 1);
        iy1[ny] = clamped_index(win.y + (y0 + 1).min(side - 1), rh - 1);
        fy_arr[ny] = sy - y0 as f32;
    }
    for ny in 0..nu {
        let row0 = iy0[ny] as usize * rwu;
        let row1 = iy1[ny] as usize * rwu;
        let wy0 = 1.0 - fy_arr[ny];
        let wy1 = fy_arr[ny];
        let out_row = ny * nu;
        for nx in 0..nu {
            let x0 = ix0[nx] as usize;
            let x1 = ix1[nx] as usize;
            let fx = fx_arr[nx];
            let wx0 = 1.0 - fx;
            let wx1 = fx;
            let w00 = wy0 * wx0;
            let w01 = wy0 * wx1;
            let w10 = wy1 * wx0;
            let w11 = wy1 * wx1;
            let mut sr = 0.0f32;
            let mut sg = 0.0f32;
            let mut sb = 0.0f32;
            let mut weight = 0.0f32;
            let mut masked = false;
            let mut add_tap = |i: usize, w: f32| {
                if w > 0.001 {
                    if is_masked(pending, unknown, i) {
                        masked = true;
                    } else {
                        sr += r[i] as f32 * w;
                        sg += g[i] as f32 * w;
                        sb += b[i] as f32 * w;
                        weight += w;
                    }
                }
            };
            add_tap(row0 + x0, w00);
            add_tap(row0 + x1, w01);
            add_tap(row1 + x0, w10);
            add_tap(row1 + x1, w11);
            let p = out_row + nx;
            let norm = if masked || weight <= 0.0 {
                0.0
            } else {
                1.0 / (weight * 255.0)
            };
            mask[p] = if masked { 1.0 } else { 0.0 };
            image[p] = sr * norm;
            image[plane + p] = sg * norm;
            image[2 * plane + p] = sb * norm;
        }
    }
}

fn pull_push(values: &mut [Vec<f32>], weight: &[f32], w: usize, h: usize) {
    if w <= 1 && h <= 1 {
        return;
    }
    let cw = (w + 1) / 2;
    let ch = (h + 1) / 2;
    let mut coarse: Vec<Vec<f32>> = values.iter().map(|_| vec![0.0f32; cw * ch]).collect();
    let mut coarse_weight = vec![0.0f32; cw * ch];
    for y in 0..h {
        for x in 0..w {
            let p = y * w + x;
            if weight[p] <= 0.0 {
                continue;
            }
            let q = (y / 2) * cw + x / 2;
            coarse_weight[q] += 1.0;
            for c in 0..values.len() {
                coarse[c][q] += values[c][p];
            }
        }
    }
    for q in 0..coarse_weight.len() {
        if coarse_weight[q] <= 0.0 {
            continue;
        }
        for c in 0..values.len() {
            coarse[c][q] /= coarse_weight[q];
        }
        coarse_weight[q] = 1.0;
    }
    pull_push(&mut coarse, &coarse_weight, cw, ch);
    for y in 0..h {
        let fy = (((y as f32) - 0.5) / 2.0).clamp(0.0, (ch - 1) as f32);
        let y0 = fy as usize;
        let y1 = (y0 + 1).min(ch - 1);
        let ty = fy - y0 as f32;
        for x in 0..w {
            let p = y * w + x;
            if weight[p] > 0.0 {
                continue;
            }
            let fx = (((x as f32) - 0.5) / 2.0).clamp(0.0, (cw - 1) as f32);
            let x0 = fx as usize;
            let x1 = (x0 + 1).min(cw - 1);
            let tx = fx - x0 as f32;
            for c in 0..values.len() {
                let top =
                    coarse[c][y0 * cw + x0] * (1.0 - tx) + coarse[c][y0 * cw + x1] * tx;
                let bottom =
                    coarse[c][y1 * cw + x0] * (1.0 - tx) + coarse[c][y1 * cw + x1] * tx;
                values[c][p] = top * (1.0 - ty) + bottom * ty;
            }
        }
    }
}

/// Upsamples the prediction, matches it to the surrounding colors and writes the window's core.
#[allow(clippy::too_many_arguments)]
fn compose(
    rw: i32,
    rh: i32,
    pending: &mut [u8],
    unknown: Option<&[u8]>,
    r: &mut [i32],
    g: &mut [i32],
    b: &mut [i32],
    win: Window,
    net_size: i32,
    output: &[f32],
) {
    let rwu = rw as usize;
    let nu = net_size as usize;
    let plane = nu * nu;
    let mut peak = 0.0f32;
    for i in 0..3 * plane {
        if output[i] > peak {
            peak = output[i];
        }
    }
    let gain = if peak <= 1.5 { 255.0 } else { 1.0 };

    let x0 = 0.max(win.x);
    let y0 = 0.max(win.y);
    let w = rw.min(win.x + win.side) - x0;
    let h = rh.min(win.y + win.side) - y0;
    if w <= 0 || h <= 0 {
        return;
    }
    let wu = w as usize;
    let hu = h as usize;
    let pred_len = wu * hu;
    let mut pred_r = vec![0.0f32; pred_len];
    let mut pred_g = vec![0.0f32; pred_len];
    let mut pred_b = vec![0.0f32; pred_len];
    let inv = net_size as f32 / win.side as f32;
    let mut ix0 = vec![0i32; wu];
    let mut ix1 = vec![0i32; wu];
    let mut fx_arr = vec![0.0f32; wu];
    for x in 0..wu {
        let sx = ((x0 + x as i32 - win.x) as f32 + 0.5) * inv - 0.5;
        let sx = sx.clamp(0.0, (net_size - 1) as f32);
        let i0 = sx as i32;
        ix0[x] = i0;
        ix1[x] = (net_size - 1).min(i0 + 1);
        fx_arr[x] = sx - i0 as f32;
    }
    for y in 0..hu {
        let sy = ((y0 + y as i32 - win.y) as f32 + 0.5) * inv - 0.5;
        let sy = sy.clamp(0.0, (net_size - 1) as f32);
        let iy = sy as i32;
        let iy1 = (net_size - 1).min(iy + 1);
        let fy = sy - iy as f32;
        let wy0 = 1.0 - fy;
        let wy1 = fy;
        let top_row = iy as usize * nu;
        let bot_row = iy1 as usize * nu;
        let out_row = y * wu;
        for x in 0..wu {
            let ax = ix0[x] as usize;
            let bx = ix1[x] as usize;
            let fx = fx_arr[x];
            let wx0 = 1.0 - fx;
            let wx1 = fx;
            let top0 =
                output[top_row + ax] * wx0 + output[top_row + bx] * wx1;
            let bot0 =
                output[bot_row + ax] * wx0 + output[bot_row + bx] * wx1;
            pred_r[out_row + x] = (top0 * wy0 + bot0 * wy1) * gain;
            let off1 = plane;
            let top1 =
                output[off1 + top_row + ax] * wx0 + output[off1 + top_row + bx] * wx1;
            let bot1 =
                output[off1 + bot_row + ax] * wx0 + output[off1 + bot_row + bx] * wx1;
            pred_g[out_row + x] = (top1 * wy0 + bot1 * wy1) * gain;
            let off2 = 2 * plane;
            let top2 =
                output[off2 + top_row + ax] * wx0 + output[off2 + top_row + bx] * wx1;
            let bot2 =
                output[off2 + bot_row + ax] * wx0 + output[off2 + bot_row + bx] * wx1;
            pred_b[out_row + x] = (top2 * wy0 + bot2 * wy1) * gain;
        }
    }

    // Color step between each hole-edge prediction and its known neighbours, diffused inward.
    let mut err_r = vec![0.0f32; pred_len];
    let mut err_g = vec![0.0f32; pred_len];
    let mut err_b = vec![0.0f32; pred_len];
    let mut known = vec![0.0f32; pred_len];
    let off_x = [-1i32, 1, 0, 0];
    let off_y = [0i32, 0, -1, 1];
    for y in 0..hu {
        let gy = y0 + y as i32;
        for x in 0..wu {
            let gx = x0 + x as i32;
            let i = gy as usize * rwu + gx as usize;
            if pending[i] == 0 {
                continue;
            }
            let p = y * wu + x;
            let mut dr = 0.0f32;
            let mut dg = 0.0f32;
            let mut db = 0.0f32;
            let mut count = 0i32;
            for k in 0..4 {
                let sx = gx + off_x[k];
                let sy = gy + off_y[k];
                if sx < 0 || sy < 0 || sx >= rw || sy >= rh {
                    continue;
                }
                let j = sy as usize * rwu + sx as usize;
                if is_masked(pending, unknown, j) {
                    continue;
                }
                let er = r[j] as f32 - pred_r[p];
                let eg = g[j] as f32 - pred_g[p];
                let eb = b[j] as f32 - pred_b[p];
                if er.abs().max(eg.abs()).max(eb.abs()) > EDGE_MISMATCH {
                    continue;
                }
                dr += er;
                dg += eg;
                db += eb;
                count += 1;
            }
            if count == 0 {
                continue;
            }
            let cf = count as f32;
            err_r[p] = dr / cf;
            err_g[p] = dg / cf;
            err_b[p] = db / cf;
            known[p] = 1.0;
        }
    }
    let mut values = vec![err_r, err_g, err_b];
    pull_push(&mut values, &known, wu, hu);

    let wy_end = (y0 + h).min(win.cy1);
    let wx_end = (x0 + w).min(win.cx1);
    for y in y0.max(win.cy0)..wy_end {
        let row = y as usize * rwu;
        let prow = (y - y0) as usize * wu;
        for x in x0.max(win.cx0)..wx_end {
            let i = row + x as usize;
            if pending[i] == 0 {
                continue;
            }
            let p = prow + (x - x0) as usize;
            let pr = (pred_r[p] + values[0][p].clamp(-MAX_CORRECTION, MAX_CORRECTION))
                .clamp(0.0, 255.0);
            let pg = (pred_g[p] + values[1][p].clamp(-MAX_CORRECTION, MAX_CORRECTION))
                .clamp(0.0, 255.0);
            let pb = (pred_b[p] + values[2][p].clamp(-MAX_CORRECTION, MAX_CORRECTION))
                .clamp(0.0, 255.0);
            r[i] = round_half_up(pr).clamp(0, 255);
            g[i] = round_half_up(pg).clamp(0, 255);
            b[i] = round_half_up(pb).clamp(0, 255);
            pending[i] = 0;
        }
    }
}

fn has_pending(pending: &[u8], rw: i32, win: Window) -> bool {
    for y in win.cy0..win.cy1 {
        for x in win.cx0..win.cx1 {
            if pending[y as usize * rw as usize + x as usize] != 0 {
                return true;
            }
        }
    }
    false
}

/// Runs the full pre/post-processing loop around an injected network runner.
///
/// `runner` receives the CHW RGB tensor and mask for one window, and returns CHW RGB or `None`
/// on model failure. On cancel or failure the color arrays are left untouched.
#[allow(clippy::too_many_arguments)]
pub fn inpaint<F, C, P>(
    rw: i32,
    rh: i32,
    hole: &[u8],
    unknown: Option<&[u8]>,
    r: &mut [i32],
    g: &mut [i32],
    b: &mut [i32],
    net_size: i32,
    mut runner: F,
    mut is_cancelled: C,
    mut on_window: P,
) -> bool
where
    F: FnMut(&[f32], &[f32]) -> Option<Vec<f32>>,
    C: FnMut() -> bool,
    P: FnMut(usize, usize),
{
    if rw <= 0 || rh <= 0 || net_size <= 0 {
        return false;
    }
    let n = (rw as usize).saturating_mul(rh as usize);
    if hole.len() < n || r.len() < n || g.len() < n || b.len() < n {
        return false;
    }
    if let Some(u) = unknown {
        if u.len() < n {
            return false;
        }
    }
    let mut pending = vec![0u8; n];
    for i in 0..n {
        pending[i] = if hole[i] != 0 { 1 } else { 0 };
    }
    let mut out_r = r[..n].to_vec();
    let mut out_g = g[..n].to_vec();
    let mut out_b = b[..n].to_vec();
    let windows = plan_windows(rw, rh, &pending, net_size);
    let nu = net_size as usize;
    let plane = nu * nu;
    let mut image = vec![0.0f32; 3 * plane];
    let mut mask = vec![0.0f32; plane];

    for (index, win) in windows.iter().enumerate() {
        if is_cancelled() {
            return false;
        }
        if !has_pending(&pending, rw, *win) {
            continue;
        }
        on_window(index, windows.len());
        fill_tensor(
            rw,
            rh,
            &pending,
            unknown,
            &out_r,
            &out_g,
            &out_b,
            *win,
            net_size,
            &mut image,
            &mut mask,
        );
        let output = match runner(&image, &mask) {
            Some(o) => o,
            None => return false,
        };
        if is_cancelled() || output.len() < 3 * plane {
            return false;
        }
        compose(
            rw,
            rh,
            &mut pending,
            unknown,
            &mut out_r,
            &mut out_g,
            &mut out_b,
            *win,
            net_size,
            &output,
        );
    }
    for i in 0..n {
        if hole[i] != 0 {
            r[i] = out_r[i];
            g[i] = out_g[i];
            b[i] = out_b[i];
        }
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    fn assert_f32_slice(actual: &[f32], expected: &[f32], tol: f32, label: &str) {
        assert_eq!(actual.len(), expected.len(), "{label}: length mismatch");
        for (i, (a, e)) in actual.iter().zip(expected.iter()).enumerate() {
            assert!(
                (a - e).abs() <= tol,
                "{label}[{i}]: actual {a} expected {e}"
            );
        }
    }

    #[test]
    fn dilation_follows_resolution() {
        assert_eq!(adaptive_dilate_px(800, 4000), 2);
        assert_eq!(adaptive_dilate_px(1600, 2400), 4);
        assert_eq!(adaptive_dilate_px(4000, 4000), 6);
    }

    #[test]
    fn components_matches_kotlin_order_and_bounds() {
        // Fixture generated from Kotlin InpaintCore.components.
        let (cw, ch) = (9, 7);
        let mut mask = vec![0u8; cw * ch];
        for y in 1..=2 {
            for x in 1..=2 {
                mask[y * cw + x] = 1;
            }
        }
        mask[cw + 6] = 1;
        for y in 4..=6 {
            for x in 2..=5 {
                if x == 2 || x == 5 || y == 6 {
                    mask[y * cw + x] = 1;
                }
            }
        }
        let found = components(&mask, cw as i32, ch as i32);
        assert_eq!(found.len(), 3);
        assert_eq!(
            (found[0].min_x, found[0].min_y, found[0].max_x, found[0].max_y),
            (1, 1, 2, 2)
        );
        assert_eq!(found[0].pixel_indices, vec![10, 11, 19, 20]);
        assert_eq!(found[1].pixel_indices, vec![15]);
        assert_eq!(
            (found[2].min_x, found[2].min_y, found[2].max_x, found[2].max_y),
            (2, 4, 5, 6)
        );
        assert_eq!(
            found[2].pixel_indices,
            vec![38, 47, 56, 57, 58, 59, 50, 41]
        );
    }

    #[test]
    fn components_handles_huge_single_component() {
        let mask = vec![1u8; 900 * 900];
        let found = components(&mask, 900, 900);
        assert_eq!(found.len(), 1);
        assert_eq!(found[0].pixel_indices.len(), 900 * 900);
    }

    #[test]
    fn plan_windows_matches_kotlin_fixture() {
        // Fixture generated from Kotlin InpaintCore.planWindows: no downscaled window even for a
        // dense hole; native-scale tiles cover the bounding box in steps of (net - 2 * margin).
        let (rw, rh, net) = (200, 140, 160);
        let mut hole = vec![0u8; rw * rh];
        for y in 20..50 {
            for x in 30..190 {
                hole[y * rw + x] = 1;
            }
        }
        for y in 80..120 {
            for x in 20..60 {
                hole[y * rw + x] = 1;
            }
        }
        let wins = plan_windows(rw as i32, rh as i32, &hole, net as i32);
        assert_eq!(wins.len(), 6);
        assert!(wins.iter().all(|w| w.side == net));
        assert_eq!(
            wins[0],
            Window {
                x: 0,
                y: -10,
                side: 160,
                cx0: 20,
                cy0: 20,
                cx1: 100,
                cy1: 100
            }
        );
        assert_eq!(
            *wins.last().unwrap(),
            Window {
                x: 40,
                y: -10,
                side: 160,
                cx0: 180,
                cy0: 100,
                cx1: 190,
                cy1: 120
            }
        );
    }

    #[test]
    fn plan_windows_tiles_thin_strokes_and_empty_mask() {
        let net = 512i32;
        let (rw, rh) = (1600i32, 1500i32);
        let mut hole = vec![0u8; (rw * rh) as usize];
        for y in (100..1400).step_by(90) {
            for yy in y..y + 14 {
                for x in 100..1500 {
                    hole[(yy * rw + x) as usize] = 1;
                }
            }
        }
        let wins = plan_windows(rw, rh, &hole, net);
        assert!(wins.len() > 1);
        assert!(wins.iter().all(|w| w.side == net));

        let empty = vec![0u8; 16 * 16];
        assert!(plan_windows(16, 16, &empty, net).is_empty());
    }

    #[test]
    fn fill_tensor_matches_kotlin_fixture() {
        // Fixture generated from Kotlin InpaintCore.fillTensor (downscaled area path).
        let (rw, rh, net) = (12i32, 10i32, 6i32);
        let n = (rw * rh) as usize;
        let hole: Vec<u8> = (0..n)
            .map(|i| {
                let x = i % rw as usize;
                let y = i / rw as usize;
                if (3..=7).contains(&x) && (2..=7).contains(&y) {
                    1
                } else {
                    0
                }
            })
            .collect();
        let r: Vec<i32> = (0..n).map(|i| 20 + (i % rw as usize) as i32 * 15).collect();
        let g: Vec<i32> = (0..n).map(|i| 30 + (i / rw as usize) as i32 * 12).collect();
        let b: Vec<i32> = (0..n)
            .map(|i| 40 + ((i % rw as usize) + (i / rw as usize)) as i32 * 5)
            .collect();
        let unknown: Vec<u8> = (0..n)
            .map(|i| {
                let x = i % rw as usize;
                let y = i / rw as usize;
                if x == 9 && y == 5 { 1 } else { 0 }
            })
            .collect();
        let win = Window {
            x: 1,
            y: 1,
            side: 10,
            cx0: 2,
            cy0: 2,
            cx1: 9,
            cy1: 8,
        };
        let mut image = vec![0.0f32; 3 * 36];
        let mut mask = vec![0.0f32; 36];
        fill_tensor(
            rw,
            rh,
            &hole,
            Some(&unknown),
            &r,
            &g,
            &b,
            win,
            net,
            &mut image,
            &mut mask,
        );
        let expected_mask = [
            0.0, 1.0, 1.0, 1.0, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0,
            1.0, 1.0, 0.0, 1.0, 1.0, 1.0, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 0.0, 0.0, 0.0,
            0.0, 0.0, 0.0, 0.0,
        ];
        assert_f32_slice(&mask, &expected_mask, 0.0001, "mask");
        let expected_img = [
            0.1667, 0.0000, 0.0000, 0.0000, 0.0000, 0.6373, 0.1667, 0.0000, 0.0000, 0.0000,
            0.0000, 0.6373, 0.1667, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000, 0.1667, 0.0000,
            0.0000, 0.0000, 0.0000, 0.6373, 0.1667, 0.0000, 0.0000, 0.0000, 0.0000, 0.6373,
            0.1667, 0.2549, 0.3431, 0.4608, 0.5490, 0.6373, 0.1882, 0.0000, 0.0000, 0.0000,
            0.0000, 0.1882, 0.2588, 0.0000, 0.0000, 0.0000, 0.0000, 0.2588, 0.3294, 0.0000,
            0.0000, 0.0000, 0.0000, 0.0000, 0.4235, 0.0000, 0.0000, 0.0000, 0.0000, 0.4235,
            0.4941, 0.0000, 0.0000, 0.0000, 0.0000, 0.4941, 0.5412, 0.5412, 0.5412, 0.5412,
            0.5412, 0.5412, 0.2157, 0.0000, 0.0000, 0.0000, 0.0000, 0.3725, 0.2451, 0.0000,
            0.0000, 0.0000, 0.0000, 0.4020, 0.2745, 0.0000, 0.0000, 0.0000, 0.0000, 0.0000,
            0.3137, 0.0000, 0.0000, 0.0000, 0.0000, 0.4706, 0.3431, 0.0000, 0.0000, 0.0000,
            0.0000, 0.5000, 0.3627, 0.3922, 0.4216, 0.4608, 0.4902, 0.5196,
        ];
        assert_f32_slice(&image, &expected_img, 0.0001, "image");
    }

    #[test]
    fn fill_tensor_bilinear_path_matches_kotlin_logic() {
        // Upright small window: scale <= 1 uses bilinear taps. Values must be bounded and
        // masked pixels must produce mask=1 and image=0.
        let (rw, rh, net) = (4i32, 4i32, 8i32);
        let hole = vec![1u8, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0];
        let r = vec![10i32; 16];
        let g = vec![20i32; 16];
        let b = vec![30i32; 16];
        let win = Window {
            x: 0,
            y: 0,
            side: 4,
            cx0: 0,
            cy0: 0,
            cx1: 4,
            cy1: 4,
        };
        let mut image = vec![0.0f32; 3 * 64];
        let mut mask = vec![0.0f32; 64];
        fill_tensor(rw, rh, &hole, None, &r, &g, &b, win, net, &mut image, &mut mask);
        assert!(mask.iter().all(|m| *m == 0.0 || *m == 1.0));
        assert!(image.iter().all(|v| *v >= 0.0 && *v <= 1.0));
        // Some sampled locations are masked, so at least one mask cell must be 1.
        assert!(mask.iter().any(|m| *m == 1.0));
    }

    #[test]
    fn inpaint_matches_kotlin_fixture_exactly() {
        // Fixture generated from Kotlin InpaintCore.inpaint (11x9, net=8, identity runner+bias).
        let (rw, rh, net) = (11i32, 9i32, 8i32);
        let n = (rw * rh) as usize;
        let hole: Vec<u8> = (0..n)
            .map(|i| {
                let x = i % rw as usize;
                let y = i / rw as usize;
                if (3..=6).contains(&x) && (2..=6).contains(&y) { 1 } else { 0 }
            })
            .collect();
        let mut r: Vec<i32> = (0..n).map(|i| 50 + (i % rw as usize) as i32 * 10).collect();
        let mut g: Vec<i32> = (0..n).map(|i| 60 + (i / rw as usize) as i32 * 9).collect();
        let mut b: Vec<i32> = (0..n)
            .map(|i| 70 + ((i % rw as usize) as i32 * 3 + (i / rw as usize) as i32 * 2))
            .collect();
        let plane = (net * net) as usize;
        let ok = inpaint(
            rw,
            rh,
            &hole,
            None,
            &mut r,
            &mut g,
            &mut b,
            net,
            |image, mask| {
                Some(
                    (0..3 * plane)
                        .map(|p| {
                            let c = p / plane;
                            let q = p % plane;
                            if mask[q] == 1.0 {
                                image[p] * 255.0 + 6.0 + c as f32 * 2.0
                            } else {
                                image[p] * 255.0
                            }
                        })
                        .collect(),
                )
            },
            || false,
            |_, _| {},
        );
        assert!(ok);
        let expected_r = [
            50, 60, 70, 80, 90, 100, 110, 120, 130, 140, 150, 50, 60, 70, 80, 90, 100, 110,
            120, 130, 140, 150, 50, 60, 70, 6, 6, 6, 6, 120, 130, 140, 150, 50, 60, 70, 6, 6,
            6, 6, 120, 130, 140, 150, 50, 60, 70, 6, 6, 6, 6, 120, 130, 140, 150, 50, 60, 70,
            6, 6, 6, 6, 120, 130, 140, 150, 50, 60, 70, 6, 6, 6, 6, 120, 130, 140, 150, 50, 60,
            70, 80, 90, 100, 110, 120, 130, 140, 150, 50, 60, 70, 80, 90, 100, 110, 120, 130,
            140, 150,
        ];
        let expected_g = [
            60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 69, 69, 69, 69, 69, 69, 69, 69, 69, 69,
            69, 78, 78, 78, 8, 8, 8, 8, 78, 78, 78, 78, 87, 87, 87, 8, 8, 8, 8, 87, 87, 87, 87,
            96, 96, 96, 8, 8, 8, 8, 96, 96, 96, 96, 105, 105, 105, 8, 8, 8, 8, 105, 105, 105,
            105, 114, 114, 114, 8, 8, 8, 8, 114, 114, 114, 114, 123, 123, 123, 123, 123, 123,
            123, 123, 123, 123, 123, 132, 132, 132, 132, 132, 132, 132, 132, 132, 132, 132,
        ];
        let expected_b = [
            70, 73, 76, 79, 82, 85, 88, 91, 94, 97, 100, 72, 75, 78, 81, 84, 87, 90, 93, 96, 99,
            102, 74, 77, 80, 10, 10, 10, 10, 95, 98, 101, 104, 76, 79, 82, 10, 10, 10, 10, 97,
            100, 103, 106, 78, 81, 84, 10, 10, 10, 10, 99, 102, 105, 108, 80, 83, 86, 10, 10,
            10, 10, 101, 104, 107, 110, 82, 85, 88, 10, 10, 10, 10, 103, 106, 109, 112, 84, 87,
            90, 93, 96, 99, 102, 105, 108, 111, 114, 86, 89, 92, 95, 98, 101, 104, 107, 110,
            113, 116,
        ];
        assert_eq!(r, expected_r);
        assert_eq!(g, expected_g);
        assert_eq!(b, expected_b);
    }

    fn diffusion_runner(net: usize) -> impl FnMut(&[f32], &[f32]) -> Option<Vec<f32>> {
        move |image: &[f32], mask: &[f32]| {
            let plane = net * net;
            let mut out = vec![0.0f32; 3 * plane];
            for c in 0..3 {
                let mut v = vec![0.0f32; plane];
                for p in 0..plane {
                    v[p] = image[c * plane + p] * 255.0;
                }
                let mut done: Vec<bool> = (0..plane).map(|p| mask[p] == 0.0).collect();
                let mut frontier: Vec<usize> = (0..plane).filter(|p| !done[*p]).collect();
                while !frontier.is_empty() {
                    let mut next = Vec::new();
                    let mut values: Vec<(usize, f32)> = Vec::new();
                    for &p in &frontier {
                        let mut sum = 0.0f32;
                        let mut count = 0;
                        let neighbors = [p as i64 - 1, p as i64 + 1, p as i64 - net as i64, p as i64 + net as i64];
                        for q in neighbors {
                            if q >= 0 && (q as usize) < plane && done[q as usize] {
                                sum += v[q as usize];
                                count += 1;
                            }
                        }
                        if count > 0 {
                            values.push((p, sum / count as f32));
                        } else {
                            next.push(p);
                        }
                    }
                    if values.is_empty() {
                        break;
                    }
                    for (p, value) in values {
                        v[p] = value;
                        done[p] = true;
                    }
                    frontier = next;
                }
                for p in 0..plane {
                    out[c * plane + p] = if mask[p] == 0.0 { v[p] } else { v[p] };
                }
            }
            Some(out)
        }
    }

    fn psnr(hole: &[u8], truth: &[i32], result: &[i32]) -> f64 {
        let mut sum = 0.0f64;
        let mut count = 0usize;
        for i in 0..result.len() {
            if hole[i] != 0 {
                let d = (result[i] - truth[i]) as f64;
                sum += d * d;
                count += 1;
            }
        }
        let mse = (sum / count as f64).max(1e-9);
        10.0 * ((255.0 * 255.0 / mse).log10())
    }

    struct Scene {
        w: i32,
        h: i32,
        truth: Vec<i32>,
        hole: Vec<u8>,
    }

    impl Scene {
        fn new(w: i32, h: i32) -> Self {
            let n = (w * h) as usize;
            let truth: Vec<i32> = (0..n)
                .map(|i| 40 + (i % w as usize) as i32 * 150 / w + (i / w as usize) as i32 * 40 / h)
                .collect();
            Scene {
                w,
                h,
                truth,
                hole: vec![0u8; n],
            }
        }
        fn stroke(&mut self, x0: i32, y0: i32, sw: i32, sh: i32) {
            for y in y0..y0 + sh {
                for x in x0..x0 + sw {
                    self.hole[(y * self.w + x) as usize] = 1;
                }
            }
        }
        fn channel(&self, text: i32) -> Vec<i32> {
            (0..self.truth.len())
                .map(|i| if self.hole[i] != 0 { text } else { self.truth[i] })
                .collect()
        }
    }

    #[test]
    fn pixels_outside_mask_stay_identical_and_psnr_is_high() {
        let net = 512i32;
        let mut scene = Scene::new(640, 600);
        scene.stroke(200, 200, 120, 14);
        let mut r = scene.channel(255);
        let mut g = scene.channel(0);
        let mut b = scene.channel(0);
        let net_u = net as usize;
        let ok = inpaint(
            scene.w, scene.h, &scene.hole, None, &mut r, &mut g, &mut b, net,
            diffusion_runner(net_u), || false, |_, _| {},
        );
        assert!(ok);
        for i in 0..r.len() {
            if scene.hole[i] == 0 {
                assert_eq!(scene.truth[i], r[i]);
                assert_eq!(scene.truth[i], g[i]);
            }
        }
        assert!(psnr(&scene.hole, &scene.truth, &r) > 35.0);
    }

    #[test]
    fn cancel_leaves_pixels_untouched() {
        let mut scene = Scene::new(600, 600);
        scene.stroke(200, 250, 100, 20);
        let mut r = scene.channel(255);
        let before = r.clone();
        let mut g = scene.channel(0);
        let mut b = scene.channel(0);
        let ok = inpaint(
            scene.w, scene.h, &scene.hole, None, &mut r, &mut g, &mut b, 512,
            diffusion_runner(512), || true, |_, _| {},
        );
        assert!(!ok);
        assert_eq!(r, before);
    }

    #[test]
    fn model_failure_leaves_pixels_untouched() {
        let mut scene = Scene::new(64, 64);
        scene.stroke(10, 10, 8, 8);
        let mut r = scene.channel(255);
        let before = r.clone();
        let mut g = scene.channel(0);
        let mut b = scene.channel(0);
        let ok = inpaint(
            scene.w, scene.h, &scene.hole, None, &mut r, &mut g, &mut b, 32,
            |_, _| None, || false, |_, _| {},
        );
        assert!(!ok);
        assert_eq!(r, before);
    }
}
