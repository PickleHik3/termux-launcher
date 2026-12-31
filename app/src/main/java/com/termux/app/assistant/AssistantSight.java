package com.termux.app.assistant;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.PixelCopy;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.app.wayland.LinuxWindowTexture;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Reads the launcher's own screen for {@link AssistantSeen}: the terminals in sight as they are, the rest as a picture. Main thread. */
public final class AssistantSight {
    private static final String LOG_TAG = "AssistantSight";
    /** As tall as a model reads small text off, and as often as a Linux window on a layer of its own is waited for. */
    private static final int MOST_PX = 1600, TRIES = 4;

    private AssistantSight() {
    }

    /**
     * What is in sight now, {@code area} of the window. {@code open}: the user's terminals as the Assistant names them.
     * {@code place}: something stands there besides panes, as Home's widgets do.
     */
    @NonNull
    public static AssistantSeen look(@NonNull Activity activity, @NonNull List<TilingDesktop.InSight> panes, @NonNull List<OpenTerminal> open,
                                     boolean place, @NonNull Rect area) {
        List<OpenTerminal> terminals = new ArrayList<>();
        List<View> frames = new ArrayList<>();
        int read = 0;
        for (TilingDesktop.InSight each : panes) {
            frames.add(each.frame);
            if (each.pane.kind() != PaneKind.SHELL || each.shell == null) continue;
            for (OpenTerminal one : open) {
                if (one.shell != each.shell) continue;
                terminals.add(one);
                read++;
                break;
            }
        }
        boolean pictured = place || read < panes.size();
        AssistantSeen seen = new AssistantSeen(terminals, panes.size(), pictured);
        if (pictured) take(activity, frames, new Rect(area), seen, 0);
        return seen;
    }

    private static void take(@NonNull Activity activity, @NonNull List<View> frames, @NonNull Rect area, @NonNull AssistantSeen seen, int tried) {
        View root = activity.getWindow().peekDecorView();
        if (root == null || !area.intersect(0, 0, root.getWidth(), root.getHeight())) {
            seen.picture(null);
            return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        for (View frame : frames) {
            if (tried >= TRIES || isCurrent(frame)) continue;
            // It was asked to come back into the window's own picture.
            main.postDelayed(() -> take(activity, frames, area, seen, tried + 1), LinuxWindowTexture.retryMs());
            return;
        }
        float scale = Math.min(1f, (float) MOST_PX / Math.max(area.width(), area.height()));
        Bitmap bitmap;
        try {
            bitmap = Bitmap.createBitmap(Math.max(1, Math.round(area.width() * scale)), Math.max(1, Math.round(area.height() * scale)),
                Bitmap.Config.ARGB_8888);
            PixelCopy.request(activity.getWindow(), area, bitmap, result -> {
                if (result == PixelCopy.SUCCESS) keep(activity, bitmap, seen, main);
                else seen.picture(null);
            }, main);
        } catch (IllegalArgumentException | OutOfMemoryError e) {
            // The window has no surface now, or there is no room for it.
            Log.w(LOG_TAG, "No picture of the screen: " + e);
            seen.picture(null);
        }
    }

    private static void keep(@NonNull Activity activity, @NonNull Bitmap bitmap, @NonNull AssistantSeen seen, @NonNull Handler main) {
        File folder = new File(activity.getCacheDir(), "assistant/attached/" + UUID.randomUUID());
        new Thread(() -> {
            File file = new File(folder, "screen.png");
            boolean written = false;
            if (folder.isDirectory() || folder.mkdirs()) {
                try (OutputStream out = new FileOutputStream(file)) {
                    written = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                } catch (IOException e) {
                    Log.w(LOG_TAG, "No picture of the screen: " + e);
                }
            }
            bitmap.recycle();
            boolean there = written;
            main.post(() -> seen.picture(there ? file : null));
        }, "assistant-sight").start();
    }

    /** Whether what {@code view} shows is in the window's own picture; asking brings a Linux window's back into it. */
    private static boolean isCurrent(@NonNull View view) {
        if (view instanceof LinuxWindowTexture) return ((LinuxWindowTexture) view).pictureIsCurrent();
        if (view instanceof TextureView || !(view instanceof ViewGroup)) return true;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) if (!isCurrent(group.getChildAt(i))) return false;
        return true;
    }

    /** A picture nobody asked for goes with its folder. */
    static void drop(@Nullable File picture) {
        if (picture == null) return;
        File folder = picture.getParentFile();
        //noinspection ResultOfMethodCallIgnored
        picture.delete();
        if (folder != null) {
            //noinspection ResultOfMethodCallIgnored
            folder.delete();
        }
    }
}
