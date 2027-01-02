package com.termux.app.sight;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.MotionLog;
import com.termux.app.window.AtOnce;
import com.termux.terminal.TerminalSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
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
    private static final int MOST_PASSES = 8;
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
        /** Whether it is being built or dressed anew, as after a change of the theme, and is not yet as it will be. */
        boolean comes();
        /** What keeps {@code place} from being seen until somebody closes it, in words for who asks; null for nothing. */
        @Nullable String covered(@NonNull SightPlace place);
        /** Goes to {@code place}, at once; false where there is none. */
        boolean go(@NonNull SightPlace place);
        /** Remembers where the user is, and takes away what stands over the places only while they type. */
        @NonNull Stand stand();
        /** Runs what waits for the next frame, now. */
        void settle();
        /** Something was hidden or shown where it stands: glass that shows it takes it anew at the next {@link #settle}. */
        void glassAnew();
        /** What draws a terminal's text, or an app's, that the one who asks may not read: in sight or not. */
        @NonNull Collection<View> unread(@NonNull Predicate<TerminalSession> mayRead);
    }

    /** Something the launcher is drawn with for the length of a look, and not before or after. */
    public interface Trial {
        void on();
        void off();
    }

    /** Where the user was when a look began. */
    public interface Stand {
        /** Puts everything back as it was. */
        void back();
        /** That is laid out again: lets go of what was held still meanwhile. */
        void landed();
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
        look(context, place, null, mayRead, done);
    }

    /** {@code trial}: what the place, which is not {@link SightPlace.Kind#FRONT}, is seen with; null as it is. */
    public static void look(@NonNull Context context, @NonNull SightPlace place, @Nullable Trial trial, @NonNull Predicate<TerminalSession> mayRead,
                            @NonNull Consumer<Seen> done) {
        long until = SystemClock.uptimeMillis() + WAIT_MS;
        new Handler(Looper.getMainLooper()).post(() -> look(context.getApplicationContext(), place, trial, mayRead, done, until));
    }

    private static void look(Context context, SightPlace place, Trial trial, Predicate<TerminalSession> mayRead, Consumer<Seen> done, long until) {
        Launcher launcher = sLauncher;
        if (launcher != null && launcher.comes() && SystemClock.uptimeMillis() < until) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> look(context, place, trial, mayRead, done, until), AGAIN_MS);
            return;
        }
        View root = launcher == null ? null : launcher.root();
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0 || !root.isAttachedToWindow()) {
            done.accept(Seen.none("The launcher is not open."));
            return;
        }
        String busy = launcher.busy();
        if (busy != null) {
            if (SystemClock.uptimeMillis() >= until) done.accept(Seen.none(busy));
            else new Handler(Looper.getMainLooper()).postDelayed(() -> look(context, place, trial, mayRead, done, until), AGAIN_MS);
            return;
        }
        String covered = launcher.covered(place);
        if (covered != null) {
            done.accept(Seen.none(covered));
            return;
        }
        long began = SystemClock.uptimeMillis();
        AtOnce.run(() -> visit(context, launcher, root, place, trial, mayRead, done));
        // All the launcher stood still for, the way back with it.
        if (MotionLog.enabled) MotionLog.log("sight", "place=" + place.kind + place.number + " ms=" + (SystemClock.uptimeMillis() - began));
    }

    private static void visit(Context context, Launcher launcher, View root, SightPlace place, Trial trial, Predicate<TerminalSession> mayRead,
                              Consumer<Seen> done) {
        float scale = Math.min(1f, (float) MOST_PX / Math.max(root.getWidth(), root.getHeight()));
        Unread unread = new Unread(launcher, mayRead);
        if (place.kind == SightPlace.Kind.FRONT) {
            try {
                // Glass that shows what lies under it shows none of their text either.
                if (unread.hide()) launcher.settle();
                record(context, root, scale, unread, done);
            } finally {
                if (unread.show()) launcher.settle();
            }
            return;
        }
        View typedIn = root.findFocus();
        int focusable = root instanceof ViewGroup ? ((ViewGroup) root).getDescendantFocusability() : 0;
        if (root instanceof ViewGroup) ((ViewGroup) root).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        Stand stand = launcher.stand();
        try {
            if (trial != null) trial.on();
            if (!launcher.go(place)) {
                done.accept(Seen.none("There is no such place now."));
                return;
            }
            layOut(launcher, root, unread);
            // A centred line of text is scrolled to where it is seen only here.
            root.getViewTreeObserver().dispatchOnPreDraw();
            if (unread.hide()) launcher.settle();
            record(context, root, scale, unread, done);
        } finally {
            unread.show();
            if (trial != null) trial.off();
            stand.back();
            layOut(launcher, root, null);
            stand.landed();
            if (root instanceof ViewGroup) ((ViewGroup) root).setDescendantFocusability(focusable);
            if (typedIn != null && typedIn != root.findFocus()) typedIn.requestFocus();
        }
    }

    private static void record(Context context, View root, float scale, Unread unread, Consumer<Seen> done) {
        boolean leftOut = unread.any();
        WindowPicture.take(root, scale, bitmap -> done.accept(keep(context, bitmap, leftOut)));
    }

    /** What the one who asks may not read, out of sight for the length of a look. */
    private static final class Unread {
        private final Launcher launcher;
        private final Predicate<TerminalSession> mayRead;
        private final Map<View, Float> was = new LinkedHashMap<>();

        Unread(Launcher launcher, Predicate<TerminalSession> mayRead) {
            this.launcher = launcher;
            this.mayRead = mayRead;
        }

        /** Hides what is not hidden yet: a layout may bring more. Whether there was any. */
        boolean hide() {
            boolean any = false;
            for (View each : launcher.unread(mayRead)) {
                if (was.containsKey(each)) continue;
                was.put(each, PlaceSight.hide(each));
                any = true;
            }
            if (any) launcher.glassAnew();
            return any;
        }

        boolean any() {
            for (View each : was.keySet()) if (stands(each)) return true;
            return false;
        }

        /**
         * Whether {@code view} is drawn in the window: a page that waits out of sight stands beside it, or is drawn as
         * nothing. The window itself is not asked, as Android has it out of sight behind another app's.
         */
        private static boolean stands(View view) {
            View root = view.getRootView();
            int[] at = new int[2];
            view.getLocationInWindow(at);
            if (!new Rect(at[0], at[1], at[0] + view.getWidth(), at[1] + view.getHeight()).intersect(0, 0, root.getWidth(), root.getHeight())) return false;
            if (view.getVisibility() != View.VISIBLE) return false;
            for (ViewParent up = view.getParent(); up instanceof View && up != root; up = up.getParent()) {
                if (((View) up).getVisibility() != View.VISIBLE || ((View) up).getAlpha() <= 0f) return false;
            }
            return true;
        }

        boolean show() {
            boolean any = !was.isEmpty();
            for (Map.Entry<View, Float> each : was.entrySet()) PlaceSight.show(each.getKey(), each.getValue());
            was.clear();
            if (any) launcher.glassAnew();
            return any;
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

    /** What the screen's next frames would do, until one has nothing to do: what waits for it, the sizes and places, and what reads those. */
    private static void layOut(@NonNull Launcher launcher, @NonNull View root, @Nullable Unread unread) {
        for (int pass = 0; pass < MOST_PASSES; pass++) {
            if (unread != null) unread.hide();
            launcher.settle();
            boolean asked = root.isLayoutRequested();
            if (asked) {
                root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
                root.layout(root.getLeft(), root.getTop(), root.getRight(), root.getBottom());
            }
            boolean later = AtOnce.afterLayout();
            if (!asked && !later) return;
        }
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
