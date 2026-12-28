use super::*;

// ============================================================================
// com.example.engine.retouch.InpaintCore (bridged through NativeRustCore)
// ============================================================================

fn call_inpaint_runner(
    env: &mut JNIEnv,
    runner: &JObject,
    image: &[f32],
    mask: &[f32],
) -> Option<Vec<f32>> {
    let result = (|| -> jni::errors::Result<Option<Vec<f32>>> {
        env.with_local_frame(8, |env| {
            let image_arr = env.new_float_array(image.len() as i32)?;
            env.set_float_array_region(&image_arr, 0, image)?;
            let mask_arr = env.new_float_array(mask.len() as i32)?;
            env.set_float_array_region(&mask_arr, 0, mask)?;
            let ret = env.call_method(
                runner,
                "run",
                "([F[F)[F",
                &[JValue::Object(&image_arr), JValue::Object(&mask_arr)],
            )?;
            let obj = ret.l()?;
            if obj.as_raw().is_null() {
                return Ok(None);
            }
            let out_arr = JFloatArray::from(obj);
            let len = env.get_array_length(&out_arr)? as usize;
            let mut buf = vec![0.0f32; len];
            if len > 0 {
                env.get_float_array_region(&out_arr, 0, &mut buf)?;
            }
            Ok(Some(buf))
        })
    })();
    match result {
        Ok(value) => value,
        Err(_) => {
            let _ = env.exception_clear();
            None
        }
    }
}

fn call_inpaint_cancelled(env: &mut JNIEnv, callback: &JObject) -> bool {
    let result = (|| -> jni::errors::Result<bool> {
        let value = env.call_method(callback, "invoke", "()Ljava/lang/Object;", &[])?;
        let obj = value.l()?;
        if obj.as_raw().is_null() {
            return Ok(false);
        }
        let flag = env.call_method(&obj, "booleanValue", "()Z", &[])?;
        Ok(flag.z().unwrap_or(false))
    })();
    match result {
        Ok(value) => value,
        Err(_) => {
            let _ = env.exception_clear();
            false
        }
    }
}

fn call_inpaint_on_window(env: &mut JNIEnv, callback: &JObject, done: usize, total: usize) {
    let result = (|| -> jni::errors::Result<()> {
        env.with_local_frame(8, |env| {
            let done_obj = env.new_object(
                "java/lang/Integer",
                "(I)V",
                &[JValue::Int(done as i32)],
            )?;
            let total_obj = env.new_object(
                "java/lang/Integer",
                "(I)V",
                &[JValue::Int(total as i32)],
            )?;
            env.call_method(
                callback,
                "invoke",
                "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
                &[JValue::Object(&done_obj), JValue::Object(&total_obj)],
            )?;
            Ok(())
        })
    })();
    if result.is_err() {
        let _ = env.exception_clear();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeInpaintDilatePx(
    _env: JNIEnv,
    _class: JClass,
    width: jint,
    height: jint,
) -> jint {
    adaptive_dilate_px(width, height)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeInpaintComponents(
    env: JNIEnv,
    _class: JClass,
    mask_arr: JByteArray,
    w: jint,
    h: jint,
) -> jintArray {
    if w <= 0 || h <= 0 || mask_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(mask) = read_byte_array_u8(&env, &mask_arr) else {
        return ptr::null_mut();
    };
    let comps = inpaint_components(&mask, w, h);
    let mut packed: Vec<i32> = Vec::new();
    packed.push(comps.len() as i32);
    for c in comps {
        packed.push(c.min_x);
        packed.push(c.min_y);
        packed.push(c.max_x);
        packed.push(c.max_y);
        packed.push(c.pixel_indices.len() as i32);
        packed.extend_from_slice(&c.pixel_indices);
    }
    make_int_array(&env, &packed)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeInpaintPlanWindows(
    env: JNIEnv,
    _class: JClass,
    hole_arr: JByteArray,
    rw: jint,
    rh: jint,
    net_size: jint,
) -> jintArray {
    if rw <= 0 || rh <= 0 || net_size <= 0 || hole_arr.is_null() {
        return ptr::null_mut();
    }
    let Some(hole) = read_byte_array_u8(&env, &hole_arr) else {
        return ptr::null_mut();
    };
    let windows = inpaint_plan_windows(rw, rh, &hole, net_size);
    let mut packed: Vec<i32> = Vec::new();
    packed.push(windows.len() as i32);
    for win in windows {
        packed.push(win.x);
        packed.push(win.y);
        packed.push(win.side);
        packed.push(win.cx0);
        packed.push(win.cy0);
        packed.push(win.cx1);
        packed.push(win.cy1);
    }
    make_int_array(&env, &packed)
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_engine_core_NativeRustCore_nativeInpaintRun(
    mut env: JNIEnv,
    _class: JClass,
    rw: jint,
    rh: jint,
    hole_arr: JByteArray,
    unknown_arr: JByteArray,
    r_arr: JIntArray,
    g_arr: JIntArray,
    b_arr: JIntArray,
    net_size: jint,
    runner: JObject,
    is_cancelled: JObject,
    on_window: JObject,
) -> jboolean {
    if rw <= 0 || rh <= 0 || net_size <= 0 || hole_arr.is_null() || r_arr.is_null() || g_arr.is_null() || b_arr.is_null() {
        return JNI_FALSE;
    }
    let Some(hole) = read_byte_array_u8(&env, &hole_arr) else {
        return JNI_FALSE;
    };
    let unknown = if unknown_arr.is_null() {
        None
    } else {
        match read_byte_array_u8(&env, &unknown_arr) {
            Some(v) => Some(v),
            None => return JNI_FALSE,
        }
    };
    let Some(mut r) = read_int_array(&env, &r_arr) else {
        return JNI_FALSE;
    };
    let Some(mut g) = read_int_array(&env, &g_arr) else {
        return JNI_FALSE;
    };
    let Some(mut b) = read_int_array(&env, &b_arr) else {
        return JNI_FALSE;
    };

    let runner_obj = runner;
    let cancel_obj = is_cancelled;
    let window_obj = on_window;
    let env_ref = RefCell::new(&mut env);
    let ok = {
        let ok = inpaint_run(
            rw,
            rh,
            &hole,
            unknown.as_deref(),
            &mut r,
            &mut g,
            &mut b,
            net_size,
            |image: &[f32], mask: &[f32]| {
                let mut guard = env_ref.borrow_mut();
                let env_mut: &mut JNIEnv = &mut **guard;
                call_inpaint_runner(env_mut, &runner_obj, image, mask)
            },
            || {
                let mut guard = env_ref.borrow_mut();
                let env_mut: &mut JNIEnv = &mut **guard;
                call_inpaint_cancelled(env_mut, &cancel_obj)
            },
            |done: usize, total: usize| {
                let mut guard = env_ref.borrow_mut();
                let env_mut: &mut JNIEnv = &mut **guard;
                call_inpaint_on_window(env_mut, &window_obj, done, total);
            },
        );
        ok
    };
    drop(env_ref);

    if !ok {
        return JNI_FALSE;
    }
    if env.set_int_array_region(&r_arr, 0, &r).is_err()
        || env.set_int_array_region(&g_arr, 0, &g).is_err()
        || env.set_int_array_region(&b_arr, 0, &b).is_err()
    {
        return JNI_FALSE;
    }
    JNI_TRUE
}

