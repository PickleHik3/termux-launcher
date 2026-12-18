package com.termux.app.chrome.wallpaper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredStore;
import com.termux.ai.LayeredTaps;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Depth effects as edit mode changes them: the switch, the front of the photo (how much stands in
 * front, the taps that choose it) and Depth effects' look ({@link DepthLook}: the wallpaper clock,
 * Tilt and its strength, Lock screen), which is the launcher's and carries to the next photo.
 * Nothing is written while edit mode is open; each change previews and is one Undo step
 * ({@link WallpaperSteps}), and Done writes what {@link #now} holds. Pure; main thread.
 *
 * <p>A drag (the clock's place, a slider) previews as it moves ({@link #preview}) and becomes one
 * step when the finger lifts ({@link #settle}).</p>
 */
public final class DepthDraft {

    /** One state of Depth effects; immutable. */
    public static final class Values {
        /** {@link #level} for "the default the depth map gives"; no real level is negative. */
        public static final float DEFAULT_LEVEL = -1f;

        /** Depth effects is on for the photo. */
        public final boolean on;
        /** The Layered photo these values are for; empty while none is made. */
        @NonNull public final String id;
        /**
         * The tried photo that Layered photo was made from, or null for the picture the phone has.
         * Done sets these values only when the photo it sets is this one.
         */
        @Nullable public final File photo;
        /**
         * Where a depth cut is taken (0..1). NaN: none stored (a subject-model front, or an older
         * make); {@link #DEFAULT_LEVEL}: the reset arrow asked for the level a make takes from the
         * depth map, which is only known where the map is read.
         */
        public final float level;
        /** The taps that put things in front or take them out, oldest first. */
        @NonNull public final List<LayeredTaps.Tap> taps;
        /** Depth effects' look: the launcher's, whichever photo these values are for. */
        @NonNull public final DepthLook look;

        public Values(boolean on, @NonNull String id, @Nullable File photo, float level,
                      @NonNull List<LayeredTaps.Tap> taps, @NonNull DepthLook look) {
            this.on = on;
            this.id = id;
            this.photo = photo;
            this.level = level;
            this.taps = Collections.unmodifiableList(new ArrayList<>(taps));
            this.look = look;
        }

        /** True when {@link #level} asks for the default cut. */
        public boolean defaultLevel() {
            return level == DEFAULT_LEVEL;
        }

        /** Off, with no Layered photo, wearing {@code look}. */
        @NonNull
        public static Values off(@NonNull DepthLook look) {
            return new Values(false, "", null, Float.NaN, Collections.<LayeredTaps.Tap>emptyList(), look);
        }

        /**
         * Layered photo {@code id}, made from {@code photo}, switched {@code on}: its front as its
         * {@code choices} hold it, wearing {@code look}.
         */
        @NonNull
        public static Values of(boolean on, @NonNull String id, @Nullable File photo,
                                @Nullable LayeredStore.Choices choices, @NonNull DepthLook look) {
            if (choices == null) {
                return new Values(on, id, photo, Float.NaN, Collections.<LayeredTaps.Tap>emptyList(), look);
            }
            return new Values(on, id, photo, choices.level, choices.taps, look);
        }

        @NonNull public Values withOn(boolean value) {
            return new Values(value, id, photo, level, taps, look);
        }

        @NonNull public Values withLevel(float value) {
            return new Values(on, id, photo, value, taps, look);
        }

        @NonNull public Values withTaps(@NonNull List<LayeredTaps.Tap> value) {
            return new Values(on, id, photo, level, value, look);
        }

        @NonNull public Values withLook(@NonNull DepthLook value) {
            return new Values(on, id, photo, level, taps, value);
        }

        @NonNull public Values withClock(@NonNull WallpaperClock value) {
            return withLook(look.withClock(value));
        }

        @NonNull public Values withTilt(boolean value) {
            return withLook(look.withTilt(value));
        }

        @NonNull public Values withStrength(float value) {
            return withLook(look.withStrength(value));
        }

        @NonNull public Values withLock(boolean value) {
            return withLook(look.withLock(value));
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Values)) return false;
            Values v = (Values) o;
            return on == v.on && id.equals(v.id) && java.util.Objects.equals(photo, v.photo)
                && Float.compare(level, v.level) == 0 && taps.equals(v.taps) && look.equals(v.look);
        }

        @Override
        public int hashCode() {
            int h = (on ? 1 : 0) * 31 + id.hashCode();
            h = h * 31 + java.util.Objects.hashCode(photo);
            h = h * 31 + Float.floatToIntBits(level);
            h = h * 31 + taps.hashCode();
            return h * 31 + look.hashCode();
        }
    }

    /** Where a change goes as a step: the one Undo journal's wallpaper domain. */
    public interface Steps {
        /** Records the step; the answer says whether it still stands in the journal (false once undone or dropped). */
        @NonNull java.util.function.BooleanSupplier record(@NonNull WallpaperSteps.Back back);
    }

    /** Hears every change, a step's undo included, to preview it. */
    public interface Listener {
        void changed(@NonNull Values now, @NonNull Values was);
    }

    @NonNull private final Listener mListener;
    @Nullable private Values mSaved;
    @Nullable private Values mNow;
    /** What a drag in progress started from; null while none is. */
    @Nullable private Values mDragFrom;
    /** The looks the steps still standing go back to, oldest first: a step's way back, as data. */
    @NonNull private final List<Back> mBacks = new ArrayList<>();

    /** One step's way back as data, and whether the journal still holds the step. */
    private static final class Back {
        @NonNull final Values values;
        @NonNull java.util.function.BooleanSupplier standing = () -> false;

        Back(@NonNull Values values) {
            this.values = values;
        }
    }

    public DepthDraft(@NonNull Listener listener) {
        mListener = listener;
    }

    /** Edit mode opened on {@code saved}: what Depth effects is on the phone now. */
    @MainThread
    public void open(@NonNull Values saved) {
        mSaved = saved;
        mNow = saved;
        mDragFrom = null;
    }

    /** Edit mode closed: the draft is let go. */
    @MainThread
    public void close() {
        mSaved = null;
        mNow = null;
        mDragFrom = null;
        mBacks.clear();
    }

    /**
     * The draft as plain data for a rebuilt window's draft to {@link #takeBack}: what is on the
     * phone, what the screen shows and the looks its steps go back to. Null when closed or nothing
     * was changed.
     */
    @Nullable
    public Carried carry() {
        if (mSaved == null || mNow == null) return null;
        // Only the steps the journal still holds: one undone, or one it dropped, is not carried.
        List<Values> live = new ArrayList<>();
        for (Back back : mBacks) if (back.standing.getAsBoolean()) live.add(back.values);
        if (live.isEmpty()) return null;
        return new Carried(mSaved, mNow, live);
    }

    /**
     * Continues the draft {@code carried} over a rebuilt window: the screen shows where it stood
     * and each step is recorded again in {@code steps}, oldest first, bound to this draft.
     */
    @MainThread
    public void takeBack(@NonNull Carried carried, @NonNull Steps steps) {
        if (mNow == null) return;
        mSaved = carried.saved;
        mDragFrom = null;
        mBacks.clear();
        set(carried.now);
        for (Values back : carried.backs) recordBack(back, steps);
    }

    /** A draft carried over a rebuild of the window; immutable. */
    public static final class Carried {
        @NonNull final Values saved;
        @NonNull final Values now;
        @NonNull final List<Values> backs;

        Carried(@NonNull Values saved, @NonNull Values now, @NonNull List<Values> backs) {
            this.saved = saved;
            this.now = now;
            this.backs = Collections.unmodifiableList(new ArrayList<>(backs));
        }

        /** What was on the phone when the visit opened. */
        @NonNull public Values saved() {
            return saved;
        }

        /** Every Layered photo the carried looks name. */
        @NonNull
        public java.util.Set<String> ids() {
            java.util.Set<String> out = new java.util.LinkedHashSet<>();
            if (!saved.id.isEmpty()) out.add(saved.id);
            if (!now.id.isEmpty()) out.add(now.id);
            for (Values back : backs) if (!back.id.isEmpty()) out.add(back.id);
            return out;
        }
    }

    public boolean isOpen() {
        return mNow != null;
    }

    /** What is on the phone; null while closed. */
    @Nullable
    public Values saved() {
        return mSaved;
    }

    /** What the live screen shows; null while closed. */
    @Nullable
    public Values now() {
        return mNow;
    }

    /** True when Done has something to write. */
    public boolean changed() {
        return mNow != null && !mNow.equals(mSaved);
    }

    /** One change, one step; false when it changes nothing or the draft is closed. */
    @MainThread
    public boolean change(@NonNull Values next, @NonNull Steps steps) {
        settle(steps);
        Values was = mNow;
        if (was == null || next.equals(was)) return false;
        set(next);
        recordBack(was, steps);
        return true;
    }

    /** A drag shows {@code next}; the step is made by {@link #settle}. */
    @MainThread
    public void preview(@NonNull Values next) {
        Values was = mNow;
        if (was == null || next.equals(was)) return;
        if (mDragFrom == null) mDragFrom = was;
        set(next);
    }

    /** The drag ended: one step back to where it started, when it moved anything. */
    @MainThread
    public void settle(@NonNull Steps steps) {
        Values from = mDragFrom;
        mDragFrom = null;
        if (from == null || mNow == null || from.equals(mNow)) return;
        recordBack(from, steps);
    }

    /** The drag was cancelled: back to where it started, no step. */
    @MainThread
    public void cancelDrag() {
        Values from = mDragFrom;
        mDragFrom = null;
        if (from != null && mNow != null) set(from);
    }

    private void recordBack(@NonNull Values back, @NonNull Steps steps) {
        final Back entry = new Back(back);
        entry.standing = steps.record(() -> {
            if (mNow == null) return false;
            set(back);
            return true;
        });
        // Steps undone or dropped since go from the list; it never outgrows the journal's bound.
        for (int i = mBacks.size() - 1; i >= 0; i--) if (!mBacks.get(i).standing.getAsBoolean()) mBacks.remove(i);
        mBacks.add(entry);
        while (mBacks.size() > com.termux.app.journal.EditJournal.MAX_ENTRIES) mBacks.remove(0);
    }

    private void set(@NonNull Values next) {
        Values was = mNow;
        mNow = next;
        if (was != null) mListener.changed(next, was);
    }
}
