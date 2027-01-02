package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.launcherctl.LauncherToolRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * What one gesture of a {@link DockButton} does. Immutable. A key or
 * modifier name is an extra-keys name in lower case; an action id is a launcher action, a tool's
 * {@link ControlBarToolOrder#id} where one exists, and any other id is kept as text for the
 * command palette's actions to answer.
 */
public final class DockAct {

    /** What the gesture does. */
    public enum Kind {
        /** Sends a key or a {@code +} combination ({@code esc}, {@code ctrl+c}, {@code f5}). */
        KEY,
        /** Sends two or more keys or combinations in order ({@code ctrl+b} then {@code d}). */
        KEYS,
        /** Arms ctrl, alt, shift or fn for the next key. */
        MODIFIER,
        /** Types text into the pane in front, with or without Enter. */
        TEXT,
        /** Runs a launcher action. */
        ACTION,
        /** Opens an app: a package, optionally {@code /activity}. */
        APP,
        /** Turns the button rows into one line typed with the phone's own keyboard. */
        TEXT_FIELD
    }

    /** The modifiers, which arm for the next key. */
    public static final List<String> MODIFIERS =
        Collections.unmodifiableList(Arrays.asList("ctrl", "alt", "shift", "fn"));

    /**
     * The action ids of today's tools that a row can hold as buttons: every {@link ControlBarTool}
     * but the Pinned apps, which is a {@link DockBlock}.
     */
    public static final List<String> TOOL_ACTIONS = toolActions();

    private static final char APP_ACTIVITY_SEPARATOR = '/';

    private final Kind mKind;
    private final String mValue;
    private final boolean mEnter;
    /** The parts of a {@link Kind#KEYS} act; empty for any other. */
    private final List<String> mParts;

    private DockAct(@NonNull Kind kind, @NonNull String value, boolean enter) {
        this(kind, value, enter, Collections.<String>emptyList());
    }

    private DockAct(@NonNull Kind kind, @NonNull String value, boolean enter, @NonNull List<String> parts) {
        mKind = kind;
        mValue = value;
        mEnter = enter;
        mParts = parts;
    }

    @NonNull
    private static List<String> toolActions() {
        List<String> ids = new ArrayList<>();
        for (ControlBarTool tool : ControlBarTool.values()) {
            if (tool != ControlBarTool.PINNED_APPS) ids.add(ControlBarToolOrder.id(tool));
        }
        return Collections.unmodifiableList(ids);
    }

    @NonNull
    public static DockAct key(@NonNull String name) {
        return new DockAct(Kind.KEY, name.toLowerCase(Locale.ROOT), false);
    }

    /**
     * Sends {@code keys} in order: each a key or a {@code +} combination, like a single key. Two or
     * more make a valid act ({@link #isValid()}); the value is the parts joined by a space.
     */
    @NonNull
    public static DockAct keys(@NonNull List<String> keys) {
        List<String> parts = new ArrayList<>(keys.size());
        StringBuilder joined = new StringBuilder();
        for (String key : keys) {
            String lower = key.toLowerCase(Locale.ROOT);
            parts.add(lower);
            if (joined.length() > 0) joined.append(' ');
            joined.append(lower);
        }
        return new DockAct(Kind.KEYS, joined.toString(), false, Collections.unmodifiableList(parts));
    }

    /** A key sequence's keys in the order they are sent; empty for any other act. */
    @NonNull
    public List<String> parts() {
        return mParts;
    }

    @NonNull
    public static DockAct modifier(@NonNull String name) {
        return new DockAct(Kind.MODIFIER, name.toLowerCase(Locale.ROOT), false);
    }

    /** Types {@code text}; {@code enter} sends Enter after it, so a command runs. */
    @NonNull
    public static DockAct text(@NonNull String text, boolean enter) {
        return new DockAct(Kind.TEXT, text, enter);
    }

    /** Runs action {@code id}; a retired id is stored and read as its successor ({@link #actionId}). */
    @NonNull
    public static DockAct action(@NonNull String id) {
        return new DockAct(Kind.ACTION, actionId(id), false);
    }

    /**
     * The id the Dock keeps for action {@code id}: a retired id's successor (ToolAliases), and the
     * command palette as the Dock's Search tool, the one button that opens it (and lights while it
     * is open). Null stays null.
     */
    @Nullable
    public static String actionId(@Nullable String id) {
        String now = com.termux.shared.termux.tools.ToolAliases.canonical(id);
        return LauncherToolRegistry.TOOL_APP_COMMAND_PALETTE.equals(now)
            ? ControlBarToolOrder.id(ControlBarTool.SEARCH) : now;
    }

    /** Opens an app: {@code spec} is a package, or {@code package/activity}. */
    @NonNull
    public static DockAct app(@NonNull String spec) {
        return new DockAct(Kind.APP, spec, false);
    }

    @NonNull
    public static DockAct app(@NonNull String packageName, @Nullable String activity) {
        return app(activity == null || activity.isEmpty() ? packageName
            : packageName + APP_ACTIVITY_SEPARATOR + activity);
    }

    @NonNull
    public static DockAct textField() {
        return new DockAct(Kind.TEXT_FIELD, "", false);
    }

    @NonNull
    public Kind kind() {
        return mKind;
    }

    /** The key, modifier, text, action id or app; empty for the Text field. */
    @NonNull
    public String value() {
        return mValue;
    }

    /** Whether a Text act sends Enter after its text. */
    public boolean enter() {
        return mEnter;
    }

    /** An App act's package. */
    @NonNull
    public String packageName() {
        int slash = mValue.indexOf(APP_ACTIVITY_SEPARATOR);
        return slash < 0 ? mValue : mValue.substring(0, slash);
    }

    /** An App act's activity, or null for the app's launcher activity. */
    @Nullable
    public String activity() {
        int slash = mValue.indexOf(APP_ACTIVITY_SEPARATOR);
        return slash < 0 ? null : mValue.substring(slash + 1);
    }

    /** Whether {@code name} is ctrl, alt, shift or fn. */
    public static boolean isModifier(@Nullable String name) {
        return name != null && MODIFIERS.contains(name);
    }

    /** Whether {@code id} is the id of one of {@link #TOOL_ACTIONS}. */
    public static boolean isToolAction(@Nullable String id) {
        return id != null && TOOL_ACTIONS.contains(id);
    }

    /**
     * Whether {@code value} can be written as one word of a line: not empty, no white space or control character and
     * none of the characters a row line reads (a comma, a quote, a backslash, parentheses, a star). A key such as {@code (}
     * is typed by a Text button instead.
     */
    public static boolean isWord(@Nullable String value) {
        if (value == null || value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= ' ' || c == '\u007f' || Character.isWhitespace(c) || c == ',' || c == '"' || c == '\\' || c == '(' || c == ')' || c == '*') return false;
        }
        return true;
    }

    /** Whether this act can be stored and read back: see {@link DockLimits.Reason#BAD_ACT}. */
    public boolean isValid() {
        switch (mKind) {
            case KEY:
            case ACTION:
                return isWord(mValue);
            case KEYS:
                if (mParts.size() < 2) return false;
                for (String part : mParts) if (!isWord(part)) return false;
                return true;
            case MODIFIER:
                return isModifier(mValue);
            case TEXT:
                return !mValue.isEmpty() && mValue.indexOf('\n') < 0 && mValue.indexOf('\r') < 0;
            case APP:
                return isWord(mValue) && !packageName().isEmpty();
            default:
                return true;
        }
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockAct)) return false;
        DockAct that = (DockAct) other;
        return mKind == that.mKind && mEnter == that.mEnter && mValue.equals(that.mValue) && mParts.equals(that.mParts);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mKind, mValue, mEnter);
    }

    @Override
    public String toString() {
        return mKind + ":" + mValue + (mEnter ? "+enter" : "");
    }
}
