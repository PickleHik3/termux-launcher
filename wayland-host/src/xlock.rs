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

#[cfg(test)]
mod tests {
    use super::*;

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
