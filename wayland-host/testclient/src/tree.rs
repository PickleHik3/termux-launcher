//! `--tree`: a window whose view is several surfaces, each frame changing a little of it.
//! `--tree caret` and `--tree menu` change that one thing alone; `--tree alone` is the window with
//! its caret and nothing over it.
//!
//! A still window with a blinking caret, a half-transparent subsurface that moves now and then,
//! and a menu (an xdg_popup) whose rows light up in turn and which closes and opens elsewhere.
//! Every commit damages only what it changed, so the host's `copy ... kind=tree` log line says
//! what a small change costs, and a pixel left stale on the screen is a host bug.

use std::os::fd::AsFd;

use wayland_client::globals::GlobalList;
use wayland_client::protocol::{wl_buffer, wl_callback, wl_compositor, wl_region, wl_registry, wl_shm, wl_shm_pool, wl_subcompositor, wl_subsurface, wl_surface};
use wayland_client::{delegate_noop, globals::GlobalListContents, Connection, Dispatch, EventQueue, QueueHandle};
use wayland_protocols::xdg::shell::client::{xdg_popup, xdg_positioner, xdg_surface, xdg_toplevel, xdg_wm_base};

const COPIES: usize = 3;
const MENU: (i32, i32) = (320, 440);
const ROW: i32 = 44;
const PANEL: (i32, i32) = (260, 180);
const CARET: (i32, i32, i32, i32) = (40, 60, 4, 44);
/// Frames between two blinks, two moves of the panel, and the menu's closing and opening.
const CARET_EVERY: u32 = 30;
const PANEL_EVERY: u32 = 40;
const MENU_EVERY: u32 = 150;

type Rect = (i32, i32, i32, i32);

/// A surface's shm buffers: each redrawn whole, committed with the damage alone.
struct Sheet {
    surface: wl_surface::WlSurface,
    size: (i32, i32),
    pixels: *mut u32,
    buffers: Vec<wl_buffer::WlBuffer>,
    turn: usize,
}

impl Sheet {
    fn new(t: &Tree, qh: &QueueHandle<Tree>, surface: wl_surface::WlSurface, size: (i32, i32)) -> Sheet {
        let bytes = (size.0 * size.1 * 4) as usize;
        let fd = super::shm_fd(bytes * COPIES).expect("shm file");
        let flags = rustix::mm::ProtFlags::READ | rustix::mm::ProtFlags::WRITE;
        // SAFETY: a fresh mapping of a file of this length, kept until the client exits.
        let pixels = unsafe { rustix::mm::mmap(std::ptr::null_mut(), bytes * COPIES, flags, rustix::mm::MapFlags::SHARED, &fd, 0) }.expect("mmap") as *mut u32;
        let pool = t.shm.create_pool(fd.as_fd(), (bytes * COPIES) as i32, qh, ());
        let buffers = (0..COPIES).map(|i| pool.create_buffer((i * bytes) as i32, size.0, size.1, size.0 * 4, wl_shm::Format::Argb8888, qh, ())).collect();
        pool.destroy();
        Sheet { surface, size, pixels, buffers, turn: 0 }
    }

    /// Draws every pixel with `colour` and commits `damage` of it.
    fn show(&mut self, damage: &[Rect], colour: impl Fn(i32, i32) -> u32) {
        let (w, h) = self.size;
        self.turn = (self.turn + 1) % COPIES;
        // SAFETY: the mapping holds COPIES frames of w x h pixels.
        let frame = unsafe { std::slice::from_raw_parts_mut(self.pixels.add(self.turn * (w * h) as usize), (w * h) as usize) };
        for (i, p) in frame.iter_mut().enumerate() {
            *p = colour(i as i32 % w, i as i32 / w);
        }
        self.surface.attach(Some(&self.buffers[self.turn]), 0, 0);
        for d in damage {
            self.surface.damage_buffer(d.0, d.1, d.2, d.3);
        }
        self.surface.commit();
    }
}

struct Menu {
    popup: xdg_popup::XdgPopup,
    shell: xdg_surface::XdgSurface,
    surface: wl_surface::WlSurface,
    sheet: Option<Sheet>,
    lit: i32,
}

pub struct Tree {
    compositor: wl_compositor::WlCompositor,
    shm: wl_shm::WlShm,
    base: xdg_wm_base::XdgWmBase,
    surface: wl_surface::WlSurface,
    shell: xdg_surface::XdgSurface,
    asked: (i32, i32),
    window: Option<Sheet>,
    panel: Panel,
    menu: Option<Menu>,
    frame: u32,
    /// The one thing that changes; None for everything.
    only: Option<String>,
    running: bool,
}

/// The panel: its place among the window's surfaces, and its pixels once drawn.
struct Panel {
    surface: wl_surface::WlSurface,
    place: wl_subsurface::WlSubsurface,
    sheet: Option<Sheet>,
}

fn backdrop(x: i32, y: i32) -> u32 {
    0xFF00_0000 | (((x / 2) & 0xFF) as u32) << 16 | (((y / 3) & 0xFF) as u32) << 8 | 0x60
}

fn inside(r: Rect, x: i32, y: i32) -> bool {
    x >= r.0 && y >= r.1 && x < r.0 + r.2 && y < r.1 + r.3
}

impl Tree {
    fn caret(&mut self, qh: &QueueHandle<Tree>, damage: &[Rect]) {
        let on = self.frame / CARET_EVERY % 2 == 0;
        let Some(window) = self.window.as_mut() else { return };
        window.surface.frame(qh, ());
        window.show(damage, |x, y| if on && inside(CARET, x, y) { 0xFFFF_FFFF } else { backdrop(x, y) });
    }

    /// Somewhere inside the window, so the view keeps its size.
    fn place_panel(&self) {
        let Some((w, h)) = self.window.as_ref().map(|s| s.size) else { return };
        let k = (self.frame / PANEL_EVERY % 5) as i32;
        self.panel.place.set_position((w - PANEL.0).max(0) * k / 4, (h - PANEL.1).max(0) * (4 - k) / 4);
    }

    fn open_menu(&mut self, qh: &QueueHandle<Tree>) {
        let surface = self.compositor.create_surface(qh, ());
        let shell = self.base.get_xdg_surface(&surface, qh, ());
        let place = self.base.create_positioner(qh, ());
        place.set_size(MENU.0, MENU.1);
        let step = (self.frame / MENU_EVERY % 4) as i32 * 60;
        place.set_anchor_rect(120 + step, 160 + step, 1, 1);
        place.set_anchor(xdg_positioner::Anchor::BottomRight);
        place.set_gravity(xdg_positioner::Gravity::BottomRight);
        let popup = shell.get_popup(Some(&self.shell), &place, qh, ());
        place.destroy();
        surface.commit();
        self.menu = Some(Menu { popup, shell, surface, sheet: None, lit: 0 });
    }

    fn close_menu(&mut self) {
        let Some(m) = self.menu.take() else { return };
        m.popup.destroy();
        m.shell.destroy();
        m.surface.destroy();
    }

    fn draw_menu(&mut self, damage: &[Rect]) {
        let Some(Menu { sheet: Some(sheet), lit, .. }) = self.menu.as_mut() else { return };
        let row = (0, *lit * ROW, MENU.0, ROW);
        sheet.show(damage, |x, y| if inside(row, x, y) { 0xFF30_70F0 } else { 0xE0E0_E0E0 - (((y / ROW) as u32 * 6) * 0x0001_0101) });
    }

    fn alone(&self) -> bool {
        self.only.as_deref() == Some("alone")
    }

    fn changes(&self, what: &str) -> bool {
        self.only.as_ref().map_or(true, |o| o == what)
    }

    /// One frame callback: a little of one surface changes.
    fn step(&mut self, qh: &QueueHandle<Tree>) {
        self.frame += 1;
        if self.only.is_none() && self.frame % PANEL_EVERY == 0 {
            self.place_panel();
            self.panel.surface.commit();
        }
        // The first one opens once the window has the focus: taking it closes a menu.
        let toggle = if self.only.is_none() { self.frame % MENU_EVERY == 0 } else { self.frame == MENU_EVERY && !self.alone() };
        if toggle {
            if self.menu.is_some() {
                self.close_menu();
            } else {
                self.open_menu(qh);
            }
        } else if let Some(m) = self.menu.as_mut().filter(|m| m.sheet.is_some() && self.only.as_ref().map_or(true, |o| o == "menu")) {
            let was = m.lit;
            m.lit = (m.lit + 1) % (MENU.1 / ROW);
            let now = m.lit;
            self.draw_menu(&[(0, was * ROW, MENU.0, ROW), (0, now * ROW, MENU.0, ROW)]);
        }
        // Most frames the window itself has nothing new: it only asks for the next one.
        if (self.changes("caret") || self.alone()) && self.frame % CARET_EVERY == 0 {
            self.caret(qh, &[CARET]);
        } else {
            self.surface.frame(qh, ());
            self.surface.commit();
        }
        if self.frame % 300 == 0 {
            println!("{} frames", self.frame);
        }
    }

    fn resized(&mut self, qh: &QueueHandle<Tree>) {
        let (w, h) = (if self.asked.0 > 0 { self.asked.0 } else { 700 }, if self.asked.1 > 0 { self.asked.1 } else { 900 });
        let first = self.window.is_none();
        if self.window.as_ref().is_some_and(|s| s.size == (w, h)) {
            return;
        }
        self.window = Some(Sheet::new(self, qh, self.surface.clone(), (w, h)));
        // Opaque, so the launcher may put the window on its own layer.
        let all = self.compositor.create_region(qh, ());
        all.add(0, 0, w, h);
        self.surface.set_opaque_region(Some(&all));
        all.destroy();
        if first && !self.alone() {
            let mut sheet = Sheet::new(self, qh, self.panel.surface.clone(), PANEL);
            self.place_panel();
            sheet.show(&[(0, 0, PANEL.0, PANEL.1)], |x, _| 0x8000_0000 | ((x / 4) as u32) << 8 | 0x40_00_40);
            self.panel.sheet = Some(sheet);
        }
        self.caret(qh, &[(0, 0, w, h)]);
    }
}

pub fn run(conn: &Connection, globals: &GlobalList, title: String, only: Option<String>) {
    let mut queue: EventQueue<Tree> = conn.new_event_queue();
    let qh = queue.handle();
    let compositor: wl_compositor::WlCompositor = globals.bind(&qh, 4..=6, ()).expect("wl_compositor");
    let subs: wl_subcompositor::WlSubcompositor = globals.bind(&qh, 1..=1, ()).expect("wl_subcompositor");
    let base: xdg_wm_base::XdgWmBase = globals.bind(&qh, 1..=6, ()).expect("xdg_wm_base");
    let surface = compositor.create_surface(&qh, ());
    let shell = base.get_xdg_surface(&surface, &qh, ());
    let toplevel = shell.get_toplevel(&qh, ());
    toplevel.set_title(title);
    toplevel.set_app_id("tlwayland-testclient".into());
    let over = compositor.create_surface(&qh, ());
    let place = subs.get_subsurface(&over, &surface, &qh, ());
    place.set_desync();
    surface.commit();
    let mut tree = Tree {
        shm: globals.bind(&qh, 1..=1, ()).expect("wl_shm"),
        compositor,
        base,
        surface,
        shell,
        asked: (0, 0),
        window: None,
        panel: Panel { surface: over, place, sheet: None },
        menu: None,
        frame: 0,
        only,
        running: true,
    };
    while tree.running {
        if let Err(e) = queue.blocking_dispatch(&mut tree) {
            eprintln!("dispatch: {e}");
            break;
        }
    }
    toplevel.destroy();
}

impl Dispatch<wl_callback::WlCallback, ()> for Tree {
    fn event(t: &mut Self, _: &wl_callback::WlCallback, _: wl_callback::Event, _: &(), _: &Connection, qh: &QueueHandle<Self>) {
        t.step(qh);
    }
}

impl Dispatch<xdg_wm_base::XdgWmBase, ()> for Tree {
    fn event(_: &mut Self, base: &xdg_wm_base::XdgWmBase, event: xdg_wm_base::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let xdg_wm_base::Event::Ping { serial } = event {
            base.pong(serial);
        }
    }
}

impl Dispatch<xdg_surface::XdgSurface, ()> for Tree {
    fn event(t: &mut Self, shell: &xdg_surface::XdgSurface, event: xdg_surface::Event, _: &(), _: &Connection, qh: &QueueHandle<Self>) {
        let xdg_surface::Event::Configure { serial } = event else { return };
        shell.ack_configure(serial);
        if *shell == t.shell {
            t.resized(qh);
            return;
        }
        let Some(surface) = t.menu.as_ref().filter(|m| m.shell == *shell && m.sheet.is_none()).map(|m| m.surface.clone()) else { return };
        let sheet = Sheet::new(t, qh, surface, MENU);
        if let Some(m) = t.menu.as_mut() {
            m.sheet = Some(sheet);
        }
        t.draw_menu(&[(0, 0, MENU.0, MENU.1)]);
    }
}

impl Dispatch<xdg_toplevel::XdgToplevel, ()> for Tree {
    fn event(t: &mut Self, _: &xdg_toplevel::XdgToplevel, event: xdg_toplevel::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        match event {
            xdg_toplevel::Event::Configure { width, height, .. } => t.asked = (width, height),
            xdg_toplevel::Event::Close => t.running = false,
            _ => {}
        }
    }
}

impl Dispatch<xdg_popup::XdgPopup, ()> for Tree {
    fn event(t: &mut Self, _: &xdg_popup::XdgPopup, event: xdg_popup::Event, _: &(), _: &Connection, _: &QueueHandle<Self>) {
        if let xdg_popup::Event::PopupDone = event {
            t.close_menu();
        }
    }
}

impl Dispatch<wl_registry::WlRegistry, GlobalListContents> for Tree {
    fn event(_: &mut Self, _: &wl_registry::WlRegistry, _: wl_registry::Event, _: &GlobalListContents, _: &Connection, _: &QueueHandle<Self>) {}
}

delegate_noop!(Tree: ignore wl_buffer::WlBuffer);
delegate_noop!(Tree: ignore wl_compositor::WlCompositor);
delegate_noop!(Tree: ignore wl_region::WlRegion);
delegate_noop!(Tree: ignore wl_shm::WlShm);
delegate_noop!(Tree: ignore wl_shm_pool::WlShmPool);
delegate_noop!(Tree: ignore wl_subcompositor::WlSubcompositor);
delegate_noop!(Tree: ignore wl_subsurface::WlSubsurface);
delegate_noop!(Tree: ignore wl_surface::WlSurface);
delegate_noop!(Tree: ignore xdg_positioner::XdgPositioner);
