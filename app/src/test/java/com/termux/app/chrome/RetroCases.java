package com.termux.app.chrome;

import androidx.annotation.NonNull;

import com.termux.app.terminal.PaneRetroStyle;

/** Cases as a slab lets them through, for tests outside this package. */
public final class RetroCases {

    private RetroCases() {}

    /** Stone at 30% over a dark wallpaper: its slab is printed in pale, its keys are what they were. */
    @NonNull
    public static RetroCase paleStone() {
        return RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.STONE, 0).through(30, 4.5, 0xFF0C2747).worn;
    }

    /** Stone in front, its bars at 30% over a dark wallpaper and its keyboard never given an Opacity, as in Docked. */
    @NonNull
    public static RetroCaseSkin dockedStone() {
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        skin.setCase(RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.STONE, 0));
        skin.setShare(1f);
        skin.setOpacity(RetroCaseSkin.Slab.BARS, 30);
        skin.setGround(0, 0xFF0C2747, 0xFF0C2747, 4.5);
        return skin;
    }
}
