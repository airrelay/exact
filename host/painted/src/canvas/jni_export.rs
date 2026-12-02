//! Copy an Android export from its captured text or open file.

#[doc(hidden)]
#[macro_export]
macro_rules! canvas_jni_export {
    () => {
        #[no_mangle]
        pub unsafe extern "system" fn Java_dev_exact_canvas_Native_takeSaveFileBytes(
            env: *mut JNIEnv,
            _class: jclass,
            id: jint,
        ) -> $crate::canvas::jni_sys::jbyteArray {
            with(|host| host.take_save_file_bytes(id as u32))
                .flatten()
                .filter(|bytes| bytes.len() <= i32::MAX as usize)
                .map_or(std::ptr::null_mut(), |bytes| {
                    $crate::canvas::jni::bytes(env, &bytes)
                })
        }

        #[no_mangle]
        pub unsafe extern "system" fn Java_dev_exact_canvas_Native_takeSaveFileFd(
            _env: *mut JNIEnv,
            _class: jclass,
            id: jint,
        ) -> jint {
            with(|host| host.take_save_file_fd(id as u32))
                .flatten()
                .unwrap_or(-1)
        }
    };
}
