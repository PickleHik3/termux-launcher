//! Whether the first and the last row of the part of a client's buffer a window shows are each one
//! solid colour, for the launcher's titlebar: a bar that meets such a row wears its colour
//! (`TitleBarJoin`), and one that meets anything else keeps its tint.
//!
//! The rows are read from the buffer the post just copied (inside the same dmabuf sync bracket),
//! so what is answered is what the window shows. One pass over each row, stopping at the first
//! pixel that differs, and nothing is allocated. A row is solid only when every pixel is the same
//! word and opaque: an X format counts as opaque (its fourth byte is undefined), an alpha format
//! only at alpha 255, so premultiplied and straight colour are the same.

use crate::pixels::PixelFormat;

/// "No solid colour": what the launcher is told for a row that is not one, and the colour's
/// alpha byte is never 0 otherwise.
pub const NONE: u32 = 0;

/// The solid colour of `width` pixels of `row` as Android's `0xFFRRGGBB`, or [`NONE`] when the row
/// is shorter than that, `width` is 0, a pixel is translucent, or two pixels differ.
pub fn solid_row(row: &[u8], width: usize, format: PixelFormat) -> u32 {
    let Some(bytes) = width.checked_mul(4).and_then(|n| row.get(..n)).filter(|b| !b.is_empty()) else { return NONE };
    // The X byte is ignored by masking it off; an alpha format keeps it and must read 0xFF.
    let mask = if format.opaque { 0x00FF_FFFF } else { 0xFFFF_FFFF };
    let word = |c: &[u8]| u32::from_le_bytes([c[0], c[1], c[2], c[3]]);
    let first = word(&bytes[..4]);
    if !format.opaque && first >> 24 != 0xFF {
        return NONE;
    }
    let first = first & mask;
    if bytes.chunks_exact(4).any(|c| word(c) & mask != first) {
        return NONE;
    }
    let (r, g, b) = if format.swap_rb {
        // 0xAARRGGBB
        ((first >> 16) & 0xFF, (first >> 8) & 0xFF, first & 0xFF)
    } else {
        // 0xAABBGGRR
        (first & 0xFF, (first >> 8) & 0xFF, (first >> 16) & 0xFF)
    };
    0xFF00_0000 | (r << 16) | (g << 8) | b
}

/// The solid colours of the first and the last row of a `width` x `height` image that starts at
/// `src[0]` with `stride` bytes per row ([`NONE`] for a row that is not solid). `src` must reach
/// the last row's `width` pixels, as `content_span` guarantees; a shorter one answers [`NONE`].
pub fn edge_rows(src: &[u8], stride: usize, width: usize, height: usize, format: PixelFormat) -> (u32, u32) {
    if height == 0 {
        return (NONE, NONE);
    }
    let top = solid_row(src, width, format);
    let bottom = match (height - 1).checked_mul(stride).and_then(|at| src.get(at..)) {
        Some(row) => solid_row(row, width, format),
        None => NONE,
    };
    (top, bottom)
}

/// The rows of a window composed of `own` surfaces of its own (menus and tooltips over it not
/// counted), whose root last read `root`: with one, the root's, as a menu opening changes nothing
/// of the window beneath it; with more, [`NONE`], as a part may cover the row.
pub fn of_tree(own: usize, root: (u32, u32)) -> (u32, u32) {
    if own > 1 { (NONE, NONE) } else { root }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::pixels::{ABGR, ARGB, XBGR, XRGB};

    /// `n` pixels of the little-endian word `w`.
    fn row(w: u32, n: usize) -> Vec<u8> {
        (0..n).flat_map(|_| w.to_le_bytes()).collect()
    }

    #[test]
    fn a_menu_over_a_window_leaves_its_rows_and_a_part_of_its_own_does_not() {
        let root = (0xFF20_4060, NONE);
        assert_eq!(of_tree(1, root), root);
        assert_eq!(of_tree(2, root), (NONE, NONE));
    }

    #[test]
    fn a_uniform_opaque_argb_row_is_its_colour() {
        assert_eq!(solid_row(&row(0xFF20_4060, 8), 8, ARGB), 0xFF20_4060);
    }

    #[test]
    fn a_uniform_xrgb_row_is_opaque_whatever_its_x_byte_says() {
        assert_eq!(solid_row(&row(0x0012_3456, 5), 5, XRGB), 0xFF12_3456);
        let mut mixed = row(0x0012_3456, 5);
        mixed[7] = 0x80;
        mixed[11] = 0xFF;
        assert_eq!(solid_row(&mixed, 5, XRGB), 0xFF12_3456);
    }

    #[test]
    fn the_abgr_words_give_red_and_blue_back_the_right_way_round() {
        // 0xAABBGGRR with R = 0x11, G = 0x22, B = 0x33.
        assert_eq!(solid_row(&row(0xFF33_2211, 4), 4, ABGR), 0xFF11_2233);
        assert_eq!(solid_row(&row(0x0033_2211, 4), 4, XBGR), 0xFF11_2233);
    }

    #[test]
    fn one_differing_pixel_is_none_wherever_it_stands() {
        for at in [0usize, 3, 7] {
            let mut r = row(0xFF20_4060, 8);
            r[at * 4] ^= 1;
            assert_eq!(solid_row(&r, 8, ARGB), NONE, "pixel {at}");
        }
    }

    #[test]
    fn one_translucent_pixel_or_a_translucent_row_is_none() {
        let mut r = row(0xFF20_4060, 8);
        r[5 * 4 + 3] = 0xFE;
        assert_eq!(solid_row(&r, 8, ARGB), NONE);
        // A whole row of the same translucent colour is not opaque either.
        assert_eq!(solid_row(&row(0x8020_4060, 8), 8, ARGB), NONE);
        assert_eq!(solid_row(&row(0x0020_4060, 8), 8, ARGB), NONE);
    }

    #[test]
    fn an_empty_or_short_row_is_none() {
        assert_eq!(solid_row(&row(0xFF20_4060, 8), 0, ARGB), NONE);
        assert_eq!(solid_row(&row(0xFF20_4060, 3), 4, ARGB), NONE);
        assert_eq!(solid_row(&[], 4, ARGB), NONE);
    }

    #[test]
    fn only_the_shown_width_is_read_not_the_padding_after_it() {
        // Six pixels of stride, four shown: the padding differs and must not count.
        let mut r = row(0xFF20_4060, 4);
        r.extend(row(0xFF00_0000, 2));
        assert_eq!(solid_row(&r, 4, ARGB), 0xFF20_4060);
    }

    /// A `w` x `h` image with `stride_px` pixels per row, every shown pixel `fill`, the padding `pad`.
    fn image(w: usize, h: usize, stride_px: usize, fill: u32, pad: u32) -> Vec<u8> {
        let mut out = Vec::new();
        for _ in 0..h {
            out.extend(row(fill, w));
            out.extend(row(pad, stride_px - w));
        }
        out
    }

    #[test]
    fn the_top_and_bottom_rows_are_read_across_a_stride_wider_than_the_width() {
        let mut img = image(4, 3, 7, 0xFF10_2030, 0xFFFF_FFFF);
        // The middle row differs: only the edge rows count.
        for px in 0..4 {
            img[(7 * 4 + px * 4) as usize] ^= 0x55;
        }
        let stride = 7 * 4;
        assert_eq!(edge_rows(&img, stride, 4, 3, ARGB), (0xFF10_2030, 0xFF10_2030));
    }

    #[test]
    fn the_top_and_the_bottom_are_answered_apart() {
        let mut img = image(4, 3, 4, 0xFF10_2030, 0);
        // The last row gets a second colour.
        let last = 2 * 16 + 4;
        img[last] ^= 0x01;
        assert_eq!(edge_rows(&img, 16, 4, 3, ARGB), (0xFF10_2030, NONE));
        let mut top_bad = image(4, 3, 4, 0xFF10_2030, 0);
        top_bad[8] ^= 0x01;
        assert_eq!(edge_rows(&top_bad, 16, 4, 3, ARGB), (NONE, 0xFF10_2030));
    }

    #[test]
    fn a_cropped_window_is_read_from_where_its_first_pixel_is() {
        // A 6 x 4 buffer whose window is the 3 x 2 rectangle at (2, 1), the way the copy takes it:
        // the slice starts at the rectangle's first pixel and keeps the buffer's stride. A line of
        // another colour around the rectangle (a client's shadow) does not count.
        let (w, h, stride_px) = (6usize, 4usize, 6usize);
        let mut img = image(w, h, stride_px, 0xFF99_9999, 0);
        for y in 1..3 {
            for x in 2..5 {
                img[(y * stride_px + x) * 4..(y * stride_px + x) * 4 + 4].copy_from_slice(&0xFF11_2233u32.to_le_bytes());
            }
        }
        let start = (stride_px + 2) * 4;
        assert_eq!(edge_rows(&img[start..], stride_px * 4, 3, 2, ARGB), (0xFF11_2233, 0xFF11_2233));
        // Taken from the buffer's own origin the same call sees the shadow.
        assert_eq!(edge_rows(&img, stride_px * 4, 3, 2, ARGB).0, 0xFF99_9999);
    }

    #[test]
    fn an_image_that_does_not_reach_its_last_row_gives_none_for_it() {
        let img = image(4, 2, 4, 0xFF10_2030, 0);
        assert_eq!(edge_rows(&img[..16 + 8], 16, 4, 2, ARGB), (0xFF10_2030, NONE));
        assert_eq!(edge_rows(&img, 16, 4, 0, ARGB), (NONE, NONE));
    }

    #[test]
    fn a_one_row_image_answers_the_same_for_both_edges() {
        let img = image(4, 1, 4, 0xFF10_2030, 0);
        assert_eq!(edge_rows(&img, 16, 4, 1, ARGB), (0xFF10_2030, 0xFF10_2030));
    }
}
