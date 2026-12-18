package com.termux.app.wayland;

import android.content.Context;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A Linux window's {@link TextureView}, which also says whether a picture read from it is current
 * (docs/adr/0058-linux-windows-at-rest-own-a-layer.md). While the window stands on its own layer the
 * TextureView keeps only the frame from before; whoever wants a picture asks
 * {@link #pictureIsCurrent()}, which brings the window back to its view for the next try.
 */
public final class LinuxWindowTexture extends TextureView {

    /** What the controller tells of this window's layer. */
    interface Layer {
        /** True while the window's layer, not this view, shows it. */
        boolean onLayer();
        /** Brings the window back to this view: its next picture is current. */
        void demote();
    }

    @Nullable private Layer layer;

    LinuxWindowTexture(@NonNull Context context) {
        super(context);
    }

    void setLayer(@Nullable Layer layer) {
        this.layer = layer;
    }

    /**
     * True when {@link #getBitmap} reads what the window shows now. False while its own layer shows
     * it: the window goes back to this view, and a picture taken after
     * {@link LinuxLayerPolicy#DEMOTE_BACKSTOP_MS} is current.
     */
    public boolean pictureIsCurrent() {
        Layer l = layer;
        if (l == null || !l.onLayer()) return true;
        l.demote();
        return false;
    }

    /** How long after a false {@link #pictureIsCurrent()} to try again, in ms. */
    public static long retryMs() {
        return LinuxLayerPolicy.DEMOTE_BACKSTOP_MS + 40L;
    }
}
