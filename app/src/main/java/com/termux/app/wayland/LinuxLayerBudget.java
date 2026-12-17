package com.termux.app.wayland;

/**
 * The bytes Linux windows' own layers may hold together (performance rule 2): each layer keeps
 * {@link #BUFFERS} buffers of its window's frame (the host's {@code frame_pool::SLOTS}). Past the
 * budget a window stays on its view, which holds one frame. The buffers the host lends to clients
 * (ADR 0059) count against it too; the host computes the same share itself
 * ({@code wayland-host/src/lent.rs budget_bytes}): keep the two in step.
 */
final class LinuxLayerBudget {

    /** Buffers per layer: one shown, one queued, one written, and one the display hands back late. */
    static final int BUFFERS = 4;
    /** A share of the device's memory: 1/64, so 128 MiB from 8 GiB up. */
    static final long RAM_SHARE = 64;
    static final long MIN_BYTES = 32L << 20;
    static final long MAX_BYTES = 128L << 20;

    private LinuxLayerBudget() {}

    /** The budget on a device with {@code totalRamBytes} of memory. */
    static long bytesFor(long totalRamBytes) {
        return Math.max(MIN_BYTES, Math.min(MAX_BYTES, totalRamBytes / RAM_SHARE));
    }

    /**
     * What a layer for a {@code widthPx} x {@code heightPx} view would hold before the host says:
     * RGBA buffers of the view's size, the most a client draws for it.
     */
    static long estimate(int widthPx, int heightPx) {
        return (long) Math.max(0, widthPx) * Math.max(0, heightPx) * 4L * BUFFERS;
    }
}
