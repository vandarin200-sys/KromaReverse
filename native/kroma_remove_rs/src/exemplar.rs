//! Exemplar (patch copy) inpainting for comics and flat art.
//!
//! The hole is filled from its boundary inward. Strong edges that run into the hole are filled
//! first (Criminisi priority), and every step copies a whole patch of real artwork, so flat
//! colours, line art and screentone stay sharp instead of being averaged together.

use crate::ImageRgba;
use std::collections::BinaryHeap;

#[derive(Clone, Copy)]
pub struct ExemplarParams {
    /// Patch radius (4 means 9x9 patches).
    pub half: usize,
    /// Search radius around the target; it widens automatically when no donor is inside.
    pub radius: usize,
    /// Coarse search step; the best hit is refined pixel by pixel.
    pub stride: usize,
}

const NO_SOURCE: u32 = u32::MAX;

struct State {
    w: usize,
    h: usize,
    half: isize,
    rgb: Vec<[i32; 3]>,
    alpha: Vec<f32>,
    known: Vec<bool>,
    hole: Vec<bool>,
    donor: Vec<bool>,
    confidence: Vec<f32>,
    source: Vec<u32>,
    version: Vec<u32>,
}

#[derive(PartialEq)]
struct Front {
    priority: f32,
    index: usize,
    version: u32,
}

impl Eq for Front {}

impl Ord for Front {
    fn cmp(&self, other: &Self) -> std::cmp::Ordering {
        self.priority
            .total_cmp(&other.priority)
            .then_with(|| other.index.cmp(&self.index))
    }
}

impl PartialOrd for Front {
    fn partial_cmp(&self, other: &Self) -> Option<std::cmp::Ordering> {
        Some(self.cmp(other))
    }
}

impl State {
    fn is_front(&self, i: usize) -> bool {
        if !self.hole[i] || self.known[i] {
            return false;
        }
        let (x, y) = (i % self.w, i / self.w);
        (x > 0 && self.known[i - 1])
            || (x + 1 < self.w && self.known[i + 1])
            || (y > 0 && self.known[i - self.w])
            || (y + 1 < self.h && self.known[i + self.w])
    }

    fn luma(&self, i: usize) -> f32 {
        let c = self.rgb[i];
        (c[0] * 54 + c[1] * 183 + c[2] * 19) as f32 / (256.0 * 255.0)
    }

    fn priority(&self, i: usize) -> (f32, f32) {
        let (w, h) = (self.w as isize, self.h as isize);
        let (px, py) = ((i % self.w) as isize, (i / self.w) as isize);
        let half = self.half;
        let mut conf = 0.0f32;
        let (mut best_mag, mut gx, mut gy) = (0.0f32, 0.0f32, 0.0f32);
        for y in (py - half).max(0)..=(py + half).min(h - 1) {
            for x in (px - half).max(0)..=(px + half).min(w - 1) {
                let q = (y * w + x) as usize;
                if !self.known[q] {
                    continue;
                }
                conf += self.confidence[q];
                if x > 0 && x + 1 < w && y > 0 && y + 1 < h {
                    let (l, r, t, b) = (q - 1, q + 1, q - self.w, q + self.w);
                    if self.known[l] && self.known[r] && self.known[t] && self.known[b] {
                        let dx = (self.luma(r) - self.luma(l)) * 0.5;
                        let dy = (self.luma(b) - self.luma(t)) * 0.5;
                        let mag = dx * dx + dy * dy;
                        if mag > best_mag {
                            best_mag = mag;
                            gx = dx;
                            gy = dy;
                        }
                    }
                }
            }
        }
        let area = ((2 * half + 1) * (2 * half + 1)) as f32;
        let confidence = conf / area;

        let unknown = |x: isize, y: isize| -> f32 {
            let cx = x.clamp(0, w - 1);
            let cy = y.clamp(0, h - 1);
            if self.known[(cy * w + cx) as usize] {
                0.0
            } else {
                1.0
            }
        };
        let nx = unknown(px + 1, py) - unknown(px - 1, py);
        let ny = unknown(px, py + 1) - unknown(px, py - 1);
        let len = (nx * nx + ny * ny).sqrt().max(1.0);
        // Isophote (gradient rotated by 90 degrees) against the fill front normal.
        let data = ((-gy * nx + gx * ny) / len).abs();
        (confidence * (data + 0.01), confidence)
    }

    /// Sum of squared differences against the known part of the target, or `None` once it
    /// cannot beat `limit`.
    fn cost(&self, target: &[(isize, [i32; 3])], center: usize, limit: i64) -> Option<i64> {
        let mut sum = 0i64;
        for &(offset, c) in target {
            let s = self.rgb[(center as isize + offset) as usize];
            let (dr, dg, db) = (s[0] - c[0], s[1] - c[1], s[2] - c[2]);
            sum += (dr * dr + dg * dg + db * db) as i64;
            if sum >= limit {
                return None;
            }
        }
        Some(sum)
    }

    fn consider(
        &self,
        target: &[(isize, [i32; 3])],
        p: usize,
        x: isize,
        y: isize,
        best: &mut (i64, usize),
    ) {
        if x < 0 || y < 0 || x >= self.w as isize || y >= self.h as isize {
            return;
        }
        let c = y as usize * self.w + x as usize;
        if !self.donor[c] {
            return;
        }
        // Mild preference for nearby donors, which keeps flat regions from jumping colour.
        let dx = x - (p % self.w) as isize;
        let dy = y - (p / self.w) as isize;
        let penalty = (((dx * dx + dy * dy) as f32).sqrt() * target.len() as f32 * 0.6) as i64;
        if penalty >= best.0 {
            return;
        }
        if let Some(ssd) = self.cost(target, c, best.0 - penalty) {
            *best = (ssd + penalty, c);
        }
    }

    fn search(&self, p: usize, params: ExemplarParams) -> Option<usize> {
        let (w, h) = (self.w as isize, self.h as isize);
        let (px, py) = ((p % self.w) as isize, (p / self.w) as isize);
        let half = self.half;
        let mut target = Vec::with_capacity(((2 * half + 1) * (2 * half + 1)) as usize);
        for dy in -half..=half {
            for dx in -half..=half {
                let (x, y) = (px + dx, py + dy);
                if x < 0 || y < 0 || x >= w || y >= h {
                    continue;
                }
                let q = (y * w + x) as usize;
                if self.known[q] {
                    target.push((dy * w + dx, self.rgb[q]));
                }
            }
        }

        let mut best = (i64::MAX, usize::MAX);
        // Continue the offsets already used by filled neighbours (coherence).
        for step in [1isize, half, 2 * half] {
            for (ox, oy) in [(-1, 0), (1, 0), (0, -1), (0, 1), (-1, -1), (1, 1), (-1, 1), (1, -1)] {
                let (x, y) = (px + ox * step, py + oy * step);
                if x < 0 || y < 0 || x >= w || y >= h {
                    continue;
                }
                let s = self.source[(y * w + x) as usize];
                if s != NO_SOURCE {
                    let s = s as usize;
                    self.consider(
                        &target,
                        p,
                        (s % self.w) as isize - ox * step,
                        (s / self.w) as isize - oy * step,
                        &mut best,
                    );
                }
            }
        }

        let stride = params.stride.max(1) as isize;
        let mut radius = params.radius as isize;
        loop {
            let mut y = (py - radius).max(0);
            while y <= (py + radius).min(h - 1) {
                let mut x = (px - radius).max(0);
                while x <= (px + radius).min(w - 1) {
                    self.consider(&target, p, x, y, &mut best);
                    x += stride;
                }
                y += stride;
            }
            if best.1 != usize::MAX || radius >= w.max(h) {
                break;
            }
            radius *= 2;
        }

        if best.1 == usize::MAX {
            // Donor areas thinner than the coarse step: scan everything once.
            for y in 0..h {
                for x in 0..w {
                    self.consider(&target, p, x, y, &mut best);
                }
            }
        }
        if best.1 == usize::MAX {
            return None;
        }

        let (cx, cy) = ((best.1 % self.w) as isize, (best.1 / self.w) as isize);
        for dy in -(stride - 1)..stride {
            for dx in -(stride - 1)..stride {
                self.consider(&target, p, cx + dx, cy + dy, &mut best);
            }
        }
        Some(best.1)
    }
}

fn donor_centers(w: usize, h: usize, half: usize, valid: &[bool]) -> Vec<bool> {
    let stride = w + 1;
    let mut bad = vec![0u32; stride * (h + 1)];
    for y in 0..h {
        let mut row = 0u32;
        for x in 0..w {
            row += u32::from(!valid[y * w + x]);
            bad[(y + 1) * stride + x + 1] = bad[y * stride + x + 1] + row;
        }
    }
    let mut out = vec![false; w * h];
    for y in half..h.saturating_sub(half) {
        for x in half..w.saturating_sub(half) {
            let (x0, y0, x1, y1) = (x - half, y - half, x + half + 1, y + half + 1);
            let count = bad[y1 * stride + x1] + bad[y0 * stride + x0]
                - bad[y0 * stride + x1]
                - bad[y1 * stride + x0];
            out[y * w + x] = count == 0;
        }
    }
    out
}

/// Fills `hole` in place. Returns `false` (image untouched) when there is no usable donor.
pub fn exemplar_fill(
    img: &mut ImageRgba,
    hole: &[bool],
    excluded: &[bool],
    params: ExemplarParams,
) -> bool {
    let (w, h) = (img.width, img.height);
    let n = w * h;
    if hole.len() != n || excluded.len() != n {
        return false;
    }
    let valid: Vec<bool> = (0..n)
        .map(|i| !hole[i] && !excluded[i] && img.data[i * 4 + 3] > 0.05)
        .collect();

    // Narrow donor strips (between panel borders, thin margins) need smaller patches.
    let mut half = params.half.max(1);
    let donor = loop {
        let donor = donor_centers(w, h, half, &valid);
        if donor.iter().any(|&d| d) {
            break donor;
        }
        if half == 1 {
            return false;
        }
        half -= 1;
    };

    let rgb = (0..n)
        .map(|i| {
            let p = i * 4;
            [0, 1, 2].map(|c| (img.data[p + c].clamp(0.0, 1.0) * 255.0).round() as i32)
        })
        .collect();
    let mut s = State {
        w,
        h,
        half: half as isize,
        rgb,
        alpha: (0..n).map(|i| img.data[i * 4 + 3]).collect(),
        confidence: valid.iter().map(|&v| if v { 1.0 } else { 0.0 }).collect(),
        known: valid,
        hole: hole.to_vec(),
        donor,
        source: vec![NO_SOURCE; n],
        version: vec![0; n],
    };

    let mut heap = BinaryHeap::new();
    for i in 0..n {
        if s.is_front(i) {
            heap.push(Front { priority: s.priority(i).0, index: i, version: 0 });
        }
    }

    let half_i = s.half;
    let (wi, hi) = (w as isize, h as isize);
    while let Some(front) = heap.pop() {
        let p = front.index;
        if front.version != s.version[p] || s.known[p] {
            continue;
        }
        let Some(src) = s.search(p, params) else { break };
        let confidence = s.priority(p).1;
        let (px, py) = ((p % w) as isize, (p / w) as isize);
        for dy in -half_i..=half_i {
            for dx in -half_i..=half_i {
                let (x, y) = (px + dx, py + dy);
                if x < 0 || y < 0 || x >= wi || y >= hi {
                    continue;
                }
                let q = (y * wi + x) as usize;
                if !s.hole[q] || s.known[q] {
                    continue;
                }
                let from = (src as isize + dy * wi + dx) as usize;
                s.rgb[q] = s.rgb[from];
                s.alpha[q] = s.alpha[from];
                s.confidence[q] = confidence;
                s.source[q] = from as u32;
                s.known[q] = true;
            }
        }
        let reach = 2 * half_i + 1;
        for y in (py - reach).max(0)..=(py + reach).min(hi - 1) {
            for x in (px - reach).max(0)..=(px + reach).min(wi - 1) {
                let q = (y * wi + x) as usize;
                if s.is_front(q) {
                    s.version[q] += 1;
                    heap.push(Front { priority: s.priority(q).0, index: q, version: s.version[q] });
                }
            }
        }
    }

    let mut complete = true;
    for i in 0..n {
        if !hole[i] {
            continue;
        }
        if !s.known[i] {
            complete = false;
            continue;
        }
        let p = i * 4;
        for c in 0..3 {
            img.data[p + c] = s.rgb[i][c] as f32 / 255.0;
        }
        img.data[p + 3] = s.alpha[i];
    }
    complete
}
