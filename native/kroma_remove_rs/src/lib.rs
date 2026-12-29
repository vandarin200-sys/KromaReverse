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
mod exemplar;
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

/// Reconstruction strategy matching Kotlin `RemoveAlgorithmMode` codes 1:1.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum RemoveMode {
    Auto = 0,
    LamaOnnx = 1,
    Hybrid = 2,
    PatchMatch = 3,
    MangaLine = 4,
    SpotFast = 5,
}

impl RemoveMode {
    pub fn from_code(code: i32) -> Self {
        match code {
            1 => Self::LamaOnnx,
            2 => Self::Hybrid,
            3 => Self::PatchMatch,
            4 => Self::MangaLine,
            5 => Self::SpotFast,
            _ => Self::Auto,
        }
    }
}

/// Default config tuned for mobile latency & sharp artwork edges.
#[derive(Clone, Copy, Debug)]
pub struct InpaintConfig {
    pub half_patch: usize,
    pub pm_iterations: usize,
    pub poisson_iterations: usize,
    pub feather_px: usize,
    pub gradient_weight: f32,
    pub mode: RemoveMode,
    pub quality: u8, // 0 = fast preview, 1 = balanced, 2 = max quality
}

impl Default for InpaintConfig {
    fn default() -> Self {
        Self {
            half_patch: 3,
            pm_iterations: 4,
            poisson_iterations: 28,
            feather_px: 4,
            gradient_weight: 0.45,
            mode: RemoveMode::Auto,
            quality: 1,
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

/// Structure-aware patch distance combining RGB SSD with gradient-magnitude SSD
/// strictly over pixels already marked known (`!remaining[tp]`).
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
struct MatchOffset {
    sx: isize,
    sy: isize,
    valid: bool,
}

#[derive(Clone, Copy, Debug)]
struct SynthesisTuning {
    max_accept_err: f32,
    max_donors: usize,
    refine_steps: usize,
    donor_weight: f32,
    manga_directional: bool,
    max_color_jump: f32,
}

impl Default for SynthesisTuning {
    fn default() -> Self {
        Self {
            max_accept_err: 0.07,
            max_donors: 128,
            refine_steps: 0,
            donor_weight: 0.90,
            manga_directional: false,
            max_color_jump: 0.58,
        }
    }
}

fn scan_line_endpoint(
    known: &[f32],
    remaining: &[bool],
    excluded: &[bool],
    w: usize,
    h: usize,
    x: isize,
    y: isize,
    dx: isize,
    dy: isize,
    max_scan: usize,
) -> Option<(f32, [f32; 4])> {
    let wi = w as isize;
    let hi = h as isize;
    let mut cx = x;
    let mut cy = y;
    for step in 1..=max_scan as isize {
        cx += dx;
        cy += dy;
        if cx < 0 || cy < 0 || cx >= wi || cy >= hi {
            return None;
        }
        let ni = (cy * wi + cx) as usize;
        if remaining[ni] || excluded[ni] {
            continue;
        }
        let p = ni * 4;
        let a = known[p + 3];
        if a <= 0.05 {
            continue;
        }
        return Some((step as f32, [known[p], known[p + 1], known[p + 2], a]));
    }
    None
}

/// Directional interpolation for manga/line art: find opposite known boundary pixels along
/// horizontal, vertical and diagonal axes. Only axes where both endpoints agree in color are
/// used, so ink lines bridge cleanly instead of averaging black and white into grey blur.
fn directional_line_base(
    known: &[f32],
    remaining: &[bool],
    excluded: &[bool],
    w: usize,
    h: usize,
    x: isize,
    y: isize,
    max_scan: usize,
) -> Option<[f32; 4]> {
    let axes: [((isize, isize), (isize, isize)); 4] = [
        ((1, 0), (-1, 0)),
        ((0, 1), (0, -1)),
        ((1, 1), (-1, -1)),
        ((1, -1), (-1, 1)),
    ];
    let mut best: Option<(f32, [f32; 4])> = None;
    for (da, db) in axes {
        let Some((dist_a, ca)) =
            scan_line_endpoint(known, remaining, excluded, w, h, x, y, da.0, da.1, max_scan)
        else {
            continue;
        };
        let Some((dist_b, cb)) =
            scan_line_endpoint(known, remaining, excluded, w, h, x, y, db.0, db.1, max_scan)
        else {
            continue;
        };
        let dr = ca[0] - cb[0];
        let dg = ca[1] - cb[1];
        let dbb = ca[2] - cb[2];
        let diff_sq = dr * dr + dg * dg + dbb * dbb;
        if diff_sq > 0.035 {
            continue;
        }
        let sum = (dist_a + dist_b).max(1.0);
        let wa = dist_b / sum;
        let wb = dist_a / sum;
        let color = [
            ca[0] * wa + cb[0] * wb,
            ca[1] * wa + cb[1] * wb,
            ca[2] * wa + cb[2] * wb,
            ca[3] * wa + cb[3] * wb,
        ];
        let score = diff_sq * 8.0 + sum * 0.0015;
        if best.map_or(true, |(best_score, _)| score < best_score) {
            best = Some((score, color));
        }
    }
    best.map(|(_, color)| color)
}

/// Fast bounded harmonic fill for dust/small blemishes. Uses Gauss-Seidel with mild SOR so
/// gradients across the hole stay smooth and aligned with the surrounding pixels.
fn fast_spot_fill(img: &mut ImageRgba, hole: &[bool], excluded: &[bool]) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    if w < 3 || h < 3 || hole.len() != n || excluded.len() != n {
        return;
    }
    seed_holes_from_nearest(img, hole, excluded);
    let mut hole_idx: Vec<usize> = Vec::new();
    let (mut min_x, mut max_x, mut min_y, mut max_y) = (w, 0usize, h, 0usize);
    for i in 0..n {
        if hole[i] && !excluded[i] {
            let x = i % w;
            let y = i / w;
            if x < min_x { min_x = x; }
            if x > max_x { max_x = x; }
            if y < min_y { min_y = y; }
            if y > max_y { max_y = y; }
            hole_idx.push(i);
        }
    }
    if hole_idx.is_empty() {
        return;
    }
    let span = (max_x - min_x + 1).max(max_y - min_y + 1);
    let iterations = (span * 2).clamp(24, 160);
    let omega = 1.55f32;
    let dirs: [(isize, isize, f32); 8] = [
        (1, 0, 1.0), (-1, 0, 1.0), (0, 1, 1.0), (0, -1, 1.0),
        (1, 1, 0.5), (-1, 1, 0.5), (1, -1, 0.5), (-1, -1, 0.5),
    ];
    let wi = w as isize;
    let hi = h as isize;
    for _ in 0..iterations {
        let mut max_change = 0.0f32;
        for &idx in &hole_idx {
            let x = (idx % w) as isize;
            let y = (idx / w) as isize;
            let mut sr = 0.0f32;
            let mut sg = 0.0f32;
            let mut sb = 0.0f32;
            let mut sa = 0.0f32;
            let mut sw = 0.0f32;
            for &(dx, dy, base_w) in &dirs {
                let nx = x + dx;
                let ny = y + dy;
                if nx < 0 || ny < 0 || nx >= wi || ny >= hi {
                    continue;
                }
                let ni = (ny * wi + nx) as usize;
                if excluded[ni] {
                    continue;
                }
                let np = ni * 4;
                let a = img.data[np + 3];
                if a <= 0.05 {
                    continue;
                }
                let wt = base_w / ((dx * dx + dy * dy) as f32);
                sr += img.data[np] * wt;
                sg += img.data[np + 1] * wt;
                sb += img.data[np + 2] * wt;
                sa += a * wt;
                sw += wt;
            }
            if sw <= 1e-6 {
                continue;
            }
            let p = idx * 4;
            let nr = (sr / sw).clamp(0.0, 1.0);
            let ng = (sg / sw).clamp(0.0, 1.0);
            let nb = (sb / sw).clamp(0.0, 1.0);
            let na = (sa / sw).clamp(0.0, 1.0);
            let next_r = (img.data[p] + omega * (nr - img.data[p])).clamp(0.0, 1.0);
            let next_g = (img.data[p + 1] + omega * (ng - img.data[p + 1])).clamp(0.0, 1.0);
            let next_b = (img.data[p + 2] + omega * (nb - img.data[p + 2])).clamp(0.0, 1.0);
            let next_a = na.max(img.data[p + 3].min(1.0));
            let change = (next_r - img.data[p]).abs()
                + (next_g - img.data[p + 1]).abs()
                + (next_b - img.data[p + 2]).abs();
            if change > max_change {
                max_change = change;
            }
            img.data[p] = next_r;
            img.data[p + 1] = next_g;
            img.data[p + 2] = next_b;
            img.data[p + 3] = next_a;
        }
        if max_change < 0.0015 {
            break;
        }
    }
}

/// Zero-speckle onion-peel exemplar synthesis.
///
/// Fills the hole ring-by-ring from the real exterior boundary inward:
/// - Each pixel first gets a smooth harmonic average of already-known neighbors, gently blended
///   with the local neural structural prior (eliminating interior random-pick confetti completely).
/// - Then searches clean untouched exterior donor patches using neighbor propagation + evenly
///   strided candidate sampling (never random pixel teleportation).
/// - Only mixes a donor texture sample when its boundary patch SSD error is tightly matched,
///   so smooth skies/gradients stay silky clean while real textures transfer coherently.
fn run_onion_peel_synthesis(
    img: &mut ImageRgba,
    hole: &[bool],
    excluded: &[bool],
    neural_prior: Option<&[f32]>,
    neural_confidence: f32,
    half_patch: usize,
    grad_weight: f32,
    tuning: SynthesisTuning,
) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    let hp = half_patch.clamp(2, 4) as isize;
    if w <= (hp as usize) * 2 + 1 || h <= (hp as usize) * 2 + 1 {
        return;
    }

    let invalid_donor: Vec<bool> = (0..n)
        .map(|i| hole[i] || excluded[i] || img.data[i * 4 + 3] <= 0.05)
        .collect();

    // Collect ONLY clean interior donor patch centers whose full window is valid untouched art.
    let mut clean_donors: Vec<(isize, isize)> = Vec::new();
    for y in (hp as usize)..(h - hp as usize) {
        for x in (hp as usize)..(w - hp as usize) {
            let mut ok = true;
            'win: for dy in -hp..=hp {
                let row = ((y as isize + dy) as usize) * w;
                for dx in -hp..=hp {
                    let cx = (x as isize + dx) as usize;
                    if invalid_donor[row + cx] {
                        ok = false;
                        break 'win;
                    }
                }
            }
            if ok {
                clean_donors.push((x as isize, y as isize));
            }
        }
    }

    // Build deterministic strided sample list (<= 48 candidates) covering the whole ROI evenly.
    let mut sampled_donors: Vec<(isize, isize)> = Vec::new();
    if !clean_donors.is_empty() {
        let max_samples = tuning.max_donors.max(1);
        let stride = (clean_donors.len() / max_samples).max(1);
        for (idx, &pt) in clean_donors.iter().enumerate() {
            if idx % stride == 0 {
                sampled_donors.push(pt);
                if sampled_donors.len() >= max_samples {
                    break;
                }
            }
        }
    }

    // BFS onion-peel ring order from real exterior inward.
    let mut remaining: Vec<bool> = hole.to_vec();
    let mut ring_dist = vec![u32::MAX; n];
    let mut queue = std::collections::VecDeque::new();
    for i in 0..n {
        if !hole[i] && !excluded[i] && img.data[i * 4 + 3] > 0.05 {
            ring_dist[i] = 0;
            queue.push_back(i);
        }
    }
    if queue.is_empty() {
        return;
    }

    let dirs4: [(isize, isize); 4] = [(-1, 0), (1, 0), (0, -1), (0, 1)];
    let mut max_ring = 0u32;
    while let Some(cur) = queue.pop_front() {
        let cx = (cur % w) as isize;
        let cy = (cur / w) as isize;
        let nd = ring_dist[cur] + 1;
        for &(dx, dy) in &dirs4 {
            let nx = cx + dx;
            let ny = cy + dy;
            if nx < 0 || ny < 0 || nx >= w as isize || ny >= h as isize {
                continue;
            }
            let ni = (ny as usize) * w + (nx as usize);
            if ring_dist[ni] != u32::MAX || !hole[ni] {
                continue;
            }
            ring_dist[ni] = nd;
            if nd > max_ring {
                max_ring = nd;
            }
            queue.push_back(ni);
        }
    }

    let mut rings: Vec<Vec<usize>> = vec![Vec::new(); max_ring as usize];
    for i in 0..n {
        let d = ring_dist[i];
        if hole[i] && d >= 1 && d <= max_ring {
            rings[(d - 1) as usize].push(i);
        }
    }

    let mut matches = vec![MatchOffset { sx: 0, sy: 0, valid: false }; n];
    let w_i = w as isize;
    let h_i = h as isize;
    // Per-mode accept threshold. Hybrid stays conservative to avoid seams; Manga/line art
    // allows sharper donor patches, and PatchMatch allows texture-rich patches.
    let max_accept_err = tuning.max_accept_err;
    let neural_mix = if neural_prior.is_some() {
        // Keep the learned prior conservative: on flat paper / speech bubbles it can
        // hallucinate a grey halo from text edges. Let coherent boundary + donor
        // reconstruction dominate, while retaining a small structural hint for art.
        (0.08 + 0.12 * neural_confidence).clamp(0.08, 0.20)
    } else {
        0.0
    };
    let dirs8: [(isize, isize); 8] = [
        (-1, 0), (1, 0), (0, -1), (0, 1),
        (-1, -1), (1, -1), (-1, 1), (1, 1),
    ];

    for ring in &rings {
        if ring.is_empty() {
            continue;
        }
        // Snapshot current known state so all pixels in the same ring see consistent neighbors.
        let known_snap = img.data.clone();
        let known_grad = compute_grad_field(img);
        let mut updates: Vec<(usize, [f32; 4], MatchOffset)> = Vec::with_capacity(ring.len());

        for &idx in ring {
            let x = (idx % w) as isize;
            let y = (idx / w) as isize;

            // 1. Weighted harmonic average from already-filled neighbors (5x5)
            let mut sr = 0.0f32;
            let mut sg = 0.0f32;
            let mut sb = 0.0f32;
            let mut sa = 0.0f32;
            let mut sw = 0.0f32;
            for dy in -2..=2isize {
                let ny = y + dy;
                if ny < 0 || ny >= h_i {
                    continue;
                }
                for dx in -2..=2isize {
                    let nx = x + dx;
                    if nx < 0 || nx >= w_i {
                        continue;
                    }
                    let ni = (ny * w_i + nx) as usize;
                    if remaining[ni] || excluded[ni] {
                        continue;
                    }
                    let np = ni * 4;
                    let a = known_snap[np + 3];
                    if a <= 0.05 {
                        continue;
                    }
                    let wt = 1.0 / (1.0 + (dx * dx + dy * dy) as f32 * 0.65);
                    sr += known_snap[np] * wt;
                    sg += known_snap[np + 1] * wt;
                    sb += known_snap[np + 2] * wt;
                    sa += a * wt;
                    sw += wt;
                }
            }

            let dp = idx * 4;
            let mut base_rgb = if sw > 1e-5 {
                [sr / sw, sg / sw, sb / sw]
            } else {
                [known_snap[dp], known_snap[dp + 1], known_snap[dp + 2]]
            };
            let mut base_a = if sw > 1e-5 { (sa / sw).max(0.0) } else { known_snap[dp + 3].max(1.0) };

            if tuning.manga_directional {
                if let Some(dir_rgba) = directional_line_base(
                    &known_snap,
                    &remaining,
                    excluded,
                    w,
                    h,
                    x,
                    y,
                    64,
                ) {
                    base_rgb = [dir_rgba[0], dir_rgba[1], dir_rgba[2]];
                    base_a = dir_rgba[3];
                }
            }

            if let Some(np) = neural_prior {
                for c in 0..3 {
                    base_rgb[c] = base_rgb[c] * (1.0 - neural_mix) + np[dp + c] * neural_mix;
                }
            }

            // 2. Coherent donor patch match strictly against already-filled neighbors
            let mut best_sx = 0isize;
            let mut best_sy = 0isize;
            let mut best_err = f32::MAX;

            if !sampled_donors.is_empty() {
                // Propagate matches from already-resolved adjacent pixels first (preserves continuity!)
                for &(ox, oy) in &dirs8 {
                    let nx = x + ox;
                    let ny = y + oy;
                    if nx < 0 || ny < 0 || nx >= w_i || ny >= h_i {
                        continue;
                    }
                    let ni = (ny * w_i + nx) as usize;
                    let m = matches[ni];
                    if !m.valid {
                        continue;
                    }
                    let csx = m.sx - ox;
                    let csy = m.sy - oy;
                    let e = patch_ssd(
                        img,
                        &known_grad,
                        &invalid_donor,
                        &remaining,
                        x,
                        y,
                        csx,
                        csy,
                        hp,
                        grad_weight,
                    );
                    if e < best_err {
                        best_err = e;
                        best_sx = csx;
                        best_sy = csy;
                    }
                }

                // Evaluate strided real donor candidates (no random pixel teleportation)
                for &(csx, csy) in &sampled_donors {
                    let e = patch_ssd(
                        img,
                        &known_grad,
                        &invalid_donor,
                        &remaining,
                        x,
                        y,
                        csx,
                        csy,
                        hp,
                        grad_weight,
                    );
                    if e < best_err {
                        best_err = e;
                        best_sx = csx;
                        best_sy = csy;
                    }
                }
            }

            // Local PatchMatch refinement around the best offset (aligns lines and patterns).
            if tuning.refine_steps > 0 && best_err < f32::MAX && !sampled_donors.is_empty() {
                for _ in 0..tuning.refine_steps {
                    let mut step_sx = best_sx;
                    let mut step_sy = best_sy;
                    let mut step_err = best_err;
                    for &(ox, oy) in &dirs8 {
                        let csx = best_sx + ox;
                        let csy = best_sy + oy;
                        let e = patch_ssd(
                            img,
                            &known_grad,
                            &invalid_donor,
                            &remaining,
                            x,
                            y,
                            csx,
                            csy,
                            hp,
                            grad_weight,
                        );
                        if e < step_err {
                            step_err = e;
                            step_sx = csx;
                            step_sy = csy;
                        }
                    }
                    if step_err + 1e-7 < best_err {
                        best_err = step_err;
                        best_sx = step_sx;
                        best_sy = step_sy;
                    } else {
                        break;
                    }
                }
            }

            let mut out_rgb = base_rgb;
            let mut match_out = MatchOffset { sx: 0, sy: 0, valid: false };
            if best_err < max_accept_err {
                let si = img.idx(best_sx as usize, best_sy as usize);
                let quality = (1.0 - best_err / max_accept_err).clamp(0.0, 1.0);
                // Smoothly reject isolated color spikes that diverge far from the local base
                let dr = known_snap[si] - base_rgb[0];
                let dg = known_snap[si + 1] - base_rgb[1];
                let db = known_snap[si + 2] - base_rgb[2];
                let color_jump = (dr * dr + dg * dg + db * db).sqrt();
                if color_jump < tuning.max_color_jump {
                    // Manga/PatchMatch trust accepted donor patches much more strongly so
                    // repeated textures and crisp ink lines do not fade toward a harmonic average.
                    let w_donor = if tuning.refine_steps > 0 {
                        tuning.donor_weight * (0.95 + 0.05 * quality)
                    } else {
                        tuning.donor_weight * quality
                    };
                    out_rgb[0] = clamp01(base_rgb[0] * (1.0 - w_donor) + known_snap[si] * w_donor);
                    out_rgb[1] = clamp01(base_rgb[1] * (1.0 - w_donor) + known_snap[si + 1] * w_donor);
                    out_rgb[2] = clamp01(base_rgb[2] * (1.0 - w_donor) + known_snap[si + 2] * w_donor);
                    match_out = MatchOffset { sx: best_sx, sy: best_sy, valid: true };
                }
            }

            updates.push((idx, [out_rgb[0], out_rgb[1], out_rgb[2], base_a], match_out));
        }

        for (idx, rgba, m) in updates {
            let p = idx * 4;
            img.data[p] = rgba[0];
            img.data[p + 1] = rgba[1];
            img.data[p + 2] = rgba[2];
            img.data[p + 3] = rgba[3];
            remaining[idx] = false;
            matches[idx] = m;
        }
    }
}

/// Removes any remaining isolated 1-pixel outlier speckle strictly inside the hole
/// by clamping each channel gently toward its 3x3 median neighborhood.
fn despeckle_hole_3x3(img: &mut ImageRgba, hole: &[bool]) {
    let w = img.width;
    let h = img.height;
    if w < 3 || h < 3 {
        return;
    }
    let src = img.data.clone();
    let mut vals = [0.0f32; 9];
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let idx = y * w + x;
            if !hole[idx] {
                continue;
            }
            let p = idx * 4;
            for ch in 0..3 {
                let mut k = 0usize;
                for dy in -1..=1isize {
                    let row = ((y as isize + dy) as usize) * w;
                    for dx in -1..=1isize {
                        let nx = (x as isize + dx) as usize;
                        vals[k] = src[(row + nx) * 4 + ch];
                        k += 1;
                    }
                }
                vals.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
                let med = vals[4];
                let cur = src[p + ch];
                // Catch smaller isolated jumps left by Poisson blending as well as
                // obvious salt-and-pepper noise. Keep the correction conservative:
                // a pixel is changed only when it is a clear outlier from its 3x3
                // neighborhood, and the median is blended rather than hard-replaced.
                if hole[idx] && (cur - med).abs() > 0.085 {
                    img.data[p + ch] = clamp01(med * 0.82 + cur * 0.18);
                }
            }
        }
    }
}

/// Harmonizes mean RGB inside the reconstructed hole toward the surrounding unmasked collar.
fn harmonize_local_color(img: &mut ImageRgba, hole: &[bool], excluded: &[bool]) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    if w < 3 || h < 3 || hole.len() != n || excluded.len() != n {
        return;
    }

    // Estimate a robust color correction only from the actual inpaint boundary.
    // Comparing the mean of the entire hole with the entire ROI is unsafe: large
    // regions of unrelated scenery can shift a clean white/flat reconstruction.
    let mut boundary_delta: [Vec<f32>; 3] = [Vec::new(), Vec::new(), Vec::new()];
    let mut distance = vec![u16::MAX; n];
    let mut queue = std::collections::VecDeque::new();

    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let i = y * w + x;
            if !hole[i] || excluded[i] {
                continue;
            }
            let neighbors = [i - 1, i + 1, i - w, i + w];
            let mut sums = [0.0f32; 3];
            let mut count = 0.0f32;
            for ni in neighbors {
                if hole[ni] || excluded[ni] || img.data[ni * 4 + 3] <= 0.05 {
                    continue;
                }
                let p = ni * 4;
                for ch in 0..3 {
                    sums[ch] += img.data[p + ch];
                }
                count += 1.0;
            }
            if count > 0.0 {
                let p = i * 4;
                for ch in 0..3 {
                    // Clip outliers caused by real edges/textures before robust median.
                    boundary_delta[ch].push(((sums[ch] / count) - img.data[p + ch]).clamp(-0.12, 0.12));
                }
                distance[i] = 0;
                queue.push_back(i);
            }
        }
    }

    if queue.is_empty() {
        return;
    }

    // Median is much less sensitive to a dark letter edge or a single high-contrast
    // texture sample than a global average.
    let mut correction = [0.0f32; 3];
    for ch in 0..3 {
        let values = &mut boundary_delta[ch];
        if values.is_empty() {
            return;
        }
        values.sort_by(|a, b| a.total_cmp(b));
        correction[ch] = values[values.len() / 2].clamp(-0.08, 0.08);
    }

    // Propagate distance inward and fade the correction over a narrow collar.
    // The center of a large reconstruction is left to the inpainting algorithm.
    const COLLAR_PX: u16 = 8;
    while let Some(i) = queue.pop_front() {
        let d = distance[i];
        if d >= COLLAR_PX {
            continue;
        }
        let x = i % w;
        let y = i / w;
        let neighbors = [
            if x > 0 { Some(i - 1) } else { None },
            if x + 1 < w { Some(i + 1) } else { None },
            if y > 0 { Some(i - w) } else { None },
            if y + 1 < h { Some(i + w) } else { None },
        ];
        for ni in neighbors.into_iter().flatten() {
            if hole[ni] && !excluded[ni] && distance[ni] == u16::MAX {
                distance[ni] = d.saturating_add(1);
                queue.push_back(ni);
            }
        }
    }

    for i in 0..n {
        let d = distance[i];
        if d == u16::MAX || d >= COLLAR_PX || excluded[i] {
            continue;
        }
        let fade = 1.0 - (d as f32 / COLLAR_PX as f32);
        let p = i * 4;
        for ch in 0..3 {
            img.data[p + ch] = clamp01(img.data[p + ch] + correction[ch] * fade);
        }
    }
}

/// Stable iterative Jacobi Poisson seamless blend with precomputed guidance Laplacian.
/// Exterior untouched pixels stay strictly pinned as Dirichlet boundary conditions so the
/// removed object NEVER leaks back into the hole collar and no ringing/speckles can amplify.
fn run_poisson_seamless_blend(
    img: &mut ImageRgba,
    hole_mask: &[bool],
    excluded: &[bool],
    iterations: usize,
    guidance_strength: f32,
    guidance_clamp: f32,
) {
    let w = img.width;
    let h = img.height;
    let n = w * h;
    if w < 3 || h < 3 || iterations == 0 {
        return;
    }

    // Precompute damped guidance Laplacian ONCE from the clean synthesized image
    let mut div_g = vec![0.0f32; n * 3];
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let p = y * w + x;
            if !hole_mask[p] || excluded[p] {
                continue;
            }
            let ci = p * 4;
            let li = (p - 1) * 4;
            let ri = (p + 1) * 4;
            let ti = (p - w) * 4;
            let bi = (p + w) * 4;
            let gi = p * 3;
            for ch in 0..3 {
                let lap = 4.0 * img.data[ci + ch]
                    - (img.data[li + ch] + img.data[ri + ch] + img.data[ti + ch] + img.data[bi + ch]);
                // Dampen strong synthetic Laplacian for Hybrid/Spot, while keeping nearly
                // full donor texture/lines for Manga and PatchMatch.
                div_g[gi + ch] = (lap * guidance_strength).clamp(-guidance_clamp, guidance_clamp);
            }
        }
    }

    let mut next = img.data.clone();
    for _ in 0..iterations {
        for y in 1..(h - 1) {
            for x in 1..(w - 1) {
                let p = y * w + x;
                if !hole_mask[p] || excluded[p] {
                    continue;
                }
                let ci = p * 4;
                let li = (p - 1) * 4;
                let ri = (p + 1) * 4;
                let ti = (p - w) * 4;
                let bi = (p + w) * 4;
                let gi = p * 3;
                for ch in 0..3 {
                    let bound = img.data[li + ch] + img.data[ri + ch] + img.data[ti + ch] + img.data[bi + ch];
                    next[ci + ch] = clamp01(0.25 * (bound + div_g[gi + ch]));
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
/// 3. Built-in self-supervised local neural network (`local_ai`) + zero-speckle onion-peel
///    coherence synthesis + precomputed-guidance Poisson seamless blending.
/// Lightweight ROI classifier distinguishing manga line art, halftone screentones, and small spots.
fn classify_roi(img: &ImageRgba, hole_mask: &[bool], excluded_donor: &[bool]) -> RemoveMode {
    let w = img.width;
    let h = img.height;
    let mut hole_px = 0usize;
    let mut ring = 0usize;
    let mut low_chroma = 0usize;
    let mut edges = 0usize;
    let mut alt_signs = 0usize;
    let mut prev_dx = 0.0f32;

    if w >= 5 && h >= 5 {
        for y in 2..(h - 2) {
            let row = y * w;
            for x in 2..(w - 2) {
                let i = row + x;
                if hole_mask[i] {
                    hole_px += 1;
                    continue;
                }
                if excluded_donor[i] || img.data[i * 4 + 3] <= 0.06 {
                    continue;
                }
                let p = i * 4;
                let r = img.data[p];
                let g = img.data[p + 1];
                let b = img.data[p + 2];
                let max_c = r.max(g).max(b);
                let min_c = r.min(g).min(b);
                if max_c - min_c <= 0.07 {
                    low_chroma += 1;
                }
                let il = (i - 1) * 4;
                let ir = (i + 1) * 4;
                let it = (i - w) * 4;
                let ib = (i + w) * 4;
                let dx = luma(img.data[ir], img.data[ir + 1], img.data[ir + 2])
                    - luma(img.data[il], img.data[il + 1], img.data[il + 2]);
                let dy = luma(img.data[ib], img.data[ib + 1], img.data[ib + 2])
                    - luma(img.data[it], img.data[it + 1], img.data[it + 2]);
                if (dx * dx + dy * dy).sqrt() > 0.13 {
                    edges += 1;
                }
                if dx.abs() > 0.05 && prev_dx.abs() > 0.05 && dx * prev_dx < 0.0 {
                    alt_signs += 1;
                }
                prev_dx = dx;
                ring += 1;
            }
        }
    }
    if hole_px == 0 {
        hole_px = hole_mask.iter().filter(|&&m| m).count();
    }
    let safe_ring = ring.max(1) as f32;
    let low_ratio = (low_chroma as f32) / safe_ring;
    let edge_ratio = (edges as f32) / safe_ring;
    let alt_ratio = (alt_signs as f32) / safe_ring;
    let is_halftone = alt_ratio >= 0.14 && low_ratio >= 0.65;
    let is_manga = (low_ratio >= 0.78 && edge_ratio >= 0.04) || is_halftone;
    let is_spot = hole_px <= 1400 && (hole_px as f32) / ((w * h).max(1) as f32) < 0.06;

    if is_spot && !is_manga {
        RemoveMode::SpotFast
    } else if is_halftone {
        RemoveMode::PatchMatch
    } else if is_manga {
        RemoveMode::MangaLine
    } else {
        RemoveMode::Hybrid
    }
}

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

    const TINY_SPOT_MAX_PIXELS: usize = 160;
    let resolved_mode = match config.mode {
        RemoveMode::Auto => classify_roi(img, hole_mask, excluded_donor),
        other => other,
    };

    // Invoke an explicitly injected neural backend hook for Auto or AI modes even if classify_roi picked SpotFast.
    if matches!(config.mode, RemoveMode::Auto | RemoveMode::LamaOnnx | RemoveMode::Hybrid) {
        if let Some(backend) = optional_neural {
            if backend.is_available() && backend.run_inpaint(img, hole_mask, excluded_donor) {
                harmonize_local_color(img, hole_mask, excluded_donor);
                return backend.name();
            }
        }
    }

    if matches!(resolved_mode, RemoveMode::LamaOnnx | RemoveMode::Hybrid | RemoveMode::Auto) {
        if let Some(krm_tag) = model_pack::run_active_model_if_loaded(img, hole_mask, excluded_donor) {
            harmonize_local_color(img, hole_mask, excluded_donor);
            return krm_tag;
        }
    }

    let quality_poisson = match config.quality {
        0 => 14usize,
        2 => 40usize,
        _ => config.poisson_iterations,
    };

    // Cepat, Manga/Teks and PatchMatch copy whole patches of real artwork. No smoothing or
    // Poisson pass runs afterwards, because that is what smeared large fills into one colour.
    let exemplar_params = match resolved_mode {
        RemoveMode::SpotFast => Some(exemplar::ExemplarParams { half: 3, radius: 48, stride: 3 }),
        RemoveMode::MangaLine => Some(exemplar::ExemplarParams { half: 4, radius: 80, stride: 2 }),
        RemoveMode::PatchMatch => Some(exemplar::ExemplarParams { half: 4, radius: 128, stride: 2 }),
        _ => None,
    };
    // Dust-sized marks stay on the smooth harmonic path, which keeps gradients clean.
    let tiny_spot = resolved_mode == RemoveMode::SpotFast && hole_count <= TINY_SPOT_MAX_PIXELS;
    if let Some(params) = exemplar_params.filter(|_| !tiny_spot) {
        if exemplar::exemplar_fill(img, hole_mask, excluded_donor, params) {
            return match resolved_mode {
                RemoveMode::SpotFast => "AI Rust · Spot Cepat",
                RemoveMode::MangaLine => "AI Rust · Manga & Line Art",
                _ => "AI Rust · PatchMatch Tekstur",
            };
        }
    }

    // Tune synthesis + Poisson parameters per mode.
    const SPOT_FAST_MAX_PIXELS: usize = 2500;
    let (
        half_patch,
        grad_weight,
        poisson_iters,
        run_neural_prior,
        run_despeckle,
        guidance,
        guidance_clamp,
        tuning,
    ) = match resolved_mode {
            RemoveMode::SpotFast => (
                2usize,
                0.35f32,
                quality_poisson.min(14),
                false,
                true,
                0.35f32,
                0.12f32,
                SynthesisTuning {
                    max_accept_err: 0.07,
                    max_donors: 96,
                    refine_steps: 0,
                    donor_weight: 0.90,
                    manga_directional: false,
                    max_color_jump: 0.58,
                },
            ),
            RemoveMode::MangaLine => (
                2usize,
                0.90f32,
                quality_poisson.min(8),
                false,
                false,
                0.97f32,
                3.5f32,
                SynthesisTuning {
                    max_accept_err: 0.12,
                    max_donors: 160,
                    refine_steps: 1,
                    donor_weight: 0.98,
                    manga_directional: true,
                    max_color_jump: 1.5,
                },
            ),
            RemoveMode::PatchMatch => (
                config.half_patch.max(3),
                0.55f32,
                quality_poisson.min(10),
                false,
                false,
                0.985f32,
                4.0f32,
                SynthesisTuning {
                    max_accept_err: 0.10,
                    max_donors: 192,
                    refine_steps: 2,
                    donor_weight: 1.0,
                    manga_directional: true,
                    max_color_jump: 2.0,
                },
            ),
            _ => (
                config.half_patch,
                config.gradient_weight,
                quality_poisson,
                true,
                true,
                0.45f32,
                0.1575f32,
                SynthesisTuning::default(),
            ),
        };

    // Small, low-detail blemishes take the fast harmonic path (with gentle seam cleanup).
    if resolved_mode == RemoveMode::SpotFast && hole_count <= SPOT_FAST_MAX_PIXELS {
        fast_spot_fill(img, hole_mask, excluded_donor);
        harmonize_local_color(img, hole_mask, excluded_donor);
        run_poisson_seamless_blend(
            img,
            hole_mask,
            excluded_donor,
            quality_poisson.min(8),
            guidance,
            guidance_clamp,
        );
        if run_despeckle {
            despeckle_hole_3x3(img, hole_mask);
        }
        return "AI Rust · Spot Cepat";
    }

    // Stage A: Seed hole pixels from nearest real boundary donor (zero stale object bleed)
    seed_holes_from_nearest(img, hole_mask, excluded_donor);

    // Stage B: Built-in self-supervised local neural prior trained on unmasked ROI context
    let (neural_applied, neural_prior, neural_conf) = if run_neural_prior {
        let report = local_ai::fit_and_predict_neural_prior(img, hole_mask, excluded_donor);
        if report.applied {
            (true, Some(img.data.clone()), report.confidence)
        } else {
            (false, None, 0.0)
        }
    } else {
        (false, None, 0.0)
    };

    // Stage C: Zero-speckle onion-peel coherence synthesis
    run_onion_peel_synthesis(
        img,
        hole_mask,
        excluded_donor,
        neural_prior.as_deref(),
        neural_conf,
        half_patch,
        grad_weight,
        tuning,
    );

    // Stage D: Color harmonization + stable precomputed-guidance Poisson blend + optional despeckle
    harmonize_local_color(img, hole_mask, excluded_donor);
    run_poisson_seamless_blend(
        img,
        hole_mask,
        excluded_donor,
        poisson_iters,
        guidance,
        guidance_clamp,
    );
    if run_despeckle {
        despeckle_hole_3x3(img, hole_mask);
    }

    match resolved_mode {
        RemoveMode::SpotFast => "AI Rust · Spot Cepat",
        RemoveMode::MangaLine => "AI Rust · Manga & Line Art",
        RemoveMode::PatchMatch => "AI Rust · PatchMatch Tekstur",
        _ if neural_applied => "AI Rust · Neural+PatchMatch",
        _ => "AI Rust · PatchMatch & Poisson",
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
        if path.is_null() {
            return JNI_FALSE;
        }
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

    fn run_jni_inpaint(
        env: JNIEnv<'_>,
        pixels_arr: JIntArray<'_>,
        width: jint,
        height: jint,
        hole_arr: JByteArray<'_>,
        excluded_arr: JByteArray<'_>,
        feather_px: jint,
        mode_code: jint,
        quality_code: jint,
    ) -> jboolean {
        if width <= 0
            || height <= 0
            || pixels_arr.is_null()
            || hole_arr.is_null()
            || excluded_arr.is_null()
        {
            return JNI_FALSE;
        }
        let w = width as usize;
        let h = height as usize;
        let Some(n) = w.checked_mul(h) else {
            return JNI_FALSE;
        };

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
            mode: RemoveMode::from_code(mode_code),
            quality: quality_code.clamp(0, 2) as u8,
            ..InpaintConfig::default()
        };
        let tag = inpaint_roi(&mut img, &hole, &excluded, cfg, None);
        set_last_tag(tag);

        for i in 0..n {
            if !hole[i] {
                continue;
            }
            let p = i * 4;
            let a = (clamp01(img.data[p + 3]) * 255.0 + 0.5) as u32;
            let r = (clamp01(img.data[p]) * 255.0 + 0.5) as u32;
            let g = (clamp01(img.data[p + 1]) * 255.0 + 0.5) as u32;
            let b = (clamp01(img.data[p + 2]) * 255.0 + 0.5) as u32;
            argb[i] = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
        }

        if env.set_int_array_region(&pixels_arr, 0, &argb).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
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
        run_jni_inpaint(env, pixels_arr, width, height, hole_arr, excluded_arr, feather_px, 0, 1)
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_retouch_NativeRustRemoveEngine_nativeInpaintRoiEx<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
        pixels_arr: JIntArray<'local>,
        width: jint,
        height: jint,
        hole_arr: JByteArray<'local>,
        excluded_arr: JByteArray<'local>,
        feather_px: jint,
        mode_code: jint,
        quality_code: jint,
    ) -> jboolean {
        run_jni_inpaint(env, pixels_arr, width, height, hole_arr, excluded_arr, feather_px, mode_code, quality_code)
    }
}

// ---------------------------------------------------------------------------
// Host unit tests (`cargo test`)
// ---------------------------------------------------------------------------
#[cfg(test)]
mod tests {
    use super::*;

    /// A large hole across two flat colours and a dark line must stay crisp: every filled
    /// pixel is one of the real colours, never an average, and the line carries through.
    #[test]
    fn large_hole_is_filled_with_real_pixels_not_a_flat_smear() {
        let (w, h) = (160usize, 120usize);
        let colour = |x: usize| -> [f32; 3] {
            if (78..82).contains(&x) {
                [0.0, 0.0, 0.0]
            } else if x < 78 {
                [1.0, 1.0, 1.0]
            } else {
                [0.0, 0.0, 1.0]
            }
        };
        for mode in [RemoveMode::MangaLine, RemoveMode::PatchMatch, RemoveMode::SpotFast] {
            let mut img = ImageRgba::new(w, h, 1.0);
            let mut hole = vec![false; w * h];
            for y in 0..h {
                for x in 0..w {
                    let i = y * w + x;
                    hole[i] = (30..130).contains(&x) && (40..80).contains(&y);
                    let c = if hole[i] { [1.0, 0.0, 0.0] } else { colour(x) };
                    img.data[i * 4..i * 4 + 3].copy_from_slice(&c);
                }
            }
            let mut config = InpaintConfig::default();
            config.mode = mode;
            inpaint_roi(&mut img, &hole, &vec![false; w * h], config, None);
            let mut wrong = 0;
            for i in (0..w * h).filter(|&i| hole[i]) {
                let want = colour(i % w);
                if (0..3).any(|c| (img.data[i * 4 + c] - want[c]).abs() > 0.02) {
                    wrong += 1;
                }
            }
            assert!(wrong < 40, "{:?}: {} wrong pixels", mode, wrong);
        }
    }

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
    fn local_harmonization_only_corrects_boundary_collar() {
        let w = 48usize;
        let h = 48usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];
        // A 32x32 hole leaves its center farther than the 8px correction collar.
        for y in 8..40 {
            for x in 8..40 {
                let i = y * w + x;
                hole[i] = true;
                let p = i * 4;
                img.data[p] = 0.20;
                img.data[p + 1] = 0.20;
                img.data[p + 2] = 0.20;
            }
        }
        harmonize_local_color(&mut img, &hole, &excluded);
        let edge = (8 * w + 20) * 4;
        let center = (24 * w + 24) * 4;
        assert!(img.data[edge] > 0.20, "boundary collar was not corrected");
        assert!((img.data[center] - 0.20).abs() < 1e-5, "center should not be globally color-shifted");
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
        // Boundary harmonization may shift the backend color by up to 0.08,
        // but the neural result must remain visibly green-dominant.
        assert!((img.data[210 * 4 + 1] - 0.8).abs() < 0.10);
        assert!(img.data[210 * 4 + 1] > img.data[210 * 4]);
        assert!(img.data[210 * 4 + 1] > img.data[210 * 4 + 2]);
    }

    fn make_image_with_hole(w: usize, h: usize, grad: impl Fn(usize, usize) -> [f32; 3], hole_rect: (usize, usize, usize, usize), garbage: [f32; 3]) -> (ImageRgba, Vec<bool>, Vec<bool>) {
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];
        let (x0, y0, x1, y1) = hole_rect;
        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_hole = x >= x0 && x < x1 && y >= y0 && y < y1;
                let rgb = if in_hole { garbage } else { grad(x, y) };
                img.data[p] = rgb[0];
                img.data[p + 1] = rgb[1];
                img.data[p + 2] = rgb[2];
                hole[y * w + x] = in_hole;
            }
        }
        (img, hole, excluded)
    }

    #[test]
    fn spot_fast_fills_small_hole_smoothly_on_gradient() {
        let w = 64usize;
        let h = 64usize;
        let (mut img, hole, excluded) = make_image_with_hole(
            w, h,
            |x, y| [0.15 + 0.7 * x as f32 / (w - 1) as f32, 0.25 + 0.5 * y as f32 / (h - 1) as f32, 0.45],
            (28, 28, 36, 36),
            [1.0, 0.0, 0.0],
        );
        let cfg = InpaintConfig { mode: RemoveMode::SpotFast, quality: 1, ..InpaintConfig::default() };
        let tag = inpaint_roi(&mut img, &hole, &excluded, cfg, None);
        assert_eq!(tag, "AI Rust · Spot Cepat");
        let p = img.idx(32, 32);
        let expect_r = 0.15 + 0.7 * 32.0 / 63.0;
        let expect_g = 0.25 + 0.5 * 32.0 / 63.0;
        assert!((img.data[p] - expect_r).abs() < 0.04, "R was {}", img.data[p]);
        assert!((img.data[p + 1] - expect_g).abs() < 0.04, "G was {}", img.data[p + 1]);
        assert!((img.data[p + 2] - 0.45).abs() < 0.04, "B was {}", img.data[p + 2]);
        let mut max_diff = 0.0f32;
        for y in 28..36 {
            for x in 28..36 {
                let q = img.idx(x, y);
                if x + 1 < w {
                    let r = img.idx(x + 1, y);
                    for c in 0..3 {
                        max_diff = max_diff.max((img.data[q + c] - img.data[r + c]).abs());
                    }
                }
            }
        }
        assert!(max_diff < 0.06, "spot fill left a seam: {}", max_diff);
    }

    #[test]
    fn manga_line_bridges_ink_line_without_grey_blur() {
        let w = 96usize;
        let h = 96usize;
        let (mut img, hole, excluded) = make_image_with_hole(
            w, h,
            |_x, y| if (45..=51).contains(&y) { [0.04, 0.04, 0.05] } else { [0.97, 0.97, 0.97] },
            (40, 32, 57, 65),
            [0.9, 0.2, 0.2],
        );
        let cfg = InpaintConfig { mode: RemoveMode::MangaLine, quality: 2, ..InpaintConfig::default() };
        let tag = inpaint_roi(&mut img, &hole, &excluded, cfg, None);
        assert_eq!(tag, "AI Rust · Manga & Line Art");
        let line_px = img.idx(48, 48);
        let paper_px = img.idx(48, 36);
        let line_luma = luma(img.data[line_px], img.data[line_px + 1], img.data[line_px + 2]);
        let paper_luma = luma(img.data[paper_px], img.data[paper_px + 1], img.data[paper_px + 2]);
        assert!(line_luma < 0.35, "ink line was blurred out, luma={}", line_luma);
        assert!(paper_luma > 0.80, "paper was darkened, luma={}", paper_luma);
    }

    #[test]
    fn patch_match_preserves_repeating_texture_contrast() {
        let w = 96usize;
        let h = 64usize;
        let (mut img, hole, excluded) = make_image_with_hole(
            w, h,
            |x, _y| if (x / 4) % 2 == 0 { [0.12, 0.16, 0.22] } else { [0.86, 0.84, 0.78] },
            (36, 20, 60, 44),
            [0.5, 0.5, 0.5],
        );
        let cfg = InpaintConfig { mode: RemoveMode::PatchMatch, quality: 2, ..InpaintConfig::default() };
        let tag = inpaint_roi(&mut img, &hole, &excluded, cfg, None);
        assert_eq!(tag, "AI Rust · PatchMatch Tekstur");
        let mut min_l = 1.0f32;
        let mut max_l = 0.0f32;
        let mut error = 0.0f32;
        let mut count = 0.0f32;
        for y in 22..42 {
            for x in 38..58 {
                let p = img.idx(x, y);
                let l = luma(img.data[p], img.data[p + 1], img.data[p + 2]);
                min_l = min_l.min(l);
                max_l = max_l.max(l);
                let expected = if (x / 4) % 2 == 0 {
                    luma(0.12, 0.16, 0.22)
                } else {
                    luma(0.86, 0.84, 0.78)
                };
                error += (l - expected).abs();
                count += 1.0;
            }
        }
        assert!(max_l - min_l > 0.45, "texture contrast collapsed: {min_l}..{max_l}");
        let mean_err = error / count;
        assert!(mean_err < 0.12, "texture not aligned with pattern: mean err {mean_err}");
    }

    #[test]
    fn large_hole_on_gradient_has_zero_speckles() {
        let w = 80usize;
        let h = 80usize;
        let mut img = ImageRgba::new(w, h, 1.0);
        let mut hole = vec![false; w * h];
        let excluded = vec![false; w * h];

        for y in 0..h {
            for x in 0..w {
                let p = img.idx(x, y);
                let in_hole = (23..57).contains(&x) && (23..57).contains(&y);
                if in_hole {
                    // Bright high-contrast garbage object
                    img.data[p] = if (x + y) % 2 == 0 { 1.0 } else { 0.0 };
                    img.data[p + 1] = 0.0;
                    img.data[p + 2] = 0.1;
                    hole[y * w + x] = true;
                } else {
                    img.data[p] = 0.2 + 0.6 * (x as f32 / (w - 1) as f32);
                    img.data[p + 1] = 0.3 + 0.5 * (y as f32 / (h - 1) as f32);
                    img.data[p + 2] = 0.7;
                }
            }
        }

        let _tag = inpaint_roi(&mut img, &hole, &excluded, InpaintConfig::default(), None);

        // Verify zero salt-and-pepper speckles: adjacent pixels inside the hole vary smoothly
        let mut max_adj_diff = 0.0f32;
        for y in 25..55 {
            for x in 25..55 {
                let p = img.idx(x, y);
                let pr = img.idx(x + 1, y);
                let pd = img.idx(x, y + 1);
                for ch in 0..3 {
                    let dx = (img.data[p + ch] - img.data[pr + ch]).abs();
                    let dy = (img.data[p + ch] - img.data[pd + ch]).abs();
                    if dx > max_adj_diff { max_adj_diff = dx; }
                    if dy > max_adj_diff { max_adj_diff = dy; }
                }
            }
        }
        assert!(max_adj_diff < 0.09, "detected speckle jump: {}", max_adj_diff);

        // Center pixel must match underlying gradient (~0.5, ~0.55, 0.7)
        let cp = img.idx(40, 40);
        assert!((img.data[cp] - 0.5).abs() < 0.15, "R was {}", img.data[cp]);
        assert!((img.data[cp + 1] - 0.55).abs() < 0.15, "G was {}", img.data[cp + 1]);
        assert!((img.data[cp + 2] - 0.7).abs() < 0.12, "B was {}", img.data[cp + 2]);
    }
}
