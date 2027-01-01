package com.termux.app.sight;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.MotionLog;
import com.termux.app.window.AtOnce;
import com.termux.terminal.TerminalSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A picture of any place of the launcher, in front or not. For one that is not, the launcher goes there, is laid out and
 * recorded, and is back where it was, all in one step of the main thread: the screen draws nothing of it. What a terminal
 * shows is left out unless the one who asks may read it. Main thread only.
 */
public final class PlaceSight {
    private static final String LOG_TAG = "PlaceSight";
    /** As tall as a model reads small text off. */
    private static final int MOST_PX = 1600;
    /** What a layout places may ask for another: the title line under the top bar takes three. */
    private static final int MOST_PASSES = 4;
    /** How long a launcher that moves, or is being touched, is waited for, and how often it is asked. */
    private static final long WAIT_MS = 4000L, AGAIN_MS = 120L;
    /** A picture nobody fetched goes after this. */
    private static final long KEPT_MS = 60L * 60L * 1000L;

    /** The launcher's window, as it is asked to stand elsewhere for a moment. */
    public interface Launcher {
        /** The window's outermost view. */
        @Nullable View root();
        /** What keeps it from standing elsewhere now and ends by itself, in words for who asks; null for nothing. */
        @Nullable String busy();
        /** What covers every place until somebody closes it, in words for who asks; null for nothing. */
        @Nullable String covered();
        /** Goes to {@code place}, at once; false where there is none. */
        boolean go(@NonNull SightPlace place);
        /** Remembers where the user is; what it gives puts everything back as it was then. */
        @NonNull Runnable stand();
        /** Runs what waits for the next frame, now. */
        void settle();
        /** What the panes in sight hold that the one who asks may not read. */
        @NonNull List<View> unread(@NonNull Predicate<TerminalSession> mayRead);
    }

    /** What came of a look: a picture in a file of the launcher's own, or why there is none. */
    public static final class Seen {
        @Nullable public final File picture;
        public final int width, height;
        /** Whether a terminal's text was left out. */
        public final boolean leftOut;
        @NonNull public final String problem;

        public Seen(@Nullable File picture, int width, int height, boolean leftOut, @NonNull String problem) {
            this.picture = picture;
            this.width = width;
            this.height = height;
            this.leftOut = leftOut;
            this.problem = problem;
        }

        @NonNull
        public static Seen none(@NonNull String problem) {
            return new Seen(null, 0, 0, false, problem);
        }
    }

    @Nullable private static Launcher sLauncher;

    private PlaceSight() {
    }

    /** The launcher on this phone now, null once it goes. */
    public static void set(@Nullable Launcher launcher) {
        sLauncher = launcher;
    }

    /** Forgets {@code launcher}, unless another has taken its place since. */
    public static void drop(@Nullable Launcher launcher) {
        if (sLauncher == launcher) sLauncher = null;
    }

    /** {@code done} hears it once, on any thread. */
    public static void look(@NonNull Context context, @NonNull SightPlace place, @NonNull Predicate<TerminalSession> mayRead,
                            @NonNull Consumer<Seen> done) {
        long until = SystemClock.uptimeMillis() + WAIT_MS;
        new Handler(Looper.getMainLooper()).post(() -> look(context.getApplicationContext(), place, mayRead, done, until));
    }

    private static void look(Context context, SightPlace place, Predicate<TerminalSession> mayRead, Consumer<Seen> done, long until) {
        Launcher launcher = sLauncher;
        View root = launcher == null ? null : launcher.root();
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0 || !root.isAttachedToWindow()) {
            done.accept(Seen.none("The launcher is not open."));
            return;
        }
        String busy = launcher.busy();
        if (busy != null) {
            if (SystemClock.uptimeMillis() >= until) done.accept(Seen.none(busy));
            else new Handler(Looper.getMainLooper()).postDelayed(() -> look(context, place, mayRead, done, until), AGAIN_MS);
            return;
        }
        String covered = place.kind == SightPlace.Kind.FRONT ? null : launcher.covered();
        if (covered != null) {
            done.accept(Seen.none(covered));
            return;
        }
        long began = SystemClock.uptimeMillis();
        AtOnce.run(() -> visit(context, launcher, root, place, mayRead, done));
        // All the launcher stood still for, the way back with it.
        if (MotionLog.enabled) MotionLog.log("sight", "place=" + place.kind + place.number + " ms=" + (SystemClock.uptimeMillis() - began));
    }

    private static void visit(Context context, Launcher launcher, View root, SightPlace place, Predicate<TerminalSession> mayRead,
                              Consumer<Seen> done) {
        float scale = Math.min(1f, (float) MOST_PX / Math.max(root.getWidth(), root.getHeight()));
        if (place.kind == SightPlace.Kind.FRONT) {
            record(context, launcher, root, scale, mayRead, done);
            return;
        }
        Runnable back = launcher.stand();
        try {
            if (!launcher.go(place)) {
                done.accept(Seen.none("There is no such place now."));
                return;
            }
            layOut(launcher, root);
            // A centred line of text is scrolled to where it is seen only here.
            root.getViewTreeObserver().dispatchOnPreDraw();
            record(context, launcher, root, scale, mayRead, done);
        } finally {
            back.run();
            layOut(launcher, root);
        }
    }

    private static void record(Context context, Launcher launcher, View root, float scale, Predicate<TerminalSession> mayRead,
                               Consumer<Seen> done) {
        List<View> unread = launcher.unread(mayRead);
        float[] was = new float[unread.size()];
        for (int i = 0; i < was.length; i++) was[i] = hide(unread.get(i));
        try {
            WindowPicture.take(root, scale, bitmap -> done.accept(keep(context, bitmap, !unread.isEmpty())));
        } finally {
            for (int i = 0; i < was.length; i++) show(unread.get(i), was[i]);
        }
    }

    /** Nobody else writes the one it uses from Android 10 on, so nothing that fades is disturbed. */
    private static float hide(@NonNull View view) {
        boolean own = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        float was = own ? view.getTransitionAlpha() : view.getAlpha();
        show(view, 0f);
        return was;
    }

    private static void show(@NonNull View view, float alpha) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) view.setTransitionAlpha(alpha);
        else view.setAlpha(alpha);
    }

    /** What the screen's next frame would do: what waits for it, the sizes and places, and what reads those. */
    private static void layOut(@NonNull Launcher launcher, @NonNull View root) {
        boolean again = true;
        for (int pass = 0; again && pass < MOST_PASSES; pass++) {
            launcher.settle();
            if (root.isLayoutRequested()) {
                root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
                root.layout(root.getLeft(), root.getTop(), root.getRight(), root.getBottom());
            }
            again = AtOnce.afterLayout() || root.isLayoutRequested();
        }
        launcher.settle();
    }

    @NonNull
    private static Seen keep(@NonNull Context context, @Nullable Bitmap bitmap, boolean leftOut) {
        if (bitmap == null) return Seen.none("The picture could not be made.");
        File folder = new File(context.getCacheDir(), "sight");
        File file = new File(folder, UUID.randomUUID() + ".png");
        try {
            forgetOld(folder);
            if (!folder.isDirectory() && !folder.mkdirs()) return Seen.none("The picture could not be kept.");
            try (OutputStream out = new FileOutputStream(file)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return Seen.none("The picture could not be kept.");
            }
            return new Seen(file, bitmap.getWidth(), bitmap.getHeight(), leftOut, "");
        } catch (IOException e) {
            Log.w(LOG_TAG, "No picture", e);
            return Seen.none("The picture could not be kept.");
        } finally {
            bitmap.recycle();
        }
    }

    private static void forgetOld(@NonNull File folder) {
        File[] kept = folder.listFiles();
        long now = System.currentTimeMillis();
        for (int i = 0; kept != null && i < kept.length; i++) {
            //noinspection ResultOfMethodCallIgnored
            if (now - kept[i].lastModified() > KEPT_MS) kept[i].delete();
        }
    }
}
