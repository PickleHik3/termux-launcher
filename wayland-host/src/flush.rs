//! Handing pixels the CPU wrote to the GPU and the display by the lines they are in.
//!
//! `AHardwareBuffer_lock` and `_unlock` make the kernel walk the caches over the whole buffer, once
//! for each device that has it mapped: 3 to 3.7 ms a frame for a full-screen buffer on pong,
//! however little was drawn. A buffer that stays locked and has only its written lines cleaned to
//! memory takes 0.02 ms for a clock. The clean is the instruction the kernel itself uses, for the
//! same reason (a device that does not look into the CPU's caches), so it needs what the kernel's
//! walk needs and no more: a mapping that is the buffer's own memory (`is_dma_buf`), and 64-bit ARM,
//! where a program may clean by address. Elsewhere (the emulator copies a buffer to its host at
//! the unlock) the caller locks and unlocks each frame as before.

use crate::geometry::Rect;
use crate::region::Region;

/// Whether this processor lets a program clean its caches by address.
pub const CAN_FLUSH: bool = cfg!(target_arch = "aarch64");

/// Whether the mapping `addr` lies in is a dma-buf, from the text of `/proc/self/maps`.
pub fn is_dma_buf(maps: &str, addr: usize) -> bool {
    maps.lines().any(|line| {
        let mut fields = line.split_ascii_whitespace();
        let Some((from, to)) = fields.next().and_then(|range| range.split_once('-')) else { return false };
        let (Ok(from), Ok(to)) = (usize::from_str_radix(from, 16), usize::from_str_radix(to, 16)) else { return false };
        // After the permissions, offset, device and inode: "/dmabuf:NAME", "anon_inode:dmabuf" with ION.
        (from..to).contains(&addr) && fields.nth(4).is_some_and(|name| name.contains("dmabuf"))
    })
}

/// The bytes of one row of `r`, widened to whole cache lines of `line` bytes: (first, end), from
/// the start of the row at `row` in a buffer whose start is `base` (lines are cut from the address,
/// not from the row).
fn row_lines(base: usize, stride: usize, r: Rect, row: i32, line: usize) -> (usize, usize) {
    let start = base + row as usize * stride;
    let (first, end) = (start + r.0 as usize * 4, start + (r.0 + r.2) as usize * 4);
    (first & !(line - 1), end.next_multiple_of(line))
}

/// Cleans what `written` covers of the RGBA buffer at `base` from the CPU's caches to memory.
///
/// # Safety
/// `base` is the start of a live mapping of `stride` bytes a row that holds every rectangle of
/// `written`.
#[cfg(target_arch = "aarch64")]
pub unsafe fn flush(base: *const u8, stride: usize, written: &Region) {
    use std::arch::asm;
    let ctr: usize;
    asm!("mrs {}, ctr_el0", out(reg) ctr, options(nomem, nostack, preserves_flags));
    // DminLine: log2 of the smallest data line in 4-byte words.
    let line = 4usize << ((ctr >> 16) & 0xf);
    for &r in written.rects() {
        for row in r.1..r.1 + r.3 {
            let (mut at, end) = row_lines(base as usize, stride, r, row, line);
            while at < end {
                asm!("dc cvac, {}", in(reg) at, options(nostack, preserves_flags));
                at += line;
            }
        }
    }
    asm!("dsb sy", options(nostack, preserves_flags));
}

/// Never reached: `CAN_FLUSH` is false here.
///
/// # Safety
/// None needed; the signature matches the one above.
#[cfg(not(target_arch = "aarch64"))]
pub unsafe fn flush(_base: *const u8, _stride: usize, _written: &Region) {}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_row_is_cleaned_by_whole_lines_wherever_the_buffer_starts() {
        // Pixels 10..15 of row 2: bytes 40..60 in, on the line that starts at the row.
        assert_eq!(row_lines(0x1000, 0x400, (10, 0, 5, 9), 2, 64), (0x1800, 0x1840));
        // A row that does not start on a line, and a rectangle that ends on one.
        assert_eq!(row_lines(0x1000, 1000, (0, 0, 250, 9), 1, 64), (0x13c0, 0x1800));
        assert_eq!(row_lines(0x1000, 0x400, (16, 0, 16, 9), 0, 64), (0x1040, 0x1080));
    }

    #[test]
    fn only_a_dma_buf_mapping_is_flushed_by_hand() {
        let maps = "\
7000000000-7000100000 rw-s 00000000 00:09 1134859                        /dmabuf:
7000100000-7000200000 rw-s 00000000 00:05 4242                           /dev/goldfish_address_space
7000200000-7000300000 rw-p 00000000 00:00 0
7000300000-7000400000 rw-s 00000000 00:09 77                             anon_inode:dmabuf
";
        assert!(is_dma_buf(maps, 0x7000000000));
        assert!(is_dma_buf(maps, 0x70000fffff));
        assert!(!is_dma_buf(maps, 0x7000100000));
        assert!(!is_dma_buf(maps, 0x7000200000));
        assert!(is_dma_buf(maps, 0x7000300010));
        assert!(!is_dma_buf(maps, 0x6fffffffff));
    }
}
