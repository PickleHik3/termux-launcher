package com.termux.app.sight;

import android.graphics.Bitmap;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.Consumer;

/** EXPERIMENT: a picture of a place that is not in front. */
public final class PlaceSight {
    /** What moves the launcher there and back with nothing drawn between. */
    public interface Mover {
        boolean go(@NonNull String place);
        void back();
        void flush();
    }

    @Nullable private static Mover sMover;
    @Nullable private static View sRoot;

    private PlaceSight() {
    }

    public static void set(@Nullable View root, @Nullable Mover mover) {
        sRoot = root;
        sMover = mover;
    }

    /** Main thread; what it did, in ms, or why not. */
    @NonNull
    public static String take(@NonNull String place, float scale, @NonNull Consumer<Bitmap> done) {
        String[] did = new String[1];
        com.termux.app.window.AtOnce.run(() -> did[0] = now(place, scale, done));
        return did[0];
    }

    @NonNull
    private static String now(@NonNull String place, float scale, @NonNull Consumer<Bitmap> done) {
        View root = sRoot;
        Mover mover = sMover;
        if (root == null || mover == null) return "no launcher";
        long a = System.nanoTime();
        boolean moved = !place.isEmpty();
        if (moved && !mover.go(place)) return "no place";
        try {
            mover.flush();
            layOut(root);
            mover.flush();
            long b = System.nanoTime();
            WindowPicture.take(root, scale, done);
            long c = System.nanoTime();
            return "there " + (b - a) / 1000000 + " record " + (c - b) / 1000000;
        } finally {
            if (moved) {
                mover.back();
                mover.flush();
                layOut(root);
                mover.flush();
            }
        }
    }

    private static void layOut(@NonNull View root) {
        if (!root.isLayoutRequested()) return;
        root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
        root.layout(root.getLeft(), root.getTop(), root.getRight(), root.getBottom());
    }
}
