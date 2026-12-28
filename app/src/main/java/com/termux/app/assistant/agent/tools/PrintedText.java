package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

/**
 * What a program prints, piece by piece, for one of its two readers. The model gets the words: the
 * colours are taken out, and nothing else is touched. The chat's terminal gets what a line of output
 * is made of (text, colours, going back over a line) and nothing a program could change the terminal
 * itself with, or have it answer. A sequence cut in two by the pieces is put together again.
 */
public final class PrintedText {
    /** No colour is this long: what goes on is not one. */
    private static final int LONGEST = 64;
    private static final char ESC = 27, BEL = 7;

    private enum In { TEXT, ESCAPE, SEQUENCE, CHARSET, STRING, STRING_ESCAPE }

    private final boolean forTerminal;
    private final StringBuilder held = new StringBuilder();
    private In in = In.TEXT;

    private PrintedText(boolean forTerminal) {
        this.forTerminal = forTerminal;
    }

    @NonNull
    public static PrintedText forModel() {
        return new PrintedText(false);
    }

    @NonNull
    public static PrintedText forTerminal() {
        return new PrintedText(true);
    }

    @NonNull
    public String take(@NonNull String piece) {
        StringBuilder out = new StringBuilder(piece.length() + 16);
        for (int i = 0; i < piece.length(); i++) take(piece.charAt(i), out);
        return out.toString();
    }

    private void take(char c, StringBuilder out) {
        switch (in) {
            case TEXT:
                if (c == ESC) begin(In.ESCAPE, c);
                else if (!forTerminal || c >= ' ' && (c < 127 || c > 159) || c == '\t' || c == '\b' || c == '\r') out.append(c);
                else if (c == '\n') out.append("\r\n");
                return;
            case ESCAPE:
                held.append(c);
                if (c == '[') in = In.SEQUENCE;
                else if (!forTerminal) giveBack(out);
                else if (c == '(' || c == ')') in = In.CHARSET;
                else if (c == ']' || c == 'P' || c == '_' || c == '^' || c == 'X') in = In.STRING;
                else if (c == '\n') drop(out, "\r\n");
                else drop(out, "");
                return;
            case SEQUENCE:
                held.append(c);
                if (c >= '@' && c <= '~') end(c, out);
                else if (c < ' ' || c > '~' || held.length() > LONGEST) {
                    if (forTerminal) drop(out, c == '\n' ? "\r\n" : "");
                    else giveBack(out);
                }
                return;
            case CHARSET:
                drop(out, "");
                return;
            case STRING:
                if (c == BEL) drop(out, "");
                else if (c == ESC) in = In.STRING_ESCAPE;
                return;
            case STRING_ESCAPE:
                if (c == '\\') drop(out, "");
                else in = In.STRING;
        }
    }

    private void begin(In next, char c) {
        in = next;
        held.append(c);
    }

    private void end(char last, StringBuilder out) {
        boolean colour = last == 'm' || last == 'K';
        boolean plain = true;
        for (int i = 2; i < held.length() - 1; i++) plain &= held.charAt(i) >= '0' && held.charAt(i) <= ';';
        if (forTerminal ? !(plain && (colour || last >= 'A' && last <= 'D' || last == 'G')) : colour && plain) drop(out, "");
        else giveBack(out);
    }

    private void giveBack(StringBuilder out) {
        out.append(held);
        drop(out, "");
    }

    private void drop(StringBuilder out, String instead) {
        out.append(instead);
        held.setLength(0);
        in = In.TEXT;
    }
}
