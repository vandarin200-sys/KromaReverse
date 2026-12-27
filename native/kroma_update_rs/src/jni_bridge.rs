//! Android JNI bridge for `com.example.update.NativeUpdateCore`.
//!
//! All Rust errors are converted into `java.io.IOException` (or
//! `java.lang.IllegalArgumentException` for malformed hashes) so Kotlin can handle
//! them safely and fall back to its own MessageDigest implementation when needed.

use std::path::Path;
use std::ptr;

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jboolean, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

use crate::integrity::{sha256_file, verify_file, UpdateError};
use crate::sha256::sha256_hex;

const MAX_JNI_BUFFER_BYTES: i32 = 64 * 1024 * 1024;

fn java_string(env: &mut JNIEnv, value: &JString) -> Result<String, String> {
    env.get_string(value)
        .map(|s| s.into())
        .map_err(|e| format!("invalid Java string: {e}"))
}

fn throw(env: &mut JNIEnv, class: &str, message: &str) {
    let _ = env.throw_new(class, message);
}

fn string_result(env: &mut JNIEnv, value: String) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(e) => {
            throw(env, "java/io/IOException", &format!("cannot allocate string: {e}"));
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_update_NativeUpdateCore_nativeUpdateEngineVersion<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    env.new_string(crate::engine_version())
        .map(|s| s.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_update_NativeUpdateCore_nativeSha256File<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    if path.is_null() {
        throw(&mut env, "java/lang/IllegalArgumentException", "path is null");
        return ptr::null_mut();
    }
    let path_str = match java_string(&mut env, &path) {
        Ok(v) => v,
        Err(e) => {
            throw(&mut env, "java/io/IOException", &e);
            return ptr::null_mut();
        }
    };
    match sha256_file(Path::new(&path_str)) {
        Ok(hex) => string_result(&mut env, hex),
        Err(e) => {
            throw(&mut env, "java/io/IOException", &e.to_string());
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_update_NativeUpdateCore_nativeSha256Bytes<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    data: JByteArray<'local>,
) -> jstring {
    if data.is_null() {
        throw(&mut env, "java/lang/IllegalArgumentException", "data is null");
        return ptr::null_mut();
    }
    let len = match env.get_array_length(&data) {
        Ok(v) => v,
        Err(e) => {
            throw(&mut env, "java/io/IOException", &format!("cannot read array length: {e}"));
            return ptr::null_mut();
        }
    };
    if len > MAX_JNI_BUFFER_BYTES {
        throw(&mut env, "java/lang/IllegalArgumentException", "buffer is too large to hash");
        return ptr::null_mut();
    }
    let mut raw = vec![0i8; len.max(0) as usize];
    if len > 0 {
        if let Err(e) = env.get_byte_array_region(&data, 0, &mut raw) {
            throw(&mut env, "java/io/IOException", &format!("cannot read byte array: {e}"));
            return ptr::null_mut();
        }
    }
    let bytes: Vec<u8> = raw.into_iter().map(|b| b as u8).collect();
    string_result(&mut env, sha256_hex(&bytes))
}

#[no_mangle]
pub extern "system" fn Java_com_example_update_NativeUpdateCore_nativeVerifyFile<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
    expected_hex: JString<'local>,
    expected_size: jlong,
) -> jboolean {
    if path.is_null() || expected_hex.is_null() {
        throw(&mut env, "java/lang/IllegalArgumentException", "argument is null");
        return JNI_FALSE;
    }
    let path_str = match java_string(&mut env, &path) {
        Ok(v) => v,
        Err(e) => {
            throw(&mut env, "java/io/IOException", &e);
            return JNI_FALSE;
        }
    };
    let expected = match java_string(&mut env, &expected_hex) {
        Ok(v) => v,
        Err(e) => {
            throw(&mut env, "java/io/IOException", &e);
            return JNI_FALSE;
        }
    };
    let expected_size = if expected_size > 0 {
        expected_size as u64
    } else {
        0
    };
    match verify_file(Path::new(&path_str), &expected, expected_size) {
        Ok(()) => JNI_TRUE,
        Err(UpdateError::HashMismatch { .. }) | Err(UpdateError::SizeMismatch { .. }) => JNI_FALSE,
        Err(UpdateError::InvalidHash) => {
            throw(&mut env, "java/lang/IllegalArgumentException", "invalid SHA-256 hex digest");
            JNI_FALSE
        }
        Err(e) => {
            throw(&mut env, "java/io/IOException", &e.to_string());
            JNI_FALSE
        }
    }
}
