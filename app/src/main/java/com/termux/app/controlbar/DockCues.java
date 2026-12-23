package com.termux.app.controlbar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AnimationSpeed;
import com.termux.app.ReducedMotion;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * The mode buttons of one bar: whether each is on, the glyph it wears for it, and the one
 * {@link DockCue} that may be playing on it. The bar draws the glyphs as icons and calls
 * {@link #beforeDraw} before each draw; a cue asks for its own next frame over its own cell and for
 * nothing once it has ended.
 */
final class DockCues {

    /** The bar the buttons stand on. */
    interface Stage {
        /** Where {@code mode}'s button stands, or null while it shows none that could play. */
        @Nullable RectF cell(@NonNull DockModes.Mode mode);

        /** Draws {@code cell} again, at the next frame when {@code onAnimation}. */
        void repaint(@NonNull RectF cell, boolean onAnimation);

        /** Whether the bar is on screen for the user to see a cue on. */
        boolean onScreen();

        /** Takes {@code cue}'s one showing; false when it was shown before. */
        boolean take(@NonNull DockCue cue);

        /** Whether a new pane goes on the right of the one in front, not below it. */
        boolean joinsBeside();

        int ink();

        int accent();

        float density();
    }

    /** How long a cue plays, ms. */
    static final long PLAY_MS = 1300L;

    @NonNull private final Context mContext;
    @NonNull private final Stage mStage;
    @NonNull private final Map<DockModes.Mode, DockCueGlyph> mGlyphs = new EnumMap<>(DockModes.Mode.class);
    @NonNull private DockModes mModes = DockModes.NONE;
    @Nullable private DockModes.Mode mPlaying;
    private long mStartMs = -1L;
    private long mPlayMs;

    DockCues(@NonNull Context context, @NonNull Stage stage) {
        mContext = context;
        mStage = stage;
    }

    /** Whether the launcher moves anything now: animations are on, here and on the phone. */
    static boolean mayMove(@NonNull Context context) {
        return ValueAnimator.areAnimatorsEnabled() && !AnimationSpeed.isOff(context) && !ReducedMotion.isEnabled(context);
    }

    /** Gives {@code mode}'s button its icons, and returns the glyph to draw for it. */
    @NonNull
    Drawable wear(@NonNull DockModes.Mode mode, @NonNull Drawable on, @NonNull Drawable off) {
        DockCueGlyph glyph = new DockCueGlyph(on, off);
        mGlyphs.put(mode, glyph);
        return glyph;
    }

    /** The glyph {@code act}'s button wears when it turns a mode on and off; null for any other. */
    @Nullable
    Drawable glyph(@NonNull com.termux.app.controlbar.dock.DockAct act) {
        DockModes.Mode mode = DockModes.Mode.of(act);
        return mode == null ? null : mGlyphs.get(mode);
    }

    /** Whether {@code act} turns a mode on and off, and it is on; null when it is no such button, or has none here. */
    @Nullable
    Boolean on(@NonNull com.termux.app.controlbar.dock.DockAct act) {
        DockModes.Mode mode = DockModes.Mode.of(act);
        return mode == null ? null : mModes.on(mode);
    }

    /**
     * The modes as they are now. The one just turned on or off plays its cue when it never has; a
     * mode turned again while its cue plays, or another place in front, ends it there.
     */
    boolean setModes(@NonNull DockModes modes) {
        DockModes before = mModes;
        if (before.equals(modes)) return false;
        mModes = modes;
        for (Map.Entry<DockModes.Mode, DockCueGlyph> each : mGlyphs.entrySet()) {
            Boolean on = modes.on(each.getKey());
            each.getValue().setOn(on == null || on);
        }
        DockModes.Mode playing = mPlaying;
        boolean again = playing != null && !Objects.equals(before.on(playing), modes.on(playing));
        if (again || before.place != modes.place) cancel();
        DockModes.Mode changed = modes.changedFrom(before);
        DockCue cue = changed == null || again ? null : DockCue.of(changed, modes.on(changed));
        if (cue == null || !mGlyphs.containsKey(cue.mode) || !mayMove(mContext) || !mStage.onScreen()) return true;
        RectF cell = mStage.cell(cue.mode);
        if (cell == null || !mStage.take(cue)) return true;
        cancel();
        mPlaying = cue.mode;
        mStartMs = -1L;
        mPlayMs = AnimationSpeed.scale(mContext, PLAY_MS);
        glyphOf(cue.mode).play(mContext, cue.scene(mStage.joinsBeside()), mStage.density());
        mStage.repaint(cell, false);
        return true;
    }

    /** Before the buttons draw: the cue one frame on. At rest nothing is asked. */
    void beforeDraw() {
        DockModes.Mode mode = mPlaying;
        if (mode == null) return;
        RectF cell = mStage.cell(mode);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (mStartMs < 0L) mStartMs = now;
        float t = mPlayMs <= 0L ? 1f : (now - mStartMs) / (float) mPlayMs;
        if (cell == null || t >= 1f) {
            // This draw shows the icon already.
            mPlaying = null;
            glyphOf(mode).rest();
            return;
        }
        glyphOf(mode).at(Math.max(0f, t), cell.width(), mStage.ink(), mStage.accent());
        mStage.repaint(cell, true);
    }

    /** Ends the cue where it is: the button wears its icon again. */
    void cancel() {
        DockModes.Mode mode = mPlaying;
        if (mode == null) return;
        mPlaying = null;
        glyphOf(mode).rest();
        RectF cell = mStage.cell(mode);
        if (cell != null) mStage.repaint(cell, false);
    }

    /** The mode whose cue is playing, or null. */
    @Nullable
    DockModes.Mode playing() {
        return mPlaying;
    }

    @NonNull
    private DockCueGlyph glyphOf(@NonNull DockModes.Mode mode) {
        return Objects.requireNonNull(mGlyphs.get(mode));
    }
}
