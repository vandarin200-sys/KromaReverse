//! On-device native Rust AI inpainting engine for KromaReverse Remove Tool.
//!
//! Pipeline (100% offline, zero cloud uploads):
//! 1. Optional custom local model pack (`KRM1` binary weights via [`model_pack`]) or injected [`NeuralInpaintBackend`].
//! 2. Built-in self-supervised local neural network ([`local_ai`]): trains a compact blind-spot
//!    Fourier + multi-ring context Residual MLP directly on the ROI's unmasked pixels via Adam + backprop.
//! 3. Multi-scale coarse-to-fine PatchMatch NNF (color + Sobel gradient structure-aware SSD).
//! 4. Adaptive neural-structure + PatchMatch-texture fusion.
//! 5. Local boundary-collar color harmonization + iterative Jacobi Poisson seamless blending.

pub mod local_ai;
pub mod model_pack;

/// Pixel buffer storing normalized linear-ish RGB + alpha in `[0.0, 1.0]`.
#[derive(Clone, Debug)]
pub struct ImageRgba {
    pub width: usize,
    pub height: usize,
    pub data: Vec<f32>, // length = width * height * 4
}

impl ImageRgba {
    pub fn new(width: usize, height: usize, fill: f32) -> Self {
        Self {
            width,
            height,
            data: vec![fill; width * height * 4],
        }
    }

    #[inline]
    pub fn idx(&self, x: usize, y: usize) -> usize {
        (y * self.width + x) * 4
    }

    #[inline]
    pub fn is_valid(&self) -> bool {
        self.width > 0 && self.height > 0 && self.data.len() == self.width * self.height * 4
    }
}

/// Optional plug-in trait for quantized on-device neural inpainting backends
/// (e.g. ONNX Runtime / LiteRT / NNAPI / QNN executing LaMa or MI-GAN weights).
pub trait NeuralInpaintBackend {
    fn name(&self) -> &'static str;
    fn is_available(&self) -> bool;
    /// Fills pixels where `hole_mask[i] == true` in-place. Returns `true` on success.
    fn run_inpaint(&self, image: &mut ImageRgba, hole_mask: &[bool], excluded_donor: &[bool]) -> bool;
}

/// Default config tuned for mobile latency & sharp artwork edges.
#[derive(Clone, Copy, Debug)]
pub struct InpaintConfig {
    pub half_patch: usize,
    pub pm_iterations: usize,
    pub poisson_iterations: usize,
    pub feather_px: usize,
    pub gradient_weight: f32,
}

impl Default for InpaintConfig {
    fn default() -> Self {
        Self {
            half_patch: 3,
            pm_iterations: 4,
            poisson_iterations: 28,
            feather_px: 4,
            gradient_weight: 0.45,
        }
    }
}

#[inline]
fn clamp01(v: f32) -> f32 {
    if v < 0.0 {
        0.0
    } else if v > 1.0 {
        1.0
    } else {
        v
    }
}

#[inline]
fn splitmix32(state: &mut u32) -> u32 {
    *state = state.wrapping_add(0x9E37_79B9);
    let mut z = *state;
    z = (z ^ (z >> 16)).wrapping_mul(0x85EB_CA6B);
    z = (z ^ (z >> 13)).wrapping_mul(0xC2B2_AE35);
    z ^ (z >> 16)
}

#[inline]
fn luma(r: f32, g: f32, b: f32) -> f32 {
    0.299 * r + 0.587 * g + 0.114 * b
}

/// Computes lightweight gradient magnitude field to preserve lines & object boundaries during PatchMatch.
fn compute_grad_field(img: &ImageRgba) -> Vec<f32> {
    let w = img.width;
    let h = img.height;
    let mut grad = vec![0.0f32; w * h];
    if w < 3 || h < 3 {
        return grad;
    }
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let il = img.idx(x - 1, y);
            let ir = img.idx(x + 1, y);
            let it = img.idx(x, y - 1);
            let ib = img.idx(x, y + 1);
            let gx = luma(img.data[ir], img.data[ir + 1], img.data[ir + 2])
                - luma(img.data[il], img.data[il + 1], img.data[il + 2]);
            let gy = luma(img.data[ib], img.data[ib + 1], img.data[ib + 2])
                - luma(img.data[it], img.data[it + 1], img.data[it + 2]);
            grad[y * w + x] = (gx * gx + gy * gy).sqrt();
        }
    }
    grad
}

fn downsample_2x(img: &ImageRgba) -> ImageRgba {
    let dw = (img.width / 2).max(1);
    let dh = (img.height / 2).max(1);
    let mut out = ImageRgba::new(dw, dh, 0.0);
    for y in 0..dh {
        for x in 0..dw {
            let mut acc = [0.0f32; 4];
            for dy in 0..2 {
                for dx in 0..2 {
                    let sx = (x * 2 + dx).min(img.width - 1);
                    let sy = (y * 2 + dy).min(img.height - 1);
                    let si = img.idx(sx, sy);
                    acc[0] += img.data[si];
                    acc[1] += img.data[si + 1];
                    acc[2] += img.data[si + 2];
                    acc[3] += img.data[si + 3];
                }
            }
            let di = out.idx(x, y);
            out.data[di] = acc[0] * 0.25;
            out.data[di + 1] = acc[1] * 0.25;
            out.data[di + 2] = acc[2] * 0.25;
            out.data[di + 3] = acc[3] * 0.25;
        }
    }
    out
}

fn downsample_bool_2x(src: &[bool], w: usize, h: usize, any_true: bool) -> (Vec<bool>, usize, usize) {
    let dw = (w / 2).max(1);
    let dh = (h / 2).max(1);
    let mut out = vec![false; dw * dh];
    for y in 0..dh {
        for x in 0..dw {
            let mut flag = !any_true;
            for dy in 0..2 {
                for dx in 0..2 {
                    let sx = (x * 2 + dx).min(w - 1);
                    let sy = (y * 2 + dy).min(h - 1);
                    let v = src[sy * w + sx];
                    if any_true && v {
                        flag = true;
                    } else if !any_true && !v {
                        flag = false;
                    }
                }
            }
            out[y * dw + x] = flag;
        }
    }
    (out, dw, dh)
}

fn upsample_hole_init(coarse: &ImageRgba, fine: &mut ImageRgba, fine_hole: &[bool]) {
    let fw = fine.width;
    let fh = fine.height;
    for y in 0..fh {
        for x in 0..fw {
            let p = y * fw + x;
            if !fine_hole[p] {
                continue;
            }
            let cx = (x / 2).min(coarse.width - 1);
            let cy = (y / 2).min(coarse.height - 1);
            let si = coarse.idx(cx, cy);
            let di = fine.idx(x, y);
            fine.data[di] = coarse.data[si];
            fine.data[di + 1] = coarse.data[si + 1];
            fine.data[di + 2] = coarse.data[si + 2];
            if fine.data[di + 3] < coarse.data[si + 3] {
                fine.data[di + 3] = coarse.data[si + 3];
            }
        }
    }
}

/// Computes a smooth feathered float mask in `[0, 1]` from a boolean hole mask.
fn build_feathered_mask(hole: &[bool], w: usize, h: usize, radius: usize) -> Vec<f32> {
    let n = w * h;
    let src: Vec<f32> = hole.iter().map(|&b| if b { 1.0 } else { 0.0 }).collect();
    if radius == 0 || w < 2 || h < 2 {
        return src;
    }
    let r = radius.min(12) as isize;
    let inv = 1.0 / (2 * r + 1) as f32;

    let mut hpass = vec![0.0f32; n];
    for y in 0..h {
        let row = y * w;
        for x in 0..w {
            let mut sum = 0.0f32;
            for k in -r..=r {
                let sx = (x as isize + k).clamp(0, w as isize - 1) as usize;
                sum += src[row + sx];
            }
            hpass[row + x] = sum * inv;
        }
    }

    let mut vpass = vec![0.0f32; n];
    for y in 0..h {
        for x in 0..w {
            let mut sum = 0.0f32;
            for k in -r..=r {
                let sy = (y as isize + k).clamp(0, h as isize - 1) as usize;
                sum += hpass[sy * w + x];
            }
            vpass[y * w + x] = sum * inv;
        }
    }
    vpass
}

/// Structure-aware patch distance combining RGB SSD with gradient-magnitude SSD.
#[allow(clippy::too_many_arguments)]
fn patch_ssd(
    img: &ImageRgba,
    grad: &[f32],
    invalid_donor: &[bool],
    hole: &[bool],
    tx: isize,
    ty: isize,
    sx: isize,
    sy: isize,
    half_patch: isize,
    grad_weight: f32,
) -> f32 {
    let w = img.width as isize;
    let h = img.height as isize;
    if sx - half_patch < 0 || sy - half_patch < 0 || sx + half_patch >= w || sy + half_patch >= h {
        return f32::MAX;
    }
    if invalid_donor[(sy * w + sx) as usize] {
        return f32::MAX;
    }

    let mut cost = 0.0f32;
    let mut valid_count = 0u32;

    for dy in -half_patch..=half_patch {
        let yyt = ty + dy;
        let yys = sy + dy;
        if yyt < 0 || yyt >= h {
            continue;
        }
        for dx in -half_patch..=half_patch {
            let xxt = tx + dx;
            let xxs = sx + dx;
            if xxt < 0 || xxt >= w {
                continue;
            }
            let sp = (yys * w + xxs) as usize;
            if invalid_donor[sp] {
                return f32::MAX;
            }
            let tp = (yyt * w + xxt) as usize;
            if !hole[tp] {
                let si = sp * 4;
                let ti = tp * 4;
                let dr = img.data[ti] - img.data[si];
                let dg = img.data[ti + 1] - img.data[si + 1];
                let db = img.data[ti + 2] - img.data[si + 2];
                let dg_mag = grad[tp] - grad[sp];
                cost += dr * dr + dg * dg + db * db + grad_weight * dg_mag * dg_mag;
                valid_count += 1;
            }
        }
    }

    if valid_count > 0 {
        cost / (valid_count as f32)
    } else {
        1.0e6
    }
}

/// Initializes hole pixels from the nearest valid boundary donor for fast coarse stability.
fn seed_holes_from_nearest(img: &mut ImageRgba, hole: &[bool], excluded: &[bool]) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    let mut visited: Vec<bool> = (0..n).map(|i| !hole[i] && !excluded[i] && img.data[i * 4 + 3] > 0.05).collect();
    let mut queue = std::collections::VecDeque::new();
    for (i, &ok) in visited.iter().enumerate() {
        if ok {
            queue.push_back(i);
        }
    }
    if queue.is_empty() {
        return;
    }

    let dirs: [(isize, isize); 4] = [(-1, 0), (1, 0), (0, -1), (0, 1)];
    while let Some(cur) = queue.pop_front() {
        let cx = (cur % w) as isize;
        let cy = (cur / w) as isize;
        let ci = cur * 4;
        let cr = img.data[ci];
        let cg = img.data[ci + 1];
        let cb = img.data[ci + 2];
        let ca = img.data[ci + 3];

        for &(dx, dy) in &dirs {
            let nx = cx + dx;
            let ny = cy + dy;
            if nx < 0 || ny < 0 || nx >= w as isize || ny >= h as isize {
                continue;
            }
            let ni = (ny as usize) * w + (nx as usize);
            if visited[ni] || !hole[ni] {
                continue;
            }
            let di = ni * 4;
            img.data[di] = cr;
            img.data[di + 1] = cg;
            img.data[di + 2] = cb;
            img.data[di + 3] = ca;
            visited[ni] = true;
            queue.push_back(ni);
        }
    }
}

#[derive(Clone, Copy)]
struct NnfCell {
    sx: isize,
    sy: isize,
    err: f32,
}

fn run_patchmatch_level(
    img: &mut ImageRgba,
    hole: &[bool],
    excluded: &[bool],
    half_patch: usize,
    iterations: usize,
    grad_weight: f32,
) {
    let w = img.width;
    let h = img.height;
    let hp = half_patch as isize;
    if w <= half_patch * 2 + 1 || h <= half_patch * 2 + 1 {
        return;
    }

    let n = w * h;
    let invalid_donor: Vec<bool> = (0..n)
        .map(|i| hole[i] || excluded[i] || img.data[i * 4 + 3] <= 0.05)
        .collect();

    let mut valid_sources: Vec<(isize, isize)> = Vec::new();
    for y in half_patch..(h - half_patch) {
        for x in half_patch..(w - half_patch) {
            if !invalid_donor[y * w + x] {
                valid_sources.push((x as isize, y as isize));
            }
        }
    }
    if valid_sources.is_empty() {
        return;
    }

    let grad = compute_grad_field(img);
    let mut nnf = vec![NnfCell { sx: hp, sy: hp, err: f32::MAX }; n];
    let mut rng = 0x51F2_A7C3u32;

    for y in 0..h {
        for x in 0..w {
            let idx = y * w + x;
            if !hole[idx] {
                continue;
            }
            let pick = valid_sources[(splitmix32(&mut rng) as usize) % valid_sources.len()];
            let e = patch_ssd(
                img,
                &grad,
                &invalid_donor,
                hole,
                x as isize,
                y as isize,
                pick.0,
                pick.1,
                hp,
                grad_weight,
            );
            nnf[idx] = NnfCell { sx: pick.0, sy: pick.1, err: e };
        }
    }

    let w_i = w as isize;
    let h_i = h as isize;
    let min_x = hp;
    let max_x = w_i - hp - 1;
    let min_y = hp;
    let max_y = h_i - hp - 1;

    for it in 0..iterations {
        let forward = it % 2 == 0;
        let step: isize = if forward { 1 } else { -1 };
        let y_range: Vec<isize> = if forward { (0..h_i).collect() } else { (0..h_i).rev().collect() };
        let x_range: Vec<isize> = if forward { (0..w_i).collect() } else { (0..w_i).rev().collect() };

        for &y in &y_range {
            for &x in &x_range {
                let idx = (y * w_i + x) as usize;
                if !hole[idx] {
                    continue;
                }

                let mut best = nnf[idx];
                let try_cand = |best: &mut NnfCell, csx: isize, csy: isize| {
                    let csx = csx.clamp(min_x, max_x);
                    let csy = csy.clamp(min_y, max_y);
                    let e = patch_ssd(img, &grad, &invalid_donor, hole, x, y, csx, csy, hp, grad_weight);
                    if e < best.err {
                        *best = NnfCell { sx: csx, sy: csy, err: e };
                    }
                };

                // Spatial neighbor propagation
                if x - step >= 0 && x - step < w_i {
                    let nb = nnf[(y * w_i + (x - step)) as usize];
                    try_cand(&mut best, nb.sx + step, nb.sy);
                }
                if y - step >= 0 && y - step < h_i {
                    let nb = nnf[((y - step) * w_i + x) as usize];
                    try_cand(&mut best, nb.sx, nb.sy + step);
                }

                // Exponentially shrinking random search
                let mut rad = (w_i.max(h_i) / 2).max(2);
                while rad >= 2 {
                    let span = (2 * rad + 1) as u32;
                    let dx = (splitmix32(&mut rng) % span) as isize - rad;
                    let dy = (splitmix32(&mut rng) % span) as isize - rad;
                    let cx = best.sx + dx;
                    let cy = best.sy + dy;
                    try_cand(&mut best, cx, cy);
                    rad /= 2;
                }

                nnf[idx] = best;
            }
        }
    }

    // Write best-matching donor pixels into hole (only when a valid donor match was found)
    let snapshot = img.data.clone();
    for y in 0..h {
        for x in 0..w {
            let idx = y * w + x;
            if !hole[idx] {
                continue;
            }
            let cell = nnf[idx];
            if cell.err >= f32::MAX * 0.5 {
                continue;
            }
            let si = img.idx(cell.sx as usize, cell.sy as usize);
            let di = img.idx(x, y);
            img.data[di] = snapshot[si];
            img.data[di + 1] = snapshot[si + 1];
            img.data[di + 2] = snapshot[si + 2];
            img.data[di + 3] = snapshot[si + 3];
        }
    }
}

/// Harmonizes mean RGB inside the reconstructed hole toward the surrounding unmasked collar.
fn harmonize_local_color(img: &mut ImageRgba, hole: &[bool], excluded: &[bool]) {
    let n = img.width * img.height;
    let (mut r_in, mut g_in, mut b_in, mut n_in) = (0.0f64, 0.0f64, 0.0f64, 0.0f64);
    let (mut r_out, mut g_out, mut b_out, mut n_out) = (0.0f64, 0.0f64, 0.0f64, 0.0f64);
    for i in 0..n {
        let p = i * 4;
        if img.data[p + 3] <= 0.05 {
            continue;
        }
        if hole[i] {
            r_in += img.data[p] as f64;
            g_in += img.data[p + 1] as f64;
            b_in += img.data[p + 2] as f64;
            n_in += 1.0;
        } else if !excluded[i] {
            r_out += img.data[p] as f64;
            g_out += img.data[p + 1] as f64;
            b_out += img.data[p + 2] as f64;
            n_out += 1.0;
        }
    }
    if n_in < 4.0 || n_out < 12.0 {
        return;
    }
    let dr = ((r_out / n_out) - (r_in / n_in)) as f32 * 0.42;
    let dg = ((g_out / n_out) - (g_in / n_in)) as f32 * 0.42;
    let db = ((b_out / n_out) - (b_in / n_in)) as f32 * 0.42;

    for i in 0..n {
        if !hole[i] {
            continue;
        }
        let p = i * 4;
        img.data[p] = clamp01(img.data[p] + dr);
        img.data[p + 1] = clamp01(img.data[p + 1] + dg);
        img.data[p + 2] = clamp01(img.data[p + 2] + db);
    }
}

/// Iterative Jacobi Poisson seamless blend keeping the guidance interior gradients while
/// matching the unmasked boundary colors smoothly with zero visible halo.
fn run_poisson_seamless_blend(
    img: &mut ImageRgba,
    original: &ImageRgba,
    soft_mask: &[f32],
    excluded: &[bool],
    iterations: usize,
) {
    let w = img.width;
    let h = img.height;
    if w < 3 || h < 3 || iterations == 0 {
        return;
    }
    let mut next = img.data.clone();
    for _ in 0..iterations {
        for y in 1..(h - 1) {
            for x in 1..(w - 1) {
                let p = y * w + x;
                let m = soft_mask[p];
                if m <= 0.04 || excluded[p] {
                    continue;
                }
                let ci = p * 4;
                let li = (p - 1) * 4;
                let ri = (p + 1) * 4;
                let ti = (p - w) * 4;
                let bi = (p + w) * 4;
                let ml = soft_mask[p - 1] <= 0.04;
                let mr = soft_mask[p + 1] <= 0.04;
                let mt = soft_mask[p - w] <= 0.04;
                let mb = soft_mask[p + w] <= 0.04;

                for ch in 0..3 {
                    let c = img.data[ci + ch];
                    let l = img.data[li + ch];
                    let r = img.data[ri + ch];
                    let t = img.data[ti + ch];
                    let b = img.data[bi + ch];
                    let div_g = 4.0 * c - (l + r + t + b);
                    let bound = (if ml { original.data[li + ch] } else { l })
                        + (if mr { original.data[ri + ch] } else { r })
                        + (if mt { original.data[ti + ch] } else { t })
                        + (if mb { original.data[bi + ch] } else { b });
                    let solved = 0.25 * (bound + div_g);
                    next[ci + ch] = clamp01(original.data[ci + ch] + (solved - original.data[ci + ch]) * m);
                }
            }
        }
        std::mem::swap(&mut img.data, &mut next);
    }
}

/// Public entry point for pure Rust intelligent offline AI inpainting.
/// Priority:
/// 1. Explicitly injected `optional_neural` backend (e.g. ONNX/LiteRT/test hook).
/// 2. Loaded custom local `.krm` model pack (`model_pack::load_active_model_from_path`).
/// 3. Built-in self-supervised local neural network (`local_ai`) fused with multi-scale PatchMatch + Poisson.
pub fn inpaint_roi(
    img: &mut ImageRgba,
    hole_mask: &[bool],
    excluded_donor: &[bool],
    config: InpaintConfig,
    optional_neural: Option<&dyn NeuralInpaintBackend>,
) -> &'static str {
    if !img.is_valid() {
        return "Invalid";
    }
    let n = img.width * img.height;
    if hole_mask.len() != n || excluded_donor.len() != n {
        return "Invalid";
    }
    let hole_count = hole_mask.iter().filter(|&&h| h).count();
    if hole_count == 0 {
        return "Noop";
    }

    if let Some(backend) = optional_neural {
        if backend.is_available() && backend.run_inpaint(img, hole_mask, excluded_donor) {
            harmonize_local_color(img, hole_mask, excluded_donor);
            return backend.name();
        }
    }

    if let Some(krm_tag) = model_pack::run_active_model_if_loaded(img, hole_mask, excluded_donor) {
        harmonize_local_color(img, hole_mask, excluded_donor);
        return krm_tag;
    }

    let original = img.clone();

    // Seed every hole pixel from nearest valid neighbor so no stale removed object leaks into gradients
    seed_holes_from_nearest(img, hole_mask, excluded_donor);

    // Stage A: Built-in self-supervised local neural prior trained on unmasked ROI context
    let neural_report = local_ai::fit_and_predict_neural_prior(img, hole_mask, excluded_donor);
    let neural_prior = if neural_report.applied {
        Some(img.data.clone())
    } else {
        None
    };

    // Stage B: 3-level coarse-to-fine PatchMatch pyramid (1/4 -> 1/2 -> 1/1) for crisp texture & edges
    if img.width >= 48 && img.height >= 48 {
        let mut l1 = downsample_2x(img);
        let (h1, _, _) = downsample_bool_2x(hole_mask, img.width, img.height, true);
        let (e1, _, _) = downsample_bool_2x(excluded_donor, img.width, img.height, true);

        let mut l2 = downsample_2x(&l1);
        let (h2, _, _) = downsample_bool_2x(&h1, l1.width, l1.height, true);
        let (e2, _, _) = downsample_bool_2x(&e1, l1.width, l1.height, true);

        run_patchmatch_level(&mut l2, &h2, &e2, 2, config.pm_iterations, config.gradient_weight);
        upsample_hole_init(&l2, &mut l1, &h1);
        run_patchmatch_level(&mut l1, &h1, &e1, 3, config.pm_iterations, config.gradient_weight);
        upsample_hole_init(&l1, img, hole_mask);
    }

    run_patchmatch_level(
        img,
        hole_mask,
        excluded_donor,
        config.half_patch,
        config.pm_iterations,
        config.gradient_weight,
    );

    // Stage C: Confidence-weighted fusion of coherent neural structure + crisp PatchMatch texture
    if let Some(ref np) = neural_prior {
        let w_neural = (0.18 + 0.42 * neural_report.confidence).clamp(0.18, 0.60);
        let w_pm = 1.0 - w_neural;
        for i in 0..n {
            if !hole_mask[i] {
                continue;
            }
            let p = i * 4;
            img.data[p] = clamp01(img.data[p] * w_pm + np[p] * w_neural);
            img.data[p + 1] = clamp01(img.data[p + 1] * w_pm + np[p + 1] * w_neural);
            img.data[p + 2] = clamp01(img.data[p + 2] * w_pm + np[p + 2] * w_neural);
        }
    }

    harmonize_local_color(img, hole_mask, excluded_donor);

    let soft_mask = build_feathered_mask(hole_mask, img.width, img.height, config.feather_px);
    run_poisson_seamless_blend(img, &original, &soft_mask, excluded_donor, config.poisson_iterations);

    if neural_report.applied {
        "AI Rust · Neural+PatchMatch"
    } else {
        "AI Rust · PatchMatch & Poisson"
    }
}

// ---------------------------------------------------------------------------
// Android JNI exports (compiled only for target_os = "android")
// ---------------------------------------------------------------------------
#[cfg(target_os = "android")]
mod android_jni {
    use super::*;
    use jni::objects::{JByteArray, JClass, JIntArray, JString};
    use jni::sys::{jboolean, jint, jstring, JNI_FALSE, JNI_TRUE};
    use jni::JNIEnv;
    use std::sync::{Mutex, OnceLock};

    static LAST_TAG: OnceLock<Mutex<&'static str>> = OnceLock::new();

    fn set_last_tag(tag: &'static str) {
        if let Ok(mut g) = LAST_TAG.get_or_init(|| Mutex::new("AI Rust · Neural+PatchMatch")).lock() {
            *g = tag;
        }
    }

    fn get_last_tag() -> &'static str {
        LAST_TAG
            .get_or_init(|| Mutex::new("AI Rust · Neural+PatchMatch"))
            .lock()
            .map(|g| *g)
            .unwrap_or("AI Rust · Neural+PatchMatch")
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeEngineName<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jstring {
        env.new_string("KromaRemove Rust v0.2 (Local Neural + PatchMatch + Poisson)")
            .expect("failed to allocate JNI string")
            .into_raw()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeLastEngineTag<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jstring {
        env.new_string(get_last_tag())
            .expect("failed to allocate JNI string")
            .into_raw()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeLoadModelPack<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        path: JString<'local>,
    ) -> jboolean {
        let Ok(java_path) = env.get_string(&path) else {
            return JNI_FALSE;
        };
        let path_str: String = java_path.into();
        if model_pack::load_active_model_from_path(&path_str).is_ok() {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeClearModelPack<'local>(
        _env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) {
        model_pack::clear_active_model();
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeHasModelPack<'local>(
        _env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jboolean {
        if model_pack::has_active_model() { JNI_TRUE } else { JNI_FALSE }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeInpaintRoi<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
        pixels_arr: JIntArray<'local>,
        width: jint,
        height: jint,
        hole_arr: JByteArray<'local>,
        excluded_arr: JByteArray<'local>,
        feather_px: jint,
    ) -> jboolean {
        if width <= 0 || height <= 0 {
            return JNI_FALSE;
        }
        let w = width as usize;
        let h = height as usize;
        let n = w * h;

        let Ok(px_len) = env.get_array_length(&pixels_arr) else { return JNI_FALSE };
        let Ok(hole_len) = env.get_array_length(&hole_arr) else { return JNI_FALSE };
        let Ok(ex_len) = env.get_array_length(&excluded_arr) else { return JNI_FALSE };
        if (px_len as usize) < n || (hole_len as usize) < n || (ex_len as usize) < n {
            return JNI_FALSE;
        }

        let mut argb = vec![0i32; n];
        if env.get_int_array_region(&pixels_arr, 0, &mut argb).is_err() {
            return JNI_FALSE;
        }
        let mut hole_bytes = vec![0i8; n];
        if env.get_byte_array_region(&hole_arr, 0, &mut hole_bytes).is_err() {
            return JNI_FALSE;
        }
        let mut ex_bytes = vec![0i8; n];
        if env.get_byte_array_region(&excluded_arr, 0, &mut ex_bytes).is_err() {
            return JNI_FALSE;
        }

        let inv255 = 1.0f32 / 255.0f32;
        let mut img = ImageRgba::new(w, h, 0.0);
        let mut hole = vec![false; n];
        let mut excluded = vec![false; n];

        for i in 0..n {
            let c = argb[i] as u32;
            let p = i * 4;
            img.data[p] = ((c >> 16) & 0xFF) as f32 * inv255;
            img.data[p + 1] = ((c >> 8) & 0xFF) as f32 * inv255;
            img.data[p + 2] = (c & 0xFF) as f32 * inv255;
            img.data[p + 3] = ((c >> 24) & 0xFF) as f32 * inv255;
            hole[i] = hole_bytes[i] != 0;
            excluded[i] = ex_bytes[i] != 0;
        }

        let cfg = InpaintConfig {
            feather_px: feather_px.clamp(0, 12) as usize,
            ..InpaintConfig::default()
        };
        let tag = inpaint_roi(&mut img, &hole, &excluded, cfg, None);
        set_last_tag(tag);

        for i in 0..n {
            if !hole[i] {
                continue;
            }
            let p = i * 4;
            let a = (clamp01(img.data[p + 3]) * 255.0) as u32;
            let r = (clamp01(img.data[p]) * 255.0) as u32;
            let g = (clamp01(img.data[p + 1]) * 255.0) as u32;
            let b = (clamp01(img.data[p + 2]) * 255.0) as u32;
            argb[i] = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
        }

        if env.set_int_array_region(&pixels_arr, 0, &argb).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    }
}

// ---------------------------------------------------------------------------
// Host unit tests (`cargo test`)
// ---------------------------------------------------------------------------
#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn inpaint_reconstructs_solid_background_and_preserves_unmasked_pixels() {
        let w = 64usize;
        let h = 64usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];

        // Fill clean sky blue background + dark red object in the center
        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_obj = (24..40).contains(&x) && (24..40).contains(&y);
                if in_obj {
                    img.data[p] = 0.9;
                    img.data[p + 1] = 0.1;
                    img.data[p + 2] = 0.1;
                    hole[y * w + x] = true;
                } else {
                    img.data[p] = 0.25;
                    img.data[p + 1] = 0.55;
                    img.data[p + 2] = 0.85;
                }
            }
        }

        let tag = inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), None);
        assert!(
            tag == "AI Rust · Neural+PatchMatch" || tag == "AI Rust · PatchMatch & Poisson",
            "unexpected tag: {}",
            tag
        );

        // Center pixel should closely match sky blue background instead of red
        let cp = img.idx(32, 32);
        assert!((img.data[cp] - 0.25).abs() < 0.08, "R was {}", img.data[cp]);
        assert!((img.data[cp + 1] - 0.55).abs() < 0.08, "G was {}", img.data[cp + 1]);
        assert!((img.data[cp + 2] - 0.85).abs() < 0.08, "B was {}", img.data[cp + 2]);

        // Unmasked corner must stay untouched
        let corner = img.idx(2, 2);
        assert!((img.data[corner] - 0.25).abs() < 1e-4);
        assert!((img.data[corner + 2] - 0.85).abs() < 1e-4);
    }

    #[test]
    fn empty_hole_is_noop() {
        let mut img = ImageRgba::new(16, 16, 0.5);
        let hole = vec![false; 256];
        let excluded = vec![false; 256];
        assert_eq!(inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), None), "Noop");
    }

    #[test]
    fn optional_neural_backend_hook_is_invoked() {
        struct MockNeural;
        impl NeuralInpaintBackend for MockNeural {
            fn name(&self) -> &'static str { "Neural Mock" }
            fn is_available(&self) -> bool { true }
            fn run_inpaint(&self, image: &mut ImageRgba, hole_mask: &[bool], _ex: &[bool]) -> bool {
                for (i, &h) in hole_mask.iter().enumerate() {
                    if h {
                        image.data[i * 4] = 0.2;
                        image.data[i * 4 + 1] = 0.8;
                        image.data[i * 4 + 2] = 0.3;
                    }
                }
                true
            }
        }
        let mut img = ImageRgba::new(20, 20, 1.0);
        let mut hole = vec![false; 400];
        hole[210] = true;
        let excluded = vec![false; 400];
        let tag = inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), Some(&MockNeural));
        assert_eq!(tag, "Neural Mock");
        assert!((img.data[210 * 4 + 1] - 0.8).abs() < 0.05);
    }
}
