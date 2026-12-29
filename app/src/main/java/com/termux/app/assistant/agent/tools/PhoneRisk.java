package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.Risk;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a command does to the phone itself: Android's own programs ({@code pm}, {@code am}, {@code svc}), and those that
 * reach past the app ({@code rish}, {@code adb}, {@code su}, {@code fastboot}). No list of what harms is ever whole, so
 * here it is what is harmless that is listed: in a shell of adb's or root's, a command not known asks.
 */
final class PhoneRisk {
    /** Android's own programs. Without adb's or root's rights most do nothing, and are judged the same. */
    private static final Set<String> ANDROID = CommandRisk.set("am", "pm", "cmd", "svc", "settings", "setprop", "dumpsys", "wm", "input", "content",
        "service", "device_config", "dpm", "appops", "ime", "sm", "logcat", "screencap", "app_process", "monkey", "recovery", "resetprop",
        "bootctl", "shutdown", "halt", "poweroff", "setenforce", "wipe", "flash_image", "heimdall", "fastboot", "mke2fs", "make_f2fs");
    /** Change how the phone's storage is divided, or empty it. */
    private static final Set<String> PARTS = CommandRisk.set("sgdisk", "gdisk", "fdisk", "sfdisk", "parted", "blkdiscard", "wipefs", "tune2fs", "resize2fs");
    /** Reach past what the app itself may do. */
    private static final Pattern REACHES = Pattern.compile(
        "(?<![\\w$.-])((?:termux-)?adb|rish|(?:termux-)?fastboot|su|tsu|sudo|tsudo|doas)(?![\\w-]|\\.[A-Za-z])");
    private static final Pattern ABROAD = Pattern.compile("(?<![\\w$.-])((?:termux-)?adb|rish|(?:termux-)?fastboot|tsu|sudo|tsudo|doas)(?![\\w-]|\\.[A-Za-z])"
        + "|[\"'`;&|/(]\\s*su(?=[\"'`]|\\s+[-\\w])|(?<![\\w$.-])su\\s+(--?[a-z]|(root|shell|0|2000)\\b)");
    /** A program that is itself to be worked out: {@code $R -c reboot}. */
    private static final Pattern HELD = Pattern.compile("(^|[;&|\\n(])[ \\t]*+\"?\\$[({\\w]");
    /** Erases all of the phone, however it is asked for. */
    private static final Pattern ERASES = Pattern.compile("MASTER_CLEAR|FACTORY_RESET|--wipe[_-]data", Pattern.CASE_INSENSITIVE);
    /** Something a screen is opened for that is more than to look. */
    private static final Pattern ACTS = Pattern.compile("CALL|DELETE|UNINSTALL|INSTALL|REBOOT|SHUTDOWN|CLEAR|RESET|SEND|ADMIN|GRANT");
    private static final String ROOT_API = "/v1/root/";
    /** The launcher's own way to root, as a command and as a request. */
    private static final Pattern OWN_ROOT = Pattern.compile("\\blauncherctl[\"',\\s\\]\\[]{1,6}root\\b|/v1/root/");
    private static final Pattern OWN_RESTART = Pattern.compile("\\blauncherctl[\"',\\s\\]\\[]{1,6}root[\"',\\s]{1,6}reboot|/v1/root/reboot");
    /** All it takes besides the system. */
    private static final Pattern OWN_TARGET = Pattern.compile("bootloader|recovery");
    private static final Pattern FORBIDDEN = Pattern.compile("\\bfastboot[\"',\\s\\[]{1,6}(flash|flashing|flashall|erase|format|oem|update|-w)\\b"
        + "|\\breboot[\"',\\s\\[-]{1,6}(bootloader|recovery|fastboot|sideload)");

    private PhoneRisk() {
    }

    /** Whether {@code text}, a script, names a program that reaches past the app. */
    static boolean named(@NonNull String text) {
        return REACHES.matcher(text).find() || OWN_ROOT.matcher(text).find();
    }

    /** The same for a program in another language, where {@code su} is a short name as any: there it counts as a command alone. */
    static boolean namedAbroad(@NonNull String text) {
        return ABROAD.matcher(text).find() || OWN_ROOT.matcher(text).find();
    }

    /** Whether a command reaches past the app in a way its parts do not show. */
    static boolean hidden(@NonNull String command) {
        return command.contains(ROOT_API) || named(command) && HELD.matcher(command).find();
    }

    /** Whether {@code path} is a partition of the phone, or tells its recovery what to do. */
    static boolean partition(@NonNull String path) {
        return path.startsWith("/dev/block") || path.startsWith("/cache/recovery");
    }

    /** What {@code program} does to the phone; null when it is none of Android's own. */
    @Nullable
    static Risk of(@NonNull String program, @NonNull String[] rest, @NonNull Ground here) {
        if (program.startsWith("mkfs") || program.equals("mke2fs") || program.equals("make_f2fs")) {
            for (String word : rest) if (partition(word)) return never(here);
        }
        if (PARTS.contains(program) && !CommandRisk.has(rest, "-l", "--list", "-p", "--print", "print")) {
            for (String word : rest) for (String each : here.filled(word)) if (partition(each)) return never(here);
        }
        if (!ANDROID.contains(program)) return null;
        // A name may hold the half of it that tells.
        for (String word : rest) for (String each : here.filled(word)) if (ERASES.matcher(each).find()) return never(here);
        List<String> named = CommandRisk.named(rest);
        String verb = named.isEmpty() ? "" : named.get(0);
        String next = named.size() > 1 ? named.get(1) : "";
        switch (program) {
            case "fastboot":
                return fastboot(rest, here);
            case "heimdall":
            case "flash_image":
            case "wipe":
            case "recovery":
                return never(here);
            case "dumpsys":
                // What it prints goes to the model's service.
                return verb.matches("notification|account|clipboard|telephony.*|sms|content") ? Risk.ALWAYS
                    : verb.equals("deviceidle") && named.size() > 1 && !next.equals("get") ? Risk.ALWAYS
                    : CommandRisk.has(rest, "set", "reset", "unplug", "disable", "enable", "force-idle", "whitelist", "--reset") ? Risk.ALWAYS : Risk.READ;
            case "appops":
                return verb.matches("get|query-op") ? Risk.READ : asks(here, "Changes what an app may do: " + words(rest));
            case "service":
                return verb.matches("list|check") ? Risk.READ : asks(here, null);
            case "monkey":
                // One tap on an app's own first screen is how it is opened from here; more of them press anything.
                return rest.length > 0 && rest[rest.length - 1].equals("1") && CommandRisk.has(rest, "-p") ? Risk.CHANGE : asks(here, null);
            case "logcat":
                return CommandRisk.has(rest, "-c", "--clear") ? Risk.CHANGE : Risk.READ;
            case "settings":
                return verb.matches("get|list") ? Risk.READ : asks(here, "Changes a setting of Android's: " + words(rest));
            case "device_config":
                return verb.matches("get|list") ? Risk.READ : asks(here, "Changes a setting of Android's: " + words(rest));
            case "wm":
                return named.size() < 2 && verb.matches("size|density") ? Risk.READ : asks(here, "Changes the screen: " + words(rest));
            case "screencap":
                return named.isEmpty() ? Risk.CHANGE : max(Risk.CHANGE, here.writes(named.get(0)));
            case "am":
                return activity(rest, verb, here);
            case "pm":
                return packages(verb, named, here);
            case "svc":
                if (verb.equals("power") && next.matches("reboot|shutdown")) return next.equals("reboot") ? restarts(rest, here) : asks(here, TURNS_OFF);
                return asks(here, "Changes the phone: " + words(rest));
            case "shutdown":
            case "halt":
            case "poweroff":
                return asks(here, TURNS_OFF);
            case "cmd":
                String[] told = CommandRisk.from(rest, 1);
                if (verb.matches("package")) return packages(next, named.subList(1, named.size()), here);
                if (verb.matches("activity")) return activity(told, next, here);
                // It wipes the phone to have it ready for tests.
                if (verb.matches("testharness|test_harness")) return never(here);
                if (verb.equals("settings")) return of("settings", told, here);
                return rest.length == 1 && rest[0].equals("-l") ? Risk.READ : asks(here, "Changes the phone: " + words(rest));
            case "setprop":
            case "resetprop":
                // sys.powerctl restarts it as well.
                return hasPower(rest) ? restarts(rest, here) : asks(here, "Changes a setting of Android's: " + words(rest));
            default:
                return asks(here, null);
        }
    }

    private static boolean hasPower(String[] rest) {
        return CommandRisk.has(rest, "sys.powerctl");
    }

    private static final String RESTARTS = "Restarts the phone";
    /** What a phone may be restarted into to be flashed, unlocked or reset. */
    private static final Pattern ELSEWHERE = Pattern.compile("bootloader|recovery|fastboot|sideload|\\bedl\\b|\\bdownload\\b");

    /**
     * A restart asks; one into the bootloader or recovery is never made (the developer, 2026-12-29: all of that is
     * the user's own to do). {@code words}: what the program was given, which may hold the place in a name.
     */
    @NonNull
    static Risk restarts(@NonNull String[] words, @NonNull Ground here) {
        for (String word : words) for (String each : here.filled(word)) if (ELSEWHERE.matcher(each).find()) return never(here);
        return asks(here, RESTARTS);
    }

    /** Whether a command that calls the launcher's own restart sends the phone there. */
    static boolean leaves(@NonNull String command) {
        return OWN_RESTART.matcher(command).find() && OWN_TARGET.matcher(command).find();
    }

    /** Whether a program in a language not followed here is told, in so many words, to do what is never done. */
    static boolean forbids(@NonNull String text) {
        return leaves(text) || ERASES.matcher(text).find() || FORBIDDEN.matcher(text).find();
    }
    private static final String TURNS_OFF = "Turns the phone off";

    /** {@code adb} without what its shell is told, which is a command of its own. */
    @NonNull
    static Risk adb(@NonNull String[] rest, @NonNull Ground here) {
        List<String> named = CommandRisk.named(rest);
        String verb = named.isEmpty() ? "" : named.get(0);
        switch (verb) {
            case "":
            case "devices":
            case "version":
            case "help":
            case "get-state":
            case "get-serialno":
            case "logcat":
                return CommandRisk.has(rest, "-c") ? Risk.CHANGE : Risk.READ;
            case "connect":
            case "disconnect":
            case "pair":
            case "start-server":
            case "kill-server":
            case "wait-for-device":
                return Risk.CHANGE;
            case "pull":
                return named.size() > 2 ? max(Risk.CHANGE, here.writes(named.get(named.size() - 1))) : Risk.CHANGE;
            case "sideload":
                return never(here);
            case "rescue":
                // It wipes and installs on a phone in rescue mode.
                return CommandRisk.has(rest, "getprop") ? Risk.READ : never(here);
            case "reboot":
            case "reboot-bootloader":
            case "reboot-fastboot":
                return restarts(rest, here);
            case "uninstall":
                return asks(here, "Removes the app " + named.get(named.size() - 1) + " and its data");
            default:
                return asks(here, null);
        }
    }

    private static Risk fastboot(String[] rest, Ground here) {
        if (CommandRisk.has(rest, "-w") || CommandRisk.hasLike(rest, "--(set-active|wipe).*|-a")) return never(here);
        int at = 0;
        while (at < rest.length && rest[at].startsWith("-")) at += rest[at].matches("-[sSbcikt]|--slot") ? 2 : 1;
        String verb = at < rest.length ? rest[at] : "";
        if (verb.isEmpty() || verb.matches("devices|getvar|help")) return Risk.READ;
        return verb.matches("reboot|continue") ? restarts(CommandRisk.from(rest, at + 1), here) : never(here);
    }

    private static Risk packages(String verb, List<String> named, Ground here) {
        String app = named.isEmpty() ? "" : named.get(named.size() - 1);
        switch (verb) {
            case "":
            case "list":
            case "path":
            case "dump":
            case "help":
            case "resolve-activity":
            case "query-activities":
                return Risk.READ;
            case "clear":
                return asks(here, "Erases all data of the app " + app);
            case "uninstall":
                return asks(here, "Removes the app " + app + " and its data");
            case "disable":
            case "disable-user":
            case "hide":
            case "suspend":
                return asks(here, "Switches off the app " + app);
            case "grant":
            case "revoke":
                return asks(here, "Changes what an app may do: " + String.join(" ", named));
            default:
                return asks(here, null);
        }
    }

    /** Opening something to look at is what a user asks for all day; the rest asks. */
    private static Risk activity(String[] rest, String verb, Ground here) {
        if (verb.matches("|help|get-current-user|to-uri|to-intent-uri")) return Risk.READ;
        if (verb.equals("stack") && CommandRisk.has(rest, "list", "info")) return Risk.READ;
        if (!verb.matches("start|start-activity")) {
            return asks(here, verb.matches("force-stop|kill") ? "Ends the app " + rest[rest.length - 1] : null);
        }
        String action = CommandRisk.value(rest, 'a', "--action");
        return action != null && ACTS.matcher(action.toUpperCase(Locale.ROOT)).find() ? asks(here, "Asks Android for " + action) : Risk.CHANGE;
    }

    /** {@code says}: what comes of it, for the card; null when the command says it best. */
    @NonNull
    static Risk asks(@NonNull Ground here, @Nullable String says) {
        if (says != null) here.says(says);
        return Risk.ALWAYS;
    }

    private static Risk never(Ground here) {
        here.says("Can erase the phone, or leave it unable to start");
        return Risk.NEVER;
    }

    private static String words(String[] rest) {
        return String.join(" ", rest);
    }

    private static Risk max(Risk a, Risk b) {
        return CommandRisk.max(a, b);
    }
}
