//! Unified native Rust core engine for KromaReverse.
//! Replaces legacy C++20 `app/src/main/cpp/kroma_native.cpp` and centralizes pure
//! compute engines (blending, color grading, studio filters, retouch geometry,
//! brush stabilizer, PSD binary/PackBits/DiffValidator, and TypeR-inspired script parsing).

pub mod adjust;
pub mod blend;
pub mod motion_predictor;
pub mod brush;
pub mod filters;
pub mod gif_encode;
pub mod inpaint_core;
pub mod psd_adjust;
pub mod psd_bin;
pub mod psd_doc;
pub mod psd_parse;
pub mod psd_preserve;
pub mod psd_text;
pub mod retouch;
pub mod shader_ops;
pub mod text_script;

#[cfg(target_os = "android")]
mod jni_bridge;

/// Returns the human-readable engine identifier surfaced in Android UI diagnostics.
pub fn engine_version() -> &'static str {
    "KromaCore Rust v1.0"
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_identifies_rust_core() {
        assert!(engine_version().contains("Rust"));
    }
}
