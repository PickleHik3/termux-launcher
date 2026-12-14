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
 * Depth effects as edit mode changes them: the switch, how much stays in front, the taps that
 * choose the subject, the wallpaper clock, Move with the phone and Also on the lock screen. Nothing
 * is written while edit mode is open; each change previews and is one Undo step
 * ({@link WallpaperSteps}), and Done writes what {@link #now} holds. Pure; main thread.
 *
 * <p>A drag (the clock's height, the In front slider) previews as it moves ({@link #preview}) and
 * becomes one step when the finger lifts ({@link #settle}).</p>
 */
public final class DepthDraft {

    /** One look of Depth effects; immutable. */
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
        @NonNull public final LayeredStore.Clock clock;
        /** Parallax: the layers move with the phone. */
        public final boolean tilt;
        /** How far they move, 0..1 ({@link LayeredStore.Choices#parallax}). */
        public final float strength;
        public final boolean lock;
        /** The taps that put things in front or take them out, oldest first. */
        @NonNull public final List<LayeredTaps.Tap> taps;

        public Values(boolean on, @NonNull String id, @Nullable File photo, float level,
                      @NonNull LayeredStore.Clock clock, boolean tilt, boolean lock,
                      @NonNull List<LayeredTaps.Tap> taps) {
            this(on, id, photo, level, clock, tilt, LayeredStore.Choices.DEFAULT_PARALLAX, lock, taps);
        }

        public Values(boolean on, @NonNull String id, @Nullable File photo, float level,
                      @NonNull LayeredStore.Clock clock, boolean tilt, float strength, boolean lock,
                      @NonNull List<LayeredTaps.Tap> taps) {
            this.on = on;
            this.id = id;
            this.photo = photo;
            this.level = level;
            this.clock = clock;
            this.tilt = tilt;
            this.strength = Float.isNaN(strength) ? LayeredStore.Choices.DEFAULT_PARALLAX
                : Math.max(0f, Math.min(1f, strength));
            this.lock = lock;
            this.taps = Collections.unmodifiableList(new ArrayList<>(taps));
        }

        /** True when {@link #level} asks for the default cut. */
        public boolean defaultLevel() {
            return level == DEFAULT_LEVEL;
        }

        /** Off, with no Layered photo and a made photo's defaults. */
        @NonNull
        public static Values off() {
            return new Values(false, "", null, Float.NaN, LayeredStore.Clock.NEW_MAKE, false, false,
                Collections.<LayeredTaps.Tap>emptyList());
        }

        /** As Layered photo {@code id}'s {@code choices} hold it, switched {@code on}, made from {@code photo}. */
        @NonNull
        public static Values of(boolean on, @NonNull String id, @Nullable File photo,
                                @Nullable LayeredStore.Choices choices) {
            if (choices == null) {
                return new Values(on, id, photo, Float.NaN, LayeredStore.Clock.NEW_MAKE, false, false,
                    Collections.<LayeredTaps.Tap>emptyList());
            }
            return new Values(on, id, photo, choices.level, choices.clock, choices.tilt, choices.parallax,
                choices.lock, choices.taps);
        }

        @NonNull public Values withOn(boolean value) {
            return new Values(value, id, photo, level, clock, tilt, strength, lock, taps);
        }

        @NonNull public Values withLevel(float value) {
            return new Values(on, id, photo, value, clock, tilt, strength, lock, taps);
        }

        @NonNull public Values withClock(@NonNull LayeredStore.Clock value) {
            return new Values(on, id, photo, level, value, tilt, strength, lock, taps);
        }

        @NonNull public Values withTilt(boolean value) {
            return new Values(on, id, photo, level, clock, value, strength, lock, taps);
        }

        @NonNull public Values withStrength(float value) {
            return new Values(on, id, photo, level, clock, tilt, value, lock, taps);
        }

        @NonNull public Values withLock(boolean value) {
            return new Values(on, id, photo, level, clock, tilt, strength, value, taps);
        }

        @NonNull public Values withTaps(@NonNull List<LayeredTaps.Tap> value) {
            return new Values(on, id, photo, level, clock, tilt, strength, lock, value);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Values)) return false;
            Values v = (Values) o;
            return on == v.on && id.equals(v.id) && java.util.Objects.equals(photo, v.photo)
                && Float.compare(level, v.level) == 0 && clock.equals(v.clock) && tilt == v.tilt
                && Float.compare(strength, v.strength) == 0 && lock == v.lock && taps.equals(v.taps);
        }

        @Override
        public int hashCode() {
            int h = (on ? 1 : 0) * 31 + id.hashCode();
            h = h * 31 + java.util.Objects.hashCode(photo);
            h = h * 31 + Float.floatToIntBits(level);
            h = h * 31 + clock.hashCode();
            h = h * 31 + (tilt ? 1 : 0);
            h = h * 31 + Float.floatToIntBits(strength);
            h = h * 31 + (lock ? 1 : 0);
            return h * 31 + taps.hashCode();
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
