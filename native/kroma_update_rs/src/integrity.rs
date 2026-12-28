//! File integrity verification for downloaded update APKs.

use std::fmt;
use std::fs::File;
use std::io::Read;
use std::path::Path;

use crate::sha256::Sha256;

/// Hard cap for files passed to the hashing helpers (1 GiB). APKs are far smaller.
pub const MAX_HASH_FILE_BYTES: u64 = 1024 * 1024 * 1024;

/// Errors returned by the Rust update engine. They are converted to Java exceptions
/// in the JNI bridge so Kotlin never sees an abort or an undocumented crash.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum UpdateError {
    Io(String),
    InvalidHash,
    SizeMismatch { expected: u64, actual: u64 },
    HashMismatch { expected: String, actual: String },
}

impl fmt::Display for UpdateError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            UpdateError::Io(msg) => write!(f, "update io error: {msg}"),
            UpdateError::InvalidHash => write!(f, "invalid SHA-256 hex digest"),
            UpdateError::SizeMismatch { expected, actual } => write!(
                f,
                "file size mismatch: expected {expected} bytes, got {actual} bytes"
            ),
            UpdateError::HashMismatch { expected, actual } => write!(
                f,
                "SHA-256 mismatch: expected {expected}, got {actual}"
            ),
        }
    }
}

impl std::error::Error for UpdateError {}

pub fn is_valid_sha256_hex(value: &str) -> bool {
    value.len() == 64 && value.bytes().all(|b| b.is_ascii_hexdigit())
}

pub fn normalize_sha256_hex(value: &str) -> Result<String, UpdateError> {
    if !is_valid_sha256_hex(value) {
        return Err(UpdateError::InvalidHash);
    }
    Ok(value.to_ascii_lowercase())
}

fn stream_sha256(file: &mut File) -> Result<(String, u64), UpdateError> {
    let mut hasher = Sha256::new();
    let mut buffer = [0u8; 64 * 1024];
    let mut total: u64 = 0;
    loop {
        let read = file
            .read(&mut buffer)
            .map_err(|e| UpdateError::Io(format!("cannot read file: {e}")))?;
        if read == 0 {
            break;
        }
        total = total.saturating_add(read as u64);
        if total > MAX_HASH_FILE_BYTES {
            return Err(UpdateError::Io("file is too large to hash".to_string()));
        }
        hasher.update(&buffer[..read]);
    }
    Ok((hasher.finalize_hex(), total))
}

/// Computes the lowercase SHA-256 hex digest of a file using streaming reads.
pub fn sha256_file(path: &Path) -> Result<String, UpdateError> {
    let mut file = File::open(path)
        .map_err(|e| UpdateError::Io(format!("cannot open file: {e}")))?;
    let (hex, _) = stream_sha256(&mut file)?;
    Ok(hex)
}

/// Verifies a file against an expected SHA-256 digest and optional byte size.
/// `expected_size == 0` skips the size check. Uses constant-time comparison.
pub fn verify_file(path: &Path, expected_hex: &str, expected_size: u64) -> Result<(), UpdateError> {
    let expected = normalize_sha256_hex(expected_hex)?;
    let mut file = File::open(path)
        .map_err(|e| UpdateError::Io(format!("cannot open file: {e}")))?;
    let (actual, actual_size) = stream_sha256(&mut file)?;
    if expected_size > 0 && actual_size != expected_size {
        return Err(UpdateError::SizeMismatch {
            expected: expected_size,
            actual: actual_size,
        });
    }
    if !constant_time_eq(actual.as_bytes(), expected.as_bytes()) {
        return Err(UpdateError::HashMismatch {
            expected,
            actual,
        });
    }
    Ok(())
}

fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff: u8 = 0;
    for i in 0..a.len() {
        diff |= a[i] ^ b[i];
    }
    diff == 0
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_file(contents: &[u8]) -> std::path::PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        let path = std::env::temp_dir().join(format!(
            "kroma_update_rs_test_{}_{}.bin",
            std::process::id(),
            nanos
        ));
        let mut file = File::create(&path).expect("create temp file");
        file.write_all(contents).expect("write temp file");
        path
    }

    #[test]
    fn validates_and_normalizes_hash_hex() {
        assert!(is_valid_sha256_hex(&"A".repeat(64)));
        assert!(!is_valid_sha256_hex("abc"));
        assert!(!is_valid_sha256_hex(&"g".repeat(64)));
        assert_eq!(
            normalize_sha256_hex(&("ABCDEF".repeat(10) + "ABCD")).unwrap(),
            "abcdef".repeat(10) + "abcd"
        );
        assert_eq!(normalize_sha256_hex("short"), Err(UpdateError::InvalidHash));
    }

    #[test]
    fn hashes_and_verifies_file_contents() {
        let path = temp_file(b"kroma-update-apk-payload");
        let hex = sha256_file(&path).expect("hash file");
        assert_eq!(
            hex,
            "38c0a132a6b68263866bbd3c84c6a3e326bdaa4ee49905c10b6e303b8ccaf1d0"
        );
        let size = std::fs::metadata(&path).unwrap().len();
        assert!(verify_file(&path, &hex, size).is_ok());
        assert!(verify_file(&path, &hex.to_uppercase(), 0).is_ok());
        let _ = std::fs::remove_file(&path);
    }
}
