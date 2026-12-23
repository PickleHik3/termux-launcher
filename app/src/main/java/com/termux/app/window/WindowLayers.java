package com.termux.app.window;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.function.IntFunction;

/**
 * Where a runtime view joins the window: its layer's host, never the window decor or the content
 * view beside the root (ADR 0028 section 6). A host that is missing is not an error: the view goes
 * to the window root instead, and with no root to the content view, so a misplaced host costs an
 * overlay its Z and never the screen. Nothing here gates drawing.
 */
public final class WindowLayers {

    private WindowLayers() {}

    /** The host of {@code layer}, found by id through {@code finder} (a view's or an activity's lookup). */
    @Nullable
    public static ViewGroup host(@NonNull IntFunction<View> finder, @NonNull WindowLayer layer) {
        ViewGroup host = group(finder.apply(layer.hostId()));
        if (host != null) return host;
        host = group(finder.apply(R.id.window_layers_root));
        if (host != null) return host;
        return ContentFrame.of(finder);
    }

    @Nullable
    public static ViewGroup host(@NonNull Activity activity, @NonNull WindowLayer layer) {
        return host(activity::findViewById, layer);
    }

    /**
     * {@code layer}'s own host, or null when the window has none: never the window root or the
     * content frame, for a view that must not stand in any other layer (the Dock editor's overlay
     * under edit mode's views) and is better not shown at all.
     */
    @Nullable
    public static ViewGroup ownHost(@NonNull Activity activity, @NonNull WindowLayer layer) {
        return group(activity.findViewById(layer.hostId()));
    }

    /** The window root: what the content view holds, the frame every layer is measured in. */
    @Nullable
    public static ViewGroup windowRoot(@NonNull IntFunction<View> finder) {
        ViewGroup root = group(finder.apply(R.id.window_layers_root));
        return root != null ? root : ContentFrame.of(finder);
    }

    @Nullable
    public static ViewGroup windowRoot(@NonNull Activity activity) {
        return windowRoot(activity::findViewById);
    }

    /**
     * The host of {@code layer} inside a window frame already in hand (the window root, or a test's
     * stand-in for it): the frame itself when it holds no such host.
     */
    @NonNull
    public static ViewGroup hostIn(@NonNull ViewGroup frame, @NonNull WindowLayer layer) {
        ViewGroup host = group(frame.findViewById(layer.hostId()));
        return host != null ? host : frame;
    }

    /**
     * Where the editor's card sheet, bar and hints go: the panel host inside the editor layer, whose
     * children cast their shadows with elevation while the picker's host, added after it in the
     * layer, stands over them by child order. The editor host, or the frame, when there is none.
     */
    @NonNull
    public static ViewGroup panelHostIn(@NonNull ViewGroup frame) {
        ViewGroup panel = group(frame.findViewById(R.id.editor_panel_host));
        return panel != null ? panel : hostIn(frame, WindowLayer.EDITOR);
    }

    /** Adds {@code view} to {@code layer}'s host; false when there is no host to add it to. */
    public static boolean add(@NonNull IntFunction<View> finder, @NonNull WindowLayer layer,
                              @NonNull View view, @NonNull ViewGroup.LayoutParams params) {
        ViewGroup host = host(finder, layer);
        if (host == null) return false;
        host.addView(view, params);
        return true;
    }

    public static boolean add(@NonNull Activity activity, @NonNull WindowLayer layer,
                              @NonNull View view, @NonNull ViewGroup.LayoutParams params) {
        return add(activity::findViewById, layer, view, params);
    }

    /** Whether {@code view} is the child of {@code host} standing straight above {@code anchor}. */
    public static boolean standsAbove(@NonNull ViewGroup host, @NonNull View anchor, @NonNull View view) {
        int at = host.indexOfChild(anchor);
        return at >= 0 && view.getParent() == host && host.indexOfChild(view) == at + 1;
    }

    /**
     * Puts {@code view} in {@code host} straight above {@code anchor}, leaving whatever the anchor
     * stands under (a dock, a keyboard) over it: for a view that serves what the anchor holds and
     * must draw over it, not over the layer's chrome. False when {@code anchor} is not in
     * {@code host}. Moves nothing that already stands there.
     */
    public static boolean standAbove(@NonNull ViewGroup host, @NonNull View anchor,
                                     @NonNull View view, @NonNull ViewGroup.LayoutParams params) {
        int at = host.indexOfChild(anchor);
        if (at < 0) return false;
        if (standsAbove(host, anchor, view)) return true;
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        // Taking the view out first can have moved the anchor.
        host.addView(view, host.indexOfChild(anchor) + 1, params);
        return true;
    }

    /**
     * Moves {@code view} last among its siblings: for a view that must stand over the others of its
     * own layer (a float focused over the floats beside it). Never a way past a layer; the layer
     * number decides that.
     */
    public static void raiseWithin(@Nullable View view) {
        if (view == null || !(view.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) view.getParent();
        if (parent.getChildAt(parent.getChildCount() - 1) != view) parent.bringChildToFront(view);
    }

    /**
     * How many of {@code host}'s views are up. A frame that stays in its layer while everything in
     * it is hidden (the Add widget card's) shows nothing and is not one of them.
     */
    public static int showing(@NonNull ViewGroup host) {
        int up = 0;
        for (int i = 0; i < host.getChildCount(); i++) {
            View view = host.getChildAt(i);
            if (view.getVisibility() == View.VISIBLE && !standsEmpty(view)) up++;
        }
        return up;
    }

    /** Whether {@code view} holds views and every one of them is hidden. */
    private static boolean standsEmpty(@NonNull View view) {
        ViewGroup frame = group(view);
        if (frame == null || frame.getChildCount() == 0) return false;
        for (int i = 0; i < frame.getChildCount(); i++) {
            if (frame.getChildAt(i).getVisibility() == View.VISIBLE) return false;
        }
        return true;
    }

    @Nullable
    private static ViewGroup group(@Nullable View view) {
        return view instanceof ViewGroup ? (ViewGroup) view : null;
    }

    /**
     * The layer {@code view} actually stands in: the layer whose host is its nearest ancestor (or
     * itself); null when it stands in none (not attached, or outside the layer hosts). What the
     * glass registry is told, never a layer inferred from what the surface looks like.
     */
    @androidx.annotation.Nullable
    public static WindowLayer layerOf(@NonNull View view) {
        View at = view;
        while (at != null) {
            int id = at.getId();
            if (id != View.NO_ID) {
                for (WindowLayer layer : LAYERS) {
                    if (layer.hostId() == id) return layer;
                }
            }
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        return null;
    }

    /** Held once: {@code values()} copies its array on every call. */
    private static final WindowLayer[] LAYERS = WindowLayer.values();
}
