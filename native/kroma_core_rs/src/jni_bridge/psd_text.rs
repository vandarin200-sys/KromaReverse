use super::*;

use crate::psd_text::{build, style_json, TextStyle};

// Strings cross JNI as UTF-8 byte arrays: JNI's modified UTF-8 would corrupt emoji.

fn bytes_out(env: &JNIEnv<'_>, bytes: &[u8]) -> jbyteArray {
    env.byte_array_from_slice(bytes)
        .map(|a| a.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdTextStyle(
    env: JNIEnv,
    _class: JClass,
    engine_data: JByteArray,
) -> jbyteArray {
    match read_byte_array_u8(&env, &engine_data).and_then(|data| style_json(&data)) {
        Some(json) => bytes_out(&env, json.as_bytes()),
        None => ptr::null_mut(),
    }
}

/// `flags`: bit 0 bold, 1 italic, 2 underline, 3 strikethrough, 4 all caps.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdBuildEngineData(
    env: JNIEnv,
    _class: JClass,
    text: JByteArray,
    font: JByteArray,
    size: jfloat,
    color: jint,
    justification: jint,
    flags: jint,
    tracking: jfloat,
    leading: jfloat,
) -> jbyteArray {
    let (Some(text), Some(font)) = (
        read_byte_array_u8(&env, &text),
        read_byte_array_u8(&env, &font),
    ) else {
        return ptr::null_mut();
    };
    let style = TextStyle {
        font: Some(String::from_utf8_lossy(&font).into_owned()),
        size: Some(f64::from(size)),
        color: Some(color as u32),
        justification: Some(justification.max(0) as u32),
        bold: Some(flags & 1 != 0),
        italic: Some(flags & 2 != 0),
        underline: Some(flags & 4 != 0),
        strikethrough: Some(flags & 8 != 0),
        all_caps: Some(flags & 16 != 0),
        tracking: Some(f64::from(tracking)),
        leading: Some(f64::from(leading)),
        mixed: false,
    };
    bytes_out(&env, &build(&String::from_utf8_lossy(&text), &style))
}
