//! Short-horizon motion predictor (stateless core).
//!
//! Mirrors `com.example.engine.brush.MotionPredictor`. The Kotlin side keeps the
//! mutable state (history, EMA velocity/acceleration); this module only computes
//! the predicted point so the heavy math can run in Rust when the .so is loaded.
//! Prediction is preview-only and never committed.

pub const MAX_HORIZON_MS: i64 = 16;
pub const MIN_SAMPLES: usize = 3;
pub const MIN_SPEED_PER_MS: f32 = 1.0e-5;
pub const MAX_SPEED_PER_MS: f32 = 5.0;
pub const MAX_ACCEL: f32 = 0.5;
pub const CORRECTION_THRESHOLD: f32 = 0.05;

/// Returns `Some((px, py))` predicted `horizon_ms` ahead, or `None` when prediction
/// is not allowed (invalidated, not enough history, stationary, implausible speed).
pub fn predict(
    last_x: f32,
    last_y: f32,
    vx: f32,
    vy: f32,
    ax: f32,
    ay: f32,
    history_count: usize,
    invalidated: bool,
    horizon_ms: i64,
    max_horizon_ms: i64,
) -> Option<(f32, f32)> {
    if invalidated {
        return None;
    }
    if history_count < MIN_SAMPLES {
        return None;
    }
    let h = horizon_ms.clamp(0, max_horizon_ms.max(0)) as f32;
    if h <= 0.0 {
        return None;
    }
    let speed = vx.hypot(vy);
    if speed < MIN_SPEED_PER_MS {
        return None;
    }
    if speed > MAX_SPEED_PER_MS {
        return None;
    }
    let axc = ax.clamp(-MAX_ACCEL, MAX_ACCEL);
    let ayc = ay.clamp(-MAX_ACCEL, MAX_ACCEL);
    let px = last_x + vx * h + 0.5 * axc * h * h;
    let py = last_y + vy * h + 0.5 * ayc * h * h;
    Some((px, py))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn not_enough_history_returns_none() {
        assert!(predict(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 2, false, 16, 16).is_none());
    }

    #[test]
    fn invalidated_returns_none() {
        assert!(predict(0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 5, true, 16, 16).is_none());
    }

    #[test]
    fn stationary_returns_none() {
        assert!(predict(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 5, false, 16, 16).is_none());
    }

    #[test]
    fn predicts_forward() {
        let r = predict(0.0, 0.0, 0.1, 0.0, 0.0, 0.0, 3, false, 10, 16);
        assert!(r.is_some());
        let (px, _) = r.unwrap();
        assert!(px > 0.0);
    }

    #[test]
    fn horizon_clamped() {
        let a = predict(0.0, 0.0, 0.1, 0.0, 0.0, 0.0, 3, false, 100, 16).unwrap();
        let b = predict(0.0, 0.0, 0.1, 0.0, 0.0, 0.0, 3, false, 16, 16).unwrap();
        assert!((a.0 - b.0).abs() < 1e-6);
    }
}
