//! When an X display's `.X<n>-lock` is stale, so a new Xwayland may take its number.
//!
//! A lock names its owner's pid. Over days pids wrap, so a dead server's pid can belong to some
//! other process of ours (a shell) and look alive. A live X server also listens on
//! `.X11-unix/X<n>`, so a lock whose pid is alive but whose socket does not answer is stale too.
//! A pid owned by another user (EPERM) is never touched.

/// What `kill(pid, 0)` said about a lock's owner.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Owner {
    /// ESRCH: no such process.
    Gone,
    /// EPERM: another user's process; its lock is not ours to judge.
    OtherUser,
    Alive,
}

/// The pid in a lock file: decimal, padded with spaces, newline-terminated.
pub fn parse_lock_pid(text: &str) -> Option<i32> {
    text.trim().parse::<i32>().ok().filter(|pid| *pid > 0)
}

/// Whether the lock may be removed. `socket_answers` is whether `.X11-unix/X<n>` accepted a
/// connection; it is only asked about when the owner looks alive.
pub fn is_stale(owner: Owner, socket_answers: impl FnOnce() -> bool) -> bool {
    match owner {
        Owner::Gone => true,
        Owner::OtherUser => false,
        Owner::Alive => !socket_answers(),
    }
}

/// The highest display number Xwayland may take.
pub const MAX_XWAYLAND_DISPLAY: u32 = 63;

/// The first display number from `from` upward that `taken` does not claim, for Xwayland.
/// Display 0 belongs to the launcher's own X server (the Display), so it is never chosen, and
/// `taken` should say true for a number with a live lock or socket (call it after
/// stale locks are removed). None when every number up to `MAX_XWAYLAND_DISPLAY` is taken.
pub fn next_free_display(from: u32, taken: impl Fn(u32) -> bool) -> Option<u32> {
    (from.max(1)..=MAX_XWAYLAND_DISPLAY).find(|n| !taken(*n))
}

/// What the filesystem says about one display number, for Xwayland's pick.
#[derive(Clone, Copy, Debug, Default)]
pub struct DisplayFacts {
    /// `.X<n>-lock` exists after stale locks were removed, so its owner is alive (or not ours).
    pub lock_held: bool,
    /// `.X11-unix/X<n>` exists.
    pub socket_exists: bool,
    /// Something accepted a connection on that socket.
    pub socket_listening: bool,
}

/// Whether the number is in use: a live lock, or a socket something listens on.
pub fn display_taken(f: DisplayFacts) -> bool {
    f.lock_held || f.socket_listening
}

/// Whether the socket file is an orphan to delete: it exists, nothing listens on it and no live
/// lock owns it. A socket that answers is never removed.
pub fn reclaim_socket(f: DisplayFacts) -> bool {
    f.socket_exists && !f.socket_listening && !f.lock_held
}

/// After `XWayland::spawn(Some(number))` failed with `kind`, the next number to try, or None to
/// stop. Only a display reservation conflict (smithay's lock grab or bind failing, which it
/// reports as `AddrInUse`) moves on; anything else (the binary missing, not executable, a
/// descriptor limit) would fail the same way on every number.
pub fn retry_after(number: u32, kind: std::io::ErrorKind) -> Option<u32> {
    (kind == std::io::ErrorKind::AddrInUse).then_some(number + 1)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::ErrorKind;

    #[test]
    fn orphaned_socket_without_lock_does_not_reserve_display() {
        let dead = DisplayFacts { lock_held: false, socket_exists: true, socket_listening: false };
        assert!(reclaim_socket(dead));
        assert!(!display_taken(dead));
        let facts = |n: u32| if n == 1 { dead } else { DisplayFacts::default() };
        assert_eq!(next_free_display(1, |n| display_taken(facts(n))), Some(1));

        let live = DisplayFacts { lock_held: false, socket_exists: true, socket_listening: true };
        assert!(!reclaim_socket(live));
        assert!(display_taken(live));
        let owned = DisplayFacts { lock_held: true, socket_exists: true, socket_listening: false };
        assert!(!reclaim_socket(owned));
        assert!(display_taken(owned));
    }

    #[test]
    fn spawn_retry_distinguishes_contention_from_exec_failure() {
        assert_eq!(retry_after(1, ErrorKind::AddrInUse), Some(2));
        assert_eq!(retry_after(1, ErrorKind::NotFound), None);
        assert_eq!(retry_after(1, ErrorKind::PermissionDenied), None);
    }

    #[test]
    fn xwayland_never_takes_display_zero() {
        assert_eq!(next_free_display(0, |_| false), Some(1));
        assert_eq!(next_free_display(1, |_| false), Some(1));
    }

    #[test]
    fn taken_displays_are_skipped() {
        assert_eq!(next_free_display(1, |n| n == 1 || n == 2), Some(3));
        assert_eq!(next_free_display(1, |n| n == 0), Some(1));
    }

    #[test]
    fn a_retry_starts_after_the_failed_number() {
        assert_eq!(next_free_display(2, |_| false), Some(2));
        assert_eq!(next_free_display(MAX_XWAYLAND_DISPLAY + 1, |_| false), None);
    }

    #[test]
    fn a_stale_lock_does_not_block() {
        // Stale locks are removed before the pick, so only live ones are `taken`.
        let live = [2u32];
        assert_eq!(next_free_display(1, |n| live.contains(&n)), Some(1));
    }

    #[test]
    fn a_dead_owner_is_stale() {
        assert!(is_stale(Owner::Gone, || panic!("not asked")));
    }

    #[test]
    fn another_users_lock_is_kept() {
        assert!(!is_stale(Owner::OtherUser, || panic!("not asked")));
    }

    #[test]
    fn a_reused_pid_without_a_listening_server_is_stale() {
        assert!(is_stale(Owner::Alive, || false));
    }

    #[test]
    fn a_live_server_keeps_its_lock() {
        assert!(!is_stale(Owner::Alive, || true));
    }

    #[test]
    fn lock_pids_parse_like_x_writes_them() {
        assert_eq!(parse_lock_pid("      4242\n"), Some(4242));
        assert_eq!(parse_lock_pid("garbage"), None);
        assert_eq!(parse_lock_pid("0\n"), None);
        assert_eq!(parse_lock_pid("-5\n"), None);
    }
}
