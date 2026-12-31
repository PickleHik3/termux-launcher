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
 * The terminal effect across the whole window (ADR 0077): the lines a pane that is no terminal
 * takes, the lines on the ground round a bare window, and the equipment the chrome is dressed as ({@link RetroCaseSkin}),
 * moved together as the stack leaves Home. One per window; the window tells it when the stack moves
 * ({@link #sync}) and when the setting or the theme may have changed ({@link #wear}).
 */
public final class RetroStage {

    /** The window it stands in: what lies behind its clear pixels, and where the stack is now. */
    public interface Host extends RetroVeilView.Behind {
        /** How far the stack stands from Home toward a Workspace ({@link WorkspaceGround#share}). */
        float workspaceShare();

        /** How far the Assistant's page stands on the screen, 0 to 1. */
        float assistantShare();

        /** How far the window in front stands bare, 0 to 1. */
        float bareAmount();

        /** The effect was worn again; {@code changed}, with another case or none. */
        void onWorn(boolean changed);

        /** What the Assistant's page wears is another ({@link #assistant}). */
        void onAssistantWears();

        /** The case came in front of the glass or went behind it: what is not drawn on each frame changes its ink. */
        void onCaseTurned();

        /** The lines moved, or stopped: whether they follow what is behind them may have changed. */
        void onLinesMoved();
    }

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    @NonNull private PaneRetroStyle mStyle = PaneRetroStyle.NONE;
    @NonNull private PageEffect mAssistant = PageEffect.NONE;
    @Nullable private RetroCaseSkin mSkin;
    @Nullable private RetroVeilView mLines;
    @Nullable private RetroVeilView mGround;

    public RetroStage(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
        mTellPrint = () -> host.onWorn(true);
    }

    /** What the chrome is dressed as, and every piece of it drawn. */
    @NonNull
    public RetroCaseSkin skin() {
        if (mSkin == null) {
            mSkin = new RetroCaseSkin(mActivity.getResources().getDisplayMetrics().density);
            mSkin.setOnPrintChanged(this::tellPrint);
        }
        return mSkin;
    }

    /** The case's print turned pale over what shows through it, or back: told on the next frame, a bar being dressed in this one. */
    private void tellPrint() {
        android.view.View window = mActivity.getWindow().getDecorView();
        window.removeCallbacks(mTellPrint);
        window.postOnAnimation(mTellPrint);
    }

    @NonNull private final Runnable mTellPrint;

    /** The lines Linux apps' panes lay over themselves, on rows the terminals count theirs in too; null before the window has its views. */
    @Nullable
    public RetroVeilView lines() {
        if (mLines == null) mLines = mActivity.findViewById(R.id.retro_veil);
        return mLines;
    }

    /** The lines on the ground under the panes: a bare window's picture runs on round the screen, and so do they. */
    @Nullable
    private RetroVeilView ground() {
        if (mGround == null) {
            mGround = mActivity.findViewById(R.id.retro_ground);
            if (mGround != null) {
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
        PageEffect before = mAssistant;
        mAssistant = mStyle == PaneRetroStyle.NONE || !settings.isTerminalRetroOnAssistant() ? PageEffect.NONE
            : new PageEffect(mStyle, amount, skin().picked(), skin());
        sync();
        mHost.onWorn(changed);
        if (!before.equals(mAssistant)) mHost.onAssistantWears();
    }

    /** What the Assistant's page wears: the effect while its switch is on, else none. */
    @NonNull
    public PageEffect assistant() {
        return mAssistant;
    }

    /** Whether the Assistant's page is in front in the effect, so what stands by it is the case's too. */
    public boolean isAssistantInFront() {
        return !mAssistant.isNone() && mHost.assistantShare() >= 0.5f;
    }

    /**
     * The effect comes in with the Workspace as the stack leaves Home, and with the Assistant's page where that
     * wears it; per frame of a move.
     */
    public void sync() {
        if (ground() == null) return;
        RetroCaseSkin skin = skin();
        float share = Math.max(mHost.workspaceShare(), mAssistant.isNone() ? 0f : mHost.assistantShare());
        RetroCase before = skin.inFront();
        skin.setShare(share);
        if (skin.inFront() != before) mHost.onCaseTurned();
        syncBare();
        mHost.onLinesMoved();
    }

    /** The lines round a bare window show as far as it stands bare; per frame as a window gains or loses its edge. */
    public void syncBare() {
        if (ground() == null) return;
        // The Workspace's own share: no window stands bare on the Assistant's page.
        mGround.setShare(skin().worn() == null ? 0f : mHost.workspaceShare() * mHost.bareAmount());
    }

    /**
     * The colours the keyboard wears as part of the case, at {@code opacityPercent} of its glass's Opacity, held as
     * solid as the case's print needs; null while none is worn.
     */
    @Nullable
    public ScreenColours keyboardColours(int opacityPercent) {
        RetroCase.Through let = skin().through(opacityPercent);
        return let == null ? null : ScreenColours.of(let.worn, let.percent);
    }

    /** The case's texture on the keyboard's bed under {@code colours}; glass (null) keeps it until its fade has taken it down. */
    public void dress(@NonNull KeyboardBed bed, @Nullable ScreenColours colours) {
        if (colours != null) bed.setFinish(colours.isCase() ? skin() : null);
    }

    /** Whether any lines follow what moves behind them ({@link RetroVeilView#followsBehind}). */
    public boolean followsBehind() {
        return mGround != null && mGround.followsBehind();
    }

    /** What is behind the lines moved or changed ({@link RetroVeilView#followBehind}). */
    public void followBehind() {
        if (mGround != null) mGround.followBehind();
    }
}
