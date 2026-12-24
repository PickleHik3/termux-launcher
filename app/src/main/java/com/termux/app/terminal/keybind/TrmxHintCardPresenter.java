package com.termux.app.terminal.keybind;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.leader.Leader;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.app.terminal.TerminalKeyBindingResolver;
import com.termux.launcherctl.LauncherToolRegistry;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/**
 * When the Trmx key's hint strip is up (ADR 0042),
 * and which layer it shows: the plain keys, or the shifted ones while a Shift is down.
 * Holding the leader slides it out: the Trmx key held on the launcher keyboard (at once: the
 * keyboard's hold has already waited), the leader held on a hardware keyboard (Ctrl+Alt with the
 * Trmx key as leader) or a held Super, both after {@link #HOLD_DELAY_MS} so a quick chord never
 * flashes it. A chord fired while it shows takes it down, and it stays down until every leader is
 * let go; letting go takes it down too. A quick tap of Super is not a hold: it keeps its meaning
 * (the bar's search), which {@link #setSuperHeld} reports to the caller. Super is no leader
 * (ADR 0042): its keys fire the card's chords only while the card shows ({@link
 * com.termux.app.leader.SuperKeys}).
 */
public final class TrmxHintCardPresenter implements com.termux.app.leader.SuperKeys.Card {

    /** How long a hardware leader or Super is held before the card shows. */
    public static final long HOLD_DELAY_MS = 400L;

    /** What is holding the card up; the header names it. */
    public enum Source { TRMX_KEY, HARDWARE, ONSCREEN, SUPER }

    /** The card on screen. */
    public interface Surface {
        /**
         * Shows (or redraws) the strip under {@code leaderName}: {@code sections} is the layer
         * Shift picks now, {@code shift} says whether it is the shifted one, and {@code more}
         * whether holding Shift would show another.
         */
        void show(@NonNull String leaderName, @NonNull List<TrmxHintCard.Section> sections,
                  boolean shift, boolean more);

        /** The chord {@code chord} (the stroke after the leader) just ran: its row lights as the strip goes. */
        default void light(@NonNull String chord) {}

        void hide();

        boolean isShowing();
    }

    /** Delayed work, so the hold can be driven by a fake clock. */
    public interface Scheduler {
        void postDelayed(@NonNull Runnable runnable, long delayMs);

        void remove(@NonNull Runnable runnable);
    }

    /** What is bound one key past a prefix, i.e. {@link TerminalKeyBindingResolver} in production. */
    public interface Hints {
        @NonNull Map<String, TerminalKeyBindingResolver.Hint> hintsForPrefix(@NonNull String prefix);

        /** The leader bindings are typed under, which decides what a held keyboard is asking. */
        @NonNull
        default Leader leader() {
            return Leader.TRMX_KEY;
        }
    }

    /** The live resolver under the dispatcher's current action context. */
    @NonNull
    public static Hints resolverHints() {
        return new Hints() {
            @NonNull
            @Override
            public Map<String, TerminalKeyBindingResolver.Hint> hintsForPrefix(
                    @NonNull String prefix) {
                return TerminalKeyBindingResolver.getInstance()
                    .hintsForPrefix(prefix, TerminalActionDispatcher.getInstance().actionContext());
            }

            @NonNull
            @Override
            public Leader leader() {
                return TerminalKeyBindingResolver.getInstance().leader();
            }
        };
    }

    /** A binding's words: its {@code --label}, else the tool's title, else the tool's id. */
    @NonNull
    public static String registryLabel(@NonNull Context context, @NonNull String toolName,
                                       @Nullable String bindingLabel) {
        if (bindingLabel != null && !bindingLabel.isEmpty()) return bindingLabel;
        LauncherToolRegistry.ToolMetadata tool =
            LauncherToolRegistry.getInstance().getTool(toolName);
        if (tool != null && tool.titleRes != 0)
            return context.getString(tool.titleRes);
        return toolName;
    }

    @NonNull private final Surface mSurface;
    @NonNull private final Scheduler mScheduler;
    @NonNull private final Hints mHints;
    @NonNull private final TrmxHintCard.Labels mLabels;
    private final EnumSet<Source> mHeld = EnumSet.noneOf(Source.class);
    /** A chord ran under this hold: the card stays down until every leader is let go. */
    private boolean mSpent;
    /** The card showed during the current Super hold, so its release is no tap. */
    private boolean mShownForSuper;
    @Nullable private Source mPendingSource;
    /** Who the strip on screen was shown for; a change of Shift redraws it under the same name. */
    @Nullable private Source mShownSource;
    private boolean mOnScreenShift;
    private boolean mHardwareShift;

    private final Runnable mShowLater = () -> {
        Source source = mPendingSource;
        mPendingSource = null;
        if (source != null && mHeld.contains(source)) show(source);
    };

    public TrmxHintCardPresenter(@NonNull Surface surface,
                                 @NonNull Scheduler scheduler,
                                 @NonNull Hints hints,
                                 @NonNull TrmxHintCard.Labels labels) {
        mSurface = surface;
        mScheduler = scheduler;
        mHints = hints;
        mLabels = labels;
    }

    /** The Trmx key held past the keyboard's hold ({@code true}) or let go. */
    public void setTrmxKeyHeld(boolean held) {
        if (held) {
            mHeld.add(Source.TRMX_KEY);
            show(Source.TRMX_KEY);
        } else {
            release(Source.TRMX_KEY);
        }
    }

    /** A hardware keyboard holds the leader (or a prefix leader waits for its key), or not. */
    public void setHardwareLeaderHeld(boolean held) {
        if (held == mHeld.contains(Source.HARDWARE)) return;
        if (held) {
            mHeld.add(Source.HARDWARE);
            showAfterHold(Source.HARDWARE);
        } else {
            release(Source.HARDWARE);
        }
    }

    /**
     * The launcher keyboard's Ctrl and Alt are both down or latched (any order, Shift alongside
     * is fine), or no longer. Like hardware Ctrl+Alt it waits {@link #HOLD_DELAY_MS}, so a quick
     * chord never flashes the card.
     */
    public void setOnScreenCtrlAltHeld(boolean held) {
        if (held == mHeld.contains(Source.ONSCREEN)) return;
        if (held) {
            mHeld.add(Source.ONSCREEN);
            showAfterHold(Source.ONSCREEN);
        } else {
            release(Source.ONSCREEN);
        }
    }

    /**
     * Super pressed ({@code true}) or let go. On the release, answers whether the card showed
     * while it was held: then the release is no tap and the bar's search stays shut.
     */
    public boolean setSuperHeld(boolean held) {
        if (held) {
            if (mHeld.add(Source.SUPER)) {
                mShownForSuper = false;
                showAfterHold(Source.SUPER);
            }
            return false;
        }
        boolean showed = mShownForSuper;
        mShownForSuper = false;
        release(Source.SUPER);
        return showed;
    }

    /** Whether Super is held now (its keys fire chords only while the card shows: SuperKeys). */
    @Override
    public boolean isSuperHeld() {
        return mHeld.contains(Source.SUPER);
    }

    @Override
    public void superDown() {
        setSuperHeld(true);
    }

    @Override
    public boolean superUp() {
        return setSuperHeld(false);
    }

    /** The launcher keyboard's Shift is down or latched, or not: the strip shows that layer. */
    public void setOnScreenShift(boolean held) {
        if (held == mOnScreenShift) return;
        mOnScreenShift = held;
        redrawForShift();
    }

    /** A hardware keyboard's Shift is held, or not: the strip shows that layer. */
    public void setHardwareShift(boolean held) {
        if (held == mHardwareShift) return;
        mHardwareShift = held;
        redrawForShift();
    }

    private void redrawForShift() {
        if (mShownSource != null && mSurface.isShowing()) show(mShownSource);
    }

    /** The chord {@code chord} is about to run: its row lights before {@link #onConsumed} takes the strip down. */
    public void onFired(@NonNull String chord) {
        if (mSurface.isShowing()) mSurface.light(chord);
    }

    /** A chord ran: the card goes at once and stays down for the rest of this hold. */
    public void onConsumed() {
        mSpent = !mHeld.isEmpty();
        cancelPending();
        if (mSurface.isShowing()) mSurface.hide();
    }

    /** {@code ?} under the leader: the card shows, or goes when it is up. */
    public void toggle() {
        if (mSurface.isShowing()) {
            mSurface.hide();
            return;
        }
        mSpent = false;
        show(mHeld.contains(Source.SUPER) ? Source.SUPER
            : mHeld.contains(Source.HARDWARE) ? Source.HARDWARE
            : mHeld.contains(Source.ONSCREEN) ? Source.ONSCREEN : Source.TRMX_KEY);
    }

    @Override
    public boolean isVisible() {
        return mSurface.isShowing();
    }

    /** Takes the card down and forgets every hold (the window lost focus, the desktop went). */
    public void reset() {
        mHeld.clear();
        mSpent = false;
        mShownForSuper = false;
        // The hardware Shift is told again with every report of the leader; the launcher keyboard's
        // is told only when it changes, so a latched one is kept as it was last said.
        mHardwareShift = false;
        cancelPending();
        if (mSurface.isShowing()) mSurface.hide();
    }

    private void showAfterHold(@NonNull Source source) {
        cancelPending();
        mPendingSource = source;
        mScheduler.postDelayed(mShowLater, HOLD_DELAY_MS);
    }

    private void cancelPending() {
        mPendingSource = null;
        mScheduler.remove(mShowLater);
    }

    private void release(@NonNull Source source) {
        mHeld.remove(source);
        if (mPendingSource == source) cancelPending();
        if (!mHeld.isEmpty()) return;
        mSpent = false;
        cancelPending();
        if (mSurface.isShowing()) mSurface.hide();
    }

    private void show(@NonNull Source source) {
        if (mSpent) return;
        Map<String, TerminalKeyBindingResolver.Hint> none = Collections.emptyMap();
        List<TrmxHintCard.Section> plain = TrmxHintCard.build(
            mHints.hintsForPrefix(TerminalKeyBindingResolver.LEADER_HINT_PREFIX), none, mLabels);
        List<TrmxHintCard.Section> shifted = TrmxHintCard.build(none,
            mHints.hintsForPrefix(TerminalKeyBindingResolver.LEADER_HINT_PREFIX + "shift+"), mLabels);
        // The layer Shift picks; a table with nothing on it shows the other rather than nothing.
        boolean shift = (mOnScreenShift || mHardwareShift) ? !shifted.isEmpty() : plain.isEmpty();
        List<TrmxHintCard.Section> sections = shift ? shifted : plain;
        if (sections.isEmpty()) return;
        if (source == Source.SUPER) mShownForSuper = true;
        mShownSource = source;
        mSurface.show(leaderName(source, mHints.leader()), sections, shift, !shift && !shifted.isEmpty());
    }

    /**
     * The strip's foot: the key being held. The Trmx key is "Trmx"; a hardware keyboard types the
     * leader as Ctrl+Alt (the Trmx key's stand-in there) or as the Custom chord; Super is "Super".
     */
    @NonNull
    public static String leaderName(@NonNull Source source, @NonNull Leader leader) {
        switch (source) {
            case TRMX_KEY: return "Trmx";
            case SUPER: return "Super";
            case ONSCREEN: return "Ctrl+Alt";
            default:
                if (leader.chord == null) return "Ctrl+Alt";
                return prefixLabel(leader.chord.isPrefix()
                    ? leader.chord.spec() + ">" : leader.chord.modifierPrefix());
        }
    }

    /**
     * The held chord, spelled for a human: {@code "ctrl+alt+"} is {@code "Ctrl+Alt"}, and a leader
     * waiting for its second key ({@code "ctrl+space>"}) keeps the {@code ▸} that says so. The
     * Trmx key's table ({@code "leader+"}) is named after the key: {@code "Trmx"}.
     */
    @NonNull
    private static String prefixLabel(@NonNull String prefix) {
        boolean leader = prefix.endsWith(">");
        String body = prefix;
        if (body.startsWith(TerminalKeyBindingResolver.LEADER_HINT_PREFIX))
            body = "trmx+" + body.substring(TerminalKeyBindingResolver.LEADER_HINT_PREFIX.length());
        while (body.endsWith("+") || body.endsWith(">"))
            body = body.substring(0, body.length() - 1);
        StringBuilder label = new StringBuilder(body.length() + 2);
        for (String part : body.split("\\+")) {
            if (part.isEmpty()) continue;
            if (label.length() > 0) label.append('+');
            label.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        if (leader) label.append(" \u25b8");
        return label.toString();
    }
}
