# Brush Engine Audit & Migration Plan

## 1. Existing architecture (audit)

### Input
- `app/src/main/java/com/example/ui/components/CanvasViewport.kt` owns pointer gestures via Compose `pointerInput`.
- Already captures `PointerEvent.changes`, iterates `ch.historical` for fast motion (no dropped samples for brush/eraser/smudge).
- Pressure from `ch.pressure` with 1f fallback for finger/mouse.
- Timestamps are NOT explicitly threaded into the stroke pipeline (uses System.currentTimeMillis only for long-press). Pointer event time is not propagated to smoothing/prediction.
- Multitouch cancels the single-finger stroke correctly.

### Processing / smoothing
- `engine/brush/BrushStabilizer.kt` (Kotlin) + `native/kroma_core_rs/src/brush.rs` `advance_stabilizer` (Rust, JNI optional).
- Exponential smoothing + lazy-string deadzone + force fade. Strength configurable.
- No velocity-aware adaptive smoothing, no temporal filtering, no motion prediction yet.

### Geometry
- `engine/brush/StrokeGeometry.kt`: streaming centripetal Catmull-Rom resampler, distance-based stamps, pressure interpolation. Good coverage by `StrokeGeometryTest`.

### Rendering
- `engine/brush/BrushEngine.kt`: allocation-light Android Canvas tip renderer, 20+ style kinds, reusable `BrushContext`.
- `engine/brush/LiveInk.kt`: UI-thread active stroke overlay (paths + spline tail), reveal shader for eraser. Retained until HQ composite ready (no flicker).
- `engine/brush/StrokePreview.kt`: dirty-rect source blit.
- `engine/brush/BrushStrokeSession.kt`: working bitmap, stamps, commit. `sourceOwned` + `dispose()`.

### Compositing / history
- `KromaViewModel.beginBrushStroke` materializes transformed layers via `FreeTransformRenderer.materialize`, resets layer transform on commit. One stroke = one undo. Cancelled strokes do not enter history.
- Eraser uses PorterDuff DST_OUT (alpha). Layer-aware.

### Native (Rust)
- `native/kroma_core_rs`: brush stabilizer only. No input queue, smoothing beyond stabilizer, prediction, geometry, or rendering. JNI bridge in `jni_bridge/core.rs`.
- No wgpu / GPU rendering in the project. Rendering is Android Canvas (Skia) on CPU + layer bitmaps.

## 2. Gap vs master task

| Master-task requirement | Status | Gap |
|---|---|---|
| Raw pointer + historical samples | Done | timestamps not propagated |
| Coalesced events | Partial | Compose pointer events are already coalesced by platform; no custom queue/backpressure |
| Pointer ID tracking | Done | inside CanvasViewport |
| Pressure/tilt/orientation | Partial | pressure yes; tilt/orientation not captured |
| Adaptive smoothing (Google Ink) | Partial | fixed exponential; no velocity-aware adaptation |
| Motion prediction | Missing | no predictor exists -> added Phase 1 module |
| Stroke interpolation (Perfect Freehand) | Partial | Catmull-Rom present; no corner handling / variable width beyond pressure |
| GPU rendering (wgpu) | Missing | no GPU abstraction; would require new native crate + NDK toolchain |
| Incremental rendering | Done | LiveInk + dirty rect |
| Eraser alpha | Done | DST_OUT |
| Undo/redo one stroke | Done | |
| Transform-aware commit | Done | materialize + reset |

## 3. Phased migration plan

Phase 1 (Kotlin, no native) — DONE in this change
- Add `MotionPredictor` (velocity, acceleration, short-horizon prediction, correction, invalidation) with tests.
- Audit document.

Phase 2 (Kotlin, input hardening)
- Thread pointer event timestamps from CanvasViewport into `onStrokeStart/Move` (signature change) and into LiveInk/BrushStrokeSession.
- Add velocity-aware adaptive smoothing inside BrushStabilizer (keep fixed fallback).
- Add tilt/orientation capture where MotionEvent supports it (stylus).
- Backpressure: bounded ring buffer in CanvasViewport for pending move samples when UI is busy; never drop ACTION_DOWN/UP.

Phase 3 (Kotlin, geometry)
- Corner handling and adaptive spacing in StrokeGeometry.
- Pressure-aware width curve (already partial).

Phase 4 (Rust + JNI) — requires NDK toolchain in CI
- Port stabilizer (done) + add smoothing/prediction/geometry modules to `kroma_core_rs`.
- JNI bridge entries following NativeRustCore pattern (Kotlin fallback when .so missing).
- Tests in Rust (`cargo test`) in CI.

Phase 5 (GPU) — large, optional
- Evaluate wgpu on Android (wgpu-native) vs keeping Skia/Canvas. Given existing Canvas pipeline and test coverage, recommend NOT replacing; instead add optional GPU compositor only if benchmarks show CPU bottleneck. Requires device benchmark first.

Phase 6 (integration + verification)
- Wire prediction into LiveInk as temporary overlay only; correct on real sample; invalidate on end.
- Full test matrix from master task; device benchmarks; no FPS claims without measurement.

## 4. Rules honored
- No existing brush feature removed.
- No full canvas redraw per event (incremental retained).
- Prediction is isolated module; not wired to commit path, so results unaffected.
- Rust additions only in Phase 4, with Kotlin fallbacks.

## 5. Open items needing device/CI
- Rust toolchain not available in this VM; Phase 4 builds via CI only.
- No device/emulator for FPS/latency measurement.
- Tilt/orientation needs stylus hardware test.
