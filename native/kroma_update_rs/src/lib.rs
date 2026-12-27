//! Native Rust verification engine for the KromaReverse auto-update system.
//!
//! Responsibilities:
//! - Streaming SHA-256 hashing (APK file and byte buffers)
//! - Integrity verification (size + digest, constant-time comparison)
//! - JNI bridge to `com.example.update.NativeUpdateCore`
//!
//! Metadata parsing, download, and installation stay in Kotlin. C++ (`libkroma_update_jni.so`)
//! provides small container/storage helpers; it does not duplicate hashing.

pub mod integrity;
pub mod sha256;

#[cfg(target_os = "android")]
mod jni_bridge;

/// Human-readable engine identifier surfaced in update diagnostics.
pub fn engine_version() -> &'static str {
    "KromaUpdate Rust v1.0"
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn temp_file(contents: &[u8]) -> std::path::PathBuf {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        let path = std::env::temp_dir().join(format!(
            "kroma_update_rs_lib_test_{}_{}.bin",
            std::process::id(),
            nanos
        ));
        let mut file = std::fs::File::create(&path).expect("create temp file");
        file.write_all(contents).expect("write temp file");
        path
    }

    #[test]
    fn engine_version_identifies_update_engine() {
        assert!(engine_version().contains("Update"));
    }

    #[test]
    fn verify_file_detects_digest_mismatch() {
        let path = temp_file(b"original-apk-bytes");
        let wrong = "0".repeat(64);
        match integrity::verify_file(&path, &wrong, 0) {
            Err(integrity::UpdateError::HashMismatch { expected, actual }) => {
                assert_eq!(expected, wrong);
                assert_eq!(actual.len(), 64);
                assert_ne!(actual, wrong);
            }
            other => panic!("expected hash mismatch, got {other:?}"),
        }
        let _ = std::fs::remove_file(&path);
    }

    #[test]
    fn verify_file_detects_size_mismatch() {
        let path = temp_file(b"12345");
        let hex = integrity::sha256_file(&path).expect("hash");
        match integrity::verify_file(&path, &hex, 99) {
            Err(integrity::UpdateError::SizeMismatch { expected, actual }) => {
                assert_eq!(expected, 99);
                assert_eq!(actual, 5);
            }
            other => panic!("expected size mismatch, got {other:?}"),
        }
        assert!(integrity::verify_file(&path, &hex, 5).is_ok());
        let _ = std::fs::remove_file(&path);
    }
}
