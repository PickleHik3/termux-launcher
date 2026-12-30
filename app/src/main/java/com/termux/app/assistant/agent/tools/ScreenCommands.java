package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * Using the phone's screen by hand, with Android's own programs in a shell of Shizuku's or root's: what Phone control
 * does with its rules, without them. Refused while that is switched off, and asked about each time while it is on.
 * {@code adb} may reach another phone, and is asked about as ever.
 */
public final class ScreenCommands {
    private static final Pattern REACHES = Pattern.compile("(?<![\\w$.-])(rish|su|tsu|sudo|tsudo|doas)(?![\\w-]|\\.[A-Za-z])");
    private static final Pattern OWN_REACHES = Pattern.compile("\\blauncherctl[\"',\\s\\]\\[]{1,6}(root|lane|shizuku)\\b|/v1/root/");
    /** {@code monkey} with one event and the launcher's category only opens an app, which needs no eye or finger. */
    private static final Pattern DRIVES = Pattern.compile("(?<![\\w.-])(screencap|screenrecord|uiautomator|sendevent|getevent)(?![\\w-])"
        + "|(?<![\\w.-])monkey(?![\\w-])(?![^;|&\\n]*\\.LAUNCHER[\"']?[ \\t]+1(?![\\w.]))"
        + "|(?<![\\w.-])input[\"',\\s\\\\]{1,6}((-d|touchscreen|touchpad|keyboard|mouse|stylus|dpad|gamepad|joystick|trackball|rotaryencoder|touchnavigation|\\d+)[\"',\\s\\\\]{1,6}){0,3}"
        + "(tap|text|swipe|keyevent|keycombination|draganddrop|motionevent|press|roll|scroll)\\b"
        + "|(?<![\\w.-])am[\"',\\s\\\\]{1,6}instrument\\b");

    private static volatile BooleanSupplier on = () -> false;

    private ScreenCommands() {
    }

    /** Where Phone control's switch is read. */
    public static void allowedBy(@NonNull BooleanSupplier on) {
        ScreenCommands.on = on;
    }

    static boolean in(@NonNull String command) {
        return DRIVES.matcher(command).find() && (REACHES.matcher(command).find() || OWN_REACHES.matcher(command).find());
    }

    /** Why it does not run, for the model; null when it may. */
    @Nullable
    static String refusal(@NonNull String command) {
        return refusal(command, false);
    }

    /** {@code reaching}: it is typed where a shell of adb's or root's is open. */
    @Nullable
    public static String refusal(@NonNull String command, boolean reaching) {
        return !(reaching ? DRIVES.matcher(command).find() : in(command)) || on.getAsBoolean() ? null : "Nothing ran. Seeing or using the phone's screen is switched off, and no other way to it is allowed either. "
            + "Only the user can switch it on, in Settings › AI › Experimental › Phone control: tell them, if they want it.";
    }
}
