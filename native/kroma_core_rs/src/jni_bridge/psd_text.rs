use super::*;

use crate::psd_adjust;
use crate::psd_doc;
use crate::psd_preserve::preserve;
use crate::psd_text::{build_runs, match_font, style_json, Run, TextStyle};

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

/// `runs` holds 4 ints per run: UTF-16 length, flags, ARGB colour, size in 1/1000 px.
/// `flags`: bit 0 bold, 1 italic, 2 underline, 3 strikethrough, 4 all caps.
/// `fonts` is one UTF-8 font name per run, newline separated.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdBuildEngineData(
    env: JNIEnv,
    _class: JClass,
    text: JByteArray,
    fonts: JByteArray,
    runs: JIntArray,
    justification: jint,
    tracking: jfloat,
    leading: jfloat,
) -> jbyteArray {
    let (Some(text), Some(fonts), Some(runs)) = (
        read_byte_array_u8(&env, &text),
        read_byte_array_u8(&env, &fonts),
        read_int_array(&env, &runs),
    ) else {
        return ptr::null_mut();
    };
    let fonts = String::from_utf8_lossy(&fonts).into_owned();
    let runs: Vec<Run> = runs
        .chunks_exact(4)
        .zip(fonts.split('\n'))
        .map(|(v, font)| {
            let flags = v[1];
            let size = f64::from(v[3]) / 1000.0;
            Run {
                length: v[0].max(0) as usize,
                style: TextStyle {
                    font: Some(font.to_owned()),
                    size: Some(size),
                    color: Some(v[2] as u32),
                    justification: None,
                    bold: Some(flags & 1 != 0),
                    italic: Some(flags & 2 != 0),
                    underline: Some(flags & 4 != 0),
                    strikethrough: Some(flags & 8 != 0),
                    all_caps: Some(flags & 16 != 0),
                    tracking: Some(f64::from(tracking)),
                    // Leading is relative to each run's size.
                    leading: Some(f64::from(leading) * size),
                    mixed: false,
                },
            }
        })
        .collect();
    let text = String::from_utf8_lossy(&text);
    bytes_out(
        &env,
        &build_runs(&text, justification.max(0) as u32, &runs),
    )
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdMatchFont(
    env: JNIEnv,
    _class: JClass,
    wanted: JByteArray,
    installed: JByteArray,
) -> jint {
    let (Some(wanted), Some(installed)) = (
        read_byte_array_u8(&env, &wanted),
        read_byte_array_u8(&env, &installed),
    ) else {
        return -1;
    };
    let installed = String::from_utf8_lossy(&installed);
    let names: Vec<&str> = installed.split('\n').collect();
    match_font(&String::from_utf8_lossy(&wanted), &names).map_or(-1, |i| i as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdDecodeAdjustment(
    env: JNIEnv,
    _class: JClass,
    key: JByteArray,
    data: JByteArray,
) -> jfloatArray {
    let (Some(key), Some(data)) = (
        read_byte_array_u8(&env, &key),
        read_byte_array_u8(&env, &data),
    ) else {
        return ptr::null_mut();
    };
    match psd_adjust::decode(&key, &data) {
        Some(value) => make_float_array(&env, &psd_adjust::to_floats(&value)),
        None => ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdEncodeAdjustment(
    env: JNIEnv,
    _class: JClass,
    key: JByteArray,
    values: JFloatArray,
) -> jbyteArray {
    let (Some(key), Some(values)) = (
        read_byte_array_u8(&env, &key),
        read_float_array(&env, &values),
    ) else {
        return ptr::null_mut();
    };
    match psd_adjust::from_floats(&values).and_then(|v| psd_adjust::encode(&key, &v)) {
        Some(data) => bytes_out(&env, &data),
        None => ptr::null_mut(),
    }
}

/// Restores preserved data from `original` (may be null) and optionally converts to PSB.
/// The result is prefixed with a big-endian u32: layers that lost pixel-bound data.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativePsdFinishExport(
    env: JNIEnv,
    _class: JClass,
    exported: JByteArray,
    original: JByteArray,
    psb: jboolean,
) -> jbyteArray {
    let Some(exported) = read_byte_array_u8(&env, &exported) else {
        return ptr::null_mut();
    };
    let original = read_byte_array_u8(&env, &original);
    let finish = || -> psd_doc::Result<Vec<u8>> {
        let mut doc = psd_doc::parse(&exported)?;
        let dropped = match original.as_deref().map(psd_doc::parse) {
            Some(Ok(source)) => preserve(&source, &mut doc),
            _ => 0,
        };
        // Blocks copied from the source already use the exported document's length widths.
        doc.set_psb(psb != JNI_FALSE)?;
        let mut out = (dropped as u32).to_be_bytes().to_vec();
        out.extend(doc.write()?);
        Ok(out)
    };
    match finish() {
        Ok(out) => bytes_out(&env, &out),
        Err(_) => ptr::null_mut(),
    }
}
