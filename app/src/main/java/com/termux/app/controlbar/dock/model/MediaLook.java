package com.termux.app.controlbar.dock.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * How one Now playing item looks and behaves, picked on its card: on one line the cover beside a
 * title that scrolls, or the title with its buttons; the sound's bars behind that title; and whether
 * the item goes away while nothing plays. Immutable. Written after the item's name in a row line
 * ({@code media:title+bars+hide}), and only what differs from {@link #BUTTONS}, which is what an item
 * with nothing after its name is: a player placed before there was a choice keeps its buttons.
 */
public final class MediaLook {

    /** The title and its buttons, always there. */
    public static final MediaLook BUTTONS = new MediaLook(false, false, false);
    /** What a player placed from now on starts as: the cover and the scrolling title. */
    public static final MediaLook ADDED = new MediaLook(true, false, false);

    private static final String TITLE_WORD = "title";
    private static final String BARS_WORD = "bars";
    private static final String HIDE_WORD = "hide";

    private final boolean mTitle;
    private final boolean mBars;
    private final boolean mHides;

    private MediaLook(boolean title, boolean bars, boolean hides) {
        mTitle = title;
        mBars = bars;
        mHides = hides;
    }

    /** On one line, the cover and the scrolling title; else the title and its buttons. */
    public boolean title() {
        return mTitle;
    }

    /** The bars that follow the sound stand behind the scrolling title. */
    public boolean bars() {
        return mBars;
    }

    /** With nothing playing the item goes away and the one beside it takes its room. */
    public boolean hides() {
        return mHides;
    }

    @NonNull
    public MediaLook withTitle(boolean title) {
        return new MediaLook(title, mBars, mHides);
    }

    @NonNull
    public MediaLook withBars(boolean bars) {
        return new MediaLook(mTitle, bars, mHides);
    }

    @NonNull
    public MediaLook withHides(boolean hides) {
        return new MediaLook(mTitle, mBars, hides);
    }

    /** The words after the item's name in a row line; empty for {@link #BUTTONS}. */
    @NonNull
    public String words() {
        StringBuilder words = new StringBuilder();
        if (mTitle) words.append(TITLE_WORD);
        if (mBars) words.append(words.length() > 0 ? "+" : "").append(BARS_WORD);
        if (mHides) words.append(words.length() > 0 ? "+" : "").append(HIDE_WORD);
        return words.toString();
    }

    /** The look {@code words} name, or null when one of them is no word of a look. */
    @Nullable
    public static MediaLook ofWords(@NonNull String words) {
        MediaLook look = BUTTONS;
        for (String word : words.split("\\+", -1)) {
            switch (word) {
                case TITLE_WORD: look = look.withTitle(true); break;
                case BARS_WORD: look = look.withBars(true); break;
                case HIDE_WORD: look = look.withHides(true); break;
                default: return null;
            }
        }
        return look;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof MediaLook)) return false;
        MediaLook that = (MediaLook) other;
        return mTitle == that.mTitle && mBars == that.mBars && mHides == that.mHides;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mTitle, mBars, mHides);
    }

    @Override
    public String toString() {
        String words = words();
        return words.isEmpty() ? "buttons" : words;
    }
}
