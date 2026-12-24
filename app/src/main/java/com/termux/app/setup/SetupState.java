package com.termux.app.setup;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.settings.EffectsPreset;
import com.termux.app.settings.UseAsSetting;
import com.termux.app.wall.UseAs;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The choices the first launch holds until it ends, and what this phone starts with: someone new
 * starts with every effect on a strong phone ({@link DeviceTier}), and on any other with the
 * Balanced ones, which the last page offers to change.
 */
final class SetupState {

    /** Whether Finish leaves a Setup card for the Linux desktop apps (wave 3 reads it). */
    static final String KEY_WANTS_DESKTOP_APPS = "setup_wants_desktop_apps";
    /** Whether Finish leaves a Setup card for on-device AI (wave 4 reads it). */
    static final String KEY_WANTS_AI = "setup_wants_ai";

    /** What a step asks of the flow; set by the controller. */
    interface Actions {
        /** The activity, for a permission request or a system page. */
        @NonNull android.app.Activity activity();

        /** Builds the step that is up again: a pick changed which rows it shows. */
        void refresh();

        /** The Look store the editor writes, for the Look step. */
        @Nullable com.termux.app.look.TrmxLookStore looks();

        /** Opens the wallpaper picker; the step comes back after it. */
        void pickWallpaper();

        /** Shows the draft's wallpaper on the screen; it is set when the flow ends. */
        void wearWallpaper();

        /** Opens {@code page} to change something; Done and Back return to where it was opened. */
        void change(@NonNull Class<? extends SetupSection> page);

        /** The buttons' words are asked for again: the page stands, its answer changed. */
        void buttons();

        /** Opens one scene of what the launcher does. */
        void show(@NonNull FlowScene scene);

        /** Goes on to the next step. */
        void next();

        /** Whether there is a terminal yet: the installer's answer, asked each time. */
        @Nullable TerminalState terminal();

        /** Sets the terminal up again after it failed. */
        void retryTerminal();

        /** Why the terminal's setup failed, with everything it said. */
        void explainTerminal();

        /** Whether Android keeps the wallpaper's picture from the launcher. */
        boolean wallpaperRefused();
    }

    @NonNull private final Context mContext;
    @Nullable private Actions mActions;
    private final boolean mUpdater;
    @NonNull private FlowPicks mPicks = new FlowPicks();
    @NonNull private UseAs mUseAs;
    @NonNull private DeviceTier.Tier mTier;

    SetupState(@NonNull Context context, boolean updater) {
        mContext = context;
        mUpdater = updater;
        mTier = DeviceTier.read(context, false);
        // Someone new starts in the terminal, Home a step away; everyone else on what they have.
        mUseAs = updater ? UseAsSetting.read(context) : UseAs.TERMINAL_HOME;
        readGpuAsync();
    }

    void setActions(@Nullable Actions actions) {
        mActions = actions;
    }

    @Nullable
    Actions actions() {
        return mActions;
    }

    /** Whether this person has used the app before. */
    boolean updater() {
        return mUpdater;
    }

    /** Whether the launcher is being set up for someone new, so its starting choices are the flow's to make. */
    boolean newHome() {
        return !mUpdater;
    }

    /** The draft: what the flow writes and starts when it ends. */
    @NonNull
    FlowPicks picks() {
        return mPicks;
    }

    /** Takes the picks of a run already under way in this process ({@link FlowResume}). */
    void setPicks(@NonNull FlowPicks picks) {
        if (picks.tier == null) picks.tier = mPicks.tier;
        mPicks = picks;
        if (picks.useAs != null) mUseAs = picks.useAs;
        if (picks.tier != null) mTier = picks.tier;
    }

    /** Whether there is a terminal to use now. */
    @NonNull
    TerminalState terminal() {
        TerminalState now = mActions == null ? null : mActions.terminal();
        return now == null ? TerminalState.READY : now;
    }

    @NonNull
    UseAs useAs() {
        return mUseAs;
    }

    void setUseAs(@NonNull UseAs useAs) {
        mUseAs = useAs;
        mPicks.useAs = useAs;
    }

    /**
     * Whether the last page asks which effects to start on: a strong phone starts on all of them, and
     * someone who used the app before keeps what they have.
     */
    boolean asksEffects() {
        return !mUpdater && mTier != DeviceTier.Tier.HIGH;
    }

    /** The effects picked, to start on when {@link #asksEffects}. */
    @NonNull
    EffectsPreset.Level effects() {
        return mPicks.effects == null ? EffectsPreset.Level.BALANCED : mPicks.effects;
    }

    /** Writes every choice, as the flow's end does. */
    void apply() {
        // Only a changed Use as is written: the same value would still refresh the wall.
        if (mUseAs != UseAsSetting.read(mContext))
            UseAsSetting.write(mContext, mUseAs);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(mContext);
        if (prefs == null)
            return;
        boolean weak = mTier == DeviceTier.Tier.LOW;
        // Someone who used the app before keeps what they have.
        if (!mUpdater) {
            // The picked Look goes on after this, and stays when Low memory is left.
            if (asksEffects())
                EffectsPreset.of(mContext, prefs).pick(effects(), mPicks.lookId != null);
            if (!prefs.isCompatibilityModeEnabled())
                prefs.setDwindleDefaultLayoutEnabled(true);
        }
        SharedPreferences store = prefs.getSharedPreferences();
        if (store == null)
            return;
        SharedPreferences.Editor editor = store.edit();
        if (!store.contains(KEY_WANTS_DESKTOP_APPS))
            editor.putBoolean(KEY_WANTS_DESKTOP_APPS, GuiAppsSetupGuide.isSetUp(mContext));
        if (!mUpdater || !store.contains(KEY_WANTS_AI))
            editor.putBoolean(KEY_WANTS_AI, !weak);
        editor.apply();
    }

    /** The GPU is named on a worker thread; the flow lasts long enough for it to be in by the end. */
    private void readGpuAsync() {
        Thread thread = new Thread(() -> {
            DeviceTier.Tier tier;
            try {
                tier = DeviceTier.read(mContext, true);
            } catch (RuntimeException e) {
                return;
            }
            new Handler(Looper.getMainLooper()).post(() -> {
                mTier = tier;
                mPicks.tier = tier;
            });
        }, "setup-device-tier");
        thread.setDaemon(true);
        thread.start();
    }
}
