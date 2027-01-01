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
 * else of the bar, and repaints no more than its box. Before Android 10, and where the bar moves as a whole, it is
 * drawn straight into the bar.
 *
 * <p>The box is a node too, round the part's own. The bar is also in the glass of others, and a changed node that
 * Android meets a second time in a frame counts as changed without bounds: up to the next node that clips, which
 * the bar does not do ({@code clipChildren} is off round it). Without the box every step had that glass made again
 * (HTC, 1 Jan: 40 ms a picture).</p>
 */
final class ItemNode {

    interface Painter {
        void paint(@NonNull Canvas canvas, long now);
    }

    @NonNull private final View host;
    @NonNull private final String name;
    @NonNull private final Painter painter;
    @NonNull private final RectF at = new RectF();
    /** The box and the part in it (Android 10 on), and whether the bar's last draw used them. */
    @Nullable private Object box, node;
    private boolean apart;

    ItemNode(@NonNull View host, @NonNull String name, @NonNull Painter painter) {
        this.host = host;
        this.name = name;
        this.painter = painter;
    }

    /** As part of the bar's own draw. {@code alone}: into its node, which is then redrawn by itself. */
    void draw(@NonNull Canvas canvas, @NonNull RectF where, long now, boolean alone) {
        at.set(where);
        apart = alone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && canvas.isHardwareAccelerated();
        if (apart && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (node == null) {
                box = Node.make(name);
                node = Node.make(name + "Step");
            }
            Node.record(node, at, painter, now);
            Node.draw(box, node, at, canvas);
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && node != null) {
            Node.clear(box);
            Node.clear(node);
        }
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
            int wide = (int) Math.ceil(at.right) - left, high = (int) Math.ceil(at.bottom) - top;
            if (wide <= 0 || high <= 0) return;
            node.setPosition(0, 0, wide, high);
            Canvas canvas = node.beginRecording(wide, high);
            try {
                canvas.translate(-left, -top);
                painter.paint(canvas, now);
            } finally {
                node.endRecording();
            }
        }

        static void draw(@Nullable Object around, @Nullable Object held, @NonNull RectF at, @NonNull Canvas canvas) {
            RenderNode box = (RenderNode) around, node = (RenderNode) held;
            if (box == null || node == null || !node.hasDisplayList()) return;
            int left = (int) Math.floor(at.left), top = (int) Math.floor(at.top);
            boolean sized = box.getWidth() == node.getWidth() && box.getHeight() == node.getHeight();
            box.setPosition(left, top, left + node.getWidth(), top + node.getHeight());
            if (!sized || !box.hasDisplayList()) {
                box.beginRecording(node.getWidth(), node.getHeight()).drawRenderNode(node);
                box.endRecording();
            }
            canvas.drawRenderNode(box);
        }

        static void clear(@Nullable Object held) {
            if (held != null) ((RenderNode) held).discardDisplayList();
        }
    }
}
