//! The compositor: smithay's wayland frontend on its own calloop thread.
//!
//! Presentation is a CPU copy of each toplevel's view, paced by one frame tick (`paced.rs` has the
//! rules): a commit only holds the buffer and adds its damage, the tick copies each shown dirty
//! toplevel once (only what changed where it can, `region.rs`) and then releases replaced buffers and
//! answers frame callbacks. The copy goes where the toplevel's `Presenter` points: its view's
//! ANativeWindow, or at rest its own layer of host-owned buffers (`own_layer.rs`, ADR 0058).
//! Hidden toplevels (not visible, or no Surface) copy nothing and are let go only on a slow
//! keep-alive.
//!
//! A view is the toplevel's surface tree (its subsurfaces, below and above, nested), then the
//! override-redirect X windows it owns, then its xdg popups in stacking order, each with its own
//! subsurface tree (`compose.rs` places, cuts and blends them). Every surface of a view holds its
//! buffer like the toplevel does (`Part`), and releases and frame callbacks go on the same tick.
//! A toplevel with no other surface keeps the single-copy path. Input goes to the surface under
//! the point; cursor and drag icons are acknowledged on the tick but never shown.

use std::os::unix::net::UnixStream;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicI64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};

use smithay::delegate_compositor;
use smithay::delegate_cursor_shape;
use smithay::delegate_data_device;
use smithay::delegate_dmabuf;
use smithay::delegate_fractional_scale;
use smithay::delegate_idle_inhibit;
use smithay::delegate_layer_shell;
use smithay::delegate_output;
use smithay::delegate_presentation;
use smithay::delegate_primary_selection;
use smithay::delegate_seat;
use smithay::delegate_shm;
use smithay::delegate_viewporter;
use smithay::delegate_xdg_activation;
use smithay::delegate_xdg_decoration;
use smithay::delegate_xdg_shell;
use smithay::delegate_xdg_toplevel_icon;
use smithay::input::keyboard::XkbConfig;
use smithay::input::pointer::{AxisFrame, ButtonEvent, CursorImageStatus, MotionEvent as PointerMotion};
use smithay::wayland::cursor_shape::CursorShapeManagerState;
use smithay::wayland::tablet_manager::TabletSeatHandler;
use smithay::input::touch::{DownEvent, MotionEvent as TouchMotion, UpEvent};
use smithay::input::{Seat, SeatHandler, SeatState};
use smithay::wayland::seat::WaylandFocus;
use smithay::output::{Mode as OutputMode, Output, PhysicalProperties, Scale, Subpixel};
use smithay::reexports::calloop::channel::{self, Channel, Sender};
use smithay::reexports::calloop::generic::Generic;
use smithay::reexports::calloop::timer::{TimeoutAction, Timer};
use smithay::reexports::calloop::{EventLoop, Interest, LoopHandle, LoopSignal, Mode, PostAction, RegistrationToken};
use smithay::reexports::wayland_protocols::xdg::decoration::zv1::server::zxdg_toplevel_decoration_v1::Mode as DecorationMode;
use smithay::reexports::wayland_protocols::xdg::shell::server::xdg_toplevel;
use smithay::reexports::wayland_server::backend::{ClientData, ClientId, DisconnectReason};
use smithay::reexports::wayland_server::protocol::wl_buffer::WlBuffer;
use smithay::reexports::wayland_server::protocol::wl_callback::WlCallback;
use smithay::reexports::wayland_server::protocol::wl_output::WlOutput;
use smithay::reexports::wayland_server::protocol::wl_seat::WlSeat;
use smithay::reexports::wayland_server::protocol::wl_surface::WlSurface;
use smithay::reexports::wayland_server::{Client, Display, DisplayHandle, ListeningSocket, Resource};
use smithay::utils::{Logical, Point, Rectangle, Serial, Transform, SERIAL_COUNTER};
use smithay::backend::allocator::dmabuf::Dmabuf;
use smithay::wayland::buffer::BufferHandler;
use smithay::wayland::dmabuf::{DmabufGlobal, DmabufHandler, DmabufState, ImportNotifier};
use smithay::wayland::compositor::{
    get_parent, send_surface_state, with_states, with_surface_tree_downward, with_surface_tree_upward, BufferAssignment,
    CompositorClientState, CompositorHandler, CompositorState, Damage, RectangleKind, SubsurfaceCachedState, SurfaceAttributes,
    SurfaceData, TraversalAction,
};
use smithay::wayland::idle_inhibit::IdleInhibitManagerState;
use smithay::wayland::fractional_scale::{with_fractional_scale, FractionalScaleHandler, FractionalScaleManagerState};
use smithay::wayland::output::{OutputHandler, OutputManagerState};
use smithay::reexports::wayland_protocols::wp::presentation_time::server::wp_presentation_feedback::Kind as FeedbackKind;
use smithay::wayland::presentation::{
    PresentationFeedbackCachedState, PresentationFeedbackCallback, PresentationState, Refresh,
};
use smithay::wayland::selection::data_device::{
    ClientDndGrabHandler, DataDeviceHandler, DataDeviceState, ServerDndGrabHandler,
};
use smithay::wayland::selection::primary_selection::{PrimarySelectionHandler, PrimarySelectionState};
use smithay::wayland::selection::{SelectionHandler, SelectionSource, SelectionTarget};
use std::os::fd::OwnedFd;
use smithay::wayland::shell::xdg::decoration::{XdgDecorationHandler, XdgDecorationState};
use smithay::wayland::shell::xdg::{
    PopupSurface, PositionerState, SurfaceCachedState, ToplevelSurface, XdgPopupSurfaceData, XdgShellHandler,
    XdgShellState, XdgToplevelSurfaceData,
};
use smithay::wayland::shell::wlr_layer::{
    KeyboardInteractivity, Layer as WlrLayer, LayerSurface, LayerSurfaceCachedState, LayerSurfaceData, WlrLayerShellHandler,
    WlrLayerShellState,
};
use smithay::wayland::shm::{ShmHandler, ShmState};
use smithay::wayland::viewporter::{ViewportCachedState, ViewporterState};
use smithay::wayland::xdg_activation::XdgActivationState;
use smithay::wayland::xdg_toplevel_icon::{ToplevelIconCachedState, XdgToplevelIconHandler, XdgToplevelIconManager};
use smithay::wayland::xwayland_shell::XWaylandShellState;
use smithay::xwayland::xwm::WmWindowType;
use smithay::xwayland::{X11Surface, XWaylandClientData};

use smithay::backend::input::KeyState;
use smithay::input::keyboard::{FilterResult, Keycode};

use crate::compose::{self, HitLayer};
use crate::edge_rows;
use crate::small_picture;
use crate::geometry::{
    self, clamp_to_limit, DamageRect, content_span, integer_scale, frame_limit, integer_scale_view, logical_size, reported_size, surface_map, view_to_surface, Rect, RectF,
};
use crate::keymap::android_to_evdev;
use crate::lent;
use crate::opaque::{self, Cover, Topmost};
use crate::in_flight::InFlight;
use crate::paced::{holds_first, tick_late_us, Paced, SETTLE_WINDOW};
use crate::pixel_clients::{self, PixelClients};
use crate::pixels;
use crate::png;
use crate::window_class::{
    announce_waiting_children, announces, arrive, idle_stop_allowed, opening_after, overdue, AnnounceState, Arrival, Lifecycle,
    WindowClass, WindowHints, WindowKind, PARENT_WAIT,
};
use crate::protocol::*;
use crate::region::Region;
use crate::touch_pointer::{self, PointerOp, Route, TouchPointer};
use crate::tree_damage::{Drawn, TreeDamage};

use super::focus::KeyboardFocus;
use super::clipboard::ClipSource;
use super::java::HostEvents;
use super::log::{lerror, linfo, lwarn};
use super::source::{self, fourcc_name, Desc, DmabufMaps, Kind};
use super::own_layer::OwnLayer;
use super::presenter::{Failed, Posted, Presenter};
use super::window::{trace_counter, NativeWindow, TraceSection};

/// The vsync thread's nice value: Android's THREAD_PRIORITY_DISPLAY.
const VSYNC_NICE: libc::c_int = -4;
/// A hidden toplevel's waiting frame callbacks and buffers are let go this often.
const KEEPALIVE: Duration = Duration::from_secs(1);
/// At most one copy-time line per toplevel per this interval, while the copy log is on.
const LOG_INTERVAL: Duration = Duration::from_secs(1);
/// The damage of a commit that changed no pixel; None is a commit that changed any of them.
const NO_DAMAGE: Region = Region::EMPTY;
/// Titles and app ids longer than this are cut before they cross to Java.
const MAX_NAME_CHARS: usize = 256;

/// Window ids are unique for the life of the process, across stop and start, so a late call
/// for a gone window can never reach a new one.
static NEXT_ID: AtomicI64 = AtomicI64::new(1);
/// One line for the first refused dmabuf import; a client can retry in a loop.
static DMABUF_REJECT_LOGGED: AtomicBool = AtomicBool::new(false);
/// The per-toplevel copy-time log line (debug interface).
pub static COPY_LOG: AtomicBool = AtomicBool::new(false);

/// Touch points one MotionEvent can carry here; more are dropped.
pub const MAX_TOUCH_POINTS: usize = MAX_TOUCH_POINTERS as usize;

/// One MotionEvent's pointers: (pointer id, x, y) in view pixels.
#[derive(Clone, Copy)]
pub struct TouchPoints {
    pub count: usize,
    pub points: [(i32, f32, f32); MAX_TOUCH_POINTS],
}

/// What Java asks of the compositor thread. Times are Android uptime milliseconds.
pub enum Command {
    /// Stop unless a toplevel is announced or (without `announced_only`) opening; the answer
    /// goes to `reply`. `signal` and `stopping` are the host handle's own.
    IdleStop { announced_only: bool, signal: LoopSignal, stopping: Arc<AtomicBool>, reply: std::sync::mpsc::Sender<bool> },
    /// `token`: told back once the first frame reached the Surface (`HostEvents::surface_presented`); 0 for none.
    SetWindow { id: i64, window: Option<NativeWindow>, token: i32 },
    /// The launcher's SurfaceView Surface to make the window's own layer under (`token` told back
    /// once its first frame is on it), or None to let the layer go.
    SetLayer { id: i64, parent: Option<NativeWindow>, token: i32 },
    /// The window's frames go to its view again; its layer keeps its last frame until let go.
    UseView { id: i64 },
    /// Tell the launcher a small picture of window `id` (0: of none), and again as it changes
    /// while `live` (`small_picture`).
    FollowPicture { id: i64, live: bool },
    Configure { id: i64, width: i32, height: i32, scale: f64 },
    /// The size, in px, and scale a new full-page window gets: its first configure uses it
    /// while it has no view yet.
    PageSize { width: i32, height: i32, scale: f64 },
    /// The launcher started `pid` as a Wayland desktop (on) or it ended (off): its windows are
    /// configured in real pixels from the first configure (`pixel_clients`).
    PixelClient { pid: i32, on: bool },
    SetVisible { id: i64, visible: bool },
    SetFocus { id: i64 },
    /// The launcher gave the window the whole screen, or took it back: the Fullscreen state (xdg)
    /// or `_NET_WM_STATE_FULLSCREEN` (X11); the size follows in the next Configure.
    SetFullscreen { id: i64, on: bool },
    Touch { id: i64, action: i32, action_index: i32, time: u32, points: TouchPoints },
    Pointer { id: i64, action: i32, button: i32, x: f32, y: f32, time: u32 },
    /// An Android key code; the host maps it to evdev.
    Key { id: i64, android_keycode: i32, down: bool, time: u32 },
    Close { id: i64 },
    /// Android's clipboard text, for Linux clients.
    SetClipboardText { text: String },
    /// Typed text for the focused window's text field (`zwp_text_input_v3.commit_string`).
    CommitText { id: i64, text: String },
    /// Composing text for the focused window's text field; `cursor` is a UTF-16 index, -1 none.
    SetPreedit { id: i64, text: String, cursor: i32 },
    /// UTF-16 code units to delete around the cursor of the focused window's text field.
    DeleteSurrounding { id: i64, before: i32, after: i32 },
    /// Debug: write the window's shown pixels as a PNG to `path` (checked by the service).
    Dump { id: i64, path: String },
    /// Debug: write `lent::check_line` for the newest window of `app_id` to `path` (checked by the service).
    LentCheck { app_id: String, path: String },
}

pub struct StartConfig {
    pub socket_path: PathBuf,
    pub output_width: i32,
    pub output_height: i32,
    pub scale: f64,
    pub frame_period: Duration,
    pub xwayland: Option<super::xwayland::XwaylandConfig>,
    /// A socket the launcher already listens on at `socket_path`, handed over to be accepted on;
    /// None binds `socket_path` here. An adopted socket is left in place on stop: the launcher
    /// keeps listening on it.
    pub listen_fd: Option<OwnedFd>,
}

/// Where clients connect: a socket bound here (its drop removes it and its lock), or the
/// launcher's, adopted.
enum Listener {
    Bound(ListeningSocket),
    Adopted(std::os::unix::net::UnixListener),
}

impl Listener {
    fn accept(&self) -> std::io::Result<Option<UnixStream>> {
        match self {
            Listener::Bound(l) => l.accept(),
            Listener::Adopted(l) => match l.accept() {
                Ok((stream, _)) => Ok(Some(stream)),
                Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => Ok(None),
                Err(e) => Err(e),
            },
        }
    }
}

impl std::os::fd::AsFd for Listener {
    fn as_fd(&self) -> std::os::fd::BorrowedFd<'_> {
        match self {
            Listener::Bound(l) => l.as_fd(),
            Listener::Adopted(l) => l.as_fd(),
        }
    }
}

/// The running compositor as Java's thread sees it.
pub struct HostHandle {
    pub sender: Sender<Command>,
    pub signal: LoopSignal,
    pub thread: std::thread::JoinHandle<()>,
    /// Set before a requested stop, so the thread's end is not reported as a death.
    pub stopping: Arc<AtomicBool>,
}

/// Reports the compositor thread's unrequested end to Java; `true` when it panicked.
pub type EndReporter = Box<dyn FnOnce(bool)>;

#[derive(Default)]
pub struct ClientState {
    pub compositor_state: CompositorClientState,
}

impl ClientData for ClientState {
    fn initialized(&self, _client_id: ClientId) {}
    fn disconnected(&self, _client_id: ClientId, reason: DisconnectReason) {
        // A client the host drops for breaking the protocol sees only a reset connection; the
        // reason is logged here, where a bug report can show it.
        if let DisconnectReason::ProtocolError(e) = reason {
            lwarn!("client dropped: protocol error {} on {}@{}: {}", e.code, e.object_interface, e.object_id, e.message);
        }
    }
}

#[derive(Default)]
struct CopyStats {
    frames: u32,
    copy_us_sum: u64,
    copy_us_max: u64,
    total_us_sum: u64,
    last_copy_us: u64,
}

/// What a toplevel is to the protocol: an xdg_toplevel, or an X11 window from Xwayland.
pub enum Shell {
    Xdg(ToplevelSurface),
    X11(X11Surface),
    /// A `zwlr_layer_shell_v1` surface on the overlay or top layer, with its namespace.
    Layer(LayerSurface, String),
}

impl Shell {
    /// An X11 window has a wl_surface only once Xwayland has associated one.
    pub fn wl_surface(&self) -> Option<WlSurface> {
        match self {
            Shell::Xdg(t) => Some(t.wl_surface().clone()),
            Shell::X11(w) => w.wl_surface(),
            Shell::Layer(l, _) => Some(l.wl_surface().clone()),
        }
    }

    fn keyboard_focus(&self) -> KeyboardFocus {
        match self {
            Shell::Xdg(t) => KeyboardFocus::Wl(t.wl_surface().clone()),
            Shell::X11(w) => KeyboardFocus::X11(w.clone()),
            Shell::Layer(l, _) => KeyboardFocus::Wl(l.wl_surface().clone()),
        }
    }

    /// The committed xdg window geometry; X11 windows have none.
    fn geometry(&self) -> Option<Rect> {
        match self {
            Shell::Xdg(t) => with_states(t.wl_surface(), |states| {
                states
                    .cached_state
                    .get::<SurfaceCachedState>()
                    .current()
                    .geometry
                    .map(|g| (g.loc.x, g.loc.y, g.size.w, g.size.h))
            }),
            Shell::X11(_) | Shell::Layer(..) => None,
        }
    }

    fn is(&self, surface: &WlSurface) -> bool {
        match self {
            Shell::Xdg(t) => t.wl_surface() == surface,
            Shell::X11(w) => w.wl_surface().as_ref() == Some(surface),
            Shell::Layer(l, _) => l.wl_surface() == surface,
        }
    }

    fn is_x11(&self) -> bool {
        matches!(self, Shell::X11(_))
    }

    /// The shown frame answers the size of the latest configure, so a frame bigger than the view
    /// is the client's own minimum, not a frame of an older, larger configure. `answered` is the
    /// configure size that frame committed when it came through `InFlight` (later commits answered
    /// later configures); None reads the latest commit's. X windows are resized by the X server
    /// at once.
    fn caught_up_with(&self, answered: Option<Option<smithay::utils::Size<i32, smithay::utils::Logical>>>) -> bool {
        match self {
            Shell::Xdg(t) => with_states(t.wl_surface(), |states| {
                let Some(data) = states.data_map.get::<XdgToplevelSurfaceData>() else { return true };
                let Ok(a) = data.lock() else { return true };
                let asked = a.server_pending.as_ref().unwrap_or_else(|| a.current_server_state()).size;
                asked == answered.unwrap_or(a.current.size)
            }),
            Shell::X11(_) | Shell::Layer(..) => true,
        }
    }

    /// The configure size the latest commit answered, for a frame that waits for its fence.
    fn answered(&self) -> Option<smithay::utils::Size<i32, smithay::utils::Logical>> {
        match self {
            Shell::Xdg(t) => with_states(t.wl_surface(), |states| {
                states.data_map.get::<XdgToplevelSurfaceData>().and_then(|d| d.lock().ok().and_then(|a| a.current.size))
            }),
            Shell::X11(_) | Shell::Layer(..) => None,
        }
    }

    fn names(&self) -> (String, String) {
        let (title, app_id) = match self {
            Shell::Xdg(t) => toplevel_names(t),
            Shell::X11(w) => (w.title(), w.class()),
            Shell::Layer(_, namespace) => (String::new(), namespace.clone()),
        };
        (capped(title), capped(app_id))
    }

    /// The client's process id, 0 when unknown.
    fn client_pid(&self, dh: &DisplayHandle) -> i32 {
        match self {
            Shell::Layer(l, _) => l
                .wl_surface()
                .client()
                .and_then(|c| c.get_credentials(dh).ok())
                .map(|c| c.pid)
                .unwrap_or(0),
            Shell::Xdg(t) => t
                .wl_surface()
                .client()
                .and_then(|c| c.get_credentials(dh).ok())
                .map(|c| c.pid)
                .unwrap_or(0),
            Shell::X11(w) => w.pid().and_then(|p| i32::try_from(p).ok()).unwrap_or(0),
        }
    }

    fn is_initial_configure_sent(&self) -> bool {
        match self {
            Shell::Xdg(t) => t.is_initial_configure_sent(),
            Shell::X11(_) => true,
            Shell::Layer(l, _) => {
                with_states(l.wl_surface(), |states| states.data_map.get::<LayerSurfaceData>().is_some_and(|d| d.lock().is_ok_and(|a| a.initial_configure_sent)))
            }
        }
    }

    fn send_configure(&self) {
        match self {
            Shell::Xdg(t) => {
                t.send_configure();
            }
            Shell::X11(w) => {
                let _ = w.configure(None);
            }
            Shell::Layer(l, _) => {
                l.send_configure();
            }
        }
    }

    /// Asks for a window of `size` (None: the client picks): logical units for xdg, pixels for
    /// X11, which has no "client picks" and keeps its size. `bounds` is the pane, xdg only.
    fn configure(&self, size: Option<(i32, i32)>, bounds: (i32, i32), activated: bool) {
        match self {
            Shell::Xdg(t) => {
                t.with_pending_state(|s| {
                    s.size = size.map(Into::into);
                    s.bounds = Some(bounds.into());
                    if activated {
                        s.states.set(xdg_toplevel::State::Activated);
                    } else {
                        s.states.unset(xdg_toplevel::State::Activated);
                    }
                    s.states.set(xdg_toplevel::State::TiledLeft);
                    s.states.set(xdg_toplevel::State::TiledRight);
                    s.states.set(xdg_toplevel::State::TiledTop);
                    s.states.set(xdg_toplevel::State::TiledBottom);
                });
                if t.is_initial_configure_sent() {
                    t.send_pending_configure();
                }
            }
            Shell::X11(w) => {
                if let Some(size) = size {
                    let loc = w.geometry().loc;
                    let _ = w.configure(Rectangle::new(loc, size.into()));
                }
            }
            // A layer surface keeps the size it was configured with (its request and anchors);
            // the view's size changes do not resize it.
            Shell::Layer(..) => {}
        }
    }

    /// The window's size limits in logical px (xdg) or px (X11); 0 on an axis is unset.
    fn size_limits(&self) -> ((i32, i32), (i32, i32)) {
        match self {
            Shell::Xdg(t) => with_states(t.wl_surface(), |states| {
                let mut guard = states.cached_state.get::<SurfaceCachedState>();
                let c = guard.current();
                ((c.min_size.w, c.min_size.h), (c.max_size.w, c.max_size.h))
            }),
            Shell::Layer(..) => ((0, 0), (0, 0)),
            Shell::X11(w) => {
                let h = w.size_hints();
                let get = |f: fn(&smithay::reexports::x11rb::properties::WmSizeHints) -> Option<(i32, i32)>| {
                    h.as_ref().and_then(f).unwrap_or((0, 0))
                };
                (get(|h| h.min_size), get(|h| h.max_size))
            }
        }
    }

    /// Only the keyboard-focus window is told it is active (focused chrome, caret).
    fn set_activated(&self, activated: bool) {
        match self {
            Shell::Xdg(t) => {
                t.with_pending_state(|s| {
                    if activated {
                        s.states.set(xdg_toplevel::State::Activated);
                    } else {
                        s.states.unset(xdg_toplevel::State::Activated);
                    }
                });
                if t.is_initial_configure_sent() {
                    t.send_pending_configure();
                }
            }
            Shell::X11(w) => {
                let _ = w.set_activated(activated);
            }
            Shell::Layer(..) => {}
        }
    }
}

fn capped(mut s: String) -> String {
    if let Some((cut, _)) = s.char_indices().nth(MAX_NAME_CHARS) {
        s.truncate(cut);
    }
    s
}

pub struct Toplevel {
    /// 0 until the toplevel is announced to Java; a new id each time it is (re)mapped.
    pub id: i64,
    pub shell: Shell,
    announced: bool,
    /// On its way to the launcher's screen (`window_class::opening_after`): created or given a
    /// first configure, and not yet announced or withdrawn. Holds off an idle stop.
    opening: bool,
    /// The launcher was told this window holds an idle inhibitor (`State::refresh_inhibit`).
    pub inhibiting: bool,
    /// The launcher was told this X11 window's urgency hint is set (`activation::urgency_change`).
    pub urgent: bool,
    /// The icon the app set at run time, and whether the launcher has heard it.
    icon: crate::toplevel_icon::WindowIcon,
    /// `xdg_toplevel_icon_v1.set_icon` came in: the next root commit reads the icon.
    icon_asked: bool,
    /// What the launcher waits to hear about this window's posts (a Surface hand-over, opacity).
    handover: crate::handover::Handover,
    /// The last post's pixels were all opaque, but for corner squares of `posted_corner` launcher
    /// pixels (`opaque::clear_corner`); read right after a post.
    posted_opaque: bool,
    /// The side of the corner squares the last post leaves see-through, launcher pixels (0: none).
    posted_corner: u32,
    /// The solid colours of the last post's first and last row (`edge_rows`, 0 for not solid); a
    /// tree with parts of its own has none, menus over the window leave them. Told to the launcher when they change, like the opacity.
    posted_edges: (u32, u32),
    /// Presentation feedback of the frames committed and not yet posted, with the surface each
    /// belongs to: answered when the toplevel next posts, discarded when that never comes.
    feedback: Vec<(WlSurface, PresentationFeedbackCallback)>,
    /// Where its frames go: the launcher's view or its own layer.
    presenter: Presenter,
    /// The layer bytes the launcher was last told.
    told_layer_bytes: u64,
    /// The launcher's setVisible; drawn only while visible and with a window.
    visible: bool,
    view_size: Option<(i32, i32)>,
    /// Decided before the first configure and again, for good, at the first buffer (xdg), or at
    /// the map request (X11).
    class: WindowClass,
    /// The launcher shows it full screen (its SetFullscreen).
    pub fullscreen: bool,
    /// Since when it has had its first buffer and waits for its xdg parent's announce
    /// (`announce_or_wait`); None when it does not wait.
    parent_wait: Option<Instant>,
    /// It asked for full screen before it was announced; the launcher hears it at announce.
    pub asked_fullscreen: bool,
    /// It asked for full screen, or to leave it, and waits for the configure that answers.
    owes_fullscreen: bool,
    /// The scale the launcher shows this toplevel at: its app's own, else the screen's density.
    scale: f64,
    /// A Wayland desktop's window (`pixel_clients`), decided at the first configure: a pane
    /// taken from the page is in real pixels (scale 1).
    pixel: bool,
    /// The output's integer scale, which a client that reads only `wl_output` draws at.
    output_integer: i32,
    /// The last root commit's surface state, for mapping logical to buffer pixels.
    buffer_scale: i32,
    viewport_src: Option<RectF>,
    viewport_dst: Option<(i32, i32)>,
    /// xdg_surface.set_window_geometry as last committed (None for X11 windows).
    geometry: Option<Rect>,
    /// The part of the buffer shown, in logical coordinates, for input.
    content: RectF,
    /// The whole buffer and the posted rectangle of the last copy, for the log.
    buffer_size: (i32, i32),
    shown: Rect,
    /// The size last reported to Java.
    reported_size: (i32, i32),
    /// The least size last reported to Java (`tell_least_size`).
    told_least: (i32, i32),
    /// The size limit was hit; logged once per toplevel.
    clamp_logged: bool,
    /// The buffer kinds the log has named for this window.
    kinds_named: crate::lent::KindsNamed<Kind>,
    paced: Paced<WlBuffer, WlCallback>,
    /// Fenced commits still being drawn, each with the state that takes effect with it.
    in_flight: InFlight<WlBuffer, std::os::fd::OwnedFd, Deferred>,
    /// The same for the window's other surfaces (popups, subsurfaces), per surface.
    part_flight: Vec<(WlSurface, InFlight<WlBuffer, std::os::fd::OwnedFd, DrawState>)>,
    /// The configure size the shown frame answered, when it came through `in_flight`: the
    /// commits after it answered later configures (`Shell::caught_up_with`).
    shown_answered: Option<Option<smithay::utils::Size<i32, smithay::utils::Logical>>>,
    /// The root buffer's logical size and density, for composing a view of many surfaces.
    root_draw: DrawState,
    /// Every other surface of the view that holds a buffer. Empty means the single-copy path.
    parts: Vec<Part>,
    /// The surfaces the last composed view had, so a change is logged once.
    layer_count: usize,
    /// What the last composed frame drew and what changed since.
    tree: TreeDamage<WlSurface, WlBuffer>,
    /// A tap outside a grabbing popup dismissed it: the rest of that touch sequence, or that
    /// button's release, goes nowhere.
    swallow_touch: bool,
    swallow_button: bool,
    /// The touch sequence's route: real touch, or the pointer for a client without wl_touch.
    touch_pointer: TouchPointer,
    /// The pointer's last position in the root surface's logical coordinates.
    pointer_at: (f64, f64),
    stats: CopyStats,
    /// Buffer commits on the root surface and successful posts, for the trace counters.
    commits: u64,
    posts: u64,
    /// When the window was first given somewhere to show, until its first frame is there
    /// (`holds_first`).
    first_since: Option<Instant>,
    /// The posts that were lent frames shown with no copy (`post_lent` succeeded).
    posts_lent: u64,
    last_log: Instant,
}

impl Toplevel {
    /// The class the window was announced with; the X11 resize path reads it.
    pub fn class(&self) -> WindowClass {
        self.class
    }

    /// `own` cut to `view` as far as the client can draw itself (`geometry::kept_size`), in its own units.
    pub fn kept_size(&self, own: (i32, i32), view: (i32, i32)) -> (i32, i32) {
        crate::geometry::kept_size(own, view, self.shell.size_limits().0)
    }

    /// The size the client last gave itself (xdg window geometry, logical; X11 geometry, px),
    /// or None while it has none. A non-Main window keeps it when the pane changes.
    fn own_size(&self) -> Option<(i32, i32)> {
        match &self.shell {
            Shell::Xdg(_) => self.geometry.map(|g| (g.2, g.3)),
            Shell::Layer(..) => None,
            Shell::X11(w) => {
                let s = w.geometry().size;
                (s.w > 0 && s.h > 0).then_some((s.w, s.h))
            }
        }
    }

    fn is_shown(&self) -> bool {
        self.visible && self.presenter.has_target()
    }

    /// The buffer and placement of `surface` when it is part of this view and holds one.
    fn draw_of(&self, surface: &WlSurface) -> Option<(WlBuffer, DrawState)> {
        if self.shell.is(surface) {
            return self.paced.current().map(|b| (b.clone(), self.root_draw));
        }
        self.parts.iter().find(|p| p.surface == *surface).map(|p| (p.buffer.clone(), p.draw))
    }

    /// Whether `buffer` must not go back to its client yet.
    fn holds(&self, buffer: &WlBuffer) -> bool {
        (self.paced.current() == Some(buffer) && !self.paced.given_back())
            || self.parts.iter().any(|p| p.buffer == *buffer)
            || self.in_flight.holds(buffer)
            || self.part_flight.iter().any(|(_, q)| q.holds(buffer))
    }

    /// Whether a Main window's first frame waits: it was drawn before the app heard its size, and
    /// would fill the view stretched (`paced::holds_first`).
    fn holds_first(&mut self, now: Instant) -> bool {
        let Some(since) = self.first_since else { return false };
        let holds = self.class == WindowClass::Main && holds_first(self.caught_up(), now.duration_since(since));
        if !holds {
            self.first_since = None;
        }
        holds
    }

    /// `Shell::caught_up_with` for the frame shown.
    fn caught_up(&self) -> bool {
        self.shell.caught_up_with(self.shown_answered)
    }

    /// Every commit still waiting for its fence goes back unshown.
    fn drain_waiting(&mut self, unshown: &mut Vec<WlBuffer>) {
        self.in_flight.drain(unshown);
        for (_, mut q) in self.part_flight.drain(..) {
            q.drain(unshown);
        }
    }
}

/// What a fenced commit applies to its window once its fence has signalled, with its buffer:
/// double-buffered state, so the frame shown always matches its own size and geometry.
struct Deferred {
    geometry: Option<Rect>,
    answered: Option<smithay::utils::Size<i32, smithay::utils::Logical>>,
    scale: i32,
    viewport: (Option<RectF>, Option<(i32, i32)>),
    draw: DrawState,
}

/// What places a surface's buffer in its view: its logical size and how buffer pixels map to it.
#[derive(Clone, Copy, Default)]
struct DrawState {
    size: (f64, f64),
    buffer_scale: i32,
    viewport_src: Option<RectF>,
    viewport_dst: Option<(i32, i32)>,
}

impl DrawState {
    fn of(buffer: &WlBuffer, buffer_scale: i32, viewport: (Option<RectF>, Option<(i32, i32)>)) -> DrawState {
        let (w, h) = source::buffer_size(buffer).unwrap_or((0, 0));
        let map = surface_map(w, h, buffer_scale, viewport.0, viewport.1);
        DrawState { size: (map.width, map.height), buffer_scale, viewport_src: viewport.0, viewport_dst: viewport.1 }
    }
}

/// A surface of a view other than the toplevel's own (a subsurface, a popup or one of its
/// subsurfaces, an override-redirect X window), holding its buffer until the client replaces it.
struct Part {
    surface: WlSurface,
    buffer: WlBuffer,
    draw: DrawState,
}

/// One mapped surface of a view, back to front, with its origin in the root surface's logical
/// coordinates.
struct Layer {
    surface: WlSurface,
    buffer: WlBuffer,
    origin: (f64, f64),
    draw: DrawState,
    /// Drawn over the window rather than part of it (popups, override-redirect X windows), so
    /// not in the content's bounding box.
    overlay: bool,
    popup: bool,
    /// Its input region in `State::hit_rects`, when asked for.
    region: Option<(usize, usize)>,
}

struct Popup {
    surface: PopupSurface,
    /// The client asked for a grab: a tap outside the popups dismisses them.
    grab: bool,
    /// popup_done was sent; it is not shown again, and goes when the client destroys it.
    dismissed: bool,
}

/// An override-redirect X window (menu, tooltip) shown in the view of the X toplevel it belongs to.
pub struct OrWindow {
    pub window: X11Surface,
    /// The owner's window id.
    pub owner: i64,
}

pub struct State {
    pub display_handle: DisplayHandle,
    pub loop_handle: LoopHandle<'static, State>,
    pub compositor_state: CompositorState,
    pub xdg_shell_state: XdgShellState,
    pub shm_state: ShmState,
    /// Held only to keep their globals alive.
    #[allow(dead_code)]
    pub output_manager_state: OutputManagerState,
    #[allow(dead_code)]
    pub fractional_scale_state: FractionalScaleManagerState,
    #[allow(dead_code)]
    pub viewporter_state: ViewporterState,
    pub dmabuf_state: DmabufState,
    #[allow(dead_code)]
    dmabuf_global: DmabufGlobal,
    /// Read-only mappings of the dmabufs clients committed, per wl_buffer.
    pub(super) maps: DmabufMaps,
    pub seat_state: SeatState<State>,
    pub data_device_state: DataDeviceState,
    /// zwp_primary_selection_v1: select-to-copy, middle-click to paste, between Linux apps only.
    pub primary_selection_state: PrimarySelectionState,
    #[allow(dead_code)]
    pub decoration_state: XdgDecorationState,
    pub xwayland_shell_state: XWaylandShellState,
    pub seat: Seat<State>,
    pub output: Output,
    output_size: (i32, i32),
    output_scale: f64,
    /// The launcher's page slot (px) and the scale a new window there gets; None until told.
    page: Option<((i32, i32), f64)>,
    /// The processes the launcher started as Wayland desktops.
    pixel_clients: PixelClients,
    /// The scale X apps are told (XSETTINGS, `Xft.dpi`): the start scale, the screen's density.
    /// One X server serves every X app, so no window's own scale moves it.
    toolkit_scale: f64,
    pub toplevels: Vec<Toplevel>,
    /// The toplevel with keyboard focus, as the launcher set it.
    pub focused: Option<i64>,
    /// xdg popups in creation order, which is their stacking order within a toplevel.
    popups: Vec<Popup>,
    pub or_windows: Vec<OrWindow>,
    /// Reused by every composed copy and hit test.
    scene: Vec<Layer>,
    hit_layers: Vec<HitLayer>,
    hit_rects: Vec<(bool, Rect)>,
    /// Buffers and frame callbacks of surfaces that are not shown (subsurfaces, popups,
    /// cursors) and of removed toplevels, let go on the next frame tick.
    loose_releases: Vec<WlBuffer>,
    /// Buffers lent to clients (`tl_buffer_pool_v1`).
    pub(super) host_buffers: super::host_buffers::HostBuffers,
    /// Lent buffers a client gave up while a layer's display may still read them.
    lent_waiting: Vec<WlBuffer>,
    loose_frames: Vec<WlCallback>,
    /// Reused by every commit and tick so neither allocates once grown.
    scratch_frames: Vec<WlCallback>,
    tick_releases: Vec<WlBuffer>,
    tick_frames: Vec<WlCallback>,
    /// Frame callbacks answered by `tick`, for the trace counter.
    callbacks: u64,
    frame_period: Duration,
    /// When a new display rate has held long enough to announce.
    refresh_follow: crate::presentation::RefreshFollow,
    /// The one frame timer and its deadline, while armed. With vsync it carries only the hidden
    /// windows' keep-alive.
    timer: Option<(RegistrationToken, Instant)>,
    /// The window the launcher's keyboard takes its colours from, and the timer of its next read.
    follow: small_picture::Follow,
    follow_timer: Option<RegistrationToken>,
    /// The display's vsync and its backstop timer; None paces shown windows from the frame timer.
    vsync: Option<super::vsync::Vsync>,
    /// When to ask for a vsync and when the backstop ticks instead; the measured refresh period.
    pacer: crate::vsync::Pacer,
    last_tick: Instant,
    last_keepalive: Instant,
    pub events: Box<dyn HostEvents>,
    /// The pointer icon last told to the launcher, and for which window.
    pointer_told: crate::cursor::Told,
    /// The window the pointer is over, set before each `pointer.motion`. `cursor_image` reads it
    /// because smithay calls that from inside `motion` while it holds the pointer's lock, so asking
    /// the pointer for its focus there would deadlock.
    pointer_window: Option<i64>,
    #[allow(dead_code)]
    cursor_shape_state: CursorShapeManagerState,
    pub xwayland: Option<super::xwayland::XwaylandState>,
    pub clip: super::clipboard::ClipState,
    /// The apps' text fields (`zwp_text_input_v3`).
    pub text_inputs: super::text_input::TextInputs,
    /// Release objects (`zwp_linux_buffer_release_v1`) waiting for their buffer to be let go.
    buffer_releases: super::acquire_fence::Releases,
    /// `xdg_activation_v1`: the tokens clients made.
    pub activation_state: XdgActivationState,
    /// `zwp_idle_inhibit_v1`, held only to keep its global alive.
    #[allow(dead_code)]
    idle_inhibit_state: IdleInhibitManagerState,
    /// The inhibitors apps hold, one per inhibitor.
    pub inhibitors: crate::idle::Inhibitors<WlSurface>,
    /// `wp_presentation`, held only to keep its global alive.
    #[allow(dead_code)]
    presentation_state: PresentationState,
    /// `xdg_toplevel_icon_v1`, held only to keep its global alive.
    #[allow(dead_code)]
    toplevel_icon_manager: XdgToplevelIconManager,
    /// `zwlr_layer_shell_v1`, held only to keep its global alive.
    #[allow(dead_code)]
    layer_shell_state: WlrLayerShellState,
    /// Reused by every commit that carries presentation feedback.
    scratch_feedback: Vec<PresentationFeedbackCallback>,
    /// Removes the listening socket and the display from the loop at stop (see `Teardown`).
    teardown: crate::teardown::Teardown,
}

pub fn spawn(
    config: StartConfig,
    events: impl FnOnce() -> Option<(Box<dyn HostEvents>, EndReporter)> + Send + 'static,
) -> std::io::Result<HostHandle> {
    let (sender, channel) = channel::channel::<Command>();
    let (signal_tx, signal_rx) = std::sync::mpsc::channel::<Result<LoopSignal, String>>();
    let stopping = Arc::new(AtomicBool::new(false));
    let stop_requested = stopping.clone();
    let thread = std::thread::Builder::new().name("tl-wayland".into()).spawn(move || {
        let Some((events, report_end)) = events() else {
            let _ = signal_tx.send(Err("cannot attach to the VM".into()));
            return;
        };
        let running = AtomicBool::new(false);
        let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| match setup(config, channel, events) {
            Ok((mut event_loop, mut state)) => {
                running.store(true, Ordering::SeqCst);
                let _ = signal_tx.send(Ok(event_loop.get_signal()));
                linfo!("compositor running");
                let run = event_loop.run(None, &mut state, |state| {
                    if let Err(e) = state.display_handle.flush_clients() {
                        lwarn!("flush_clients: {e}");
                    }
                });
                if let Err(e) = run {
                    lerror!("event loop ended with an error: {e}");
                }
                state.shutdown();
                linfo!("compositor stopped");
            }
            Err(e) => {
                let _ = signal_tx.send(Err(e.to_string()));
            }
        }));
        let panicked = result.is_err();
        if panicked {
            lerror!("compositor thread panicked; the host is down");
        }
        // Whatever ended a running host unasked (a panic, a loop error) is reported, so Java
        // clears its windows and a later start works.
        if running.load(Ordering::SeqCst) && !stop_requested.load(Ordering::SeqCst) {
            report_end(panicked);
        }
    })?;
    match signal_rx.recv() {
        Ok(Ok(signal)) => Ok(HostHandle { sender, signal, thread, stopping }),
        Ok(Err(e)) => {
            let _ = thread.join();
            Err(std::io::Error::other(e))
        }
        Err(_) => {
            let _ = thread.join();
            Err(std::io::Error::other("compositor thread died during start"))
        }
    }
}

fn setup(
    mut config: StartConfig,
    channel: Channel<Command>,
    events: Box<dyn HostEvents>,
) -> Result<(EventLoop<'static, State>, State), Box<dyn std::error::Error>> {
    let event_loop: EventLoop<'static, State> = EventLoop::try_new()?;
    let loop_handle = event_loop.handle();
    let display: Display<State> = Display::new()?;
    let dh = display.handle();

    let compositor_state = CompositorState::new::<State>(&dh);
    let xdg_shell_state = XdgShellState::new::<State>(&dh);
    // ARGB8888 and XRGB8888 are always advertised.
    let shm_state = ShmState::new::<State>(&dh, vec![]);
    let output_manager_state = OutputManagerState::new_with_xdg_output::<State>(&dh);
    let fractional_scale_state = FractionalScaleManagerState::new::<State>(&dh);
    let viewporter_state = ViewporterState::new::<State>(&dh);
    // zwp_linux_dmabuf_v1 version 3: format + modifier events, which Mesa's Vulkan WSI needs.
    // Linear only, single plane, shown by copying the mapped pixels.
    let mut dmabuf_state = DmabufState::new();
    let dmabuf_global = dmabuf_state.create_global::<State>(&dh, source::advertised_formats());
    let mut seat_state = SeatState::new();
    let data_device_state = DataDeviceState::new::<State>(&dh);
    let primary_selection_state = PrimarySelectionState::new::<State>(&dh);
    // wp_cursor_shape_v1: apps name their cursor, and the launcher shows Android's matching icon.
    let cursor_shape_state = CursorShapeManagerState::new::<State>(&dh);
    let decoration_state = XdgDecorationState::new::<State>(&dh);
    // Only Xwayland's client sees this global.
    let xwayland_shell_state = XWaylandShellState::new::<State>(&dh);
    super::text_input::create_global(&dh);
    super::acquire_fence::create_global(&dh);
    super::host_buffers::create_global(&dh);
    let activation_state = XdgActivationState::new::<State>(&dh);
    let idle_inhibit_state = IdleInhibitManagerState::new::<State>(&dh);
    // Clock 1 is CLOCK_MONOTONIC, the one `now_ms` and the post times read.
    let presentation_state = PresentationState::new::<State>(&dh, libc::CLOCK_MONOTONIC as u32);
    let mut toplevel_icon_manager = XdgToplevelIconManager::new::<State>(&dh);
    toplevel_icon_manager.add_icon_size(crate::toplevel_icon::TARGET_PX);
    let layer_shell_state = WlrLayerShellState::new::<State>(&dh);

    let mut seat = seat_state.new_wl_seat(&dh, "seat0");
    seat.add_pointer();
    seat.add_touch();
    // XKB_CONFIG_ROOT was set by nativeStart before this thread existed.
    // Without usable data libxkbcommon's context is NULL and add_keyboard crashes (see xkbroot),
    // so the seat then runs with pointer and touch only; key events find no keyboard and drop.
    let xkb_root = std::env::var_os("XKB_CONFIG_ROOT").map(std::path::PathBuf::from);
    match xkb_root.as_deref().filter(|root| crate::xkbroot::usable(root)) {
        Some(_) => match seat.add_keyboard(XkbConfig::default(), 400, 25) {
            Ok(_) => linfo!("keyboard on the seat"),
            Err(e) => lwarn!("no keyboard on the seat: {e:?}"),
        },
        None => lwarn!("no keyboard on the seat: keymap data missing at {}", xkb_root.as_deref().map_or("(XKB_CONFIG_ROOT unset)".into(), |r| r.display().to_string())),
    }

    let output = Output::new(
        "TL-1".into(),
        PhysicalProperties {
            size: (0, 0).into(),
            subpixel: Subpixel::Unknown,
            make: "Termux Launcher".into(),
            model: "Linux windows".into(),
        },
    );
    output.create_global::<State>(&dh);
    let output_size = (config.output_width.max(1), config.output_height.max(1));
    let refresh_mhz = (1_000_000_000_000u128 / config.frame_period.as_nanos().max(1)) as i32;
    let mode = OutputMode { size: output_size.into(), refresh: refresh_mhz };
    output.change_current_state(Some(mode), Some(Transform::Normal), Some(output_scale(config.scale)), Some((0, 0).into()));
    output.set_preferred(mode);

    // bind_absolute takes `<path>.lock` and removes a stale socket left by a dead host; a live
    // host keeps its lock and the bind fails instead of stealing its socket.
    let listener = match config.listen_fd.take() {
        Some(fd) => {
            let l = std::os::unix::net::UnixListener::from(fd);
            l.set_nonblocking(true)?;
            linfo!("adopted the launcher's socket at {}", config.socket_path.display());
            Listener::Adopted(l)
        }
        None => Listener::Bound(ListeningSocket::bind_absolute(config.socket_path.clone())?),
    };
    linfo!("listening on {} (scale {}, frame {:?})", config.socket_path.display(), config.scale, config.frame_period);
    let listener_token = loop_handle.insert_source(Generic::new(listener, Interest::READ, Mode::Level), |_, listener, state| {
        loop {
            match listener.accept() {
                Ok(Some(stream)) => state.insert_client(stream),
                Ok(None) => break,
                Err(e) => {
                    lwarn!("accept: {e}");
                    break;
                }
            }
        }
        Ok(PostAction::Continue)
    })?;

    let display_token = loop_handle.insert_source(Generic::new(display, Interest::READ, Mode::Level), |_, display, state| {
        // SAFETY: the display is not dropped while the source is registered.
        let display = unsafe { display.get_mut() };
        if let Err(e) = display.dispatch_clients(state) {
            lwarn!("dispatch_clients: {e}");
        }
        Ok(PostAction::Continue)
    })?;

    loop_handle.insert_source(channel, |event, _, state| {
        if let channel::Event::Msg(cmd) = event {
            state.handle_command(cmd);
        }
    })?;

    let vsync = start_vsync(&loop_handle);

    // Texts the clipboard reader threads read come back to the compositor thread here.
    let (clip_tx, clip_rx) = channel::channel::<String>();
    loop_handle.insert_source(clip_rx, |event, _, state| {
        if let channel::Event::Msg(text) = event {
            state.linux_text(text);
        }
    })?;

    let now = Instant::now();
    let mut state = State {
        display_handle: dh,
        loop_handle,
        compositor_state,
        xdg_shell_state,
        shm_state,
        output_manager_state,
        fractional_scale_state,
        viewporter_state,
        dmabuf_state,
        dmabuf_global,
        maps: DmabufMaps::default(),
        seat_state,
        data_device_state,
        primary_selection_state,
        decoration_state,
        xwayland_shell_state,
        seat,
        output,
        output_size,
        page: None,
        pixel_clients: PixelClients::default(),
        output_scale: config.scale,
        toolkit_scale: config.scale,
        toplevels: Vec::new(),
        focused: None,
        popups: Vec::new(),
        or_windows: Vec::new(),
        scene: Vec::new(),
        hit_layers: Vec::new(),
        hit_rects: Vec::new(),
        loose_releases: Vec::new(),
        host_buffers: Default::default(),
        lent_waiting: Vec::new(),
        loose_frames: Vec::new(),
        scratch_frames: Vec::new(),
        tick_releases: Vec::new(),
        tick_frames: Vec::new(),
        callbacks: 0,
        frame_period: config.frame_period,
        refresh_follow: crate::presentation::RefreshFollow::default(),
        timer: None,
        follow: Default::default(),
        follow_timer: None,
        vsync,
        pacer: crate::vsync::Pacer::new(config.frame_period),
        last_tick: now,
        last_keepalive: now,
        events,
        pointer_told: Default::default(),
        pointer_window: None,
        cursor_shape_state,
        xwayland: None,
        clip: super::clipboard::ClipState::new(clip_tx),
        text_inputs: Default::default(),
        buffer_releases: Default::default(),
        activation_state,
        idle_inhibit_state,
        inhibitors: Default::default(),
        presentation_state,
        toplevel_icon_manager,
        layer_shell_state,
        scratch_feedback: Vec::new(),
        teardown: Default::default(),
    };
    // Last in, first out: the listening socket goes (and its files with it), then the display.
    let h = state.loop_handle.clone();
    state.teardown.add(move || h.remove(display_token));
    let h = state.loop_handle.clone();
    state.teardown.add(move || h.remove(listener_token));
    if let Some(xw) = config.xwayland {
        super::xwayland::start(&mut state, xw);
    }
    Ok((event_loop, state))
}

/// The vsync thread with its ping and backstop timer in the compositor's loop; None (frames
/// follow the timer, as before) when any part is missing.
fn start_vsync(loop_handle: &LoopHandle<'static, State>) -> Option<super::vsync::Vsync> {
    let (vsync, ping, timer) = super::vsync::Vsync::start(VSYNC_NICE)?;
    let ping_token = match loop_handle.insert_source(ping, |_, _, state| state.on_vsync()) {
        Ok(t) => t,
        Err(e) => {
            lwarn!("vsync: ping source: {}", e.error);
            return None;
        }
    };
    let backstop = Generic::new(timer, Interest::READ, Mode::Level);
    if let Err(e) = loop_handle.insert_source(backstop, |_, fd, state| {
        super::vsync::drain_timer(fd);
        state.on_backstop();
        Ok(PostAction::Continue)
    }) {
        lwarn!("vsync: backstop source: {}", e.error);
        loop_handle.remove(ping_token);
        return None;
    }
    Some(vsync)
}

fn output_scale(scale: f64) -> Scale {
    Scale::Custom { advertised_integer: integer_scale(scale), fractional: scale }
}

/// CLOCK_MONOTONIC in milliseconds, the clock of Android's event times (uptimeMillis), cut to
/// the protocol's 32 bits.
pub fn now_ms() -> u32 {
    let mut ts = libc::timespec { tv_sec: 0, tv_nsec: 0 };
    // SAFETY: a valid out pointer to a timespec on this stack.
    unsafe { libc::clock_gettime(libc::CLOCK_MONOTONIC, &mut ts) };
    (ts.tv_sec as u64).wrapping_mul(1000).wrapping_add(ts.tv_nsec as u64 / 1_000_000) as u32
}

impl State {
    /// The scale X apps under Xwayland are told; it never follows a window.
    pub fn toolkit_scale(&self) -> f64 {
        self.toolkit_scale
    }

    /// The one output's scale, which clients that know only `wl_output` draw at. Each toplevel
    /// learns its integer, so its post limit leaves room for such a client's buffer.
    fn set_output_scale(&mut self, scale: f64) {
        if scale == self.output_scale {
            return;
        }
        self.output_scale = scale;
        self.output.change_current_state(None, None, Some(output_scale(scale)), None);
        let integer = integer_scale(scale);
        for t in &mut self.toplevels {
            t.output_integer = integer;
        }
    }

    pub fn insert_client(&mut self, stream: UnixStream) {
        if let Err(e) = self.display_handle.insert_client(stream, Arc::new(ClientState::default())) {
            lwarn!("insert_client: {e}");
        }
    }

    fn shutdown(&mut self) {
        // The vsync thread ends; nothing more is asked.
        self.vsync = None;
        super::xwayland::stop(self);
        let mut releases = std::mem::take(&mut self.tick_releases);
        let mut frames = std::mem::take(&mut self.tick_frames);
        for mut t in self.toplevels.drain(..) {
            t.drain_waiting(&mut releases);
            t.paced.take_all(&mut releases, &mut frames);
            releases.extend(t.parts.drain(..).map(|p| p.buffer));
        }
        releases.append(&mut self.loose_releases);
        for b in releases {
            self.buffer_releases.let_go(&b);
            if b.is_alive() {
                b.release();
            }
        }
        self.maps.clear();
        self.teardown.run();
    }

    /// Debug: writes what toplevel `id` shows (its held buffer, cropped and cut like a copy,
    /// before the Surface) to `path` as a PNG, and logs the path and size.
    fn dump(&mut self, id: i64, path: &str) {
        let Some(i) = self.toplevel_index(id) else {
            lwarn!("dump: no window {id}");
            return;
        };
        let Some(buffer) = self.toplevels[i].paced.current().cloned() else {
            lwarn!("dump: window {id} has no frame");
            return;
        };
        if !self.toplevels[i].parts.is_empty() {
            self.dump_tree(i, id, path);
            return;
        }
        let layout = Layout::of(&self.toplevels[i], self.output_size);
        let result = source::with_pixels(&buffer, &mut self.maps, |ptr, len, desc| {
            let (shown, _, _) = shown_rect(layout, desc)?;
            let (start, bytes) = content_span(usize::try_from(desc.offset).ok()?, desc.stride as usize, shown, len)?;
            // SAFETY: the mapping lives for this closure and content_span checked the range.
            let src = unsafe { std::slice::from_raw_parts(ptr.add(start), bytes) };
            let (w, h) = (shown.2 as usize, shown.3 as usize);
            let mut rgba = vec![0u8; w * h * 4];
            pixels::convert(src, desc.stride as usize, &mut rgba, w * 4, w, h, desc.format);
            Some((png::encode_rgba(w as u32, h as u32, &rgba)?, shown, desc.kind))
        });
        match result {
            Ok(Some((png, shown, kind))) => match std::fs::write(path, &png) {
                Ok(()) => linfo!("dump window={id} kind={} size={}x{} bytes={} path={path}", kind.name(), shown.2, shown.3, png.len()),
                Err(e) => lwarn!("dump window={id}: cannot write {path}: {e}"),
            },
            Ok(None) => lwarn!("dump window={id}: its buffer cannot be read"),
            Err(e) => lwarn!("dump window={id}: {e}"),
        }
    }

    /// Debug: answers the launcher's lent-frames check for the newest window of `app_id`: how many
    /// frames it posted, how many of those were lent with no copy, and whether the frame it shows
    /// has the picture of tl-gl-check. One `lent::check_line` in `path`, written whole (renamed
    /// into place) so the reader never sees half of it.
    fn lent_check(&mut self, app_id: &str, path: &str) {
        let found = self.toplevels.iter().enumerate().filter(|(_, t)| t.announced && t.shell.names().1 == app_id).max_by_key(|(_, t)| t.id).map(|(i, _)| i);
        let line = match found {
            None => lent::check_line(None),
            Some(i) => {
                let (posts, lent) = (self.toplevels[i].posts, self.toplevels[i].posts_lent);
                let verdict = match self.toplevels[i].paced.current().cloned() {
                    None => Err("no frame".to_string()),
                    Some(buffer) => {
                        let layout = Layout::of(&self.toplevels[i], self.output_size);
                        let read = source::with_pixels(&buffer, &mut self.maps, |ptr, len, desc| {
                            let (shown, _, _) = shown_rect(layout, desc)?;
                            let (start, bytes) = content_span(usize::try_from(desc.offset).ok()?, desc.stride as usize, shown, len)?;
                            // SAFETY: the mapping lives for this closure and content_span checked the range.
                            let src = unsafe { std::slice::from_raw_parts(ptr.add(start), bytes) };
                            let (w, h) = (shown.2 as usize, shown.3 as usize);
                            let mut rgba = vec![0u8; w * h * 4];
                            pixels::convert(src, desc.stride as usize, &mut rgba, w * 4, w, h, desc.format);
                            Some(lent::check_pattern(&rgba, w * 4, w, h))
                        });
                        match read {
                            Ok(Some(v)) => v,
                            Ok(None) => Err("its buffer cannot be read".to_string()),
                            Err(e) => Err(e.to_string()),
                        }
                    }
                };
                lent::check_line(Some((posts, lent, verdict)))
            }
        };
        let tmp = format!("{path}.tmp");
        if let Err(e) = std::fs::write(&tmp, line.as_bytes()).and_then(|()| std::fs::rename(&tmp, path)) {
            lwarn!("lent check: cannot write {path}: {e}");
        }
    }

    /// Reads the followed window's small picture when it is due and tells the launcher when it
    /// changed; due later, a timer reads it then.
    fn read_followed(&mut self) {
        let now = Instant::now();
        let Some(due) = self.follow.due(now) else { return };
        if due > now {
            if self.follow_timer.is_none() {
                let timer = self.loop_handle.insert_source(Timer::from_deadline(due), |_, _, state| {
                    state.follow_timer = None;
                    state.read_followed();
                    TimeoutAction::Drop
                });
                self.follow_timer = timer.map_err(|e| lwarn!("picture timer: {e}")).ok();
            }
            return;
        }
        let picture = self.toplevel_index(self.follow.id()).and_then(|i| self.small_picture(i));
        if self.follow.read(now, picture) {
            self.tell_picture();
        }
    }

    fn tell_picture(&mut self) {
        if let Some((size, pixels)) = self.follow.told() {
            self.events.window_picture(self.follow.id(), size, pixels);
        }
    }

    /// What toplevel `i` shows, without the menus over it, drawn at `small_picture::size`: an empty
    /// picture when its buffers cannot be read, None while it shows nothing yet.
    fn small_picture(&mut self, i: usize) -> Option<((i32, i32), Vec<i32>)> {
        let _span = TraceSection::begin(b"Wl.smallPicture\0");
        self.build_scene(i, false);
        let (canvas, origin, k, _) = self.canvas(i)?;
        let (w, h) = small_picture::size(canvas)?;
        let k = (k.0 * w as f64 / canvas.0 as f64, k.1 * h as f64 / canvas.1 as f64);
        let mut rgba = vec![0u8; w as usize * h as usize * 4];
        let scene = std::mem::take(&mut self.scene);
        let own = scene.iter().take_while(|l| !l.overlay).count();
        let read = compose_into(&scene[..own], &mut self.maps, &mut rgba, w as usize * 4, &(0, 0, w, h).into(), origin, k);
        self.scene = scene;
        Some(if read { ((w, h), small_picture::argb(&rgba)) } else { small_picture::unreadable() })
    }

    /// `dump` for a view of many surfaces: the composed canvas, exactly as a copy draws it.
    fn dump_tree(&mut self, i: usize, id: i64, path: &str) {
        self.build_scene(i, false);
        let Some((canvas, origin, k, _)) = self.canvas(i) else {
            lwarn!("dump window={id}: nothing to show");
            return;
        };
        let (w, h) = (canvas.0 as usize, canvas.1 as usize);
        let mut rgba = vec![0u8; w * h * 4];
        let scene = std::mem::take(&mut self.scene);
        compose_into(&scene, &mut self.maps, &mut rgba, w * 4, &(0, 0, canvas.0, canvas.1).into(), origin, k);
        let (layers, over) = (scene.len(), scene.iter().filter(|l| l.overlay).count());
        self.scene = scene;
        match png::encode_rgba(w as u32, h as u32, &rgba) {
            Some(png) => match std::fs::write(path, &png) {
                Ok(()) => linfo!("dump window={id} kind=tree surfaces={layers} over={over} size={w}x{h} bytes={} path={path}", png.len()),
                Err(e) => lwarn!("dump window={id}: cannot write {path}: {e}"),
            },
            None => lwarn!("dump window={id}: cannot encode {w}x{h}"),
        }
    }

    pub fn toplevel_index(&self, id: i64) -> Option<usize> {
        if id <= 0 {
            return None;
        }
        self.toplevels.iter().position(|t| t.id == id && t.announced)
    }

    pub fn toplevel_index_for(&self, surface: &WlSurface) -> Option<usize> {
        self.toplevels.iter().position(|t| t.shell.is(surface))
    }

    pub fn view_size(&self, i: usize) -> Option<(i32, i32)> {
        self.toplevels[i].view_size
    }

    fn handle_command(&mut self, cmd: Command) {
        match cmd {
            Command::SetWindow { id, window, token } => self.set_window(id, window, token),
            Command::SetLayer { id, parent, token } => self.set_layer(id, parent, token),
            Command::UseView { id } => self.use_view(id),
            Command::FollowPicture { id, live } => {
                if self.follow.set(id, live) {
                    self.tell_picture();
                }
                self.read_followed();
            }
            Command::Configure { id, width, height, scale } => self.configure(id, width, height, scale),
            Command::PageSize { width, height, scale } => {
                self.page = (width > 0 && height > 0).then_some(((width, height), scale));
            }
            Command::PixelClient { pid, on } => self.pixel_clients.mark(pid, on),
            Command::SetVisible { id, visible } => self.set_visible(id, visible),
            Command::SetFocus { id } => self.set_focus(id),
            Command::SetFullscreen { id, on } => self.set_fullscreen(id, on),
            Command::Touch { id, action, action_index, time, points } => self.touch(id, action, action_index, time, &points),
            Command::Pointer { id, action, button, x, y, time } => self.pointer(id, action, button, x, y, time),
            Command::Key { id, android_keycode, down, time } => self.key(id, android_keycode, down, time),
            Command::Close { id } => self.close(id),
            Command::SetClipboardText { text } => self.set_android_text(text),
            Command::CommitText { id, text } => self.commit_text(id, text),
            Command::SetPreedit { id, text, cursor } => self.set_preedit(id, text, cursor),
            Command::DeleteSurrounding { id, before, after } => self.delete_surrounding(id, before, after),
            Command::Dump { id, path } => self.dump(id, &path),
            Command::LentCheck { app_id, path } => self.lent_check(&app_id, &path),
            Command::IdleStop { announced_only, signal, stopping, reply } => self.idle_stop(announced_only, signal, stopping, reply),
        }
    }

    fn set_window(&mut self, id: i64, window: Option<NativeWindow>, token: i32) {
        let Some(i) = self.toplevel_index(id) else { return };
        let has_window = window.is_some();
        let t = &mut self.toplevels[i];
        // While the window is on its layer the view only waits: nothing is posted to it.
        let on_layer = t.presenter.on_layer();
        let fresh = t.presenter.set_view(window);
        if fresh && t.posts == 0 {
            t.first_since = Some(Instant::now());
        }
        if !on_layer {
            t.handover.set_target(token, has_window);
        }
        if fresh {
            self.show_held(i);
        }
        self.schedule();
    }

    /// The window's frames go to a fresh, blank target: show the held buffer on the next tick.
    fn show_held(&mut self, i: usize) {
        if !self.toplevels[i].paced.repaint() && self.toplevels[i].shell.is_initial_configure_sent() {
            // Nothing held yet: a configure makes most clients draw.
            self.toplevels[i].shell.send_configure();
        }
    }

    /// The launcher's layer for window `id`: made under `parent` and shown from the next tick (the
    /// launcher hears `token` once its first frame is on it), or let go (None).
    fn set_layer(&mut self, id: i64, parent: Option<NativeWindow>, token: i32) {
        let Some(i) = self.toplevel_index(id) else { return };
        match parent {
            Some(parent) => match OwnLayer::create(parent) {
                Some(layer) => {
                    linfo!("toplevel {id}: on its own layer");
                    let t = &mut self.toplevels[i];
                    t.presenter.set_layer(Some(layer));
                    t.handover.set_target(token, true);
                    self.show_held(i);
                }
                None => self.events.layer_lost(id),
            },
            None => {
                let t = &mut self.toplevels[i];
                let was_on = t.presenter.on_layer();
                t.presenter.set_layer(None);
                if t.told_layer_bytes != 0 {
                    t.told_layer_bytes = 0;
                    self.events.layer_bytes(id, 0);
                }
                if was_on {
                    let t = &mut self.toplevels[i];
                    t.handover.set_target(0, t.presenter.has_target());
                    self.show_held(i);
                }
            }
        }
        self.schedule();
    }

    /// Window `id`'s frames go to its view again; its layer keeps its last frame until let go.
    fn use_view(&mut self, id: i64) {
        let Some(i) = self.toplevel_index(id) else { return };
        let t = &mut self.toplevels[i];
        if !t.presenter.on_layer() {
            return;
        }
        t.presenter.use_view();
        t.handover.set_target(0, t.presenter.has_target());
        self.show_held(i);
        self.schedule();
    }

    /// After a post reached toplevel `i`'s Surface: the launcher hears the hand-over token it waits
    /// for (once) and the posted pixels' opacity when it changed.
    fn tell_handover(&mut self, i: usize) {
        let t = &mut self.toplevels[i];
        let (id, announced) = (t.id, t.announced);
        let (token, opaque) = t.handover.posted(t.posted_opaque);
        if !announced {
            return;
        }
        // The corner first: the launcher never hears "opaque" without the corners it leaves clear.
        if let Some(corner) = t.handover.posted_corner(t.posted_corner) {
            self.events.window_clear_corner(id, corner as i32);
        }
        if let Some(opaque) = opaque {
            self.events.window_opaque(id, opaque);
        }
        if let Some((top, bottom)) = t.handover.posted_edges(t.posted_edges) {
            self.events.window_edge_rows(id, top, bottom);
        }
        if let Some(token) = token {
            self.events.surface_presented(id, token);
        }
    }

    fn set_visible(&mut self, id: i64, visible: bool) {
        let Some(i) = self.toplevel_index(id) else { return };
        self.toplevels[i].visible = visible;
        trace_counter("Wl.shown", Some(id), visible as i64);
        if !visible {
            self.dismiss_popups(i);
        } else if !self.toplevels[i].shell.is_x11() {
            // The shown window's scale is the output's, for its clients that read only that.
            self.set_output_scale(self.toplevels[i].scale);
        }
        // Shown again: what was committed while hidden is still dirty and is copied now.
        self.schedule();
    }

    /// Sets or clears the full-screen state the launcher decided; the size comes with the view's
    /// next configure. An app that asked is answered, also when nothing changes.
    fn set_fullscreen(&mut self, id: i64, on: bool) {
        let Some(i) = self.toplevel_index(id) else { return };
        let t = &mut self.toplevels[i];
        let owed = std::mem::take(&mut t.owes_fullscreen);
        if t.fullscreen == on && !owed {
            return;
        }
        t.fullscreen = on;
        match &t.shell {
            Shell::Xdg(x) => {
                x.with_pending_state(|s| {
                    if on {
                        s.states.set(xdg_toplevel::State::Fullscreen);
                    } else {
                        s.states.unset(xdg_toplevel::State::Fullscreen);
                    }
                });
                if x.is_initial_configure_sent() {
                    if owed {
                        x.send_configure();
                    } else {
                        x.send_pending_configure();
                    }
                }
            }
            Shell::X11(w) => {
                let _ = w.set_fullscreen(on);
            }
            Shell::Layer(..) => {}
        }
    }

    /// An xdg client asks for full screen or to leave it. The launcher's choice is the one answer it
    /// gets: a configure sent before that would say no, which a browser takes as final. One the
    /// launcher does not know yet is answered with the state as it stands.
    fn ask_fullscreen(&mut self, surface: ToplevelSurface, on: bool) {
        if let Some(i) = self.toplevel_index_for(surface.wl_surface()) {
            self.request_fullscreen(i, on);
            if self.toplevels[i].announced {
                self.toplevels[i].owes_fullscreen = true;
                return;
            }
        }
        if surface.is_initial_configure_sent() {
            surface.send_configure();
        }
    }

    /// A client asked to be full screen or to leave it: the launcher decides (`set_fullscreen`).
    /// A window not yet announced is heard at its announce.
    pub fn request_fullscreen(&mut self, i: usize, on: bool) {
        let t = &mut self.toplevels[i];
        if !t.announced {
            t.asked_fullscreen = on;
            return;
        }
        let id = t.id;
        self.events.fullscreen_request(id, on);
    }

    /// A client asked to be moved (a drag on its own title bar): told to the launcher, which
    /// lifts the window under the finger.
    pub fn request_move(&mut self, i: usize) {
        let t = &self.toplevels[i];
        if t.announced {
            let id = t.id;
            self.events.move_request(id);
        }
    }

    fn configure(&mut self, id: i64, width: i32, height: i32, scale: f64) {
        let Some(i) = self.toplevel_index(id) else { return };
        if width <= 0 || height <= 0 {
            return;
        }
        let t = &mut self.toplevels[i];
        if t.view_size == Some((width, height)) && t.scale == scale {
            return;
        }
        t.view_size = Some((width, height));
        let scale_changed = t.scale != scale;
        t.scale = scale;
        let activated = self.focused == Some(t.id);
        let size = if t.shell.is_x11() { (width, height) } else { logical_size((width, height), scale) };
        // Only a Main window is told the pane; the others keep their own size, cut to the pane as far as they can be.
        let own = if t.class == WindowClass::Main { Some(size) } else { t.own_size().map(|o| t.kept_size(o, size)) };
        t.shell.configure(own, size, activated);
        if scale_changed {
            self.apply_scale(i);
        }
        // Until the client answers with a buffer of the new size, the view shows the old
        // contents stretched rather than whatever the resized texture holds.
        self.toplevels[i].paced.repaint();
        self.schedule();
    }

    /// Tells a Wayland toplevel's surfaces their preferred scale (fractional, and integer through
    /// `wl_surface.preferred_buffer_scale`), and the output its scale: one output, so the window
    /// configured last wins it. X windows keep the X server's scale (`toolkit_scale`).
    fn apply_scale(&mut self, i: usize) {
        if self.toplevels[i].shell.is_x11() {
            return;
        }
        let scale = self.toplevels[i].scale;
        self.set_output_scale(scale);
        let Some(root) = self.toplevels[i].shell.wl_surface() else { return };
        with_surface_tree_downward(
            &root,
            (),
            |_, _, _| TraversalAction::DoChildren(()),
            |s, states, _| {
                with_fractional_scale(states, |f| f.set_preferred_scale(scale));
                send_surface_state(s, states, integer_scale(scale), Transform::Normal);
            },
            |_, _, _| true,
        );
    }

    /// View pixels to surface coordinates: the shown content fills the view.
    fn surface_point(t: &Toplevel, x: f32, y: f32) -> (f64, f64) {
        view_to_surface(x, y, t.view_size, t.content)
    }

    /// Moves keyboard focus. Keys held at the change are released first, so neither the old
    /// window nor the new one sees a key stuck down.
    fn set_focus(&mut self, id: i64) {
        let new = self.toplevel_index(id).map(|i| self.toplevels[i].id);
        if new == self.focused {
            return;
        }
        self.release_all_keys();
        let old = std::mem::replace(&mut self.focused, new);
        if let Some(i) = old.and_then(|id| self.toplevel_index(id)) {
            self.toplevels[i].shell.set_activated(false);
            // A grab ends when its window loses the keyboard.
            if self.has_grab(i) {
                self.dismiss_popups(i);
            }
        }
        let target = match new.and_then(|id| self.toplevel_index(id)) {
            Some(i) => {
                self.toplevels[i].shell.set_activated(true);
                Some(self.keyboard_target(i))
            }
            None => None,
        };
        if let Some(keyboard) = self.seat.get_keyboard() {
            keyboard.set_focus(self, target, SERIAL_COUNTER.next_serial());
        }
    }

    /// Clears the seat's pressed keys without telling the client; it gets wl_keyboard.leave
    /// next, which releases them on its side.
    fn release_all_keys(&mut self) {
        let Some(keyboard) = self.seat.get_keyboard() else { return };
        for key in keyboard.pressed_keys() {
            keyboard.input_intercept::<(), _>(self, key, KeyState::Released, |_, _, _| ());
        }
    }

    fn touch(&mut self, id: i64, action: i32, action_index: i32, time: u32, points: &TouchPoints) {
        let _span = TraceSection::begin(b"Wl.input\0");
        if !matches!(action, TOUCH_DOWN | TOUCH_UP | TOUCH_MOVE | TOUCH_CANCEL | TOUCH_POINTER_DOWN | TOUCH_POINTER_UP) {
            return;
        }
        let Some(i) = self.toplevel_index(id) else { return };
        let Some(touch) = self.seat.get_touch() else { return };
        let count = points.count.min(MAX_TOUCH_POINTS);
        // The points in surface coordinates, for the pointer route.
        let mut at = [(0, 0.0, 0.0); MAX_TOUCH_POINTS];
        for (k, &(pointer_id, x, y)) in points.points[..count].iter().enumerate() {
            let (sx, sy) = Self::surface_point(&self.toplevels[i], x, y);
            at[k] = (pointer_id, sx, sy);
        }
        let at = &at[..count];
        let acting = usize::try_from(action_index).ok().and_then(|k| at.get(k)).copied();
        if action == TOUCH_CANCEL {
            self.toplevels[i].swallow_touch = false;
            let mut ops = touch_pointer::Ops::new();
            match self.toplevels[i].touch_pointer.event(action, action_index, at, false, &mut ops) {
                Route::Touch => touch.cancel(self),
                Route::Pointer => self.emulate_pointer(i, time, &ops),
            }
            return;
        }
        // The first finger: outside a grabbing popup it only dismisses the popups.
        let mut has_touch = false;
        if action == TOUCH_DOWN {
            if let Some((_, sx, sy)) = acting {
                self.toplevels[i].swallow_touch = self.press_dismisses(i, (sx, sy));
                // Real touch only for a client that bound wl_touch; the rest get the pointer.
                if let Some((surface, _)) = self.input_target(i, (sx, sy)) {
                    has_touch = touch.client_has_touch(&surface);
                }
            }
        }
        if self.toplevels[i].swallow_touch {
            if action == TOUCH_UP {
                self.toplevels[i].swallow_touch = false;
            }
            return;
        }
        let mut ops = touch_pointer::Ops::new();
        if self.toplevels[i].touch_pointer.event(action, action_index, at, has_touch, &mut ops) == Route::Pointer {
            self.emulate_pointer(i, time, &ops);
            return;
        }
        // One MotionEvent is one wl_touch frame: the pointer at action_index goes down or up,
        // every other pointer moves. A point stays with the surface it went down on (smithay
        // keeps each slot's focus from its down).
        for (k, &(pointer_id, sx, sy)) in at.iter().enumerate() {
            let slot = Some(pointer_id.max(0) as u32).into();
            let acting = k as i32 == action_index;
            match action {
                TOUCH_DOWN | TOUCH_POINTER_DOWN if acting => {
                    let Some((surface, origin)) = self.input_target(i, (sx, sy)) else { continue };
                    if action == TOUCH_DOWN {
                        self.raise_x11(i, &surface);
                    }
                    let serial = SERIAL_COUNTER.next_serial();
                    touch.down(self, Some((surface, origin.into())), &DownEvent { slot, location: (sx, sy).into(), serial, time });
                }
                TOUCH_UP | TOUCH_POINTER_UP if acting => {
                    touch.up(self, &UpEvent { slot, serial: SERIAL_COUNTER.next_serial(), time });
                }
                TOUCH_MOVE | TOUCH_POINTER_DOWN | TOUCH_POINTER_UP => {
                    touch.motion(self, None, &TouchMotion { slot, location: (sx, sy).into(), time });
                }
                _ => {}
            }
        }
        touch.frame(self);
    }

    /// Applies one touch event's emulated pointer events (`touch_pointer`) to toplevel `i`.
    fn emulate_pointer(&mut self, i: usize, time: u32, ops: &touch_pointer::Ops) {
        let Some(pointer) = self.seat.get_pointer() else { return };
        for &op in ops.as_slice() {
            match op {
                PointerOp::Motion { x, y } => {
                    self.toplevels[i].pointer_at = (x, y);
                    let Some((surface, origin)) = self.input_target(i, (x, y)) else { continue };
                    let serial = SERIAL_COUNTER.next_serial();
                    self.pointer_window = Some(self.toplevels[i].id);
                    pointer.motion(self, Some((surface, origin.into())), &PointerMotion { location: (x, y).into(), serial, time });
                }
                PointerOp::Button { pressed } => {
                    let state = if pressed {
                        if let Some((surface, _)) = self.input_target(i, self.toplevels[i].pointer_at) {
                            self.raise_x11(i, &surface);
                        }
                        smithay::backend::input::ButtonState::Pressed
                    } else {
                        smithay::backend::input::ButtonState::Released
                    };
                    let serial = SERIAL_COUNTER.next_serial();
                    pointer.button(self, &ButtonEvent { serial, time, button: BTN_LEFT as u32, state });
                }
                PointerOp::Axis { vertical } => {
                    let frame = AxisFrame::new(time)
                        .source(smithay::backend::input::AxisSource::Finger)
                        .value(smithay::backend::input::Axis::Vertical, vertical);
                    pointer.axis(self, frame);
                }
                PointerOp::AxisStop => {
                    let frame = AxisFrame::new(time)
                        .source(smithay::backend::input::AxisSource::Finger)
                        .stop(smithay::backend::input::Axis::Vertical);
                    pointer.axis(self, frame);
                }
                PointerOp::Frame => pointer.frame(self),
            }
        }
    }

    fn key(&mut self, id: i64, android_keycode: i32, down: bool, time: u32) {
        let _span = TraceSection::begin(b"Wl.input\0");
        // Keys go only to the window the launcher focused; a late key for another is dropped.
        if id <= 0 || self.focused != Some(id) {
            return;
        }
        let Some(evdev) = android_to_evdev(android_keycode) else { return };
        let Some(keyboard) = self.seat.get_keyboard() else { return };
        let state = if down { KeyState::Pressed } else { KeyState::Released };
        // xkb key codes are evdev codes + 8.
        keyboard.input::<(), _>(self, Keycode::new(evdev + 8), state, SERIAL_COUNTER.next_serial(), time, |_, _, _| {
            FilterResult::Forward
        });
    }

    fn close(&mut self, id: i64) {
        let Some(i) = self.toplevel_index(id) else { return };
        match &self.toplevels[i].shell {
            Shell::Xdg(t) => t.send_close(),
            Shell::Layer(l, _) => l.send_close(),
            Shell::X11(w) => {
                if let Err(e) = w.close() {
                    lwarn!("X11 close: {e}");
                }
            }
        }
    }

    fn pointer(&mut self, id: i64, action: i32, button: i32, x: f32, y: f32, time: u32) {
        let _span = TraceSection::begin(b"Wl.input\0");
        let Some(i) = self.toplevel_index(id) else { return };
        let Some(pointer) = self.seat.get_pointer() else { return };
        let serial = SERIAL_COUNTER.next_serial();
        match action {
            POINTER_MOTION => {
                let at = Self::surface_point(&self.toplevels[i], x, y);
                self.toplevels[i].pointer_at = at;
                let Some((surface, origin)) = self.input_target(i, at) else { return };
                self.pointer_window = Some(id);
                pointer.motion(self, Some((surface, origin.into())), &PointerMotion { location: at.into(), serial, time });
            }
            POINTER_BUTTON_DOWN | POINTER_BUTTON_UP => {
                // Outside a grabbing popup a press only dismisses the popups, and its release
                // goes nowhere either.
                if action == POINTER_BUTTON_DOWN {
                    let at = self.toplevels[i].pointer_at;
                    if self.press_dismisses(i, at) {
                        self.toplevels[i].swallow_button = true;
                        return;
                    }
                } else if std::mem::take(&mut self.toplevels[i].swallow_button) {
                    return;
                }
                if action == POINTER_BUTTON_DOWN {
                    let at = self.toplevels[i].pointer_at;
                    if let Some((surface, _)) = self.input_target(i, at) {
                        self.raise_x11(i, &surface);
                    }
                }
                let state = if action == POINTER_BUTTON_DOWN {
                    smithay::backend::input::ButtonState::Pressed
                } else {
                    smithay::backend::input::ButtonState::Released
                };
                pointer.button(self, &ButtonEvent { serial, time, button: button.max(0) as u32, state });
            }
            POINTER_SCROLL => {
                // View pixels to surface units, like a motion's distance.
                let (ox, oy) = Self::surface_point(&self.toplevels[i], 0.0, 0.0);
                let (sx, sy) = Self::surface_point(&self.toplevels[i], x, y);
                let (dx, dy) = (sx - ox, sy - oy);
                let mut frame = AxisFrame::new(time).source(smithay::backend::input::AxisSource::Wheel);
                if dx != 0.0 {
                    frame = frame.value(smithay::backend::input::Axis::Horizontal, dx);
                }
                if dy != 0.0 {
                    frame = frame.value(smithay::backend::input::Axis::Vertical, dy);
                }
                pointer.axis(self, frame);
            }
            POINTER_SCROLL_FINGER => {
                // A two-finger scroll from the Direct or Trackpad touch modes; zero is its end.
                let mut frame = AxisFrame::new(time).source(smithay::backend::input::AxisSource::Finger);
                if x == 0.0 && y == 0.0 {
                    frame = frame.stop(smithay::backend::input::Axis::Horizontal).stop(smithay::backend::input::Axis::Vertical);
                } else {
                    let (ox, oy) = Self::surface_point(&self.toplevels[i], 0.0, 0.0);
                    let (sx, sy) = Self::surface_point(&self.toplevels[i], x, y);
                    let (dx, dy) = (sx - ox, sy - oy);
                    if dx != 0.0 {
                        frame = frame.value(smithay::backend::input::Axis::Horizontal, dx);
                    }
                    if dy != 0.0 {
                        frame = frame.value(smithay::backend::input::Axis::Vertical, dy);
                    }
                }
                pointer.axis(self, frame);
            }
            POINTER_LEAVE => {
                // Cleared after the leave, so the window left behind wears the arrow again.
                pointer.motion(self, None, &PointerMotion { location: (0.0, 0.0).into(), serial, time });
                self.pointer_window = None;
            }
            _ => return,
        }
        pointer.frame(self);
    }

    /// What waits for a tick: (a shown or not yet announced toplevel, or a loose surface; a
    /// hidden toplevel) (`Paced::waits`).
    fn waiting(&self) -> (bool, bool) {
        let mut hidden_waits = false;
        let mut frame_due = !self.loose_releases.is_empty() || !self.loose_frames.is_empty() || !self.lent_waiting.is_empty();
        for t in &self.toplevels {
            frame_due |= t.presenter.lent_waiting();
            let (due, hidden) = t.paced.waits(t.is_shown(), t.announced);
            // A commit still being drawn is looked at again each frame, shown or not: a window's
            // first buffer may be one, and it is announced only once that takes effect.
            frame_due |= due || !t.in_flight.is_empty() || !t.part_flight.is_empty();
            hidden_waits |= hidden;
        }
        (frame_due, hidden_waits)
    }

    /// When the frame timer is next due: a frame period after the last tick while a shown
    /// toplevel or a loose surface waits (with vsync, the vsync ticks those instead), else the
    /// next keep-alive while only hidden ones do, else never.
    fn deadline_for(&self, (frame_due, hidden_waits): (bool, bool)) -> Option<Instant> {
        if frame_due {
            self.vsync.is_none().then(|| self.last_tick + self.frame_period)
        } else if hidden_waits {
            Some(self.last_keepalive + KEEPALIVE)
        } else {
            None
        }
    }

    fn next_deadline(&self) -> Option<Instant> {
        self.deadline_for(self.waiting())
    }

    /// Asks for the next vsync for a shown window's work, and arms the frame timer for what the
    /// timer still carries.
    fn schedule(&mut self) {
        let waiting = self.waiting();
        if waiting.0 {
            self.want_vsync();
        }
        self.arm_timer(self.deadline_for(waiting));
    }

    /// The display switched rate (60, 90, 120 Hz): the output's mode says so, for clients that pace
    /// themselves by it (Chromium, Firefox) as well as by frame callbacks.
    fn follow_refresh(&mut self) {
        // Android's own word on the period, never the measured one: a missed or doubled
        // vsync would read as 79 or 183 Hz.
        let Some(period) = self.vsync.as_ref().and_then(|v| v.refresh_period()) else { return };
        let now = crate::presentation::output_refresh_mhz(period);
        let Some(mode) = self.output.current_mode() else { return };
        let Some(now) = self.refresh_follow.next(mode.refresh, now, Instant::now()) else { return };
        let mode = OutputMode { size: mode.size, refresh: now };
        linfo!("the display runs at {} Hz now", now / 1000);
        // Preferred first: the state change sends the mode with that flag.
        self.output.set_preferred(mode);
        self.output.change_current_state(Some(mode), None, None, None);
    }

    /// Asks for a tick at the next vsync, with its backstop, unless one is already asked.
    fn want_vsync(&mut self) {
        let Some(v) = self.vsync.as_mut() else { return };
        let now = Instant::now();
        if self.pacer.request(now, self.last_tick) {
            v.request();
            v.arm(self.pacer.backstop(), now);
        }
    }

    /// A vsync came: tick for it when a shown window has work and the backstop has not already
    /// served its frame. The tick asks for the next vsync while work remains.
    fn on_vsync(&mut self) {
        let Some(v) = self.vsync.as_ref() else { return };
        let now = Instant::now();
        let t = crate::vsync::vsync_instant(now, super::vsync::mono_now_ns(), v.frame_ns());
        let fresh = self.pacer.on_vsync(t);
        self.frame_period = self.pacer.period();
        trace_counter("Wl.vsyncPeriodUs", None, self.frame_period.as_micros() as i64);
        self.follow_refresh();
        if self.waiting().0 {
            if fresh {
                let next = self.tick(Some(t));
                self.arm_timer(next);
            } else {
                self.want_vsync();
            }
        }
        if let Some(v) = self.vsync.as_mut() {
            v.arm(self.pacer.backstop(), now);
        }
    }

    /// The backstop timer fired: when the asked vsync is overdue, the timer ticks in its place.
    fn on_backstop(&mut self) {
        let now = Instant::now();
        if let Some(deadline) = self.pacer.on_backstop(now) {
            trace_counter("Wl.vsyncFallbacks", None, self.pacer.fallbacks() as i64);
            if self.waiting().0 {
                let next = self.tick(Some(deadline));
                self.arm_timer(next);
            }
        }
        if let Some(v) = self.vsync.as_mut() {
            v.arm(self.pacer.backstop(), now);
        }
    }

    /// Arms the one frame timer for `deadline`, unless it already fires by then. The timer
    /// re-arms itself while work remains, so a running animation inserts nothing.
    fn arm_timer(&mut self, deadline: Option<Instant>) {
        let Some(deadline) = deadline else { return };
        if let Some((token, armed)) = self.timer {
            if armed <= deadline {
                return;
            }
            self.loop_handle.remove(token);
            self.timer = None;
        }
        let res = self.loop_handle.insert_source(Timer::from_deadline(deadline), |_, _, state| match state.tick(state.timer.map(|t| t.1)) {
            Some(next) => {
                if let Some(timer) = state.timer.as_mut() {
                    timer.1 = next;
                }
                TimeoutAction::ToInstant(next)
            }
            None => {
                state.timer = None;
                TimeoutAction::Drop
            }
        });
        match res {
            Ok(token) => self.timer = Some((token, deadline)),
            Err(e) => lwarn!("frame timer: {e}"),
        }
    }

    /// One frame tick: copy each shown dirty toplevel once, then release what waited and answer
    /// frame callbacks. `aim` is the time the tick serves: the vsync's, or the timer's deadline.
    /// Returns the frame timer's next deadline; with vsync it asks for the next vsync instead
    /// while work remains.
    fn tick(&mut self, aim: Option<Instant>) -> Option<Instant> {
        let _span = TraceSection::begin(b"Wl.tick\0");
        let now = Instant::now();
        trace_counter("Wl.tickLateUs", None, tick_late_us(now, aim) as i64);
        self.last_tick = now;
        let keepalive = now.duration_since(self.last_keepalive) >= KEEPALIVE;
        if keepalive {
            self.last_keepalive = now;
        }
        // The next vsync is asked for before the work, so a tick that runs past the start of the
        // next frame still serves it: asking at the end lands one period late.
        if self.vsync.is_some() && self.waiting().0 {
            self.want_vsync();
        }
        let mut releases = std::mem::take(&mut self.tick_releases);
        let mut frames = std::mem::take(&mut self.tick_frames);
        let mut copied = false;
        for i in 0..self.toplevels.len() {
            let shown = self.toplevels[i].is_shown();
            // A window that stays hidden shows nothing: feedback waiting for it is let go with
            // its other waiting state, on the slow keep-alive.
            if keepalive && !shown {
                self.discard_feedback(i);
            }
            // A window not yet announced has no view to wait for: its frame callbacks are answered
            // on every tick, so a client that waits for one before its first buffer draws it.
            let answer = keepalive || !self.toplevels[i].announced;
            self.apply_finished(i);
            self.apply_finished_parts(i);
            // The app is answered while its first frame waits, so it draws the next one.
            let first = shown && self.toplevels[i].holds_first(now);
            let (shown, answer) = (shown && !first, answer || first);
            if let Some(buffer) = self.toplevels[i].paced.tick(shown, answer, &mut releases, &mut frames) {
                // The hash is taken before the copy: a write landing in between shows as a change
                // on the next read, never as a missed one. A commit whose fence fired is final.
                let hash = if self.toplevels[i].paced.copied_final() { None } else { self.settle_hash(i, &buffer) };
                // A dmabuf still holding what it last posted has not been written yet: it is not
                // posted, the window keeps the previous frame and the settle posts the change.
                // Its release and the frame callbacks below still go out on this tick.
                if self.toplevels[i].paced.first_read(hash) {
                    let taken = self.copy(i, &buffer, true);
                    copied = true;
                    // A shm buffer goes back now, before the frame callbacks (`Paced::give_back`).
                    // Under a popup or subsurface it stays: each of their frames reads it again.
                    let t = &mut self.toplevels[i];
                    if taken && t.parts.is_empty() && !source::may_settle(&buffer) && t.paced.give_back() {
                        releases.push(buffer);
                    }
                }
            } else if let Some(buffer) = self.toplevels[i].paced.settle_due(shown, now) {
                // The dmabuf copy may have run before the client's GPU finished (no fence on
                // KGSL): copy again only when its pixels changed since.
                let hash = self.settle_hash(i, &buffer);
                if self.toplevels[i].paced.settled(hash) {
                    self.copy(i, &buffer, false);
                    copied = true;
                }
            }
        }
        releases.append(&mut self.loose_releases);
        frames.append(&mut self.loose_frames);
        // Lent buffers the display finished with; the ones a client gave up earlier retry below.
        for t in &mut self.toplevels {
            t.presenter.reap();
        }
        releases.append(&mut self.lent_waiting);
        // A client answered now usually commits again within the period: keep the timer armed
        // for one more tick, so a running animation re-arms instead of inserting a timer per frame.
        let worked = copied || !releases.is_empty() || !frames.is_empty();
        for b in releases.drain(..) {
            // A buffer another toplevel still shows is released when that one lets it go.
            if b.is_alive() && !self.toplevels.iter().any(|t| t.holds(&b)) {
                // A lent buffer goes back only once the display has finished reading it.
                if let Some(id) = super::host_buffers::inode_of(&b) {
                    if self.toplevels.iter().any(|t| t.presenter.holds_lent(id)) {
                        self.lent_waiting.push(b);
                        continue;
                    }
                }
                self.buffer_releases.let_go(&b);
                b.release();
            }
        }
        let time = now_ms();
        for cb in frames.drain(..) {
            if cb.is_alive() {
                cb.done(time);
                self.callbacks += 1;
                trace_counter("Wl.callbacks", None, self.callbacks as i64);
            }
        }
        self.tick_releases = releases;
        self.tick_frames = frames;
        if self.vsync.is_some() {
            let waiting = self.waiting();
            if worked || waiting.0 {
                self.want_vsync();
            }
            return self.deadline_for(waiting);
        }
        if worked {
            Some(now + self.frame_period)
        } else {
            self.next_deadline()
        }
    }

    /// The newest of toplevel `i`'s fenced commits whose fence has signalled takes effect, with
    /// its own state; older ones go back to the client unshown.
    fn apply_finished(&mut self, i: usize) {
        let t = &mut self.toplevels[i];
        if t.in_flight.is_empty() {
            return;
        }
        let mut unshown = Vec::new();
        let ready = t.in_flight.take_ready(super::acquire_fence::signalled, &mut unshown);
        for b in unshown {
            t.paced.release_later(b);
        }
        let Some(ready) = ready else { return };
        t.geometry = ready.state.geometry;
        t.shown_answered = Some(ready.state.answered);
        t.buffer_scale = ready.state.scale;
        t.viewport_src = ready.state.viewport.0;
        t.viewport_dst = ready.state.viewport.1;
        t.root_draw = ready.state.draw;
        t.paced.commit_final_at(ready.buffer, ready.committed);
        if !t.announced {
            self.announce_or_wait(i);
        }
    }

    /// `apply_finished` for toplevel `i`'s other surfaces: each one's newest finished commit
    /// takes its place in the view.
    fn apply_finished_parts(&mut self, i: usize) {
        let mut k = 0;
        while k < self.toplevels[i].part_flight.len() {
            let t = &mut self.toplevels[i];
            let mut unshown = Vec::new();
            let ready = t.part_flight[k].1.take_ready(super::acquire_fence::signalled, &mut unshown);
            for b in unshown {
                t.paced.release_later(b);
            }
            let surface = t.part_flight[k].0.clone();
            if t.part_flight[k].1.is_empty() {
                t.part_flight.swap_remove(k);
            } else {
                k += 1;
            }
            // A popup dismissed while its frame was drawn is in no view any more.
            if let Some(ready) = ready {
                if self.owner_of(&surface) != Some(i) {
                    // The part may still show this same buffer: `prune_parts` lets that one go.
                    let t = &mut self.toplevels[i];
                    if !t.parts.iter().any(|p| p.surface == surface && p.buffer == ready.buffer) {
                        t.paced.release_later(ready.buffer);
                    }
                    continue;
                }
                // Its damage was not kept while it waited: all of it, and final.
                self.toplevels[i].tree.commit(&surface, None);
                self.place_part(i, &surface, ready.buffer, ready.state);
                self.toplevels[i].paced.part_changed();
            }
        }
    }

    /// The content hash of a dmabuf toplevel's held buffer, for the settle reads (see
    /// `Paced::copied`). None for shm, which is complete at commit, and for a window with
    /// subsurfaces or popups, whose copy is a tree the root alone does not describe.
    fn settle_hash(&mut self, i: usize, buffer: &WlBuffer) -> Option<u64> {
        // A lent buffer is never hashed (content_hash reads dma-bufs only), so it is not locked to
        // find that out: a lock per frame of a CPU-written buffer also cleans its cache.
        if !buffer.is_alive() || !self.toplevels[i].parts.is_empty() || self.host_buffers.of(buffer).is_some() {
            return None;
        }
        let output = self.output_size;
        content_hash(&self.toplevels[i], buffer, output, &mut self.maps)
    }

    /// Copies `buffer` into toplevel `i`'s window and reports a new shown size. A window whose
    /// post fails (its consumer is gone) is dropped, as if detached, so nothing is drawn into it
    /// again until the launcher hands a new Surface. True when the window shows the buffer's
    /// pixels now.
    fn copy(&mut self, i: usize, buffer: &WlBuffer, fresh: bool) -> bool {
        // One destroyed after it went back is still the window's picture.
        if !buffer.is_alive() && !self.toplevels[i].paced.given_back() {
            return false;
        }
        let frames_before = self.toplevels[i].stats.frames;
        // A settle re-copy re-reads a buffer whose pixels changed without a commit: all of it.
        let damage = if fresh { self.toplevels[i].paced.take_damage() } else { None };
        let alone = self.toplevels[i].parts.is_empty();
        // The first frame after one composed with others over it is of all its pixels: its own
        // damage does not say those went. A retry of this frame has to know that too.
        let damage = if alone && self.toplevels[i].tree.leave() { None } else { damage };
        let posted = if alone {
            // One surface: the client's pixels straight into the window, as always.
            self.toplevels[i].layer_count = 1;
            let output = self.output_size;
            let lent = self.host_buffers.of(buffer).map(|l| (l.buffer, l.id(), l.size, l.bytes(), l.stride));
            post_buffer(&mut self.toplevels[i], buffer, output, &mut self.maps, damage, lent)
        } else {
            self.post_tree(i, damage)
        };
        if matches!(posted, Ok(Posted::Busy)) {
            // Every layer buffer is still the display's: the same frame goes on the next tick,
            // its feedback waiting with it.
            self.toplevels[i].paced.retry(damage);
            self.schedule();
            return false;
        }
        let taken = matches!(posted, Ok(Posted::Shown(_) | Posted::Unchanged));
        if matches!(posted, Ok(Posted::Nowhere)) && (fresh || damage.is_none()) {
            // Its damage was shown nowhere: the next frame copies the whole buffer.
            self.toplevels[i].paced.damage_lost();
        }
        // The frames waiting for feedback were posted just now, or never will be.
        if posted.is_ok() {
            let t = &mut self.toplevels[i];
            let unchanged = matches!(posted, Ok(Posted::Unchanged));
            if !unchanged {
                t.posts += 1;
                trace_counter("Wl.posts", Some(t.id), t.posts as i64);
            }
            // A settle re-copy has no commit of its own to measure from.
            if fresh && !unchanged {
                if let Some(age) = t.paced.commit_age(Instant::now()) {
                    trace_counter("Wl.commitToPostUs", Some(t.id), age.as_micros() as i64);
                }
            }
            self.present_feedback(i);
            // Only a frame that reached the Surface counts (no window or an unreadable buffer posts none).
            if self.toplevels[i].stats.frames != frames_before {
                self.tell_handover(i);
                self.follow.posted(self.toplevels[i].id, Instant::now());
                self.read_followed();
            }
        } else {
            self.discard_feedback(i);
        }
        match posted {
            Err(Failed::View(rc)) => lwarn!("toplevel {}: post failed ({rc}); the Surface is dropped until a new one comes", self.toplevels[i].id),
            Err(Failed::Layer(e)) => {
                // Back to the view, and the launcher shows it again.
                let id = self.toplevels[i].id;
                lwarn!("toplevel {id}: its layer failed ({e:?}); back to its view");
                let t = &mut self.toplevels[i];
                t.handover.set_target(0, t.presenter.has_target());
                t.told_layer_bytes = 0;
                self.events.layer_lost(id);
                self.show_held(i);
            }
            Ok(_) => self.tell_layer_bytes(i),
        }
        if self.toplevels[i].announced {
            self.tell_least_size(i);
        }
        let t = &mut self.toplevels[i];
        // A frame of an older configure is not reported: the launcher would lay the view out for
        // a size the client is about to leave.
        if !t.caught_up() {
            return taken;
        }
        let scale = if t.shell.is_x11() { 1.0 } else { t.scale };
        let size = reported_size(t.content, scale, t.view_size);
        if size != t.reported_size && t.announced {
            t.reported_size = size;
            let (title, app_id) = t.shell.names();
            let id = t.id;
            self.events.window_changed(id, &title, &app_id, size.0, size.1);
        }
        taken
    }

    /// Tells the launcher the least size window `i`'s app says it can draw itself at, when that changed.
    fn tell_least_size(&mut self, i: usize) {
        let t = &mut self.toplevels[i];
        let (w, h) = t.shell.size_limits().0;
        let least = (w.max(0), h.max(0));
        if least != t.told_least {
            t.told_least = least;
            let id = t.id;
            self.events.window_least_size(id, least.0, least.1);
        }
    }

    /// The bytes the windows' own layers hold together.
    pub(super) fn own_layer_bytes(&self) -> u64 {
        self.toplevels.iter().map(|t| t.presenter.own_layer_bytes()).sum()
    }

    /// Tells the launcher what window `i`'s layer holds when that changed.
    fn tell_layer_bytes(&mut self, i: usize) {
        let t = &mut self.toplevels[i];
        let bytes = t.presenter.layer_bytes();
        if bytes != t.told_layer_bytes && t.announced {
            t.told_layer_bytes = bytes;
            let id = t.id;
            self.events.layer_bytes(id, bytes);
        }
    }

    /// Takes the presentation feedback of a commit on `surface`: kept for toplevel `owner`'s next
    /// post, replacing the feedback of an earlier commit of the same surface that was never
    /// posted (a newer frame superseded it). With no owner, the feedback is discarded.
    fn hold_feedback(&mut self, owner: Option<usize>, surface: &WlSurface, incoming: &mut Vec<PresentationFeedbackCallback>) {
        if incoming.is_empty() {
            return;
        }
        let Some(i) = owner else {
            incoming.drain(..).for_each(PresentationFeedbackCallback::discarded);
            return;
        };
        let held = &mut self.toplevels[i].feedback;
        let mut k = 0;
        while k < held.len() {
            if held[k].0 == *surface {
                held.swap_remove(k).1.discarded();
            } else {
                k += 1;
            }
        }
        held.extend(incoming.drain(..).map(|cb| (surface.clone(), cb)));
    }

    /// Toplevel `i` just posted: its waiting feedback gets the post's time and the display's
    /// refresh interval (measured from vsync when there is one, else the launcher's; 0, unknown,
    /// when neither is sane). A post is a copy handed to the
    /// compositor, not a vsync, so it carries no flags.
    fn present_feedback(&mut self, i: usize) {
        if self.toplevels[i].feedback.is_empty() {
            return;
        }
        let mut ts = libc::timespec { tv_sec: 0, tv_nsec: 0 };
        // SAFETY: a valid out pointer to a timespec on this stack.
        unsafe { libc::clock_gettime(libc::CLOCK_MONOTONIC, &mut ts) };
        let time = Duration::new(ts.tv_sec.max(0) as u64, ts.tv_nsec.clamp(0, 999_999_999) as u32);
        let refresh = match crate::presentation::refresh_interval(self.frame_period) {
            Some(period) => Refresh::Fixed(period),
            None => Refresh::Unknown,
        };
        for (_, cb) in self.toplevels[i].feedback.drain(..) {
            cb.presented(&self.output, time, refresh, 0, FeedbackKind::empty());
        }
    }

    /// Toplevel `i`'s waiting frames will not be posted: their feedback is discarded.
    fn discard_feedback(&mut self, i: usize) {
        for (_, cb) in self.toplevels[i].feedback.drain(..) {
            cb.discarded();
        }
    }

    /// The toplevel's own surface committed.
    fn commit_root(
        &mut self,
        i: usize,
        assignment: Option<BufferAssignment>,
        fence: Option<std::os::fd::OwnedFd>,
        scale: i32,
        viewport: (Option<RectF>, Option<(i32, i32)>),
        damage: Option<Region>,
        frames: &mut Vec<WlCallback>,
    ) {
        // Window geometry, scale and viewport are double-buffered with the buffer; a fenced
        // commit's take effect with it, once its fence has signalled (`apply_finished`).
        let geometry = self.toplevels[i].shell.geometry();
        // A fence counts only on a dmabuf: shm is complete at commit.
        let fence = match &assignment {
            Some(BufferAssignment::NewBuffer(b)) => fence.filter(|_| smithay::wayland::dmabuf::get_dmabuf(b).is_ok()),
            _ => None,
        };
        let answered = self.toplevels[i].shell.answered();
        let t = &mut self.toplevels[i];
        match &assignment {
            // It keeps the newest buffer, which may still be waiting: its state waits with it.
            None => {
                if !t.in_flight.fold_into_newest(|_, d| {
                    d.geometry = geometry;
                    d.answered = answered;
                }) {
                    t.geometry = geometry;
                    t.shown_answered = None;
                }
            }
            Some(BufferAssignment::NewBuffer(_)) if fence.is_some() => {}
            // A commit that takes effect now replaces every one still being drawn.
            _ => {
                t.geometry = geometry;
                t.shown_answered = None;
                let mut unshown = Vec::new();
                t.in_flight.drain(&mut unshown);
                for b in unshown {
                    t.paced.release_later(b);
                }
            }
        }
        match assignment {
            Some(BufferAssignment::Removed) => {
                self.toplevels[i].paced.remove_buffer();
                if let Shell::Xdg(t) = &self.toplevels[i].shell {
                    // An unmapped xdg_toplevel starts over: its next bufferless commit must get
                    // an initial configure again, and it maps as a new window, not a full screen one.
                    t.with_pending_state(|s| {
                        s.states.unset(xdg_toplevel::State::Fullscreen);
                    });
                    t.reset_initial_configure_sent();
                    self.withdraw(i);
                }
                // An unmapped layer surface leaves the launcher's screen; a buffer maps it again.
                if matches!(self.toplevels[i].shell, Shell::Layer(..)) {
                    self.withdraw(i);
                }
            }
            Some(BufferAssignment::NewBuffer(buffer)) => {
                let t = &mut self.toplevels[i];
                t.commits += 1;
                trace_counter("Wl.commits", Some(t.id), t.commits as i64);
                if let Some(fence) = fence {
                    let draw = DrawState::of(&buffer, scale, viewport);
                    let state = Deferred { geometry, answered, scale, viewport, draw };
                    if let Some(old) = t.in_flight.push(buffer, fence, state, Instant::now()) {
                        t.paced.release_later(old);
                    }
                    // It may have finished already (a small frame, a slow commit path).
                    self.apply_finished(i);
                } else {
                    t.buffer_scale = scale;
                    t.viewport_src = viewport.0;
                    t.viewport_dst = viewport.1;
                    t.root_draw = DrawState::of(&buffer, scale, viewport);
                    t.paced.commit_damaged(buffer, damage);
                    if !t.announced {
                        self.announce_or_wait(i);
                    }
                }
            }
            None => {
                let t = &mut self.toplevels[i];
                if !t.parts.is_empty() {
                    // Subsurface positions and order apply with this commit.
                    t.paced.part_changed();
                    if let Some(root) = t.shell.wl_surface().filter(|_| damage != Some(NO_DAMAGE)) {
                        t.tree.commit(&root, damage);
                    }
                }
                let xdg = matches!(t.shell, Shell::Xdg(_));
                if !t.announced && t.shell.is_initial_configure_sent() && announces(xdg, false) {
                    // The initial (bufferless) commit of a layer surface: its request is in by now.
                    self.announce(i);
                }
            }
        }
        self.toplevels[i].paced.add_frames(frames);
    }

    /// Another surface of toplevel `i`'s view committed: it holds its new buffer, the replaced
    /// one waits for the tick, and the view is composed again on the next tick.
    #[allow(clippy::too_many_arguments)]
    fn commit_part(
        &mut self,
        i: usize,
        surface: &WlSurface,
        assignment: Option<BufferAssignment>,
        fence: Option<std::os::fd::OwnedFd>,
        scale: i32,
        viewport: (Option<RectF>, Option<(i32, i32)>),
        damage: Option<Region>,
        frames: &mut Vec<WlCallback>,
    ) {
        let t = &mut self.toplevels[i];
        // A fenced commit waits for its fence like the window's own (`apply_finished_parts`).
        let waiting = t.part_flight.iter().position(|(s, _)| s == surface);
        let fence = match &assignment {
            Some(BufferAssignment::NewBuffer(b)) => fence.filter(|_| smithay::wayland::dmabuf::get_dmabuf(b).is_ok()),
            _ => None,
        };
        match (&assignment, fence, waiting) {
            (Some(BufferAssignment::NewBuffer(b)), Some(fence), _) => {
                let k = waiting.unwrap_or_else(|| {
                    t.part_flight.push((surface.clone(), InFlight::new()));
                    t.part_flight.len() - 1
                });
                let draw = DrawState::of(b, scale, viewport);
                if let Some(old) = t.part_flight[k].1.push(b.clone(), fence, draw, Instant::now()) {
                    t.paced.release_later(old);
                }
                t.paced.add_frames(frames);
                self.apply_finished_parts(i);
                return;
            }
            (None, _, Some(k)) => {
                // It keeps the newest buffer, still waiting: its scale and viewport wait with it.
                t.part_flight[k].1.fold_into_newest(|b, d| *d = DrawState::of(b, scale, viewport));
                t.paced.add_frames(frames);
                return;
            }
            (_, _, Some(k)) => {
                let (_, mut q) = t.part_flight.swap_remove(k);
                let mut unshown = Vec::new();
                q.drain(&mut unshown);
                for b in unshown {
                    t.paced.release_later(b);
                }
            }
            _ => {}
        }
        let at = t.parts.iter().position(|p| p.surface == *surface);
        // Only a part that shows, or a buffer that makes one, changes the composed view. A
        // subsurface with nothing attached commits with its synced parent on every frame (foot
        // keeps one): copying the whole window again for it threw away the client's damage.
        let shows = at.is_some() || matches!(assignment, Some(BufferAssignment::NewBuffer(_)));
        match assignment {
            Some(BufferAssignment::NewBuffer(buffer)) => {
                let draw = DrawState::of(&buffer, scale, viewport);
                t.tree.commit(surface, damage);
                if source::may_settle(&buffer) {
                    t.tree.settle(surface, Instant::now() + SETTLE_WINDOW);
                }
                self.place_part(i, surface, buffer, draw);
            }
            Some(BufferAssignment::Removed) => {
                if let Some(k) = at {
                    let p = t.parts.swap_remove(k);
                    t.paced.release_later(p.buffer);
                }
            }
            None => {
                if let Some(k) = at {
                    let p = &mut t.parts[k];
                    p.draw = DrawState::of(&p.buffer, scale, viewport);
                    // A client may draw into the buffer it has here and only say where.
                    if damage != Some(NO_DAMAGE) {
                        t.tree.commit(surface, damage);
                    }
                }
            }
        }
        let t = &mut self.toplevels[i];
        if shows {
            t.paced.part_changed();
        }
        t.paced.add_frames(frames);
    }

    /// `surface` of toplevel `i`'s view shows `buffer` now; the one it replaces waits for the tick.
    fn place_part(&mut self, i: usize, surface: &WlSurface, buffer: WlBuffer, draw: DrawState) {
        let t = &mut self.toplevels[i];
        match t.parts.iter().position(|p| p.surface == *surface) {
            Some(k) => {
                let p = &mut t.parts[k];
                p.draw = draw;
                if p.buffer != buffer {
                    let old = std::mem::replace(&mut p.buffer, buffer);
                    t.paced.release_later(old);
                }
            }
            None => {
                self.output.enter(surface);
                t.parts.push(Part { surface: surface.clone(), buffer, draw });
            }
        }
    }

    /// The toplevel whose view shows `surface`: its own tree, a popup's (through the popup's
    /// parents) or an override-redirect X window's. A dismissed popup is in no view.
    pub(super) fn owner_of(&self, surface: &WlSurface) -> Option<usize> {
        let mut root = root_of(surface)?;
        for _ in 0..=self.popups.len() {
            if let Some(i) = self.toplevel_index_for(&root) {
                return Some(i);
            }
            if let Some(p) = self.popups.iter().find(|p| p.surface.wl_surface() == &root) {
                if p.dismissed || !p.surface.alive() {
                    return None;
                }
                root = root_of(&p.surface.get_parent_surface()?)?;
                continue;
            }
            let owner = self.or_windows.iter().find(|o| o.window.wl_surface().as_ref() == Some(&root))?.owner;
            return self.toplevel_index(owner);
        }
        None
    }

    /// Where `surface` (toplevel `i`'s own, or one of its popups') has its origin, in the
    /// root surface's logical coordinates.
    fn view_origin(&self, i: usize, surface: &WlSurface, depth: usize) -> Option<(f64, f64)> {
        if !surface.is_alive() {
            return None;
        }
        if self.toplevels[i].shell.is(surface) {
            return Some((0.0, 0.0));
        }
        if depth > self.popups.len() {
            return None;
        }
        let p = self.popups.iter().find(|p| p.surface.wl_surface() == surface && p.surface.alive())?;
        let parent = p.surface.get_parent_surface().filter(|s| s.is_alive())?;
        let parent_origin = self.view_origin(i, &parent, depth + 1)?;
        Some(compose::popup_origin(parent_origin, geometry_origin(&parent), popup_position(&p.surface), geometry_origin(surface)))
    }

    /// Toplevel `i`'s window in its root surface's logical coordinates: what the view shows,
    /// else its window geometry, else the view's logical size.
    fn window_area(&self, i: usize) -> RectF {
        let t = &self.toplevels[i];
        if t.content.2 > 0.0 && t.content.3 > 0.0 {
            return t.content;
        }
        if let Some((x, y, w, h)) = t.geometry.filter(|g| g.2 > 0 && g.3 > 0) {
            return (x as f64, y as f64, w as f64, h as f64);
        }
        let (w, h) = t.view_size.map(|v| logical_size(v, t.scale)).unwrap_or(self.output_size);
        (0.0, 0.0, w as f64, h as f64)
    }

    /// The popup's geometry from `positioner`, kept inside its window (flip, slide and resize as
    /// the positioner allows; smithay computes it).
    fn constrained(&self, popup: &PopupSurface, positioner: PositionerState) -> Rectangle<i32, Logical> {
        let fallback = positioner.get_geometry();
        if !popup.alive() {
            return fallback;
        }
        let Some(parent) = popup.get_parent_surface().filter(|s| s.is_alive()) else { return fallback };
        let Some(i) = self.owner_of(&parent) else { return fallback };
        let Some(parent_origin) = self.view_origin(i, &parent, 0) else { return fallback };
        let (gx, gy) = geometry_origin(&parent);
        let area = self.window_area(i);
        let bound = |v: f64| v.round().clamp(-compose::MAX_COORD, compose::MAX_COORD) as i32;
        let target = Rectangle::new(
            (bound(area.0 - parent_origin.0 - gx as f64), bound(area.1 - parent_origin.1 - gy as f64)).into(),
            (bound(area.2).max(1), bound(area.3).max(1)).into(),
        );
        positioner.get_unconstrained_geometry(target)
    }

    /// Sends popup_done to every popup of toplevel `i`, topmost first, and gives the keyboard back.
    fn dismiss_popups(&mut self, i: usize) {
        let mut any = false;
        for k in (0..self.popups.len()).rev() {
            if self.popups[k].dismissed || !self.popups[k].surface.alive() {
                continue;
            }
            if self.owner_of(self.popups[k].surface.wl_surface()) == Some(i) {
                self.popups[k].surface.send_popup_done();
                self.popups[k].dismissed = true;
                any = true;
            }
        }
        if any {
            self.toplevels[i].paced.part_changed();
            self.refocus();
            self.schedule();
        }
    }

    fn has_grab(&self, i: usize) -> bool {
        self.popups.iter().any(|p| p.grab && !p.dismissed && p.surface.alive() && self.owner_of(p.surface.wl_surface()) == Some(i))
    }

    /// The keyboard target of toplevel `i`: its topmost grabbing popup, else itself.
    fn keyboard_target(&self, i: usize) -> KeyboardFocus {
        for p in self.popups.iter().rev() {
            if p.grab && !p.dismissed && p.surface.alive() && self.owner_of(p.surface.wl_surface()) == Some(i) {
                return KeyboardFocus::Wl(p.surface.wl_surface().clone());
            }
        }
        self.toplevels[i].shell.keyboard_focus()
    }

    /// Moves the keyboard to the focused toplevel's target after a popup grab began or ended.
    fn refocus(&mut self) {
        let Some(i) = self.focused.and_then(|id| self.toplevel_index(id)) else { return };
        let target = self.keyboard_target(i);
        let Some(keyboard) = self.seat.get_keyboard() else { return };
        if keyboard.current_focus().as_ref() != Some(&target) {
            keyboard.set_focus(self, Some(target), SERIAL_COUNTER.next_serial());
        }
    }

    /// A press at `at` (root logical) in toplevel `i`: with a grabbing popup open and the press
    /// on none of its popups, the popups are dismissed and the press is consumed (true).
    fn press_dismisses(&mut self, i: usize, at: (f64, f64)) -> bool {
        if !self.has_grab(i) {
            return false;
        }
        if self.hit(i, at).is_some_and(|h| h.2) {
            return false;
        }
        self.dismiss_popups(i);
        true
    }

    /// The surface of toplevel `i`'s view under `at`, its origin, and whether it is a popup's.
    fn hit(&mut self, i: usize, at: (f64, f64)) -> Option<(WlSurface, (f64, f64), bool)> {
        self.build_scene(i, true);
        self.hit_layers.clear();
        for l in &self.scene {
            self.hit_layers.push(HitLayer { rect: (l.origin.0, l.origin.1, l.draw.size.0, l.draw.size.1), region: l.region });
        }
        let (k, _) = compose::hit_test(&self.hit_layers, &self.hit_rects, at.0, at.1)?;
        let l = self.scene.get(k)?;
        Some((l.surface.clone(), l.origin, l.popup))
    }

    /// A press going to `surface` in toplevel `i`: when that is the X window's own surface (not
    /// one of its menus, which already sit above it), the window is raised in X so the X server
    /// delivers the press to it (`xwayland::raise`).
    fn raise_x11(&mut self, i: usize, surface: &WlSurface) {
        let Shell::X11(w) = &self.toplevels[i].shell else { return };
        if w.wl_surface().as_ref() != Some(surface) {
            return;
        }
        let w = w.clone();
        super::xwayland::raise(self, &w);
    }

    /// Where input at `at` goes: the surface under it and that surface's origin; the root
    /// surface when it is on none (a margin), as for a lone surface.
    fn input_target(&mut self, i: usize, at: (f64, f64)) -> Option<(WlSurface, (f64, f64))> {
        if !self.toplevels[i].parts.is_empty() {
            if let Some((surface, origin, _)) = self.hit(i, at) {
                return Some((surface, origin));
            }
        }
        self.toplevels[i].shell.wl_surface().map(|s| (s, (0.0, 0.0)))
    }

    /// Fills `self.scene` with toplevel `i`'s view, back to front: its tree, the
    /// override-redirect X windows it owns, its popups. With `regions`, input regions go to
    /// `self.hit_rects`.
    fn build_scene(&mut self, i: usize, regions: bool) {
        let mut scene = std::mem::take(&mut self.scene);
        let mut rects = std::mem::take(&mut self.hit_rects);
        scene.clear();
        rects.clear();
        let t = &self.toplevels[i];
        if let Some(root) = t.shell.wl_surface().filter(|s| s.is_alive()) {
            push_tree(t, &root, (0.0, 0.0), false, false, &mut scene, regions.then_some(&mut rects));
        }
        if let Shell::X11(w) = &t.shell {
            let base = w.geometry().loc;
            for o in self.or_windows.iter().filter(|o| o.owner == t.id && t.id > 0) {
                let Some(surface) = o.window.wl_surface().filter(|s| s.is_alive()) else { continue };
                let loc = o.window.geometry().loc;
                let origin = (loc.x as f64 - base.x as f64, loc.y as f64 - base.y as f64);
                push_tree(t, &surface, origin, true, false, &mut scene, regions.then_some(&mut rects));
            }
        }
        for p in &self.popups {
            if p.dismissed || !p.surface.alive() {
                continue;
            }
            let surface = p.surface.wl_surface();
            if self.owner_of(surface) != Some(i) {
                continue;
            }
            let Some(origin) = self.view_origin(i, surface, 0) else { continue };
            push_tree(t, surface, origin, true, true, &mut scene, regions.then_some(&mut rects));
        }
        self.scene = scene;
        self.hit_rects = rects;
    }

    /// Lets go of parts no longer in toplevel `i`'s view (the surface is gone, left the tree,
    /// or its popup was dismissed); their buffers are released at the end of this tick.
    fn prune_parts(&mut self, i: usize) {
        let mut k = 0;
        while k < self.toplevels[i].parts.len() {
            let surface = &self.toplevels[i].parts[k].surface;
            if surface.is_alive() && self.owner_of(surface) == Some(i) {
                k += 1;
            } else {
                let p = self.toplevels[i].parts.swap_remove(k);
                self.loose_releases.push(p.buffer);
            }
        }
        let mut k = 0;
        while k < self.toplevels[i].part_flight.len() {
            let surface = &self.toplevels[i].part_flight[k].0;
            if surface.is_alive() && self.owner_of(surface) == Some(i) {
                k += 1;
            } else {
                let (_, mut q) = self.toplevels[i].part_flight.swap_remove(k);
                q.drain(&mut self.loose_releases);
            }
        }
    }

    /// The canvas for `self.scene` of toplevel `i`: its size (cut to the post limit), the
    /// logical origin of the content, the density, and the uncut size. None when empty.
    fn canvas(&self, i: usize) -> Option<((i32, i32), (f64, f64), (f64, f64), (i32, i32))> {
        let t = &self.toplevels[i];
        let (w, h) = source::buffer_size(t.paced.current()?)?;
        let d = t.root_draw;
        let k = surface_map(w, h, d.buffer_scale, d.viewport_src, d.viewport_dst).density();
        let tree = compose::bounds(self.scene.iter().filter(|l| !l.overlay).map(|l| (l.origin.0, l.origin.1, l.draw.size.0, l.draw.size.1)))?;
        let content = compose::window_content(t.geometry, tree);
        let full = compose::canvas_size(content, k);
        let shown = clamp_to_limit((0, 0, full.0, full.1), frame_limit_of(t, self.output_size));
        if shown.2 <= 0 || shown.3 <= 0 {
            return None;
        }
        Some(((shown.2, shown.3), (content.0, content.1), k, full))
    }

    /// Composes toplevel `i`'s view of many surfaces into its window, drawing only what changed
    /// since its last frame (`TreeDamage`); `damage` is the root buffer's (None: draw it all). Err
    /// with the platform's code when the post failed.
    fn post_tree(&mut self, i: usize, damage: Option<Region>) -> Result<Posted, Failed> {
        self.prune_parts(i);
        self.build_scene(i, false);
        let Some((canvas, origin, k, full)) = self.canvas(i) else { return Ok(Posted::Nowhere) };
        let output = self.output_size;
        let scene = std::mem::take(&mut self.scene);
        let maps = &mut self.maps;
        let t = &mut self.toplevels[i];
        let id = t.id;
        let scale = if t.shell.is_x11() { 1.0 } else { t.scale };
        t.tree.enter();
        if scene.len() != t.layer_count {
            t.layer_count = scene.len();
            linfo!("toplevel {id}: view of {} surfaces, {} over the window", scene.len(), scene.iter().filter(|l| l.overlay).count());
        }
        if (full.0 > canvas.0 || full.1 > canvas.1) && !t.clamp_logged {
            t.clamp_logged = true;
            let limit = frame_limit_of(t, output);
            lwarn!("toplevel {id}: view {}x{} is over the limit {}x{}; showing its top-left part", full.0, full.1, limit.0, limit.1);
        }
        let content = (origin.0, origin.1, canvas.0 as f64 / k.0, canvas.1 as f64 / k.1);
        let shown = ((origin.0 * k.0).round() as i32, (origin.1 * k.1).round() as i32, canvas.0, canvas.1);
        // What the surfaces' opaque regions leave see-through inside the canvas, as the surfaces
        // lie in it (logical, from the content's origin).
        let mut region = Vec::new();
        let spans: Vec<Option<usize>> = scene.iter().map(|l| push_opaque_region(&l.surface, &mut region)).collect();
        let covers_of = |range: std::ops::Range<usize>| -> Vec<Cover> {
            range
                .map(|n| {
                    let l = &scene[n];
                    let end = spans[n + 1..].iter().flatten().next().copied().unwrap_or(region.len());
                    Cover {
                        rect: (l.origin.0 - origin.0, l.origin.1 - origin.1, l.draw.size.0, l.draw.size.1),
                        whole: source::has_no_alpha(&l.buffer),
                        region: spans[n].map(|start| &region[start..end]),
                    }
                })
                .collect()
        };
        let own = scene.iter().filter(|l| !l.overlay).count();
        let canvas_logical = (0.0, 0.0, content.2, content.3);
        let tree_corner = opaque::clear_corner(&covers_of(0..scene.len()), canvas_logical);
        // One lent surface that fills the canvas, with nothing over it, is shown as it is.
        if canvas == full && t.presenter.on_layer() {
            let placed: Vec<(Rect, bool)> =
                scene.iter().map(|l| (compose::place(l.origin, l.draw.size, origin, k), l.overlay)).collect();
            if let Topmost::Part(n) = opaque::topmost_in_canvas(placed.iter().copied(), canvas) {
                let l = &scene[n];
                let lent = self.host_buffers.of(&l.buffer).map(|b| (b.buffer, b.id(), b.size, b.bytes(), b.stride));
                let d = l.draw;
                let shown_as_is = lent.and_then(|lent| {
                    let desc = lent_desc(&l.buffer, &lent)?;
                    let map = surface_map(desc.width, desc.height, d.buffer_scale, d.viewport_src, d.viewport_dst);
                    let (dx, dy) = map.density();
                    // One buffer pixel to one canvas pixel: a surface that is resampled is composed.
                    if d.viewport_src.is_some() || (dx - k.0).abs() > 1e-6 || (dy - k.1).abs() > 1e-6 {
                        return None;
                    }
                    let crop = opaque::crop_of(placed[n].0, canvas, (desc.width, desc.height))?;
                    // Only this surface's own opaque region counts: the others are not shown.
                    let corner = opaque::clear_corner(&covers_of(n..n + 1), canvas_logical)?;
                    // Promotion was granted on the tree's corner: not on one the part alone is bigger than.
                    if !opaque::direct_keeps_corner(corner, tree_corner) {
                        return None;
                    }
                    Some((lent, crop, Some(corner), desc.fourcc))
                });
                if let Some((lent, crop, corner, fourcc)) = shown_as_is {
                    let frame = LentFrame { crop, shown, content, corner, damage: None, own, fourcc };
                    if let Some(result) = show_lent(t, &lent, frame) {
                        t.tree.forget();
                        self.scene = scene;
                        return result;
                    }
                }
            }
        }
        let corner = tree_corner;
        let before = (t.posted_edges, t.posted_opaque, t.posted_corner, t.content, t.shown);
        t.posted_edges = edge_rows::of_tree(own, t.posted_edges);
        t.posted_opaque = corner.is_some();
        t.posted_corner = corner.map_or(0, |c| opaque::corner_px(c, scale));
        t.content = content;
        t.shown = shown;
        let now = Instant::now();
        let root = t.shell.wl_surface();
        match (damage, &root) {
            // The root's own damage, unless it committed nothing since.
            (Some(d), Some(root)) => {
                if !d.is_empty() {
                    t.tree.commit(root, damage);
                }
            }
            _ => t.tree.forget(),
        }
        // Its buffer may have been committed just before the others came over it.
        let settles = t.paced.current().filter(|b| source::may_settle(b)).and_then(|_| t.paced.settles_at());
        if let (Some(root), Some(until)) = (&root, settles.filter(|&until| now < until)) {
            t.tree.settle(root, until);
        }
        let drawn = scene.iter().map(|l| {
            let (src, dst) = source::buffer_size(&l.buffer).map_or(((0, 0, 0, 0), (0, 0, 0, 0)), |size| layer_rects(l, size, origin, k));
            Drawn { surface: l.surface.clone(), buffer: l.buffer.clone(), src, dst }
        });
        let changed = t.tree.next(canvas, drawn.collect(), now);
        let told = before == (t.posted_edges, t.posted_opaque, t.posted_corner, t.content, t.shown);
        if told && changed.is_some_and(|c| c.is_empty()) {
            // Nothing differs from the frame on show (the window only asked for its next frame):
            // posting it again would have the launcher draw its whole screen for nothing.
            self.scene = scene;
            return Ok(Posted::Unchanged);
        }
        let mut complete = true;
        let result = t.presenter.present(canvas, corner == Some(0.0), changed, |dst, dst_stride, _, areas| {
            complete = compose_into(&scene, maps, dst, dst_stride, areas, origin, k);
        });
        if matches!(result, Ok(Posted::Busy)) {
            t.tree.owe(changed);
            // The frame on show is still the one before: what this one is told of it stays untold.
            (t.posted_edges, t.posted_opaque, t.posted_corner, t.content, t.shown) = before;
        } else if !complete {
            // A buffer that could not be read left a hole: the next frame tries all of it again.
            t.tree.forget();
        }
        if let Ok(Posted::Shown(timing)) = &result {
            let s = &mut t.stats;
            s.frames += 1;
            s.copy_us_sum += timing.copy_us;
            s.copy_us_max = s.copy_us_max.max(timing.copy_us);
            s.total_us_sum += timing.total_us;
            s.last_copy_us = timing.copy_us;
        }
        if COPY_LOG.load(Ordering::Relaxed) && t.last_log.elapsed() >= LOG_INTERVAL && t.stats.frames > 0 {
            let s = &t.stats;
            linfo!(
                "copy toplevel={id} kind=tree surfaces={} shown={}x{} frames={} copy_us_last={} copy_us_avg={} copy_us_max={} post_us_avg={}",
                scene.len(),
                canvas.0,
                canvas.1,
                s.frames,
                s.last_copy_us,
                s.copy_us_sum / s.frames as u64,
                s.copy_us_max,
                s.total_us_sum / s.frames as u64
            );
            t.stats = CopyStats::default();
            t.last_log = Instant::now();
        }
        self.scene = scene;
        result
    }

    /// Marks the view of window `id` to be drawn again (an override-redirect X window moved, came
    /// or went).
    pub fn repaint_id(&mut self, id: i64) {
        if let Some(i) = self.toplevel_index(id) {
            self.toplevels[i].paced.part_changed();
            self.schedule();
        }
    }

    /// The X toplevel an override-redirect X window is shown with: the window it is transient
    /// for, else the focused X window of the same client, else the newest X window of the same
    /// client, else the focused or the newest X window.
    pub fn or_owner(&self, w: &X11Surface) -> Option<i64> {
        let x11 = |t: &&Toplevel| t.announced && t.shell.is_x11();
        if let Some(parent) = w.is_transient_for() {
            let owner = self.toplevels.iter().filter(x11).find(|t| matches!(&t.shell, Shell::X11(s) if s.window_id() == parent));
            if let Some(t) = owner {
                return Some(t.id);
            }
            if let Some(o) = self.or_windows.iter().find(|o| o.window.window_id() == parent) {
                return Some(o.owner);
            }
        }
        let pid = w.pid();
        let same_client = |t: &&Toplevel| pid.is_some() && matches!(&t.shell, Shell::X11(s) if s.pid() == pid);
        let focused = self.focused.and_then(|id| self.toplevel_index(id)).map(|i| &self.toplevels[i]).filter(x11);
        if let Some(t) = focused.filter(|t| pid.is_none() || same_client(t)) {
            return Some(t.id);
        }
        if let Some(t) = self.toplevels.iter().filter(x11).filter(same_client).last() {
            return Some(t.id);
        }
        focused.or_else(|| self.toplevels.iter().filter(x11).last()).map(|t| t.id)
    }

    /// Toplevel `i` has its first buffer: an xdg toplevel is classed again from what its client
    /// has said by now (`window_class::announces`; an X window keeps its map-time class) and
    /// announced, unless it names an xdg parent that is not announced yet. Then it waits for that
    /// parent's announce, which announces it too, at most `PARENT_WAIT`, after which
    /// `announce_overdue` announces it without a parent.
    fn announce_or_wait(&mut self, i: usize) {
        let (since, arrival) = arrive(&self.announce_states(), i, Instant::now());
        self.toplevels[i].parent_wait = Some(since);
        match arrival {
            Arrival::Announce => self.announce_classed(i),
            Arrival::Wait { first } => {
                if first && !self.arm_parent_wait() {
                    // No timer, no wait: a window must never stay unannounced.
                    self.announce_classed(i);
                }
            }
        }
    }

    /// Classes an xdg toplevel from its hints, then announces it; it no longer waits.
    fn announce_classed(&mut self, i: usize) {
        self.toplevels[i].parent_wait = None;
        if matches!(self.toplevels[i].shell, Shell::Xdg(_)) {
            self.set_class(i);
        }
        self.announce(i);
    }

    /// What the announce decision reads of every toplevel (`window_class::AnnounceState`): its
    /// xdg parent is the toplevel that owns that surface.
    fn announce_states(&self) -> Vec<AnnounceState> {
        self.toplevels
            .iter()
            .map(|t| AnnounceState {
                announced: t.announced,
                wait_since: t.parent_wait,
                parent: match &t.shell {
                    Shell::Xdg(s) => s
                        .parent()
                        .and_then(|p| self.toplevels.iter().position(|o| o.shell.wl_surface().as_ref() == Some(&p))),
                    _ => None,
                },
            })
            .collect()
    }

    /// One timer, `PARENT_WAIT` from now, for the windows that started waiting now. False when it
    /// could not be armed.
    fn arm_parent_wait(&mut self) -> bool {
        let res = self.loop_handle.insert_source(Timer::from_duration(PARENT_WAIT), |_, _, state| {
            state.announce_overdue();
            TimeoutAction::Drop
        });
        match res {
            Ok(_) => true,
            Err(e) => {
                lwarn!("parent wait timer: {e}");
                false
            }
        }
    }

    /// Announces every window whose wait for its parent ran out, without a parent.
    fn announce_overdue(&mut self) {
        for i in overdue(&self.announce_states(), Instant::now()) {
            linfo!("window waited {} ms for its parent, which never mapped: announced alone", PARENT_WAIT.as_millis());
            self.announce_classed(i);
        }
    }

    /// Announces the windows waiting for toplevel `i`, just announced, as their parent.
    fn announce_waiting_children(&mut self, i: usize) {
        if self.toplevels[i].shell.wl_surface().is_none() {
            return;
        }
        // The planned announces go out here, each without its own look for waiters: the plan
        // already holds the waiters of the waiters, in the order the nested calls gave.
        for a in announce_waiting_children(&mut self.announce_states(), i) {
            self.toplevels[a.index].parent_wait = None;
            if matches!(self.toplevels[a.index].shell, Shell::Xdg(_)) {
                self.set_class(a.index);
            }
            self.announce_one(a.index);
        }
    }

    pub fn announce(&mut self, i: usize) {
        self.announce_one(i);
        // A dialog that drew before this window did is announced now, as its dialog.
        self.announce_waiting_children(i);
    }

    /// Tells the launcher about toplevel `i`.
    fn announce_one(&mut self, i: usize) {
        let id = NEXT_ID.fetch_add(1, Ordering::Relaxed);
        let (title, app_id) = self.toplevels[i].shell.names();
        let pid = self.toplevels[i].shell.client_pid(&self.display_handle);
        let layer = matches!(self.toplevels[i].shell, Shell::Layer(..));
        let flags = if layer {
            crate::layer::window_flags()
        } else {
            let base = if self.toplevels[i].shell.is_x11() { WINDOW_X11 } else { 0 };
            base | self.toplevels[i].class.flags()
        };
        let parent = self.parent_of(i);
        let t = &mut self.toplevels[i];
        t.id = id;
        t.announced = true;
        t.opening = opening_after(Lifecycle::Announced);
        t.reported_size = (0, 0);
        if let Some(surface) = t.shell.wl_surface() {
            self.output.enter(&surface);
        }
        self.apply_scale(i);
        // First, so the launcher finds the window a place it fits in.
        self.toplevels[i].told_least = (0, 0);
        self.tell_least_size(i);
        self.events.window_created(id, &title, &app_id, pid, flags, parent);
        if layer {
            self.report_layer(i);
        }
        // An icon set before the window was announced is heard now, right after it.
        self.toplevels[i].icon.announced();
        self.send_icon(i);
        if std::mem::take(&mut self.toplevels[i].asked_fullscreen) {
            self.events.fullscreen_request(id, true);
        }
        // An inhibitor made before the window was announced counts from now.
        self.refresh_inhibit();
    }

    /// The pane toplevel `i` is shown in, in the units its client is configured in: the view
    /// (logical for xdg, px for X11), else the page a new window gets, else the output when
    /// nothing is known yet.
    fn pane_of(&self, i: usize) -> (i32, i32) {
        let t = &self.toplevels[i];
        match (t.view_size, self.page) {
            (Some(v), _) if t.shell.is_x11() => v,
            (Some(v), _) => logical_size(v, t.scale),
            (None, Some((p, _))) if t.shell.is_x11() => p,
            (None, Some((p, scale))) => logical_size(p, pixel_clients::first_scale(t.pixel, scale)),
            (None, None) => self.output_size,
        }
    }

    /// Classifies toplevel `i` from what its client has said so far.
    pub fn classify(&self, i: usize) -> WindowClass {
        let t = &self.toplevels[i];
        if matches!(t.shell, Shell::Layer(..)) {
            return WindowClass::Transient;
        }
        let (min, max) = t.shell.size_limits();
        let (has_parent, kind, modal) = match &t.shell {
            Shell::Xdg(s) => (s.parent().is_some(), WindowKind::Normal, false),
            Shell::Layer(..) => (false, WindowKind::Normal, false),
            Shell::X11(w) => (
                w.is_transient_for().is_some(),
                match w.window_type() {
                    None | Some(WmWindowType::Normal) => WindowKind::Normal,
                    Some(WmWindowType::Dialog) => WindowKind::Dialog,
                    Some(WmWindowType::Utility) => WindowKind::Utility,
                    Some(WmWindowType::Splash) => WindowKind::Splash,
                    Some(WmWindowType::Toolbar) => WindowKind::Toolbar,
                    Some(WmWindowType::Notification) => WindowKind::Notification,
                    Some(_) => WindowKind::Unknown,
                },
                w.is_popup(),
            ),
        };
        WindowClass::of(&WindowHints { has_parent, kind, modal, min, max, pane: self.pane_of(i) })
    }

    /// Sets toplevel `i`'s class from its hints; the X11 path calls it at the map request.
    pub fn set_class(&mut self, i: usize) {
        self.toplevels[i].class = self.classify(i);
    }

    /// The first xdg configure: classifies, then tells Main the pane (the view's, else the page
    /// a new window gets) and every class the pane as bounds; Dialog, Fixed and Transient pick
    /// their own size. A window sized from the page takes the page's scale with it. The class is
    /// decided again at the first buffer, when the window is announced (`announces`).
    fn send_first_configure(&mut self, i: usize) {
        // Also a withdrawn toplevel that starts to map again: it is opening once more.
        if !self.toplevels[i].announced {
            self.toplevels[i].opening = opening_after(Lifecycle::FirstConfigure);
        }
        if matches!(self.toplevels[i].shell, Shell::Layer(..)) {
            self.send_layer_configure(i);
            return;
        }
        if !self.toplevels[i].shell.is_x11() {
            let pid = self.toplevels[i].shell.client_pid(&self.display_handle);
            self.toplevels[i].pixel = self.pixel_clients.covers(pid, pixel_clients::parent_pid);
        }
        self.set_class(i);
        let pane = self.pane_of(i);
        if self.toplevels[i].view_size.is_none() {
            if let Some((_, scale)) = self.page {
                self.toplevels[i].scale = pixel_clients::first_scale(self.toplevels[i].pixel, scale);
            }
        }
        let known = self.toplevels[i].view_size.is_some() || self.page.is_some();
        let t = &self.toplevels[i];
        if let Shell::Xdg(x) = &t.shell {
            let size = if t.class == WindowClass::Main && known { Some(pane) } else { None };
            x.with_pending_state(|s| {
                s.size = size.map(Into::into);
                s.bounds = Some(pane.into());
                s.capabilities.replace([
                    xdg_toplevel::WmCapabilities::Fullscreen,
                    xdg_toplevel::WmCapabilities::Minimize,
                    xdg_toplevel::WmCapabilities::WindowMenu,
                ]);
            });
            // Its first buffer is drawn at the output and scale it is shown at, though the launcher
            // hears of it only with that buffer (`announce`, which repeats both harmlessly).
            if let Some(surface) = t.shell.wl_surface() {
                self.output.enter(&surface);
            }
            self.apply_scale(i);
        }
        self.toplevels[i].shell.send_configure();
    }

    /// A layer surface's committed request: size, anchors, margins (logical px), keyboard.
    fn layer_request(&self, i: usize) -> Option<LayerSurfaceCachedState> {
        let Shell::Layer(l, _) = &self.toplevels[i].shell else { return None };
        Some(with_states(l.wl_surface(), |states| {
            let mut guard = states.cached_state.get::<LayerSurfaceCachedState>();
            *guard.current()
        }))
    }

    /// The first configure of a layer surface: it is a Transient, sized by its own request and
    /// its anchors within the page (a window sized from the page takes the page's scale with it).
    fn send_layer_configure(&mut self, i: usize) {
        self.toplevels[i].class = WindowClass::Transient;
        if self.toplevels[i].view_size.is_none() {
            if let Some((_, scale)) = self.page {
                self.toplevels[i].scale = scale;
            }
        }
        let Some(request) = self.layer_request(i) else { return };
        let m = request.margin;
        let size = crate::layer::configure_size((request.size.w, request.size.h), [m.top, m.right, m.bottom, m.left], self.pane_of(i));
        if let Shell::Layer(l, _) = &self.toplevels[i].shell {
            l.with_pending_state(|s| s.size = Some(size.into()));
            l.send_configure();
        }
    }

    /// Tells the launcher where layer surface `i` stands: anchors, margins (in px) and whether it
    /// takes the keyboard. Only called right after the window is announced.
    fn report_layer(&mut self, i: usize) {
        let Some(request) = self.layer_request(i) else { return };
        let t = &self.toplevels[i];
        let px = |v: i32| (f64::from(v) * t.scale).round() as i32;
        let m = request.margin;
        let anchor = request.anchor.bits() as i32;
        let keyboard = match request.keyboard_interactivity {
            KeyboardInteractivity::None => crate::layer::KEYBOARD_NONE,
            KeyboardInteractivity::Exclusive => crate::layer::KEYBOARD_EXCLUSIVE,
            KeyboardInteractivity::OnDemand => crate::layer::KEYBOARD_ON_DEMAND,
        };
        let id = t.id;
        let (w, h) = crate::layer::configure_size((request.size.w, request.size.h), [m.top, m.right, m.bottom, m.left], self.pane_of(i));
        let t = &self.toplevels[i];
        let (w, h) = (f64::from(w) * t.scale, f64::from(h) * t.scale);
        self.events.window_layer(id, anchor, keyboard, [px(m.top), px(m.right), px(m.bottom), px(m.left)], (w.round() as i32, h.round() as i32));
    }

    /// The announced window toplevel `i` is a dialog of: its xdg parent, or the X window it is
    /// transient for; 0 for a window of its own. Read once, when it is announced.
    fn parent_of(&self, i: usize) -> i64 {
        let announced = |t: &&Toplevel| t.announced;
        let found = match &self.toplevels[i].shell {
            Shell::Layer(..) => None,
            Shell::Xdg(s) => s.parent().and_then(|p| {
                self.toplevels.iter().filter(announced).find(|t| t.shell.wl_surface().as_ref() == Some(&p))
            }),
            Shell::X11(w) => w.is_transient_for().and_then(|parent| {
                self.toplevels.iter().filter(announced).find(|t| matches!(&t.shell, Shell::X11(s) if s.window_id() == parent))
            }),
        };
        found.map(|t| t.id).unwrap_or(0)
    }

    /// An idle stop asked for by the launcher, decided here among the clients' own requests: no
    /// toplevel can appear between the answer and the stop. `LoopSignal::stop` only ends the loop
    /// after the current round, and every source ready in that round (client requests, Xwayland,
    /// timers, later commands) still runs, so the decision waits for the round's end as an idle
    /// callback: a window those sources create or announce counts, and once the answer is yes
    /// nothing else is dispatched. A client whose request comes later sees its socket close, as
    /// if it had connected just after the stop. Allowed: the loop is told to end (as `nativeStop`
    /// tells it) before the answer goes.
    fn idle_stop(&mut self, announced_only: bool, signal: LoopSignal, stopping: Arc<AtomicBool>, reply: std::sync::mpsc::Sender<bool>) {
        // An idle that never runs (the loop ended with an error first) drops `reply`, which the
        // launcher reads as a host that is gone.
        self.loop_handle.insert_idle(move |state| {
            let allowed = idle_stop_allowed(state.toplevels.iter().map(|t| (t.announced, t.opening)), announced_only);
            if allowed {
                stopping.store(true, Ordering::SeqCst);
                signal.stop();
            }
            let _ = reply.send(allowed);
        });
    }

    pub fn add_toplevel(&mut self, shell: Shell) {
        self.toplevels.push(Toplevel {
            id: 0,
            shell,
            announced: false,
            opening: opening_after(Lifecycle::Created),
            parent_wait: None,
            inhibiting: false,
            urgent: false,
            icon: Default::default(),
            icon_asked: false,
            handover: Default::default(),
            posted_opaque: false,
            posted_corner: 0,
            posted_edges: (edge_rows::NONE, edge_rows::NONE),
            feedback: Vec::new(),
            presenter: Presenter::default(),
            told_layer_bytes: 0,
            visible: true,
            view_size: None,
            class: WindowClass::Main,
            fullscreen: false,
            asked_fullscreen: false,
            owes_fullscreen: false,
            scale: self.output_scale,
            pixel: false,
            output_integer: integer_scale(self.output_scale),
            buffer_scale: 1,
            viewport_src: None,
            viewport_dst: None,
            geometry: None,
            content: (0.0, 0.0, 0.0, 0.0),
            buffer_size: (0, 0),
            shown: (0, 0, 0, 0),
            reported_size: (0, 0),
            told_least: (0, 0),
            clamp_logged: false,
            kinds_named: Default::default(),
            paced: Paced::new(),
            in_flight: InFlight::new(),
            part_flight: Vec::new(),
            shown_answered: None,
            root_draw: DrawState::default(),
            parts: Vec::new(),
            layer_count: 1,
            tree: TreeDamage::default(),
            swallow_touch: false,
            touch_pointer: TouchPointer::new(),
            swallow_button: false,
            pointer_at: (0.0, 0.0),
            stats: CopyStats::default(),
            commits: 0,
            posts: 0,
            first_since: None,
            posts_lent: 0,
            last_log: Instant::now(),
        });
    }

    /// Takes the toplevel off the launcher's screen: its id ends, its window and view go. The
    /// toplevel itself may stay (an unmapped xdg_toplevel maps again with a new id).
    fn withdraw(&mut self, i: usize) {
        self.dismiss_popups(i);
        self.discard_feedback(i);
        let t = &mut self.toplevels[i];
        let id = t.id;
        let was_announced = t.announced;
        self.pointer_told.forget(id);
        if self.pointer_window == Some(id) {
            self.pointer_window = None;
        }
        let t = &mut self.toplevels[i];
        t.announced = false;
        t.opening = opening_after(Lifecycle::Withdrawn);
        t.parent_wait = None;
        t.inhibiting = false;
        t.urgent = false;
        t.id = 0;
        t.presenter = Presenter::default();
        t.told_layer_bytes = 0;
        t.visible = true;
        t.view_size = None;
        t.clamp_logged = false;
        t.fullscreen = false;
        t.owes_fullscreen = false;
        if self.focused == Some(id) && id > 0 {
            self.release_all_keys();
            self.focused = None;
        }
        if was_announced {
            self.events.window_destroyed(id);
        }
    }

    pub fn remove_toplevel_at(&mut self, i: usize) {
        self.withdraw(i);
        let mut t = self.toplevels.remove(i);
        t.drain_waiting(&mut self.loose_releases);
        t.paced.take_all(&mut self.loose_releases, &mut self.loose_frames);
        self.loose_releases.extend(t.parts.drain(..).map(|p| p.buffer));
        self.schedule();
    }

    /// Reads the icon toplevel `i` has committed (a name and/or the buffer nearest the size the
    /// launcher draws), keeps it, and tells the launcher when the window is announced.
    fn read_icon(&mut self, i: usize) {
        let Some(surface) = self.toplevels[i].shell.wl_surface() else { return };
        let (name, buffers) = with_states(&surface, |states| {
            let mut guard = states.cached_state.get::<ToplevelIconCachedState>();
            let current = guard.current();
            (current.icon_name().unwrap_or("").to_string(), current.buffers().to_vec())
        });
        let edges: Vec<i32> = buffers.iter().map(|(b, _)| source::buffer_size(b).map_or(0, |(w, h)| w.min(h))).collect();
        let (mut edge, mut argb) = (0, Vec::new());
        if let Some(k) = crate::toplevel_icon::choose(&edges) {
            let n = edges[k];
            let read = source::with_pixels(&buffers[k].0, &mut self.maps, |ptr, len, desc| {
                let (w, stride, offset) = (desc.width as i64, desc.stride as i64, desc.offset);
                let end = offset + stride * (w - 1) + w * 4;
                if desc.width != desc.height || desc.width != n || stride < w * 4 || offset < 0 || end > len as i64 {
                    return None;
                }
                // SAFETY: `ptr` is valid for `len` bytes for the length of this closure.
                let bytes = unsafe { std::slice::from_raw_parts(ptr, len) };
                let side = n as usize;
                let mut rgba = vec![0u8; side * side * 4];
                for y in 0..side {
                    let row = offset as usize + y * stride as usize;
                    pixels::convert_row(&bytes[row..row + side * 4], &mut rgba[y * side * 4..(y + 1) * side * 4], side, desc.format);
                }
                Some(crate::toplevel_icon::to_argb(&rgba, n))
            });
            if let Ok(Some(got)) = read {
                if !got.is_empty() {
                    edge = crate::toplevel_icon::out_edge(n);
                    argb = got;
                }
            }
        }
        let icon = crate::toplevel_icon::Icon { name, edge, argb };
        self.toplevels[i].icon.set(Some(icon));
        self.send_icon(i);
    }

    /// Tells the launcher the icon of toplevel `i` when it has not heard it; a window the
    /// launcher does not know yet hears it at announce.
    fn send_icon(&mut self, i: usize) {
        let t = &mut self.toplevels[i];
        if !t.announced {
            return;
        }
        let id = t.id;
        match t.icon.pending() {
            None => {}
            Some(Some(icon)) => self.events.window_icon(id, &icon.name, icon.edge, &icon.argb),
            Some(None) => self.events.window_icon(id, "", 0, &[]),
        }
    }

    pub fn rename_at(&mut self, i: usize) {
        let t = &self.toplevels[i];
        if t.announced {
            let (title, app_id) = t.shell.names();
            let size = t.reported_size;
            let id = t.id;
            self.events.window_changed(id, &title, &app_id, size.0, size.1);
        }
    }
}

fn toplevel_names(surface: &ToplevelSurface) -> (String, String) {
    with_states(surface.wl_surface(), |states| {
        states
            .data_map
            .get::<XdgToplevelSurfaceData>()
            .and_then(|d| d.lock().ok().map(|d| (d.title.clone().unwrap_or_default(), d.app_id.clone().unwrap_or_default())))
            .unwrap_or_default()
    })
}

/// The root of `surface`'s subsurface tree; None for a gone surface.
pub(super) fn root_of(surface: &WlSurface) -> Option<WlSurface> {
    let mut root = surface.clone();
    for _ in 0..1024 {
        if !root.is_alive() {
            return None;
        }
        match get_parent(&root) {
            Some(parent) => root = parent,
            None => return Some(root),
        }
    }
    None
}

/// A surface's origin in a tree walk, from its parent's: a subsurface adds its position.
fn tree_origin(states: &SurfaceData, parent: (f64, f64)) -> (f64, f64) {
    if states.role == Some("subsurface") {
        let l = states.cached_state.get::<SubsurfaceCachedState>().current().location;
        (parent.0 + l.x as f64, parent.1 + l.y as f64)
    } else {
        parent
    }
}

/// The committed xdg window geometry origin of an alive surface, (0, 0) when it has none.
fn geometry_origin(surface: &WlSurface) -> (i32, i32) {
    with_states(surface, |states| {
        states.cached_state.get::<SurfaceCachedState>().current().geometry.map(|g| (g.loc.x, g.loc.y)).unwrap_or((0, 0))
    })
}

/// A popup's committed position, relative to its parent's window geometry.
fn popup_position(popup: &PopupSurface) -> (i32, i32) {
    with_states(popup.wl_surface(), |states| {
        states
            .data_map
            .get::<XdgPopupSurfaceData>()
            .and_then(|d| d.lock().ok().map(|d| (d.current.geometry.loc.x, d.current.geometry.loc.y)))
            .unwrap_or((0, 0))
    })
}

/// Appends the mapped surfaces of the tree at `root` to `out`, back to front (smithay keeps
/// each parent's place among its children, so below and above come out in protocol order),
/// with `root` at `base`; with `rects`, their input regions too. A surface without a buffer is
/// not mapped, and neither are its subsurfaces.
fn push_tree(
    t: &Toplevel,
    root: &WlSurface,
    base: (f64, f64),
    overlay: bool,
    popup: bool,
    out: &mut Vec<Layer>,
    mut rects: Option<&mut Vec<(bool, Rect)>>,
) {
    with_surface_tree_upward(
        root,
        base,
        |s, states, parent| {
            if t.draw_of(s).is_some() {
                TraversalAction::DoChildren(tree_origin(states, *parent))
            } else {
                TraversalAction::SkipChildren
            }
        },
        |s, states, parent| {
            let Some((buffer, draw)) = t.draw_of(s) else { return };
            let region = rects.as_deref_mut().and_then(|rects| {
                let mut guard = states.cached_state.get::<SurfaceAttributes>();
                let region = guard.current().input_region.as_ref()?;
                let start = rects.len();
                rects.extend(
                    region.rects.iter().map(|(kind, r)| (matches!(kind, RectangleKind::Add), (r.loc.x, r.loc.y, r.size.w, r.size.h))),
                );
                Some((start, rects.len()))
            });
            out.push(Layer { surface: s.clone(), buffer, origin: tree_origin(states, *parent), draw, overlay, popup, region });
        },
        |_, _, _| true,
    );
}

/// The part of `l`'s buffer (`size` pixels) that shows, in buffer pixels, and where it lands on a
/// canvas whose content starts at `origin` with `k` pixels per logical unit.
fn layer_rects(l: &Layer, size: (i32, i32), origin: (f64, f64), k: (f64, f64)) -> (Rect, Rect) {
    let d = l.draw;
    let map = surface_map(size.0, size.1, d.buffer_scale, d.viewport_src, d.viewport_dst);
    let src = map.to_buffer((0.0, 0.0, map.width, map.height), size.0, size.1);
    (src, compose::place(l.origin, (map.width, map.height), origin, k))
}

/// Draws the `areas` of `scene`'s RGBA canvas, back to front: the first surface replaces, the
/// others blend. A surface whose buffer cannot be read is left out, and the answer is false. Each
/// surface is opened once, and only when it reaches one of the areas: opening a buffer the GPU
/// drew can cost more than copying what changed in it.
fn compose_into(
    scene: &[Layer],
    maps: &mut DmabufMaps,
    dst: &mut [u8],
    dst_stride: usize,
    areas: &Region,
    origin: (f64, f64),
    k: (f64, f64),
) -> bool {
    // A pixel in two areas would be blended twice.
    let areas = areas.apart();
    for &area in areas.rects() {
        if compose::part_of(dst, dst_stride, area).is_some_and(|dst| !compose::clear(dst, dst_stride, (area.2, area.3))) {
            return false;
        }
    }
    let mut complete = true;
    for (n, l) in scene.iter().enumerate() {
        let mode = if n == 0 { compose::Mode::Copy } else { compose::Mode::Over };
        let place = source::buffer_size(&l.buffer).map(|size| layer_rects(l, size, origin, k).1);
        if place.is_some_and(|place| !areas.meets(place)) {
            continue;
        }
        let read = source::with_pixels(&l.buffer, maps, |ptr, len, desc| {
            let offset = usize::try_from(desc.offset).ok()?;
            let stride = usize::try_from(desc.stride).ok()?;
            let (src_rect, dst_rect) = layer_rects(l, (desc.width, desc.height), origin, k);
            // SAFETY: the pool or dmabuf mapping is `len` readable bytes for this closure.
            let src = unsafe { std::slice::from_raw_parts(ptr, len) };
            for &area in areas.rects() {
                if let Some(dst) = compose::part_of(dst, dst_stride, area) {
                    let place = compose::in_part(dst_rect, area);
                    compose::draw(src, offset, stride, src_rect, desc.format, dst, dst_stride, (area.2, area.3), place, mode);
                }
            }
            Some(())
        });
        complete &= matches!(read, Ok(Some(_)));
    }
    complete
}

/// The view a toplevel's post limit is taken from: an X window is drawn in the view's pixels;
/// a Wayland client may draw it at its integer scale or the output's (`integer_scale_view`).
fn post_view(t: &Toplevel) -> Option<(i32, i32)> {
    if t.shell.is_x11() {
        t.view_size
    } else {
        integer_scale_view(t.view_size, t.scale, t.output_integer)
    }
}

/// The largest frame posted into a toplevel's window (`frame_limit`): past its view only once
/// the client has answered the latest configure. A Wayland client's buffer is at its integer
/// scale, so the output it is measured against grows the way its view does (`post_view`).
fn frame_limit_of(t: &Toplevel, output: (i32, i32)) -> (i32, i32) {
    let output = if t.shell.is_x11() {
        output
    } else {
        integer_scale_view(Some(output), t.scale, t.output_integer).unwrap_or(output)
    };
    frame_limit(post_view(t), output, t.caught_up())
}

/// What decides the shown rectangle, copied out of a toplevel so the copy can borrow its window.
#[derive(Clone, Copy)]
struct Layout {
    buffer_scale: i32,
    viewport_src: Option<RectF>,
    viewport_dst: Option<(i32, i32)>,
    geometry: Option<Rect>,
    /// `frame_limit_of` the toplevel.
    limit: (i32, i32),
}

impl Layout {
    fn of(t: &Toplevel, output: (i32, i32)) -> Layout {
        Layout {
            buffer_scale: t.buffer_scale,
            viewport_src: t.viewport_src,
            viewport_dst: t.viewport_dst,
            geometry: t.geometry,
            limit: frame_limit_of(t, output),
        }
    }
}

/// The rectangle a copy of `desc` shows, in buffer pixels: the window geometry mapped from
/// logical to buffer pixels, clipped to the buffer and cut to the size limit, so a client never
/// decides how much the launcher allocates. Also the uncut rectangle and the shown part in
/// logical coordinates. None for a buffer with an impossible layout.
fn shown_rect(l: Layout, desc: &Desc) -> Option<(Rect, Rect, RectF)> {
    let (w, h) = (desc.width, desc.height);
    if w <= 0 || h <= 0 || desc.stride < w.checked_mul(4)? || desc.offset < 0 {
        return None;
    }
    let map = surface_map(w, h, l.buffer_scale, l.viewport_src, l.viewport_dst);
    let full = map.to_buffer(map.logical_content(l.geometry), w, h);
    let shown = clamp_to_limit(full, l.limit);
    Some((shown, full, map.to_logical(shown)))
}

/// A hash of the part of a dmabuf `buffer` a copy shows (about 1 ms for a full frame); None for
/// shm or when it cannot be read.
fn content_hash(t: &Toplevel, buffer: &WlBuffer, output: (i32, i32), maps: &mut DmabufMaps) -> Option<u64> {
    let layout = Layout::of(t, output);
    source::with_pixels(buffer, maps, |ptr, len, desc| {
        if desc.kind != Kind::Dmabuf {
            return None;
        }
        let (shown, _, _) = shown_rect(layout, desc)?;
        let stride = desc.stride as usize;
        let (start, bytes) = content_span(usize::try_from(desc.offset).ok()?, stride, shown, len)?;
        // SAFETY: as in post_buffer: the mapping lives for this closure, the range is checked.
        let src = unsafe { std::slice::from_raw_parts(ptr.add(start), bytes) };
        Some(crate::pixels::content_hash(src, stride, shown.2 as usize * 4, shown.3 as usize))
    })
    .ok()
    .flatten()
}

/// Appends the surface's committed opaque region to `out` as (added, rect) pairs in the
/// surface's logical coordinates, and returns where they start; None when it set no region.
fn push_opaque_region(surface: &WlSurface, out: &mut Vec<(bool, Rect)>) -> Option<usize> {
    with_states(surface, |states| {
        let mut guard = states.cached_state.get::<SurfaceAttributes>();
        let region = guard.current().opaque_region.as_ref()?;
        let start = out.len();
        out.extend(region.rects.iter().map(|(kind, r)| (matches!(kind, RectangleKind::Add), (r.loc.x, r.loc.y, r.size.w, r.size.h))));
        Some(start)
    })
}

/// The side of the corner squares (logical) that a lone surface of `size` (logical) leaves
/// see-through inside `shown` (logical, in the surface's coordinates): 0 for none, None when it
/// leaves more than corners (`opaque::clear_corner`). `no_alpha`: its format has none.
fn surface_clear_corner(surface: Option<&WlSurface>, no_alpha: bool, size: (f64, f64), shown: RectF) -> Option<f64> {
    let rect = (0.0, 0.0, size.0, size.1);
    if no_alpha {
        return Some(0.0);
    }
    let mut region = Vec::new();
    let present = surface.is_some_and(|s| push_opaque_region(s, &mut region).is_some());
    opaque::clear_corner(&[Cover { rect, whole: false, region: present.then_some(&region[..]) }], shown)
}

/// A lent buffer: its hardware buffer, id, size, bytes and the row length it was lent with.
type LentBuffer = (super::surface_ndk::HardwareBuffer, u64, (i32, i32), u64, u32);

/// A lent buffer's description as the layer would show it; None when the client declared a row
/// length or offset other than the one it was lent with (the display reads the hardware buffer
/// with the row length it was lent with, from its start: such a buffer is read, copied, the way
/// the client declared it) or a format the host does not know.
fn lent_desc(buffer: &WlBuffer, (_, _, size, _, lent_stride): &LentBuffer) -> Option<Desc> {
    use smithay::backend::allocator::Buffer as _;
    let dmabuf = smithay::wayland::dmabuf::get_dmabuf(buffer).ok()?;
    let format = pixels::drm_format(dmabuf.format().code as u32)?;
    if !crate::lent::shown_as_lent(dmabuf.strides().next()?, dmabuf.offsets().next()?, *lent_stride) {
        return None;
    }
    Some(Desc {
        kind: source::Kind::Lent,
        width: size.0,
        height: size.1,
        stride: i32::try_from(*lent_stride).ok()?,
        offset: 0,
        fourcc: dmabuf.format().code as u32,
        modifier: 0,
        format,
    })
}

/// What a frame shown from a lent buffer tells the window.
struct LentFrame {
    /// The part of the buffer that is the window, buffer pixels.
    crop: Rect,
    /// What the toplevel records as shown (`Toplevel::shown`) and its logical rectangle.
    shown: Rect,
    content: RectF,
    /// Opaque but for corner squares of this side, logical; None when not opaque.
    corner: Option<f64>,
    damage: Option<Region>,
    /// How many surfaces of its own the window shows, for its edge rows (`edge_rows::of_tree`).
    own: usize,
    fourcc: u32,
}

/// Shows the `frame.crop` of a lent buffer on the window's layer, no copy, and records what the
/// window shows. None when the window is not on its layer.
fn show_lent(t: &mut Toplevel, lent: &LentBuffer, frame: LentFrame) -> Option<Result<Posted, Failed>> {
    let (handle, lent_id, size, bytes, _) = *lent;
    let scale = if t.shell.is_x11() { 1.0 } else { t.scale };
    let corner_px = frame.corner.map_or(0, |c| opaque::corner_px(c, scale));
    // The layer is told "opaque" only when nothing is see-through: its corners hold alpha.
    let damage = if frame.shown == t.shown { geometry::damage_in_shown(frame.damage, frame.shown) } else { None };
    let posted = t.presenter.present_lent(handle, lent_id, bytes, frame.crop, frame.corner == Some(0.0), damage)?;
    if let Ok(Posted::Shown(timing)) = &posted {
        t.stats.frames += 1;
        t.posts_lent += 1;
        t.stats.total_us_sum += timing.total_us;
        t.stats.last_copy_us = 0;
        if t.kinds_named.first(source::Kind::Lent) {
            linfo!("toplevel {}: kind=lent format={} size={}x{} (no copy)", t.id, fourcc_name(frame.fourcc), size.0, size.1);
        }
        t.buffer_size = size;
        t.posted_opaque = frame.corner.is_some();
        t.posted_corner = corner_px;
        t.posted_edges = edge_rows::of_tree(frame.own, t.posted_edges);
        t.shown = frame.shown;
        t.content = frame.content;
    }
    Some(posted)
}

/// A lent buffer on a window that is on its layer: its shown part shown as it is, no copy (a
/// client's shadow margins are cropped away by the layer). None when it has to be read like any
/// other (the window is not on its layer, the client declared a row length or offset other than
/// the one it was lent with, or the shown part was cut to the size limit).
fn post_lent(t: &mut Toplevel, buffer: &WlBuffer, layout: Layout, damage: Option<Region>, lent: LentBuffer) -> Option<Result<Posted, Failed>> {
    if !t.presenter.on_layer() {
        return None;
    }
    let desc = lent_desc(buffer, &lent)?;
    let (shown, full, logical) = shown_rect(layout, &desc)?;
    if shown.2 <= 0 || shown.3 <= 0 || full != shown {
        return None;
    }
    let map = surface_map(desc.width, desc.height, layout.buffer_scale, layout.viewport_src, layout.viewport_dst);
    let corner = surface_clear_corner(t.shell.wl_surface().as_ref(), desc.format.opaque, (map.width, map.height), logical);
    let frame = LentFrame { crop: shown, shown, content: logical, corner, damage, own: 1, fourcc: desc.fourcc };
    show_lent(t, &lent, frame)
}

/// Copies the shown part of `buffer` (shm or dmabuf) into the toplevel's view or layer, only
/// where `damage` (buffer pixels, None for all) says it changed. Err when the target failed;
/// Ok(Nowhere) also when the buffer could not be read (logged, nothing posted, the window keeps
/// its previous frame).
fn post_buffer(
    t: &mut Toplevel,
    buffer: &WlBuffer,
    output: (i32, i32),
    maps: &mut DmabufMaps,
    damage: Option<Region>,
    lent: Option<LentBuffer>,
) -> Result<Posted, Failed> {
    let id = t.id;
    let layout = Layout::of(t, output);
    let surface = t.shell.wl_surface();
    let before = t.shown;
    if let Some(posted) = lent.and_then(|l| post_lent(t, buffer, layout, damage, l)) {
        return posted;
    }
    let presenter = &mut t.presenter;
    let stats = &mut t.stats;
    let result = source::with_pixels(buffer, maps, |ptr, len, desc| {
        let (shown, full, logical) = shown_rect(layout, desc)?;
        let (start, bytes) = content_span(usize::try_from(desc.offset).ok()?, desc.stride as usize, shown, len)?;
        // SAFETY: the pool or dmabuf mapping lives for this closure and content_span checked the
        // range against its length.
        let src = unsafe { std::slice::from_raw_parts(ptr.add(start), bytes) };
        // The rows the titlebar may wear, read from the pixels just copied and inside the same read.
        let edges = edge_rows::edge_rows(src, desc.stride as usize, shown.2 as usize, shown.3 as usize, desc.format);
        // An alpha format counts as opaque when the client's opaque region covers what is shown
        // (its shadow is cropped away), but for corner squares. Xwayland gives a depth-24 window
        // an X format already.
        let map = surface_map(desc.width, desc.height, layout.buffer_scale, layout.viewport_src, layout.viewport_dst);
        let corner = surface_clear_corner(surface.as_ref(), desc.format.opaque, (map.width, map.height), logical);
        // Damage says what changed in the buffer; a moved shown part changes everything.
        let damage = if shown == before { geometry::damage_in_shown(damage, shown) } else { None };
        let (stride, format) = (desc.stride as usize, desc.format);
        let posted = presenter.present((shown.2, shown.3), corner == Some(0.0), damage, |dst, dst_stride, _, copy| {
            copy.rects().iter().for_each(|&r| pixels::convert_rect(src, stride, dst, dst_stride, r, format))
        });
        if let Ok(Posted::Shown(timing)) = &posted {
            stats.frames += 1;
            stats.copy_us_sum += timing.copy_us;
            stats.copy_us_max = stats.copy_us_max.max(timing.copy_us);
            stats.total_us_sum += timing.total_us;
            stats.last_copy_us = timing.copy_us;
        }
        Some((posted, *desc, shown, full, logical, edges, corner))
    });
    let (posted, desc, shown, full, logical, edges, corner) = match result {
        Ok(Some(v)) => v,
        Ok(None) => return Ok(Posted::Nowhere),
        Err(e) => {
            lwarn!("toplevel {id}: unreadable buffer: {e}");
            return Ok(Posted::Nowhere);
        }
    };
    if !matches!(posted, Ok(Posted::Shown(_))) {
        return posted;
    }
    if t.kinds_named.first(desc.kind) {
        linfo!(
            "toplevel {id}: kind={} format={} modifier=0x{:x} stride={} size={}x{}",
            desc.kind.name(),
            fourcc_name(desc.fourcc),
            desc.modifier,
            desc.stride,
            desc.width,
            desc.height
        );
    }
    if shown != full && !t.clamp_logged {
        t.clamp_logged = true;
        let limit = layout.limit;
        lwarn!("toplevel {id}: frame {}x{} is over the limit {}x{}; showing its top-left part", full.2, full.3, limit.0, limit.1);
    }
    t.buffer_size = (desc.width, desc.height);
    // Xwayland gives a depth-24 window an X format already, so the format answers for X windows.
    t.posted_opaque = corner.is_some();
    t.posted_corner = corner.map_or(0, |c| opaque::corner_px(c, if t.shell.is_x11() { 1.0 } else { t.scale }));
    t.posted_edges = edges;
    t.shown = shown;
    t.content = logical;
    if COPY_LOG.load(Ordering::Relaxed) && t.last_log.elapsed() >= LOG_INTERVAL && t.stats.frames > 0 {
        let s = &t.stats;
        linfo!(
            "copy toplevel={} kind={} buffer={}x{} shown={}x{}+{}+{} bytes={} frames={} copy_us_last={} copy_us_avg={} copy_us_max={} post_us_avg={}",
            id,
            desc.kind.name(),
            t.buffer_size.0,
            t.buffer_size.1,
            shown.2,
            shown.3,
            shown.0,
            shown.1,
            shown.2 as i64 * shown.3 as i64 * 4,
            s.frames,
            s.last_copy_us,
            s.copy_us_sum / s.frames as u64,
            s.copy_us_max,
            s.total_us_sum / s.frames as u64
        );
        t.stats = CopyStats::default();
        t.last_log = Instant::now();
    }
    posted
}

impl CompositorHandler for State {
    fn compositor_state(&mut self) -> &mut CompositorState {
        &mut self.compositor_state
    }

    fn client_compositor_state<'a>(&self, client: &'a Client) -> &'a CompositorClientState {
        if let Some(state) = client.get_data::<ClientState>() {
            return &state.compositor_state;
        }
        if let Some(state) = client.get_data::<XWaylandClientData>() {
            return &state.compositor_state;
        }
        // Every client is inserted with one of the two above; unreachable.
        panic!("client without compositor state")
    }

    /// smithay calls this for each surface whose state it applies, so a synchronised
    /// subsurface comes here when its parent's commit applies its cached state.
    fn commit(&mut self, surface: &WlSurface) {
        let _span = TraceSection::begin(b"Wl.commit\0");
        // Popups need their first configure to proceed.
        if let Some(p) = self.popups.iter().find(|p| p.surface.wl_surface() == surface) {
            if !p.surface.is_initial_configure_sent() {
                let _ = p.surface.send_configure();
            }
        }
        self.popups.retain(|p| p.surface.alive());

        let Some(root) = root_of(surface) else { return };
        let root_index = self.toplevel_index_for(&root);
        if let Some(i) = root_index {
            let t = &mut self.toplevels[i];
            if !t.shell.is_initial_configure_sent() {
                self.send_first_configure(i);
            }
            if root == *surface && std::mem::take(&mut self.toplevels[i].icon_asked) {
                self.read_icon(i);
            }
        }

        let mut frames = std::mem::take(&mut self.scratch_frames);
        let mut feedback = std::mem::take(&mut self.scratch_feedback);
        let (assignment, scale, viewport, fence, release, damage) = with_states(surface, |states| {
            feedback.append(&mut states.cached_state.get::<PresentationFeedbackCachedState>().current().callbacks);
            let mut guard = states.cached_state.get::<ViewportCachedState>();
            let v = guard.current();
            let viewport = (v.src.map(|r| (r.loc.x, r.loc.y, r.size.w, r.size.h)), v.dst.map(|d| (d.w, d.h)));
            drop(guard);
            let (assignment, scale, damage) = {
                let mut guard = states.cached_state.get::<SurfaceAttributes>();
                let attrs = guard.current();
                frames.append(&mut attrs.frame_callbacks);
                // Damage piles up from commit to commit until taken: taken with every commit.
                let none_named = attrs.damage.is_empty();
                let transformed = attrs.buffer_transform != smithay::reexports::wayland_server::protocol::wl_output::Transform::Normal;
                let rects = attrs.damage.drain(..).map(|d| match d {
                    Damage::Surface(r) => DamageRect::Surface((r.loc.x, r.loc.y, r.size.w, r.size.h)),
                    Damage::Buffer(r) => DamageRect::Buffer((r.loc.x, r.loc.y, r.size.w, r.size.h)),
                });
                let has_viewport = viewport.0.is_some() || viewport.1.is_some();
                let damage = geometry::buffer_damage(rects, attrs.buffer_scale, has_viewport, transformed);
                // With no new buffer, a commit that names no damage changed no pixel.
                let new_buffer = matches!(attrs.buffer, Some(BufferAssignment::NewBuffer(_)));
                let damage = if none_named && !new_buffer { Some(NO_DAMAGE) } else { damage };
                (attrs.buffer.take(), attrs.buffer_scale, damage)
            };
            let mut guard = states.cached_state.get::<super::acquire_fence::AcquireFence>();
            let sync = guard.current();
            (assignment, scale, viewport, sync.fence.take(), sync.release.take(), damage)
        });
        if let Some(release) = release {
            match &assignment {
                Some(BufferAssignment::NewBuffer(b)) => self.buffer_releases.wait(b.clone(), release),
                _ => release.immediate_release(),
            }
        }

        let new_buffer = matches!(assignment, Some(BufferAssignment::NewBuffer(_)));
        let owner = if let Some(i) = root_index.filter(|_| root == *surface) {
            self.commit_root(i, assignment, fence, scale, viewport, damage, &mut frames);
            Some(i)
        } else if let Some(i) = self.owner_of(surface) {
            self.commit_part(i, surface, assignment, fence, scale, viewport, damage, &mut frames);
            Some(i)
        } else {
            // Cursors, drag icons and surfaces of no window: acknowledged on the tick.
            if let Some(BufferAssignment::NewBuffer(b)) = assignment {
                self.loose_releases.push(b);
            }
            self.loose_frames.append(&mut frames);
            None
        };
        // Feedback is for a frame that gets posted: one whose commit shows nothing new, or that no
        // window shows, is answered with discarded.
        self.hold_feedback(owner.filter(|_| new_buffer), surface, &mut feedback);
        self.scratch_feedback = feedback;
        self.scratch_frames = frames;
        self.schedule();
    }

    fn destroyed(&mut self, surface: &WlSurface) {
        // A client that goes away takes its inhibitors with it, without destroying them.
        if !self.inhibitors.is_empty() {
            self.inhibitors.remove_all(surface);
            self.refresh_inhibit();
        }
        for t in &mut self.toplevels {
            if let Some(k) = t.parts.iter().position(|p| p.surface == *surface) {
                let p = t.parts.swap_remove(k);
                t.paced.release_later(p.buffer);
                t.paced.part_changed();
            }
            if let Some(k) = t.part_flight.iter().position(|(s, _)| s == surface) {
                let (_, mut q) = t.part_flight.swap_remove(k);
                let mut unshown = Vec::new();
                q.drain(&mut unshown);
                for b in unshown {
                    t.paced.release_later(b);
                }
            }
        }
        self.schedule();
    }
}

impl BufferHandler for State {
    fn buffer_destroyed(&mut self, buffer: &WlBuffer) {
        self.buffer_releases.let_go(buffer);
        for t in &mut self.toplevels {
            t.paced.forget(buffer);
            t.in_flight.forget(buffer);
            for (_, q) in &mut t.part_flight {
                q.forget(buffer);
            }
            let parts = t.parts.len();
            t.parts.retain(|p| p.buffer != *buffer);
            if t.parts.len() != parts {
                // A part's pixels are gone from the tree: draw it again without them.
                t.paced.part_changed();
            }
        }
        self.loose_releases.retain(|b| b != buffer);
        self.maps.forget(buffer);
    }
}

impl DmabufHandler for State {
    fn dmabuf_state(&mut self) -> &mut DmabufState {
        &mut self.dmabuf_state
    }

    /// Only what the copy can read is taken: one linear plane of an advertised format, a stride
    /// covering the width. Anything else fails with the protocol's own error (`failed` for
    /// create, a protocol error for create_immed).
    fn dmabuf_imported(&mut self, _global: &DmabufGlobal, dmabuf: Dmabuf, notifier: ImportNotifier) {
        match source::check_import(&dmabuf) {
            Ok(()) => {
                if notifier.successful::<State>().is_err() {
                    lwarn!("dmabuf import: the client went away");
                }
            }
            Err(why) => {
                if !DMABUF_REJECT_LOGGED.swap(true, Ordering::Relaxed) {
                    lwarn!("dmabuf import refused ({why}); further refusals are not logged");
                }
                notifier.failed();
            }
        }
    }
}

impl ShmHandler for State {
    fn shm_state(&self) -> &ShmState {
        &self.shm_state
    }
}

impl XdgShellHandler for State {
    fn xdg_shell_state(&mut self) -> &mut XdgShellState {
        &mut self.xdg_shell_state
    }

    fn new_toplevel(&mut self, surface: ToplevelSurface) {
        surface.with_pending_state(|s| s.decoration_mode = Some(DecorationMode::ServerSide));
        self.add_toplevel(Shell::Xdg(surface));
    }

    fn new_popup(&mut self, surface: PopupSurface, positioner: PositionerState) {
        let geometry = self.constrained(&surface, positioner);
        surface.with_pending_state(|s| s.geometry = geometry);
        self.popups.push(Popup { surface, grab: false, dismissed: false });
    }

    /// The popup takes the keyboard while its toplevel has it; a tap outside the popups
    /// dismisses them (`press_dismisses`).
    fn grab(&mut self, surface: PopupSurface, _seat: WlSeat, _serial: Serial) {
        if let Some(p) = self.popups.iter_mut().find(|p| p.surface == surface) {
            p.grab = true;
        }
        self.refocus();
    }

    fn reposition_request(&mut self, surface: PopupSurface, positioner: PositionerState, token: u32) {
        let geometry = self.constrained(&surface, positioner);
        surface.with_pending_state(|s| {
            s.geometry = geometry;
            s.positioner = positioner;
        });
        surface.send_repositioned(token);
    }

    fn popup_destroyed(&mut self, surface: PopupSurface) {
        let owner = self.owner_of(surface.wl_surface());
        self.popups.retain(|p| p.surface != surface && p.surface.alive());
        // Popups left without their parent are dismissed.
        for k in (0..self.popups.len()).rev() {
            if !self.popups[k].dismissed && self.owner_of(self.popups[k].surface.wl_surface()).is_none() {
                self.popups[k].surface.send_popup_done();
                self.popups[k].dismissed = true;
            }
        }
        if let Some(i) = owner {
            self.toplevels[i].paced.part_changed();
        }
        self.refocus();
        self.schedule();
    }

    fn fullscreen_request(&mut self, surface: ToplevelSurface, _output: Option<WlOutput>) {
        self.ask_fullscreen(surface, true);
    }

    fn unfullscreen_request(&mut self, surface: ToplevelSurface) {
        self.ask_fullscreen(surface, false);
    }

    /// A drag on the app's own title bar: the launcher lifts the window as a carry. Resize
    /// requests are left to the default (ignored): the pane decides the size.
    fn move_request(&mut self, surface: ToplevelSurface, _seat: WlSeat, _serial: Serial) {
        if let Some(i) = self.toplevel_index_for(surface.wl_surface()) {
            self.request_move(i);
        }
    }

    /// A right-click on the app's own title bar: the launcher opens the rim tab's menu.
    fn show_window_menu(&mut self, surface: ToplevelSurface, _seat: WlSeat, _serial: Serial, _location: Point<i32, Logical>) {
        if let Some(i) = self.toplevel_index_for(surface.wl_surface()) {
            let t = &self.toplevels[i];
            if t.announced {
                let id = t.id;
                self.events.window_menu_request(id);
            }
        }
    }

    fn toplevel_destroyed(&mut self, surface: ToplevelSurface) {
        if let Some(i) = self.toplevel_index_for(surface.wl_surface()) {
            self.remove_toplevel_at(i);
        }
    }

    fn title_changed(&mut self, surface: ToplevelSurface) {
        if let Some(i) = self.toplevel_index_for(surface.wl_surface()) {
            self.rename_at(i);
        }
    }

    fn app_id_changed(&mut self, surface: ToplevelSurface) {
        if let Some(i) = self.toplevel_index_for(surface.wl_surface()) {
            self.rename_at(i);
        }
    }
}

impl XdgDecorationHandler for State {
    fn new_decoration(&mut self, toplevel: ToplevelSurface) {
        toplevel.with_pending_state(|s| s.decoration_mode = Some(DecorationMode::ServerSide));
    }

    fn request_mode(&mut self, toplevel: ToplevelSurface, _mode: DecorationMode) {
        toplevel.with_pending_state(|s| s.decoration_mode = Some(DecorationMode::ServerSide));
        if toplevel.is_initial_configure_sent() {
            toplevel.send_pending_configure();
        }
    }

    fn unset_mode(&mut self, toplevel: ToplevelSurface) {
        self.request_mode(toplevel, DecorationMode::ServerSide);
    }
}

impl FractionalScaleHandler for State {
    /// A surface asked for its fractional scale: its toplevel's, else the output's.
    fn new_fractional_scale(&mut self, surface: WlSurface) {
        let scale = self.owner_of(&surface).map(|i| self.toplevels[i].scale).unwrap_or(self.output_scale);
        with_states(&surface, |states| with_fractional_scale(states, |f| f.set_preferred_scale(scale)));
    }
}

impl XdgToplevelIconHandler for State {
    /// The icon is double-buffered with the surface: it is read at that surface's next commit.
    fn set_icon(&mut self, _toplevel: xdg_toplevel::XdgToplevel, wl_surface: WlSurface) {
        if let Some(i) = self.toplevel_index_for(&wl_surface) {
            self.toplevels[i].icon_asked = true;
        }
    }
}

impl WlrLayerShellHandler for State {
    fn shell_state(&mut self) -> &mut WlrLayerShellState {
        &mut self.layer_shell_state
    }

    /// Only the overlay and top layers are taken. A surface on the background or bottom layer
    /// (a wallpaper, a panel, a dock) is refused with `closed`, which is the protocol's way of
    /// saying the surface will not be shown: the client exits or logs, and no protocol error
    /// ends the connection of an app that merely asked for the wrong layer.
    fn new_layer_surface(&mut self, surface: LayerSurface, _output: Option<WlOutput>, layer: WlrLayer, namespace: String) {
        let kind = match layer {
            WlrLayer::Background => crate::layer::LayerKind::Background,
            WlrLayer::Bottom => crate::layer::LayerKind::Bottom,
            WlrLayer::Top => crate::layer::LayerKind::Top,
            WlrLayer::Overlay => crate::layer::LayerKind::Overlay,
        };
        if !crate::layer::admitted(kind) {
            lwarn!("layer surface {namespace:?} on the {kind:?} layer refused: the launcher is the shell");
            surface.send_close();
            return;
        }
        self.add_toplevel(Shell::Layer(surface, capped(namespace)));
    }

    fn layer_destroyed(&mut self, surface: LayerSurface) {
        if let Some(i) = self.toplevel_index_for(surface.wl_surface()) {
            self.remove_toplevel_at(i);
        }
    }
}

impl OutputHandler for State {}

impl SeatHandler for State {
    type KeyboardFocus = KeyboardFocus;
    type PointerFocus = WlSurface;
    type TouchFocus = WlSurface;

    fn seat_state(&mut self) -> &mut SeatState<State> {
        &mut self.seat_state
    }

    fn focus_changed(&mut self, seat: &Seat<State>, focused: Option<&KeyboardFocus>) {
        self.focus_data_device(seat, focused);
        self.text_input_focus(focused.and_then(|f| f.wl_surface().map(|s| s.into_owned())));
    }

    /// The app under the pointer set how its pointer looks: the view of the window it is over
    /// shows Android's matching icon.
    fn cursor_image(&mut self, _seat: &Seat<State>, image: CursorImageStatus) {
        let Some(id) = self.pointer_window else { return };
        if self.toplevel_index(id).is_none() {
            return;
        }
        let asked = match &image {
            CursorImageStatus::Hidden => crate::cursor::Asked::Hidden,
            CursorImageStatus::Surface(_) => crate::cursor::Asked::Drawn,
            CursorImageStatus::Named(icon) => crate::cursor::Asked::Named(icon.name()),
        };
        let icon = crate::cursor::android_icon(asked);
        if self.pointer_told.news(id, icon) {
            linfo!("pointer: window {id} shows icon {icon}");
            self.events.pointer_icon(id, icon);
        }
    }
}

impl TabletSeatHandler for State {}

impl SelectionHandler for State {
    type SelectionUserData = ClipSource;

    fn new_selection(&mut self, ty: SelectionTarget, source: Option<SelectionSource>, _seat: Seat<State>) {
        match ty {
            SelectionTarget::Clipboard => self.wayland_selection_set(source.map(|s| s.mime_types())),
            SelectionTarget::Primary => self.wayland_primary_set(source.map(|s| s.mime_types())),
        }
    }

    fn send_selection(&mut self, ty: SelectionTarget, mime_type: String, fd: OwnedFd, _seat: Seat<State>, source: &ClipSource) {
        match ty {
            SelectionTarget::Clipboard => self.serve_selection(*source, mime_type, fd),
            SelectionTarget::Primary => self.serve_primary(*source, mime_type, fd),
        }
    }
}

impl PrimarySelectionHandler for State {
    fn primary_selection_state(&self) -> &PrimarySelectionState {
        &self.primary_selection_state
    }
}

impl DataDeviceHandler for State {
    fn data_device_state(&self) -> &DataDeviceState {
        &self.data_device_state
    }
}

impl ClientDndGrabHandler for State {}
impl ServerDndGrabHandler for State {}

delegate_compositor!(State);
delegate_shm!(State);
delegate_xdg_shell!(State);
delegate_xdg_decoration!(State);
delegate_output!(State);
delegate_seat!(State);
delegate_data_device!(State);
delegate_primary_selection!(State);
delegate_cursor_shape!(State);
delegate_fractional_scale!(State);
delegate_viewporter!(State);
delegate_dmabuf!(State);
delegate_xdg_activation!(State);
delegate_idle_inhibit!(State);
delegate_presentation!(State);
delegate_xdg_toplevel_icon!(State);
delegate_layer_shell!(State);
