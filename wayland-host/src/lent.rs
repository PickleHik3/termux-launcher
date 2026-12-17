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
}
