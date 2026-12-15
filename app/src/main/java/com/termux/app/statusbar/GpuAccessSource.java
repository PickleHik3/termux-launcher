package com.termux.app.statusbar;

/**
 * Whatever knows the last system sample and the privileged backend answers whether the GPU's load
 * can only be read through a backend that is not up ({@link StatusStatNeedsPolicy#gpuNeedsBackend}).
 * The Dock editor's Layout tab asks it to grey the GPU tile.
 */
public interface GpuAccessSource {
    boolean gpuNeedsBackend();
}
