//! Calls from the compositor thread back into `com.termux.app.wayland.WaylandHost`.
//!
//! The class and method ids are resolved in `nativeStart` on the Java thread: a thread attached
//! from native code finds classes through the system class loader, which cannot see app classes.
//! The compositor thread stays attached for its whole life, so every call runs inside its own
//! local frame; otherwise the local references it creates would never be freed.

use jni::objects::{GlobalRef, JClass, JStaticMethodID};
use jni::signature::{Primitive, ReturnType};
use jni::sys::{jvalue, JNI_FALSE, JNI_TRUE};
use jni::{JNIEnv, JavaVM};

use super::log::lwarn;

pub const HOST_CLASS: &str = "com/termux/app/wayland/WaylandHost";

#[derive(Clone, Copy)]
struct Methods {
    created: JStaticMethodID,
    changed: JStaticMethodID,
    destroyed: JStaticMethodID,
    ended: JStaticMethodID,
    x_display: JStaticMethodID,
    clipboard: JStaticMethodID,
    fullscreen: JStaticMethodID,
    move_request: JStaticMethodID,
    window_menu: JStaticMethodID,
    text_input: JStaticMethodID,
    activation: JStaticMethodID,
    idle_inhibit: JStaticMethodID,
    attention: JStaticMethodID,
    icon: JStaticMethodID,
    layer: JStaticMethodID,
    presented: JStaticMethodID,
    opaque: JStaticMethodID,
    clear_corner: JStaticMethodID,
    least_size: JStaticMethodID,
    edge_rows: JStaticMethodID,
    picture: JStaticMethodID,
    layer_bytes: JStaticMethodID,
    layer_lost: JStaticMethodID,
    pointer_icon: JStaticMethodID,
}

pub struct JavaCallbacks {
    vm: JavaVM,
    class: GlobalRef,
    methods: Methods,
}

/// The compositor thread's view of Java: what it reports about windows.
pub trait HostEvents {
    /// `parent`: the id of the window this one is a dialog of (xdg parent, X11 transient-for), 0 for none.
    fn window_created(&mut self, id: i64, title: &str, app_id: &str, pid: i32, flags: i32, parent: i64);
    fn window_changed(&mut self, id: i64, title: &str, app_id: &str, width: i32, height: i32);
    fn window_destroyed(&mut self, id: i64);
    /// The X display Xwayland got (":0"), or "" when it is gone.
    fn x_display(&mut self, display: &str);
    /// Text a Linux client copied.
    fn clipboard_text(&mut self, text: &str);
    /// The window asked to be full screen (`on`) or to leave it.
    fn fullscreen_request(&mut self, id: i64, on: bool);
    /// The window asked to be moved (a drag on its own title bar).
    fn move_request(&mut self, id: i64);
    /// The window asked for its window menu (a right-click on its own title bar).
    fn window_menu_request(&mut self, id: i64);
    /// The window's text field took focus (`active`, with the zwp_text_input_v3 content hint
    /// bits and purpose) or lost it (`active` false, hint and purpose 0).
    fn text_input(&mut self, id: i64, active: bool, hint: i32, purpose: i32);
    /// An app asked, with a token the host honours, for the window to come in front.
    fn activation_request(&mut self, id: i64);
    /// The window holds an idle inhibitor on any of its surfaces (`inhibited`), or no longer does.
    fn idle_inhibit(&mut self, id: i64, inhibited: bool);
    /// The window asks for the user without coming in front (`on`), or no longer does (an X11
    /// urgency hint cleared).
    fn attention(&mut self, id: i64, on: bool);
    /// The app set the window's icon at run time: a theme `name` (empty for none) and/or `argb`
    /// pixels, `edge` on a side (0 for none); both empty means the default icon again.
    fn window_icon(&mut self, id: i64, name: &str, edge: i32, argb: &[i32]);
    /// A layer surface's placement, right after its `window_created`: `anchor` and `keyboard` as
    /// the `LAYER_*` constants, `margins` in px as top, right, bottom, left, `size` the px the
    /// surface was configured with.
    fn window_layer(&mut self, id: i64, anchor: i32, keyboard: i32, margins: [i32; 4], size: (i32, i32));
    /// The first frame reached the Surface the launcher handed over with `token`.
    fn surface_presented(&mut self, id: i64, token: i32);
    /// The window's posted pixels became all opaque (`opaque`) or not; told on a change only.
    fn window_opaque(&mut self, id: i64, opaque: bool);
    /// The window's posted pixels are see-through only in corner squares of `px` launcher pixels
    /// (0: none). Told before `window_opaque` whenever it changes.
    fn window_clear_corner(&mut self, id: i64, px: i32);
    /// The least size the window's app says it can draw itself at (0 on an axis: unsaid): logical for
    /// a Wayland window, px for an X11 one. Told before `window_created` when it says one, then on a
    /// change.
    fn window_least_size(&mut self, id: i64, width: i32, height: i32);
    /// The first and the last row of what the window shows are each one solid opaque colour
    /// (`0xFFRRGGBB`) or not (0); told on a change only.
    fn window_edge_rows(&mut self, id: i64, top: u32, bottom: u32);
    /// A small picture of the followed window, `size` pixels of `0xAARRGGBB`; told when it changed.
    fn window_picture(&mut self, id: i64, size: (i32, i32), argb: &[i32]);
    /// The window's own layer holds `bytes` of buffers now (0: it has none).
    fn layer_bytes(&mut self, id: i64, bytes: u64);
    /// The window's own layer could not be made or failed: its frames are on its view again.
    fn layer_lost(&mut self, id: i64);
    /// The pointer over the window should look like Android's pointer icon `icon` (a
    /// `PointerIcon.TYPE_*`, 0 for none); told on a change only.
    fn pointer_icon(&mut self, id: i64, icon: i32);
}

impl JavaCallbacks {
    pub fn resolve(env: &mut JNIEnv) -> jni::errors::Result<JavaCallbacks> {
        let local = env.find_class(HOST_CLASS)?;
        let strings = "(JLjava/lang/String;Ljava/lang/String;II)V";
        let methods = Methods {
            created: env.get_static_method_id(&local, "onWindowCreated", "(JLjava/lang/String;Ljava/lang/String;IIJ)V")?,
            changed: env.get_static_method_id(&local, "onWindowChanged", strings)?,
            destroyed: env.get_static_method_id(&local, "onWindowDestroyed", "(J)V")?,
            ended: env.get_static_method_id(&local, "onHostEnded", "(Z)V")?,
            x_display: env.get_static_method_id(&local, "onXDisplay", "(Ljava/lang/String;)V")?,
            clipboard: env.get_static_method_id(&local, "onClipboardText", "(Ljava/lang/String;)V")?,
            fullscreen: env.get_static_method_id(&local, "onFullscreenRequest", "(JZ)V")?,
            move_request: env.get_static_method_id(&local, "onMoveRequest", "(J)V")?,
            window_menu: env.get_static_method_id(&local, "onWindowMenuRequest", "(J)V")?,
            text_input: env.get_static_method_id(&local, "onTextInput", "(JZII)V")?,
            activation: env.get_static_method_id(&local, "onActivationRequest", "(J)V")?,
            idle_inhibit: env.get_static_method_id(&local, "onIdleInhibit", "(JZ)V")?,
            attention: env.get_static_method_id(&local, "onAttention", "(JZ)V")?,
            icon: env.get_static_method_id(&local, "onWindowIcon", "(JLjava/lang/String;I[I)V")?,
            layer: env.get_static_method_id(&local, "onWindowLayer", "(JIIIIIIII)V")?,
            presented: env.get_static_method_id(&local, "onSurfacePresented", "(JI)V")?,
            opaque: env.get_static_method_id(&local, "onWindowOpaque", "(JZ)V")?,
            clear_corner: env.get_static_method_id(&local, "onWindowClearCorner", "(JI)V")?,
            least_size: env.get_static_method_id(&local, "onWindowLeastSize", "(JII)V")?,
            edge_rows: env.get_static_method_id(&local, "onWindowEdgeRows", "(JII)V")?,
            picture: env.get_static_method_id(&local, "onWindowPicture", "(JII[I)V")?,
            layer_bytes: env.get_static_method_id(&local, "onLayerBytes", "(JJ)V")?,
            layer_lost: env.get_static_method_id(&local, "onLayerLost", "(J)V")?,
            pointer_icon: env.get_static_method_id(&local, "onPointerIcon", "(JI)V")?,
        };
        let class = env.new_global_ref(&local)?;
        Ok(JavaCallbacks { vm: env.get_java_vm()?, class, methods })
    }

    /// Binds the callbacks to the calling thread (the compositor thread). The second half
    /// reports the thread's own end and outlives everything the compositor owns.
    pub fn attach(self) -> Option<(AttachedCallbacks, HostEnded)> {
        match self.vm.attach_current_thread_permanently() {
            Ok(env) => {
                let raw = env.get_raw();
                // SAFETY: the env belongs to this thread, which stays attached until it exits;
                // both copies are used only on it.
                let (env, ended_env) = unsafe { (JNIEnv::from_raw(raw).ok()?, JNIEnv::from_raw(raw).ok()?) };
                let ended = HostEnded { env: ended_env, class: self.class.clone(), method: self.methods.ended };
                Some((AttachedCallbacks { env, class: self.class, methods: self.methods }, ended))
            }
            Err(e) => {
                lwarn!("cannot attach the compositor thread to the VM: {e}");
                None
            }
        }
    }
}

fn call(env: &mut JNIEnv<'static>, class: &GlobalRef, method: JStaticMethodID, build: impl FnOnce(&mut JNIEnv) -> jni::errors::Result<Vec<jvalue>>) {
    // A Java exception left pending by an earlier failed call must not poison this one.
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    let class: &JClass = class.as_obj().into();
    let result = env.with_local_frame(8, |env| -> jni::errors::Result<()> {
        let args = build(env)?;
        // SAFETY: the method id was resolved on this class with this signature.
        unsafe {
            env.call_static_method_unchecked(class, method, ReturnType::Primitive(Primitive::Void), &args)?;
        }
        Ok(())
    });
    if let Err(e) = result {
        lwarn!("callback into Java failed: {e}");
    }
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_describe();
        let _ = env.exception_clear();
    }
}

pub struct AttachedCallbacks {
    env: JNIEnv<'static>,
    class: GlobalRef,
    methods: Methods,
}

fn strings_and_ints(env: &mut JNIEnv, id: i64, a: &str, b: &str, x: i32, y: i32) -> jni::errors::Result<Vec<jvalue>> {
    let a = env.new_string(a)?;
    let b = env.new_string(b)?;
    Ok(vec![jvalue { j: id }, jvalue { l: a.into_raw() }, jvalue { l: b.into_raw() }, jvalue { i: x }, jvalue { i: y }])
}

impl HostEvents for AttachedCallbacks {
    fn window_created(&mut self, id: i64, title: &str, app_id: &str, pid: i32, flags: i32, parent: i64) {
        let m = self.methods.created;
        call(&mut self.env, &self.class, m, |env| {
            let mut args = strings_and_ints(env, id, title, app_id, pid, flags)?;
            args.push(jvalue { j: parent });
            Ok(args)
        });
    }

    fn window_changed(&mut self, id: i64, title: &str, app_id: &str, width: i32, height: i32) {
        let m = self.methods.changed;
        call(&mut self.env, &self.class, m, |env| strings_and_ints(env, id, title, app_id, width, height));
    }

    fn window_destroyed(&mut self, id: i64) {
        let m = self.methods.destroyed;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }]));
    }

    fn x_display(&mut self, display: &str) {
        let m = self.methods.x_display;
        call(&mut self.env, &self.class, m, |env| Ok(vec![jvalue { l: env.new_string(display)?.into_raw() }]));
    }

    fn clipboard_text(&mut self, text: &str) {
        let m = self.methods.clipboard;
        call(&mut self.env, &self.class, m, |env| Ok(vec![jvalue { l: env.new_string(text)?.into_raw() }]));
    }

    fn fullscreen_request(&mut self, id: i64, on: bool) {
        let m = self.methods.fullscreen;
        let flag = if on { JNI_TRUE } else { JNI_FALSE };
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { z: flag }]));
    }

    fn move_request(&mut self, id: i64) {
        let m = self.methods.move_request;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }]));
    }

    fn window_menu_request(&mut self, id: i64) {
        let m = self.methods.window_menu;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }]));
    }

    fn text_input(&mut self, id: i64, active: bool, hint: i32, purpose: i32) {
        let m = self.methods.text_input;
        let flag = if active { JNI_TRUE } else { JNI_FALSE };
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { z: flag }, jvalue { i: hint }, jvalue { i: purpose }]));
    }

    fn activation_request(&mut self, id: i64) {
        let m = self.methods.activation;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }]));
    }

    fn idle_inhibit(&mut self, id: i64, inhibited: bool) {
        let m = self.methods.idle_inhibit;
        let flag = if inhibited { JNI_TRUE } else { JNI_FALSE };
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { z: flag }]));
    }

    fn attention(&mut self, id: i64, on: bool) {
        let m = self.methods.attention;
        let flag = if on { JNI_TRUE } else { JNI_FALSE };
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { z: flag }]));
    }

    fn window_icon(&mut self, id: i64, name: &str, edge: i32, argb: &[i32]) {
        let m = self.methods.icon;
        call(&mut self.env, &self.class, m, |env| {
            let name = env.new_string(name)?;
            let pixels = env.new_int_array(argb.len() as i32)?;
            env.set_int_array_region(&pixels, 0, argb)?;
            Ok(vec![jvalue { j: id }, jvalue { l: name.into_raw() }, jvalue { i: edge }, jvalue { l: pixels.into_raw() }])
        });
    }

    fn window_layer(&mut self, id: i64, anchor: i32, keyboard: i32, margins: [i32; 4], size: (i32, i32)) {
        let m = self.methods.layer;
        call(&mut self.env, &self.class, m, |_| {
            Ok(vec![
                jvalue { j: id },
                jvalue { i: anchor },
                jvalue { i: keyboard },
                jvalue { i: margins[0] },
                jvalue { i: margins[1] },
                jvalue { i: margins[2] },
                jvalue { i: margins[3] },
                jvalue { i: size.0 },
                jvalue { i: size.1 },
            ])
        });
    }

    fn surface_presented(&mut self, id: i64, token: i32) {
        let m = self.methods.presented;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { i: token }]));
    }

    fn window_opaque(&mut self, id: i64, opaque: bool) {
        let m = self.methods.opaque;
        let flag = if opaque { JNI_TRUE } else { JNI_FALSE };
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { z: flag }]));
    }

    fn window_clear_corner(&mut self, id: i64, px: i32) {
        let m = self.methods.clear_corner;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { i: px }]));
    }

    fn window_least_size(&mut self, id: i64, width: i32, height: i32) {
        let m = self.methods.least_size;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { i: width }, jvalue { i: height }]));
    }

    fn window_edge_rows(&mut self, id: i64, top: u32, bottom: u32) {
        let m = self.methods.edge_rows;
        // The colours are 0xFFRRGGBB: Java's int, reinterpreted.
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { i: top as i32 }, jvalue { i: bottom as i32 }]));
    }

    fn window_picture(&mut self, id: i64, size: (i32, i32), argb: &[i32]) {
        let m = self.methods.picture;
        call(&mut self.env, &self.class, m, |env| {
            let pixels = env.new_int_array(argb.len() as i32)?;
            env.set_int_array_region(&pixels, 0, argb)?;
            Ok(vec![jvalue { j: id }, jvalue { i: size.0 }, jvalue { i: size.1 }, jvalue { l: pixels.into_raw() }])
        });
    }

    fn layer_bytes(&mut self, id: i64, bytes: u64) {
        let m = self.methods.layer_bytes;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { j: bytes.min(i64::MAX as u64) as i64 }]));
    }

    fn layer_lost(&mut self, id: i64) {
        let m = self.methods.layer_lost;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }]));
    }

    fn pointer_icon(&mut self, id: i64, icon: i32) {
        let m = self.methods.pointer_icon;
        call(&mut self.env, &self.class, m, |_| Ok(vec![jvalue { j: id }, jvalue { i: icon }]));
    }
}

/// Tells Java the compositor thread ended without being asked.
pub struct HostEnded {
    env: JNIEnv<'static>,
    class: GlobalRef,
    method: JStaticMethodID,
}

impl HostEnded {
    pub fn report(mut self, panicked: bool) {
        let flag = if panicked { JNI_TRUE } else { JNI_FALSE };
        call(&mut self.env, &self.class, self.method, |_| Ok(vec![jvalue { z: flag }]));
    }
}
