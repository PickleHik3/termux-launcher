//! The rules of buffers the compositor lends to a client (`tl_buffer_pool_v1`): which formats it
//! may lend, how much it may lend, and who holds a buffer at each moment (the client that draws
//! into it, which `Loans` knows, or the display that shows it, which `LentHolds` knows).
//!
//! The platform half (allocating, the dma-buf, the layer) is in `android/host_buffers.rs`; what
//! can be decided without a device is here, so it runs in the host's tests.

/// `DRM_FORMAT_XBGR8888` ("XB24"): bytes R, G, B, X in memory.
pub const DRM_XBGR8888: u32 = u32::from_le_bytes(*b"XB24");
/// `DRM_FORMAT_ABGR8888` ("AB24"): bytes R, G, B, A in memory.
pub const DRM_ABGR8888: u32 = u32::from_le_bytes(*b"AB24");

/// `AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM`, the one format lent.
pub const AHB_R8G8B8A8_UNORM: u32 = 1;

/// The `AHARDWAREBUFFER_FORMAT_*` values the NDK documents. Anything else (BGRA is gralloc's 5)
/// is a platform-private format: put on a SurfaceControl it brought SurfaceFlinger, and the whole
/// phone UI with it, down the first time it composed the layer on its GPU path (a screenshot).
pub const PUBLIC_AHB_FORMATS: [u32; 11] = [
    1,    // R8G8B8A8_UNORM
    2,    // R8G8B8X8_UNORM
    3,    // R8G8B8_UNORM
    4,    // R5G6B5_UNORM
    0x16, // R16G16B16A16_FLOAT
    0x2b, // R10G10B10A2_UNORM
    0x21, // BLOB
    0x30, // D16_UNORM
    0x31, // D24_UNORM
    0x32, // D24_UNORM_S8_UINT
    0x35, // S8_UINT
];

/// The hardware buffer format lent for a DRM fourcc, None when the host does not lend that one.
///
/// Only R8G8B8A8, the format the own layers already show and SurfaceFlinger composes everywhere.
/// An XBGR client is lent the same buffer and told opaque. A client that draws BGRA (XR24, AR24)
/// converts on its side; it never gets a buffer of another format.
pub fn lent_format(fourcc: u32) -> Option<u32> {
    let format = match fourcc {
        DRM_XBGR8888 | DRM_ABGR8888 => AHB_R8G8B8A8_UNORM,
        _ => return None,
    };
    // The rule above can only grow by naming a format here, and this keeps a private one out.
    PUBLIC_AHB_FORMATS.contains(&format).then_some(format)
}

/// Who fills a lent buffer: a GPU driver (`allocate`) or the client's own CPU (`allocate_cpu`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Writer {
    Gpu,
    Cpu,
}

/// The `AHARDWAREBUFFER_USAGE_*` bits asked for a buffer of `writer`. Every buffer is shown by
/// the display (`COMPOSER_OVERLAY`, `GPU_SAMPLED_IMAGE`) and CPU-readable, which keeps gralloc's
/// layout linear and lets the host read it when its window is not on a layer. A CPU writer adds
/// `CPU_WRITE_OFTEN`, which makes the dma-buf mappable for writing and linear too; it never
/// draws on the GPU, so `GPU_COLOR_OUTPUT` is left out of its request.
pub fn usage_for(writer: Writer) -> u64 {
    const CPU_READ_RARELY: u64 = 0x2;
    const CPU_WRITE_OFTEN: u64 = 0x30;
    const GPU_SAMPLED_IMAGE: u64 = 0x100;
    const GPU_COLOR_OUTPUT: u64 = 0x200;
    const COMPOSER_OVERLAY: u64 = 0x800;
    let shown = GPU_SAMPLED_IMAGE | COMPOSER_OVERLAY | CPU_READ_RARELY;
    match writer {
        Writer::Gpu => shown | GPU_COLOR_OUTPUT,
        Writer::Cpu => shown | CPU_WRITE_OFTEN,
    }
}

/// The most the buffers lent and the windows' own layer buffers may hold together: the same
/// share of the device's memory as `LinuxLayerBudget.bytesFor` (1/64, within 32 and 128 MiB).
pub fn budget_bytes(total_ram: u64) -> u64 {
    (total_ram / 64).clamp(32 << 20, 128 << 20)
}

/// The size a buffer of `height` rows of `stride` bytes takes.
pub fn buffer_bytes(stride: u32, height: u32) -> u64 {
    u64::from(stride) * u64::from(height)
}

/// Why a loan was refused.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Refused {
    OverBudget,
    /// The id is lent already (a dma-buf inode is unique while the buffer lives).
    Duplicate,
}

#[derive(Debug, Clone, Copy)]
struct Loan {
    id: u64,
    bytes: u64,
}

/// The buffers lent to clients and not given back, and what they weigh against the budget.
#[derive(Debug, Clone)]
pub struct Loans {
    limit: u64,
    loans: Vec<Loan>,
}

impl Loans {
    pub fn new(limit: u64) -> Loans {
        Loans { limit, loans: Vec::new() }
    }

    /// The bytes lent.
    pub fn bytes(&self) -> u64 {
        self.loans.iter().map(|l| l.bytes).sum()
    }

    pub fn count(&self) -> usize {
        self.loans.len()
    }

    pub fn is_lent(&self, id: u64) -> bool {
        self.loans.iter().any(|l| l.id == id)
    }

    /// Whether `bytes` more fit, beside what is lent and the `others` the windows' own layer
    /// buffers hold. Checked before anything is allocated.
    pub fn fits(&self, bytes: u64, others: u64) -> bool {
        self.bytes().saturating_add(others).saturating_add(bytes) <= self.limit
    }

    /// Records buffer `id` of `bytes` as lent. Refused over the budget (`others` as in `fits`).
    pub fn lend(&mut self, id: u64, bytes: u64, others: u64) -> Result<(), Refused> {
        if self.is_lent(id) {
            return Err(Refused::Duplicate);
        }
        if !self.fits(bytes, others) {
            return Err(Refused::OverBudget);
        }
        self.loans.push(Loan { id, bytes });
        Ok(())
    }

    /// The client gave `id` up (or went): true when it was lent.
    pub fn give_back(&mut self, id: u64) -> bool {
        match self.loans.iter().position(|l| l.id == id) {
            Some(k) => {
                self.loans.swap_remove(k);
                true
            }
            None => false,
        }
    }
}

/// The lent buffers one layer's display may still read: the one on screen, and each one it
/// replaced until the fence the display gave for it fires. A buffer goes back to the client only
/// after that, or the client would draw into pixels still being scanned out.
#[derive(Debug)]
pub struct LentHolds<F> {
    shown: Option<u64>,
    /// Every buffer the display may read, with its bytes.
    held: Vec<(u64, u64)>,
    /// Buffers the display let go of, each with the fence it reads until.
    waiting: Vec<(u64, F)>,
}

impl<F> Default for LentHolds<F> {
    fn default() -> Self {
        LentHolds { shown: None, held: Vec::new(), waiting: Vec::new() }
    }
}

impl<F> LentHolds<F> {
    pub fn shown(&self) -> Option<u64> {
        self.shown
    }

    /// Buffer `id` of `bytes` goes on screen. Returns the buffer it replaced, which the display
    /// lets go of with a fence (None when the same one is shown again).
    pub fn present(&mut self, id: u64, bytes: u64) -> Option<u64> {
        let previous = self.shown.replace(id).filter(|&p| p != id);
        if !self.held.iter().any(|&(h, _)| h == id) {
            self.held.push((id, bytes));
        }
        previous
    }

    /// A frame that is not a lent buffer goes on screen. Returns the lent buffer it replaced,
    /// which the display lets go of with a fence.
    pub fn show_other(&mut self) -> Option<u64> {
        self.shown.take()
    }

    /// The display let go of `id`; it is read until `fence` fires.
    pub fn let_go(&mut self, id: u64, fence: F) {
        self.waiting.push((id, fence));
    }

    /// Whether the display may still read `id`.
    pub fn holds(&self, id: u64) -> bool {
        self.held.iter().any(|&(h, _)| h == id)
    }

    /// The bytes of the buffers held.
    pub fn bytes(&self) -> u64 {
        self.held.iter().map(|&(_, b)| b).sum()
    }

    /// Whether a later `reap` has something to do: a fence to wait for, or a held buffer that is
    /// not the one on screen.
    pub fn has_waiting(&self) -> bool {
        !self.waiting.is_empty() || self.held.len() > usize::from(self.shown.is_some())
    }

    /// Lets go of every buffer whose fence has fired (`fired`; a missing fence is the caller's to
    /// call fired) and hands the fence to `closed`. True when a buffer is no longer held. The one
    /// on screen stays held whatever its fence says.
    pub fn reap(&mut self, mut fired: impl FnMut(&F) -> bool, mut closed: impl FnMut(F)) -> bool {
        let before = self.held.len();
        let shown = self.shown;
        let held = &mut self.held;
        let mut k = 0;
        while k < self.waiting.len() {
            if !fired(&self.waiting[k].1) {
                k += 1;
                continue;
            }
            let (id, fence) = self.waiting.remove(k);
            closed(fence);
            if Some(id) != shown {
                held.retain(|&(h, _)| h != id);
            }
        }
        self.held.len() != before
    }

    /// Everything is dropped (the layer goes); each fence is handed to `closed`.
    pub fn clear(&mut self, mut closed: impl FnMut(F)) {
        self.waiting.drain(..).for_each(|(_, f)| closed(f));
        self.held.clear();
        self.shown = None;
    }
}

/// The buffer kinds a window's log has named. A part-lent swapchain alternates lent and own
/// buffers frame by frame, so a line per change would be a line per frame; each kind is named once.
#[derive(Debug)]
pub struct KindsNamed<K>(Vec<K>);

impl<K> Default for KindsNamed<K> {
    fn default() -> Self {
        Self(Vec::new())
    }
}

impl<K: PartialEq> KindsNamed<K> {
    /// True the first time `kind` comes, when the log names it.
    pub fn first(&mut self, kind: K) -> bool {
        if self.0.contains(&kind) {
            return false;
        }
        self.0.push(kind);
        true
    }
}

/// Whether a lent buffer the client declared with row length `stride` at `offset` can be shown
/// as it is: the display reads it with the row length it was lent with (`lent_stride`), from its
/// start, so any other layout would show sheared or shifted.
pub fn shown_as_lent(stride: u32, offset: u32, lent_stride: u32) -> bool {
    stride == lent_stride && offset == 0
}

/// The picture `tl-gl-check` (the Mesa add-on's check program) draws, as shown: red top left,
/// green top right, blue bottom left, white bottom right, the left half `w / 2` wide and the top
/// half `h / 2` tall. A swapped red and blue, an image upside down or mirrored, a sheared one (a
/// row length the GPU and the display disagree on) or noise (a layout the display reads
/// differently) all fail it.
const CHECK_QUADRANTS: [(&str, [u8; 3]); 4] = [
    ("top left", [255, 0, 0]),
    ("top right", [0, 255, 0]),
    ("bottom left", [0, 0, 255]),
    ("bottom right", [255, 255, 255]),
];

/// How far a channel may be from the drawn value (a display path may dither).
const CHECK_TOLERANCE: u8 = 16;

/// The one line the launcher reads for a lent-frames check: `posts=N lent=M pattern=ok|bad:<why>`,
/// or `window=none` when no window has the app id.
pub fn check_line(window: Option<(u64, u64, Result<(), String>)>) -> String {
    match window {
        None => "window=none\n".to_string(),
        Some((posts, lent, verdict)) => {
            let pattern = match verdict {
                Ok(()) => "ok".to_string(),
                // One line, one word per field: the reader splits on spaces.
                Err(e) => format!("bad:{}", e.split_whitespace().collect::<Vec<_>>().join("_")),
            };
            format!("posts={posts} lent={lent} pattern={pattern}\n")
        }
    }
}

/// Whether `rgba` (`w` x `h`, rows top down, 4 bytes a pixel, `stride` bytes a row) is the
/// picture `tl-gl-check` draws; the error names the first place it is not.
pub fn check_pattern(rgba: &[u8], stride: usize, w: usize, h: usize) -> Result<(), String> {
    if w < 16 || h < 16 {
        return Err(format!("too small, {w}x{h}"));
    }
    if stride < w * 4 || rgba.len() < stride * (h - 1) + w * 4 {
        return Err("short buffer".into());
    }
    let (left, top) = (w / 2, h / 2);
    let at = |x: usize, y: usize| {
        let o = y * stride + x * 4;
        [rgba[o], rgba[o + 1], rgba[o + 2]]
    };
    let near = |got: [u8; 3], want: [u8; 3]| got.iter().zip(want).all(|(g, w)| g.abs_diff(w) <= CHECK_TOLERANCE);
    let quadrant = |x: usize, y: usize| usize::from(x >= left) + 2 * usize::from(y >= top);
    let check = |x: usize, y: usize| -> Result<(), String> {
        let (name, want) = CHECK_QUADRANTS[quadrant(x, y)];
        let got = at(x, y);
        if near(got, want) {
            Ok(())
        } else {
            Err(format!("{name} at {x},{y} is {},{},{}", got[0], got[1], got[2]))
        }
    };
    // A grid inside each quadrant, clear of its edges.
    for (x0, x1) in [(0, left), (left, w)] {
        for (y0, y1) in [(0, top), (top, h)] {
            let (ix, iy) = (((x1 - x0) / 8).max(1), ((y1 - y0) / 8).max(1));
            for k in 0..5 {
                for j in 0..5 {
                    let x = x0 + ix + (x1 - x0 - 2 * ix) * k / 4;
                    let y = y0 + iy + (y1 - y0 - 2 * iy) * j / 4;
                    check(x.min(x1 - 1), y.min(y1 - 1))?;
                }
            }
        }
    }
    // The edges between the halves, a pixel either side, along the whole window: a shear moves
    // them, which the grid alone can miss when it is small.
    for y in (0..h).step_by((h / 16).max(1)) {
        check(left - 2, y)?;
        check(left + 1, y)?;
    }
    for x in (0..w).step_by((w / 16).max(1)) {
        check(x, top - 2)?;
        check(x, top + 1)?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    const XR24: u32 = u32::from_le_bytes(*b"XR24");
    const AR24: u32 = u32::from_le_bytes(*b"AR24");

    #[test]
    fn only_rgba_is_lent_and_it_is_a_public_format() {
        assert_eq!(lent_format(DRM_XBGR8888), Some(AHB_R8G8B8A8_UNORM));
        assert_eq!(lent_format(DRM_ABGR8888), Some(AHB_R8G8B8A8_UNORM));
        // BGRA clients convert on their side; lending gralloc's private BGRA crashed SurfaceFlinger.
        assert_eq!(lent_format(XR24), None);
        assert_eq!(lent_format(AR24), None);
    }

    #[test]
    fn no_fourcc_is_ever_lent_in_a_format_the_ndk_does_not_document() {
        // Every four-letter code of printable ASCII would be 95^4 = 81M: take the codes a client
        // could plausibly send, plus a spread of arbitrary values.
        let named = [b"XR24", b"AR24", b"XB24", b"AB24", b"RG16", b"AB30", b"XB30", b"AR30", b"NV12", b"YU12", b"RGB8", b"BG24", b"AB4H", b"XB4H"];
        let mut codes: Vec<u32> = named.iter().map(|c| u32::from_le_bytes(**c)).collect();
        codes.extend((0..4096u32).map(|k| k.wrapping_mul(2_654_435_761)));
        codes.extend([0, 1, 5, u32::MAX]);
        for c in codes {
            if let Some(f) = lent_format(c) {
                assert!(PUBLIC_AHB_FORMATS.contains(&f), "fourcc {c:#x} lent as private format {f}");
                assert_eq!(f, AHB_R8G8B8A8_UNORM);
            }
        }
    }

    #[test]
    fn a_cpu_writer_gets_write_usage_and_a_gpu_writer_does_not() {
        let gpu = usage_for(Writer::Gpu);
        let cpu = usage_for(Writer::Cpu);
        assert_eq!(gpu & 0x30, 0, "a GPU writer is not CPU-writable");
        assert_eq!(cpu & 0x30, 0x30);
        assert_ne!(gpu & 0x200, 0);
        assert_eq!(cpu & 0x200, 0);
        for u in [gpu, cpu] {
            assert_ne!(u & 0x800, 0, "composer overlay");
            assert_ne!(u & 0x100, 0, "sampled");
            assert_ne!(u & 0x2, 0, "cpu read");
        }
    }

    #[test]
    fn the_budget_follows_the_launchers_share_of_memory() {
        assert_eq!(budget_bytes(2 << 30), 32 << 20);
        assert_eq!(budget_bytes(6 << 30), 96 << 20);
        assert_eq!(budget_bytes(8 << 30), 128 << 20);
        assert_eq!(budget_bytes(16 << 30), 128 << 20);
        assert_eq!(budget_bytes(0), 32 << 20);
    }

    #[test]
    fn a_loan_over_the_budget_is_refused_and_one_given_back_makes_room() {
        let mut loans = Loans::new(100);
        assert_eq!(loans.lend(1, 40, 0), Ok(()));
        assert_eq!(loans.lend(2, 40, 0), Ok(()));
        assert_eq!(loans.lend(3, 40, 0), Err(Refused::OverBudget));
        assert_eq!(loans.bytes(), 80);
        assert!(loans.give_back(1));
        assert_eq!(loans.lend(3, 40, 0), Ok(()));
        assert!(!loans.give_back(1), "a buffer is given back once");
    }

    #[test]
    fn the_windows_own_buffers_count_against_the_same_budget() {
        let mut loans = Loans::new(100);
        assert_eq!(loans.lend(1, 40, 70), Err(Refused::OverBudget));
        assert_eq!(loans.lend(1, 40, 60), Ok(()));
        assert_eq!(loans.count(), 1);
    }

    #[test]
    fn a_buffer_lent_twice_is_refused() {
        let mut loans = Loans::new(100);
        loans.lend(7, 10, 0).unwrap();
        assert_eq!(loans.lend(7, 10, 0), Err(Refused::Duplicate));
    }

    type Holds = LentHolds<u32>;

    #[test]
    fn the_buffer_on_screen_is_held_and_a_replaced_one_waits_for_its_fence() {
        let mut h = Holds::default();
        assert_eq!(h.present(1, 100), None);
        assert_eq!(h.present(2, 100), Some(1));
        h.let_go(1, 11);
        assert!(h.holds(1) && h.holds(2));
        // The fence has not fired: the client must not get buffer 1 back.
        assert!(!h.reap(|_| false, |_| {}));
        assert!(h.holds(1));
        let mut closed = Vec::new();
        assert!(h.reap(|_| true, |f| closed.push(f)));
        assert!(!h.holds(1) && h.holds(2));
        assert_eq!(closed, vec![11]);
    }

    #[test]
    fn a_frame_of_the_windows_own_replaces_the_lent_buffer_which_is_then_let_go() {
        let mut h = Holds::default();
        h.present(1, 100);
        assert_eq!(h.show_other(), Some(1));
        assert_eq!(h.show_other(), None);
        h.let_go(1, 9);
        assert!(h.reap(|_| true, |_| {}));
        assert!(!h.holds(1), "nothing shows it any more");
    }

    #[test]
    fn showing_the_same_buffer_again_replaces_nothing() {
        let mut h = Holds::default();
        h.present(1, 100);
        assert_eq!(h.present(1, 100), None);
        assert_eq!(h.bytes(), 100);
    }

    #[test]
    fn a_fence_that_fires_for_the_buffer_on_screen_does_not_let_it_go() {
        let mut h = Holds::default();
        h.present(1, 100);
        h.present(2, 100);
        h.present(1, 100);
        h.let_go(1, 5);
        h.reap(|_| true, |_| {});
        assert!(h.holds(1), "buffer 1 is on screen again");
        assert!(h.holds(2));
    }

    #[test]
    fn a_layer_reports_what_it_holds_and_says_when_it_has_something_to_reap() {
        let mut h = Holds::default();
        assert!(!h.has_waiting());
        h.present(1, 100);
        assert!(!h.has_waiting());
        h.present(2, 50);
        assert_eq!(h.bytes(), 150);
        assert!(h.has_waiting());
        h.let_go(1, 0);
        h.reap(|_| true, |_| {});
        assert_eq!(h.bytes(), 50);
        assert!(!h.has_waiting());
    }

    #[test]
    fn clearing_closes_every_fence() {
        let mut h = Holds::default();
        h.present(1, 1);
        h.present(2, 1);
        h.let_go(1, 3);
        let mut closed = Vec::new();
        h.clear(|f| closed.push(f));
        assert_eq!(closed, vec![3]);
        assert!(!h.holds(1) && !h.holds(2) && h.shown().is_none());
    }

    #[test]
    fn a_part_lent_swapchain_names_each_kind_once() {
        let mut named = KindsNamed::default();
        let frames = ["lent", "dmabuf", "lent", "dmabuf", "lent", "dmabuf"];
        let logged: Vec<&str> = frames.into_iter().filter(|k| named.first(*k)).collect();
        assert_eq!(logged, ["lent", "dmabuf"]);
    }

    /// The picture as `tl-gl-check` draws it, with `edit` applied to each pixel at (x, y).
    fn drawn(w: usize, h: usize, edit: impl Fn(usize, usize, [u8; 3]) -> [u8; 3]) -> Vec<u8> {
        let mut rgba = vec![0u8; w * h * 4];
        for y in 0..h {
            for x in 0..w {
                let q = usize::from(x >= w / 2) + 2 * usize::from(y >= h / 2);
                let c = edit(x, y, CHECK_QUADRANTS[q].1);
                rgba[(y * w + x) * 4..][..4].copy_from_slice(&[c[0], c[1], c[2], 255]);
            }
        }
        rgba
    }

    #[test]
    fn the_check_line_is_one_line_of_words() {
        assert_eq!(check_line(None), "window=none\n");
        assert_eq!(check_line(Some((2143, 2100, Ok(())))), "posts=2143 lent=2100 pattern=ok\n");
        let bad = check_line(Some((5, 0, Err("top left is\nwrong".to_string()))));
        assert_eq!(bad, "posts=5 lent=0 pattern=bad:top_left_is_wrong\n");
    }

    #[test]
    fn the_check_pattern_passes_as_drawn_at_odd_sizes_and_with_a_padded_row() {
        assert_eq!(check_pattern(&drawn(255, 275, |_, _, c| c), 255 * 4, 255, 275), Ok(()));
        let (w, h, stride) = (100, 60, 512);
        let tight = drawn(w, h, |_, _, c| c);
        let mut padded = vec![7u8; stride * h];
        for y in 0..h {
            padded[y * stride..][..w * 4].copy_from_slice(&tight[y * w * 4..][..w * 4]);
        }
        assert_eq!(check_pattern(&padded, stride, w, h), Ok(()));
    }

    #[test]
    fn the_check_pattern_fails_swapped_flipped_sheared_or_noisy_pictures() {
        let (w, h) = (128, 96);
        let swapped = drawn(w, h, |_, _, c| [c[2], c[1], c[0]]);
        assert!(check_pattern(&swapped, w * 4, w, h).unwrap_err().starts_with("top left"));
        let flipped = drawn(w, h, |_, y, _| CHECK_QUADRANTS[usize::from(y < h / 2) * 2].1);
        assert!(check_pattern(&flipped, w * 4, w, h).is_err());
        // A row length off by a few pixels: each row starts a little further along.
        let tight = drawn(w, h, |_, _, c| c);
        let skew = 3;
        let mut sheared = vec![0u8; w * h * 4];
        for y in 0..h {
            for x in 0..w {
                let src = (y * w + x + y * skew) % (w * h);
                sheared[(y * w + x) * 4..][..4].copy_from_slice(&tight[src * 4..][..4]);
            }
        }
        assert!(check_pattern(&sheared, w * 4, w, h).is_err());
        let noisy = drawn(w, h, |x, y, c| if (x * 7 + y * 13) % 5 == 0 { [90, 40, 200] } else { c });
        assert!(check_pattern(&noisy, w * 4, w, h).is_err());
        assert!(check_pattern(&tight, w * 4, 8, 8).is_err());
    }

    #[test]
    fn a_lent_buffer_declared_with_another_layout_is_not_shown_as_lent() {
        assert!(shown_as_lent(4352, 0, 4352));
        assert!(!shown_as_lent(4224, 0, 4352));
        assert!(!shown_as_lent(4352, 256, 4352));
    }
}
