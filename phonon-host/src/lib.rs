//! What `com.termux.ai.PhononNative` calls: open a model folder, add a voice, speak, close.
//! Text goes in whole; the engine cuts it into sentences, reads out its numbers and hands back 24 kHz
//! mono audio while it is still speaking. A failure is a Java `IllegalStateException` with the
//! engine's own words, also when the engine panics: unwinding into Java would end the process.

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::{Path, PathBuf};

use jni::objects::{JClass, JObject, JString, JValue};
use jni::sys::{jint, jlong};
use jni::JNIEnv;
use ptts::preprocess::Normalize;
use ptts::synth::{DeviceKind, Quant, SpeechOptions, Synth, SynthBuilder};

/// Runs `f` and turns its error, or its panic, into a Java exception and `fallback`.
fn guarded<T>(env: &mut JNIEnv, fallback: T, f: impl FnOnce(&mut JNIEnv) -> Result<T, String>) -> T {
    let result = catch_unwind(AssertUnwindSafe(|| f(env))).unwrap_or_else(|panic| {
        let said = panic
            .downcast_ref::<&str>()
            .map(|s| s.to_string())
            .or_else(|| panic.downcast_ref::<String>().cloned());
        Err(format!("the voice engine stopped: {}", said.unwrap_or_else(|| "no reason given".into())))
    });
    result.unwrap_or_else(|message| {
        // An exception the sink threw is the one to see.
        if !env.exception_check().unwrap_or(true) {
            let _ = env.throw_new("java/lang/IllegalStateException", message);
        }
        fallback
    })
}

fn said(e: impl std::fmt::Display) -> String {
    e.to_string()
}

fn text(env: &mut JNIEnv, value: &JString) -> Result<String, String> {
    env.get_string(value).map(Into::into).map_err(said)
}

/// Opens the q8 model in `folder` and answers its handle. `threads` counts for the whole process and
/// only the first time, as the engine keeps one pool of them.
#[no_mangle]
pub extern "system" fn Java_com_termux_ai_PhononNative_open(
    mut env: JNIEnv,
    _class: JClass,
    folder: JString,
    weights: JString,
    threads: jint,
) -> jlong {
    guarded(&mut env, 0, |env| {
        let folder = PathBuf::from(text(env, &folder)?);
        let weights = folder.join(text(env, &weights)?);
        xn::set_num_threads(threads.max(1) as usize);
        let config = ptts::checkpoint::read_config(folder.join("config.json")).map_err(said)?;
        let english: Normalize = "en".parse().map_err(said)?;
        let synth = SynthBuilder::new(config, weights, english)
            .tokenizer_file(folder.join("tokenizer.json"))
            .device(DeviceKind::Cpu)
            .quant(Quant::Q80)
            .build()
            .map_err(said)?;
        Ok(Box::into_raw(Box::new(synth)) as jlong)
    })
}

/// Reads the voice file at `path` in as `name`.
#[no_mangle]
pub extern "system" fn Java_com_termux_ai_PhononNative_addVoice(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    name: JString,
    path: JString,
) {
    guarded(&mut env, (), |env| {
        let synth = unsafe { &mut *(handle as *mut Synth) };
        let (name, path) = (text(env, &name)?, text(env, &path)?);
        synth.add_voice_file(&name, Path::new(&path)).map_err(said)
    })
}

/// Speaks `words` as `voice`, each piece of audio going to `sink.onAudio(float[])` as it exists; it
/// ends early when that answers false.
#[no_mangle]
pub extern "system" fn Java_com_termux_ai_PhononNative_speak(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    words: JString,
    voice: JString,
    sink: JObject,
) {
    guarded(&mut env, (), |env| {
        let synth = unsafe { &*(handle as *const Synth) };
        let (words, voice) = (text(env, &words)?, text(env, &voice)?);
        let options = SpeechOptions::default().voice(voice);
        // Leaving the loop drops the stream, and that stops the engine's threads.
        for piece in synth.stream_with(&words, &options).map_err(said)? {
            let piece = piece.map_err(said)?;
            if piece.is_empty() {
                continue;
            }
            let more = env.with_local_frame(4, |env| -> jni::errors::Result<bool> {
                let audio = env.new_float_array(piece.len() as i32)?;
                env.set_float_array_region(&audio, 0, &piece)?;
                env.call_method(&sink, "onAudio", "([F)Z", &[JValue::Object(&audio)])?.z()
            });
            if !more.map_err(said)? {
                break;
            }
        }
        Ok(())
    })
}

/// Closes the model. The engine's worker threads live on, each with its own packed copies of the
/// weights, which nothing else drops (about 26 MB a time, up to 256 MB): they go here.
#[no_mangle]
pub extern "system" fn Java_com_termux_ai_PhononNative_close(mut env: JNIEnv, _class: JClass, handle: jlong) {
    guarded(&mut env, (), |_| {
        if handle != 0 {
            drop(unsafe { Box::from_raw(handle as *mut Synth) });
            xn::threadpool::dispatch(|_, _| gemm::packed_cache::clear());
        }
        Ok(())
    })
}
