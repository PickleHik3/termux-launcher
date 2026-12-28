package com.termux.app.chrome;

import android.app.Activity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.terminal.PaneRetroEffect;
import com.termux.app.terminal.PaneRetroStyle;
import com.termux.app.terminal.RetroTuning;
import com.termux.app.terminal.inappkeyboard.ScreenColours;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The terminal effect across the whole window (ADR 0077): the lines over a Workspace, the lines on
 * the ground round a bare window, and the equipment the chrome is dressed as ({@link RetroCaseSkin}),
 * moved together as the stack leaves Home. One per window; the window tells it when the stack moves
 * ({@link #sync}) and when the setting or the theme may have changed ({@link #wear}).
 */
public final class RetroStage {

    /** The window it stands in: what lies behind its clear pixels, and where the stack is now. */
    public interface Host extends RetroVeilView.Behind {
        /** How far the stack stands from Home toward a Workspace ({@link WorkspaceGround#share}). */
        float workspaceShare();

        /** How far the window in front stands bare, 0 to 1. */
        float bareAmount();

        /** The effect was worn again; {@code changed}, with another case or none. */
        void onWorn(boolean changed);

        /** The case came in front of the glass or went behind it: what is not drawn on each frame changes its ink. */
        void onCaseTurned();

        /** The lines moved, or stopped: whether they follow what is behind them may have changed. */
        void onLinesMoved();
    }

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    @NonNull private PaneRetroStyle mStyle = PaneRetroStyle.NONE;
    @Nullable private RetroCaseSkin mSkin;
    @Nullable private RetroVeilView mLines;
    @Nullable private RetroVeilView mGround;

    public RetroStage(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
    }

    /** What the chrome is dressed as, and every piece of it drawn. */
    @NonNull
    public RetroCaseSkin skin() {
        if (mSkin == null) mSkin = new RetroCaseSkin(mActivity.getResources().getDisplayMetrics().density);
        return mSkin;
    }

    /** The lines over the Workspace, which Linux apps' panes draw for themselves; null before the window has its views. */
    @Nullable
    public RetroVeilView lines() {
        if (mLines == null) {
            mLines = mActivity.findViewById(R.id.retro_veil);
            if (mLines != null) mLines.setBehind(mHost);
        }
        return mLines;
    }

    /** The lines on the ground under the panes: a bare window's picture runs on round the screen, and so do they. */
    @Nullable
    private RetroVeilView ground() {
        if (mGround == null) {
            mGround = mActivity.findViewById(R.id.retro_ground);
            if (mGround != null) {
                mGround.setUnderPanes(true);
                mGround.setBehind(mHost);
            }
        }
        return mGround;
    }

    /** The effect worn, for the panes' own screens. */
    @NonNull
    public PaneRetroStyle style() {
        return mStyle;
    }

    /** Wears the effect of {@code settings}, and a CRT's case in their control style. */
    public void wear(@NonNull TermuxAppSharedPreferences settings) {
        // The Material CRT glows in the theme's primary: read before any screen is built with it.
        int primary = MaterialColors.getColor(mActivity, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4);
        PaneRetroStyle.setMaterialPrimary(primary);
        // Before Android 13 no effect is drawn, so nothing is dressed for one either.
        mStyle = PaneRetroEffect.available() ? PaneRetroStyle.fromId(settings.getTerminalRetroEffect()) : PaneRetroStyle.NONE;
        float amount = RetroTuning.amount(settings.getTerminalRetroStrength());
        if (lines() != null) mLines.setLook(mStyle, amount);
        if (ground() != null) mGround.setLook(mStyle, amount);
        boolean changed = skin().setCase(RetroCase.of(mStyle,
            RetroCase.Finish.ofControls(settings.getTerminalRetroControls()), primary));
        sync();
        mHost.onWorn(changed);
    }

    /** The effect comes in with the Workspace as the stack leaves Home; per frame of a move. */
    public void sync() {
        if (lines() == null) return;
        RetroCaseSkin skin = skin();
        float share = mHost.workspaceShare();
        // The lines are the screens' own: over the case there are none.
        mLines.setShare(skin.worn() != null ? 0f : share);
        RetroCase before = skin.inFront();
        skin.setShare(share);
        if (skin.inFront() != before) mHost.onCaseTurned();
        syncBare();
        mHost.onLinesMoved();
    }

    /** The lines round a bare window show as far as it stands bare; per frame as a window gains or loses its edge. */
    public void syncBare() {
        if (ground() == null) return;
        mGround.setShare(skin().worn() == null ? 0f : mSkin.share() * mHost.bareAmount());
    }

    /**
     * The colours the keyboard wears as part of the case, at {@code opacityPercent} of its own
     * ({@link com.termux.app.look.TrmxKeyboardLook#plasticPercent}); null while none is worn.
     */
    @Nullable
    public ScreenColours keyboardColours(int opacityPercent) {
        RetroCase worn = skin().worn();
        return worn == null ? null : ScreenColours.of(worn, opacityPercent);
    }

    /** The case's texture on the keyboard's bed under {@code colours}; glass (null) keeps it until its fade has taken it down. */
    public void dress(@NonNull KeyboardBed bed, @Nullable ScreenColours colours) {
        if (colours != null) bed.setFinish(colours.isCase() ? skin() : null);
    }

    /** Whether any lines follow what moves behind them ({@link RetroVeilView#followsBehind}). */
    public boolean followsBehind() {
        return (mLines != null && mLines.followsBehind()) || (mGround != null && mGround.followsBehind());
    }

    /** What is behind the lines moved or changed ({@link RetroVeilView#followBehind}). */
    public void followBehind() {
        if (mLines != null) mLines.followBehind();
        if (mGround != null) mGround.followBehind();
    }
}
