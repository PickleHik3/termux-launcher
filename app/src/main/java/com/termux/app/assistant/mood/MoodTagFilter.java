package com.termux.app.assistant.mood;

import androidx.annotation.NonNull;

/**
 * Strips the trailing {@code [[mood: ...]]} tag from a streamed answer so it never shows, is never
 * stored and is never sent back. One filter per answer; feed it each text chunk and {@link #flush}
 * at the end.
 *
 * <p>It holds back the longest suffix that is trailing whitespace followed, optionally, by a
 * candidate: text starting at {@code [} that is still a prefix of {@code [[mood:} or, once it is
 * that, continues on the same line for at most {@link #MAX_CANDIDATE} characters up to
 * {@code ]]}. Everything before the held suffix is released at once. A candidate that stops
 * matching is released in order with the whitespace before it, and the breaking character is read
 * again (it may start a new candidate). A complete tag counts only as the last thing in the
 * answer: any other character after it (whitespace aside) releases it as ordinary text. Backticks
 * and stars right around the tag, and a full stop after it, go with it.
 *
 * <p>Allocation free per chunk: one held and no per-call buffers; text is appended to the
 * caller's builder.
 */
public final class MoodTagFilter {
    /** Longest tag, brackets included, that is held. */
    public static final int MAX_CANDIDATE = 80;

    private final StringBuilder held = new StringBuilder();
    /** Index in {@link #held} of the candidate's first {@code [}; -1 while no more than whitespace and marks are held. */
    private int candidate = -1;
    /** The last held character is a backtick or a star that a tag may follow. */
    private boolean ticked;
    /** The candidate ended in {@code ]]}: held is whitespace, a whole tag and maybe whitespace. */
    private boolean complete;
    private MoodTag tag = MoodTag.NONE;
    private String rawTag = "";

    /** Reads {@code chunk} and appends what can be shown now to {@code out}. */
    public void feed(@NonNull CharSequence chunk, @NonNull StringBuilder out) {
        for (int i = 0; i < chunk.length(); i++) step(chunk.charAt(i), out);
    }

    /**
     * Ends the answer. A complete tag is parsed ({@link #tag()}, {@link #rawTag()}) and dropped with
     * the whitespace around it; whitespace alone is dropped; a candidate begun as {@code [[m} or
     * longer is a cut tag and is dropped; {@code [} or {@code [[} is released. Nothing is held after.
     */
    public void flush(@NonNull StringBuilder out) {
        if (complete) {
            int end = held.indexOf(MoodTag.CLOSE, candidate) + MoodTag.CLOSE.length();
            rawTag = held.substring(0, end).replaceAll("[`*]", "") + held.substring(end).replaceAll("[`*.]", "");
            tag = MoodTag.parse(rawTag);
        } else if (ticked || candidate >= 0 && held.length() - candidate <= 2) {
            out.append(held);
        }
        reset();
    }

    /** The mood of the tag {@link #flush} found; {@link MoodTag#NONE} when there was none. */
    @NonNull
    public MoodTag tag() {
        return tag;
    }

    /**
     * The tag as the model wrote it with the whitespace before it, as of {@link #flush}; empty when
     * the answer ended without a complete tag.
     */
    @NonNull
    public String rawTag() {
        return rawTag;
    }

    private void reset() {
        held.setLength(0);
        candidate = -1;
        ticked = false;
        complete = false;
    }

    private void release(StringBuilder out) {
        out.append(held);
        reset();
    }

    /** What a model may set the tag in: code or bold. */
    private static boolean isMark(char c) {
        return c == '`' || c == '*';
    }

    private void step(char c, StringBuilder out) {
        if (complete) {
            if (Character.isWhitespace(c) || isMark(c) || c == '.') {
                held.append(c);
                return;
            }
            release(out);
        }
        if (candidate < 0) {
            if (c == '[') {
                candidate = held.length();
                ticked = false;
                held.append(c);
            } else if (isMark(c) || !ticked && Character.isWhitespace(c)) {
                ticked = isMark(c);
                held.append(c);
            } else if (ticked) {
                release(out);
                step(c, out);
            } else {
                release(out);
                out.append(c);
            }
            return;
        }
        int length = held.length() - candidate;
        boolean breaks;
        if (length < MoodTag.OPEN.length()) {
            breaks = Character.toLowerCase(c) != MoodTag.OPEN.charAt(length);
        } else {
            breaks = c == '\n' || c == '\r' || length >= MAX_CANDIDATE;
        }
        if (breaks) {
            release(out);
            step(c, out);
            return;
        }
        held.append(c);
        if (length >= MoodTag.OPEN.length() && c == ']' && held.charAt(held.length() - 2) == ']') {
            complete = true;
        }
    }
}
