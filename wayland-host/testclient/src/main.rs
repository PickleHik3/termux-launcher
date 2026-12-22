//! A tiny wl_shm client for the Wayland host spike.
//!
//! Opens one xdg_toplevel titled from argv[1] and draws, in premultiplied ARGB8888: a fully
//! transparent left half, an opaque gradient on the right half, a 50 % translucent band across
//! the middle and an opaque white bar that moves one step per frame callback. It prints the
//! frame rate once a second so pacing is visible from the shell.
//!
//! `--globals` lists the globals the compositor offers and exits. `--cursor NAME` asks, through
//! wp_cursor_shape_v1, for the named cursor (text, pointer, ew-resize, wait, hidden...) each time
//! the pointer enters the window.
//!
//! `--tree` opens a window made of several surfaces instead, a menu among them (`tree`).
//!
//! With TL_LENT=1 it draws into buffers the compositor lends (`tl_buffer_pool_v1`, XBGR8888)
//! instead: a red left half, a blue right half and the white bar, so swapped channels show.

mod tree;

use std::os::fd::{AsFd, OwnedFd};
use std::time::Instant;

use wayland_client::globals::{registry_queue_init, GlobalListContents};
use wayland_client::protocol::{wl_buffer, wl_callback, wl_compositor, wl_pointer, wl_registry, wl_seat, wl_shm, wl_shm_pool, wl_surface};
use wayland_protocols::wp::cursor_shape::v1::client::{wp_cursor_shape_device_v1, wp_cursor_shape_manager_v1};
use wayland_client::{delegate_noop, Connection, Dispatch, QueueHandle};
use wayland_protocols::xdg::decoration::zv1::client::{zxdg_decoration_manager_v1, zxdg_toplevel_decoration_v1};
use wayland_protocols::xdg::shell::client::{xdg_surface, xdg_toplevel, xdg_wm_base};

const BUFFERS: usize = 3;

#[allow(clippy::all, non_upper_case_globals, non_camel_case_types, unused_imports, dead_code)]
pub mod tlpool {
    use wayland_client;
    use wayland_client::protocol::*;
    pub mod __interfaces {
        use wayland_client::backend as wayland_backend;
        use wayland_client::protocol::__interfaces::*;
        wayland_scanner::generate_interfaces!("../protocols/tl-buffer-pool-v1.xml");
    }
    use self::__interfaces::*;
    wayland_scanner::generate_client_code!("../protocols/tl-buffer-pool-v1.xml");
}
use tlpool::{tl_buffer_pool_v1, tl_pool_buffer_v1};
use wayland_protocols::wp::linux_dmabuf::zv1::client::{zwp_linux_buffer_params_v1, zwp_linux_dmabuf_v1};

const DRM_XBGR8888: u32 = u32::from_le_bytes(*b"XB24");
const BAR_WIDTH: i32 = 24;
const BAR_STEP: i32 = 6;

struct Pool {
    _fds: Vec<OwnedFd>,
    /// Each buffer's mapping and length.
    maps: Vec<(*mut u8, usize)>,
    /// Bytes per row.
    stride: i32,
    pool: Option<wl_shm_pool::WlShmPool>,
    lent: Vec<tl_pool_buffer_v1::TlPoolBufferV1>,
    buffers: Vec<wl_buffer::WlBuffer>,
    busy: [bool; BUFFERS],
    width: i32,
    height: i32,
}

impl Drop for Pool {
    fn drop(&mut self) {
        for b in &self.buffers {
            b.destroy();
        }
        for l in &self.lent {
            l.destroy();
        }
        if let Some(p) = &self.pool {
            p.destroy();
        }
        let mut unmapped = std::collections::HashSet::new();
        for &(map, len) in &self.maps {
            if unmapped.insert(map as usize) {
                unsafe {
                    let _ = rustix::mm::munmap(map as *mut _, len);
                }
            }
        }
    }
}

struct App {
    compositor: wl_compositor::WlCompositor,
    shm: wl_shm::WlShm,
    surface: wl_surface::WlSurface,
    xdg_surface: xdg_surface::XdgSurface,
    configured: bool,
    pending_size: (i32, i32),
    pool: Option<Pool>,
    lender: Option<(tl_buffer_pool_v1::TlBufferPoolV1, zwp_linux_dmabuf_v1::ZwpLinuxDmabufV1)>,
    /// Answers to `allocate`: (fd, stride, size), None for failed.
    answers: Vec<Option<(OwnedFd, u32, u32)>>,
    frame: u32,
    waiting_frame: bool,
    want_draw: bool,
    resize_to: Option<(i32, i32)>,
    running: bool,
    fps_frames: u32,
    fps_since: Instant,
    cursor: Option<Cursor>,
}

fn shm_fd(size: usize) -> std::io::Result<OwnedFd> {
    let fd = match rustix::fs::memfd_create("tlwayland-testclient", rustix::fs::MemfdFlags::CLOEXEC) {
        Ok(fd) => fd,
        Err(_) => {
            // Fall back to an unlinked file in the runtime dir.
            let dir = std::env::var("XDG_RUNTIME_DIR").unwrap_or_else(|_| ".".into());
            let path = format!("{dir}/tlwayland-testclient-{}", std::process::id());
            let file = std::fs::OpenOptions::new().read(true).write(true).create(true).truncate(true).open(&path)?;
            let _ = std::fs::remove_file(&path);
            OwnedFd::from(file)
        }
    };
    rustix::fs::ftruncate(&fd, size as u64)?;
    Ok(fd)
}

impl App {
    /// Lent buffers: asks for BUFFERS, waits for the answers, maps them and wraps each in a
    /// wl_buffer. False when the compositor lent none (the shm pool is used).
    fn make_lent_pool(&mut self, conn: &Connection, queue: &mut wayland_client::EventQueue<App>, width: i32, height: i32) -> bool {
        let Some((lender, dmabuf)) = self.lender.clone() else { return false };
        let qh = queue.handle();
        let min_stride = width * 4;
        self.answers.clear();
        let lent: Vec<_> = (0..BUFFERS).map(|_| lender.allocate(width as u32, height as u32, DRM_XBGR8888, min_stride as u32, &qh, ())).collect();
        let _ = conn.flush();
        while self.answers.len() < BUFFERS {
            if queue.blocking_dispatch(self).is_err() {
                return false;
            }
        }
        let answers: Vec<_> = self.answers.drain(..).collect();
        if answers.iter().any(|a| a.is_none()) {
            eprintln!("the compositor lent no buffer; drawing into shared memory");
            lent.iter().for_each(|l| l.destroy());
            return false;
        }
        let stride = answers[0].as_ref().map_or(min_stride, |a| a.1 as i32);
        let mut fds = Vec::new();
        let mut maps = Vec::new();
        let mut buffers = Vec::new();
        for (i, a) in answers.into_iter().enumerate() {
            let (fd, got_stride, size) = a.expect("checked");
            assert_eq!(got_stride as i32, stride, "stride");
            let map = unsafe {
                rustix::mm::mmap(std::ptr::null_mut(), size as usize, rustix::mm::ProtFlags::READ | rustix::mm::ProtFlags::WRITE, rustix::mm::MapFlags::SHARED, &fd, 0)
                    .expect("mmap lent")
            } as *mut u8;
            let params = dmabuf.create_params(&qh, ());
            params.add(fd.as_fd(), 0, 0, stride as u32, 0, 0);
            buffers.push(params.create_immed(width, height, DRM_XBGR8888, zwp_linux_buffer_params_v1::Flags::empty(), &qh, i));
            params.destroy();
            maps.push((map, size as usize));
            fds.push(fd);
        }
        println!("lent {BUFFERS} buffers of {width}x{height}, stride {stride}");
        self.pool = Some(Pool { _fds: fds, maps, stride, pool: None, lent, buffers, busy: [false; BUFFERS], width, height });
        true
    }

    fn make_pool(&mut self, qh: &QueueHandle<App>, width: i32, height: i32) {
        self.pool = None;
        let frame_len = (width * height * 4) as usize;
        let len = frame_len * BUFFERS;
        let fd = shm_fd(len).expect("shm file");
        let map = unsafe {
            rustix::mm::mmap(
                std::ptr::null_mut(),
                len,
                rustix::mm::ProtFlags::READ | rustix::mm::ProtFlags::WRITE,
                rustix::mm::MapFlags::SHARED,
                &fd,
                0,
            )
            .expect("mmap")
        } as *mut u8;
        let pool = self.shm.create_pool(fd.as_fd(), len as i32, qh, ());
        let buffers = (0..BUFFERS)
            .map(|i| {
                pool.create_buffer((i * frame_len) as i32, width, height, width * 4, wl_shm::Format::Argb8888, qh, i)
            })
            .collect();
        let maps = (0..BUFFERS).map(|i| (unsafe { map.add(i * frame_len) }, len)).collect();
        self.pool = Some(Pool { _fds: vec![fd], maps, stride: width * 4, pool: Some(pool), lent: Vec::new(), buffers, busy: [false; BUFFERS], width, height });
    }

    fn draw(&mut self, qh: &QueueHandle<App>) {
        let Some(pool) = self.pool.as_mut() else { return };
        let Some(index) = pool.busy.iter().position(|b| !b) else {
            // Both buffers are with the compositor: draw again on the next release.
            self.want_draw = true;
            return;
        };
        self.want_draw = false;
        let (w, h) = (pool.width, pool.height);
        let pitch = (pool.stride / 4) as usize;
        let lent = pool.pool.is_none();
        let pixels = unsafe { std::slice::from_raw_parts_mut(pool.maps[index].0 as *mut u32, pitch * h as usize) };
        let bar_x = (self.frame as i32 * BAR_STEP) % w.max(1);
        let (band_top, band_bottom) = (h * 2 / 5, h * 3 / 5);
        for y in 0..h {
            let row = &mut pixels[y as usize * pitch..y as usize * pitch + w as usize];
            if lent {
                // XBGR8888: red is the low byte. Red left, blue right, the white bar.
                for (x, px) in row.iter_mut().enumerate() {
                    let x = x as i32;
                    *px = if x >= bar_x && x < bar_x + BAR_WIDTH { 0xFFFF_FFFF } else if x < w / 2 { 0xFF00_00FF } else { 0xFFFF_0000 };
                }
                continue;
            }
            let in_band = y >= band_top && y < band_bottom;
            for (x, px) in row.iter_mut().enumerate() {
                let x = x as i32;
                let r = (255 * x / w.max(1)) as u32;
                let g = (255 * y / h.max(1)) as u32;
                let b = 160u32;
                *px = if x >= bar_x && x < bar_x + BAR_WIDTH {
                    0xFFFF_FFFF
                } else if in_band {
                    // 50 % alpha, premultiplied.
                    (128 << 24) | ((r * 128 / 255) << 16) | ((g * 128 / 255) << 8) | (b * 128 / 255)
                } else if x >= w / 2 {
                    (255 << 24) | (r << 16) | (g << 8) | b
                } else {
                    0
                };
            }
        }
        pool.busy[index] = true;
        self.surface.attach(Some(&pool.buffers[index]), 0, 0);
        self.surface.damage_buffer(0, 0, w, h);
        self.surface.frame(qh, ());
        self.surface.commit();
        self.waiting_frame = true;
        self.frame = self.frame.wrapping_add(1);

        self.fps_frames += 1;
        let elapsed = self.fps_since.elapsed();
        if elapsed.as_secs_f32() >= 1.0 {
            println!("{:.1} frames/s at {}x{}", self.fps_frames as f32 / elapsed.as_secs_f32(), w, h);
            self.fps_frames = 0;
            self.fps_since = Instant::now();
        }
    }
}

impl Dispatch<wl_registry::WlRegistry, GlobalListContents> for App {
    fn event(_: &mut Self, _: &wl_registry::WlRegistry, _: wl_registry::Event, _: &GlobalListContents, _: &Connection, _: &QueueHandle<Self>) {}
}

impl Dispatch<wl_buffer::WlBuffer, usize> for App {
    fn event(app: &mut Self, _: &wl_buffer::WlBuffer, event: wl_buffer::Event, index: &usize, _: &Connection, qh: &QueueHandle<Self>) {
        if let wl_buffer::Event::Release = event {
            if let Some(pool) = app.pool.as_mut() {
                pool.busy[*index] = false;
            }
            if app.want_draw {
                app.draw(qh);
            }
        }
    }
}

impl Dispatch<wl_callback::WlCallback, ()> for App {
    fn event(app: &mut Self, _: &wl_callback::WlCallback, event: wl_callback::Event, _: &(), _: &Connection, qh: &QueueHandle<Self>) {
        if let wl_callback::Event::Done { .. } = event {
            app.waiting_frame = false;
            app.draw(qh);
        }
    }
}

impl Dispatch<xdg_wm_base::XdgWmBase, ()> for App {
    fn event(_: &mut Self, base: &xdg_wm_base::XdgWmBase, event: xdg_wm_base::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let xdg_wm_base::Event::Ping { serial } = event {
            base.pong(serial);
        }
    }
}

impl Dispatch<xdg_surface::XdgSurface, ()> for App {
    fn event(app: &mut Self, s: &xdg_surface::XdgSurface, event: xdg_surface::Event, _: &(), _: &Connection, qh: &QueueHandle<Self>) {
        if let xdg_surface::Event::Configure { serial } = event {
            s.ack_configure(serial);
            app.configured = true;
            let (w, h) = app.pending_size;
            let (w, h) = (if w > 0 { w } else { 480 }, if h > 0 { h } else { 320 });
            let resize = app.pool.as_ref().map(|p| (p.width, p.height)) != Some((w, h));
            if resize && app.lender.is_some() {
                // Lent buffers need a round trip: made in the main loop.
                app.pool = None;
                app.resize_to = Some((w, h));
                return;
            }
            if resize {
                app.make_pool(qh, w, h);
            }
            if resize || !app.waiting_frame {
                app.draw(qh);
            }
        }
    }
}

impl Dispatch<xdg_toplevel::XdgToplevel, ()> for App {
    fn event(app: &mut Self, _: &xdg_toplevel::XdgToplevel, event: xdg_toplevel::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        match event {
            xdg_toplevel::Event::Configure { width, height, .. } => app.pending_size = (width, height),
            xdg_toplevel::Event::Close => app.running = false,
            _ => {}
        }
    }
}

/// The cursor `--cursor` asks for, and the device it asks through.
struct Cursor {
    device: wp_cursor_shape_device_v1::WpCursorShapeDeviceV1,
    shape: Option<wp_cursor_shape_device_v1::Shape>,
    name: String,
}

impl Dispatch<wl_pointer::WlPointer, ()> for App {
    fn event(app: &mut Self, pointer: &wl_pointer::WlPointer, event: wl_pointer::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let (wl_pointer::Event::Enter { serial, .. }, Some(c)) = (event, app.cursor.as_ref()) {
            match c.shape {
                Some(shape) => c.device.set_shape(serial, shape),
                None => pointer.set_cursor(serial, None, 0, 0),
            }
            println!("cursor: asked for {} on enter", c.name);
        }
    }
}

fn shape_named(name: &str) -> Option<wp_cursor_shape_device_v1::Shape> {
    use wp_cursor_shape_device_v1::Shape;
    Some(match name {
        "text" => Shape::Text,
        "pointer" => Shape::Pointer,
        "ew-resize" => Shape::EwResize,
        "ns-resize" => Shape::NsResize,
        "wait" => Shape::Wait,
        "crosshair" => Shape::Crosshair,
        "grab" => Shape::Grab,
        "hidden" => return None,
        _ => Shape::Default,
    })
}

delegate_noop!(App: ignore wl_seat::WlSeat);
delegate_noop!(App: ignore wp_cursor_shape_manager_v1::WpCursorShapeManagerV1);
delegate_noop!(App: ignore wp_cursor_shape_device_v1::WpCursorShapeDeviceV1);
delegate_noop!(App: ignore wl_compositor::WlCompositor);
delegate_noop!(App: ignore wl_surface::WlSurface);
delegate_noop!(App: ignore wl_shm::WlShm);
delegate_noop!(App: ignore wl_shm_pool::WlShmPool);
delegate_noop!(App: ignore tl_buffer_pool_v1::TlBufferPoolV1);
delegate_noop!(App: ignore zwp_linux_dmabuf_v1::ZwpLinuxDmabufV1);
delegate_noop!(App: ignore zwp_linux_buffer_params_v1::ZwpLinuxBufferParamsV1);

impl Dispatch<tl_pool_buffer_v1::TlPoolBufferV1, ()> for App {
    fn event(app: &mut Self, _: &tl_pool_buffer_v1::TlPoolBufferV1, event: tl_pool_buffer_v1::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        match event {
            tl_pool_buffer_v1::Event::Ready { fd, stride, size, .. } => app.answers.push(Some((fd, stride, size))),
            tl_pool_buffer_v1::Event::Failed => app.answers.push(None),
        }
    }
}
delegate_noop!(App: ignore zxdg_decoration_manager_v1::ZxdgDecorationManagerV1);
delegate_noop!(App: ignore zxdg_toplevel_decoration_v1::ZxdgToplevelDecorationV1);

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let flag = |f: &str| args.iter().position(|a| a == f);
    let cursor_name = flag("--cursor").and_then(|i| args.get(i + 1).cloned());
    let title = args
        .iter()
        .enumerate()
        .find(|(i, a)| !a.starts_with("--") && !["--cursor", "--tree"].iter().any(|f| flag(f).is_some_and(|c| *i == c + 1)))
        .map(|(_, a)| a.clone())
        .unwrap_or_else(|| "tlwayland test".into());
    let conn = Connection::connect_to_env().expect("connect: set XDG_RUNTIME_DIR and WAYLAND_DISPLAY");
    let (globals, mut queue) = registry_queue_init::<App>(&conn).expect("registry");
    let qh = queue.handle();
    if flag("--globals").is_some() {
        for g in globals.contents().clone_list() {
            println!("{} v{}", g.interface, g.version);
        }
        return;
    }
    if let Some(i) = flag("--tree") {
        let only = args.get(i + 1).filter(|a| ["caret", "menu", "panel"].contains(&a.as_str())).cloned();
        tree::run(&conn, &globals, title, only);
        return;
    }
    let cursor = cursor_name.map(|name| {
        let seat: wl_seat::WlSeat = globals.bind(&qh, 1..=7, ()).expect("wl_seat");
        let manager: wp_cursor_shape_manager_v1::WpCursorShapeManagerV1 =
            globals.bind(&qh, 1..=1, ()).expect("wp_cursor_shape_manager_v1");
        let pointer = seat.get_pointer(&qh, ());
        let device = manager.get_pointer(&pointer, &qh, ());
        Cursor { device, shape: shape_named(&name), name }
    });

    let compositor: wl_compositor::WlCompositor = globals.bind(&qh, 1..=6, ()).expect("wl_compositor");
    let shm: wl_shm::WlShm = globals.bind(&qh, 1..=1, ()).expect("wl_shm");
    let wm_base: xdg_wm_base::XdgWmBase = globals.bind(&qh, 1..=6, ()).expect("xdg_wm_base");
    let decorations: Option<zxdg_decoration_manager_v1::ZxdgDecorationManagerV1> = globals.bind(&qh, 1..=1, ()).ok();

    let surface = compositor.create_surface(&qh, ());
    let xdg_surface = wm_base.get_xdg_surface(&surface, &qh, ());
    let toplevel = xdg_surface.get_toplevel(&qh, ());
    toplevel.set_title(title.clone());
    toplevel.set_app_id("tlwayland-testclient".into());
    if let Some(d) = decorations.as_ref() {
        let deco = d.get_toplevel_decoration(&toplevel, &qh, ());
        deco.set_mode(zxdg_toplevel_decoration_v1::Mode::ServerSide);
    }
    surface.commit();

    let mut app = App {
        compositor,
        shm,
        surface,
        xdg_surface,
        configured: false,
        pending_size: (0, 0),
        pool: None,
        lender: None,
        answers: Vec::new(),
        frame: 0,
        waiting_frame: false,
        want_draw: false,
        resize_to: None,
        running: true,
        fps_frames: 0,
        fps_since: Instant::now(),
        cursor,
    };
    if std::env::var("TL_LENT").is_ok_and(|v| v == "1") {
        let lender: Option<tl_buffer_pool_v1::TlBufferPoolV1> = globals.bind(&qh, 1..=1, ()).ok();
        let dmabuf: Option<zwp_linux_dmabuf_v1::ZwpLinuxDmabufV1> = globals.bind(&qh, 3..=3, ()).ok();
        match (lender, dmabuf) {
            (Some(l), Some(d)) => app.lender = Some((l, d)),
            _ => eprintln!("the compositor lends no buffers"),
        }
    }
    println!("{title}: connected");
    while app.running {
        if let Some((w, h)) = app.resize_to.take() {
            if !app.make_lent_pool(&conn, &mut queue, w, h) {
                app.lender = None;
                app.make_pool(&qh, w, h);
            }
            app.draw(&qh);
        }
        if let Err(e) = queue.blocking_dispatch(&mut app) {
            eprintln!("dispatch: {e}");
            break;
        }
    }
    let _ = (&app.compositor, &app.xdg_surface, app.configured);
    toplevel.destroy();
}
