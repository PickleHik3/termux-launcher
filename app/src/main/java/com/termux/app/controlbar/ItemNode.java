package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Build;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

/**
 * A part of a bar that moves on its own, drawn into a node of its own: a frame of it records that part and nothing
 * else of the bar. Before Android 10, and where the bar moves as a whole, it is drawn straight into the bar.
 */
final class ItemNode {

    interface Painter {
        void paint(@NonNull Canvas canvas, long now);
    }

    @NonNull private final View host;
    @NonNull private final String name;
    @NonNull private final Painter painter;
    @NonNull private final RectF at = new RectF();
    /** The node (Android 10 on), and whether the bar's last draw used it. */
    @Nullable private Object node;
    private boolean apart;

    ItemNode(@NonNull View host, @NonNull String name, @NonNull Painter painter) {
        this.host = host;
        this.name = name;
        this.painter = painter;
    }

    /** As part of the bar's own draw. {@code alone}: into its node, which is then redrawn by itself. */
    void draw(@NonNull Canvas canvas, @NonNull RectF box, long now, boolean alone) {
        at.set(box);
        apart = alone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && canvas.isHardwareAccelerated();
        if (apart && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (node == null) node = Node.make(name);
            Node.record(node, at, painter, now);
            Node.draw(node, canvas);
        } else {
            painter.paint(canvas, now);
        }
    }

    /** Draws it again: its node alone, or the bar where it has none. */
    void redraw() {
        ViewParent parent = host.getParent();
        if (apart && parent != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Node.record(node, at, painter, AnimationUtils.currentAnimationTimeMillis());
            // A frame for the node alone: the bar's own drawing stands as it was recorded.
            parent.onDescendantInvalidated(host, host);
        } else {
            host.invalidate();
        }
    }

    /** The bar no longer shows it: the drawing goes. */
    void clear() {
        apart = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && node != null) Node.clear(node);
    }

    /** Kept out of the class older Androids load. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private static final class Node {

        @NonNull
        static Object make(@NonNull String name) {
            return new RenderNode(name);
        }

        static void record(@Nullable Object held, @NonNull RectF at, @NonNull Painter painter, long now) {
            RenderNode node = (RenderNode) held;
            if (node == null) return;
            int left = (int) Math.floor(at.left), top = (int) Math.floor(at.top);
            int right = (int) Math.ceil(at.right), bottom = (int) Math.ceil(at.bottom);
            if (right <= left || bottom <= top) return;
            node.setPosition(left, top, right, bottom);
            Canvas canvas = node.beginRecording(right - left, bottom - top);
            try {
                canvas.translate(-left, -top);
                painter.paint(canvas, now);
            } finally {
                node.endRecording();
            }
        }

        static void draw(@Nullable Object held, @NonNull Canvas canvas) {
            RenderNode node = (RenderNode) held;
            if (node != null && node.hasDisplayList()) canvas.drawRenderNode(node);
        }

        static void clear(@NonNull Object held) {
            ((RenderNode) held).discardDisplayList();
        }
    }
}
