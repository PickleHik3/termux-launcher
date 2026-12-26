package com.termux.app.install;

import android.content.Context;
import android.text.format.Formatter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.shared.logger.Logger;
import com.termux.shared.shell.command.environment.UnixShellEnvironment;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.TermuxShellUtils;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What installing some Termux packages would download and add to the phone. apt works it out against
 * the packages already installed, shared dependencies counted once, and only prints what it would
 * fetch. Its package lists and marks are copies in the app's cache, so the user's apt stays as it is.
 */
public final class PackageEstimate {

    private static final String LOG_TAG = "PackageEstimate";

    public enum State {
        SIZED,
        /** Everything is there already. */
        INSTALLED,
        /** No package lists, and none could be fetched. */
        OFFLINE,
        UNKNOWN
    }

    /** The x11 repository, for a phone that has not added it yet: what the x11-repo package adds. */
    private static final String X11_SOURCE = "deb https://packages-cf.termux.dev/apt/termux-x11/ x11 main";
    /** A network that answers nothing ends here, and lists of an earlier estimate serve. */
    private static final int FETCH_LIMIT_SECONDS = 40;
    private static final int COUNT_LIMIT_SECONDS = 15;
    private static final int LISTS_FRESH_MINUTES = 6 * 60;
    private static final String OFFLINE_LINE = "estimate-offline";

    private static final Pattern DOWNLOAD =
        Pattern.compile("^Need to get ([\\d.,]+) ?([kMGT]?B)", Pattern.MULTILINE);
    private static final Pattern DISK = Pattern.compile(
        "^After this operation, ([\\d.,]+) ?([kMGT]?B) (of additional disk space will be used|disk space will be freed)",
        Pattern.MULTILINE);
    private static final Pattern NOTHING =
        Pattern.compile("^0 upgraded, 0 newly installed, 0 to remove", Pattern.MULTILINE);

    @NonNull public final State state;
    public final long downloadBytes;
    /** Added to the phone, never less than 0. */
    public final long diskBytes;

    @VisibleForTesting
    public PackageEstimate(@NonNull State state, long downloadBytes, long diskBytes) {
        this.state = state;
        this.downloadBytes = downloadBytes;
        this.diskBytes = diskBytes;
    }

    /** {@code estimate} in words; null reads as still being worked out. */
    @NonNull
    public static String text(@NonNull Context context, @Nullable PackageEstimate estimate) {
        if (estimate == null) return context.getString(R.string.settings_gui_apps_size_working);
        switch (estimate.state) {
            case SIZED: return context.getString(R.string.settings_gui_apps_size,
                Formatter.formatShortFileSize(context, estimate.downloadBytes),
                Formatter.formatShortFileSize(context, estimate.diskBytes));
            case INSTALLED: return context.getString(R.string.settings_gui_apps_size_installed);
            case OFFLINE: return context.getString(R.string.settings_gui_apps_size_offline);
            default: return context.getString(R.string.settings_gui_apps_size_unknown);
        }
    }

    /**
     * Off the main thread; seconds the first time, when the package lists are fetched. One at a time:
     * a guide opened again waits for the lists the first one is fetching.
     */
    @WorkerThread
    @NonNull
    public static synchronized PackageEstimate of(@NonNull Context context, @NonNull List<String> packages) {
        if (PrefixPackageManager.of(TermuxConstants.TERMUX_PREFIX_DIR) != PrefixPackageManager.Kind.APT) {
            return new PackageEstimate(State.UNKNOWN, 0, 0);
        }
        Process process = null;
        try {
            File dir = new File(context.getCacheDir(), "package-estimate");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no cache folder");
            File script = new File(dir, "estimate.sh");
            Files.write(script.toPath(), script(dir.getPath(), packages).getBytes(StandardCharsets.UTF_8));
            HashMap<String, String> env = new TermuxShellEnvironment().getEnvironment(context, false);
            env.put(UnixShellEnvironment.ENV_PWD, TermuxConstants.TERMUX_HOME_DIR_PATH);
            env.put("LC_ALL", "C");
            ProcessBuilder builder = new ProcessBuilder(TermuxShellUtils.setupShellCommandArguments(
                    TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", new String[] {script.getPath()}))
                .directory(dir).redirectErrorStream(true);
            builder.environment().clear();
            builder.environment().putAll(env);
            process = builder.start();
            process.getOutputStream().close();
            return parse(read(process.getInputStream()));
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not work out the size: " + e.getMessage());
            return new PackageEstimate(State.UNKNOWN, 0, 0);
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
        }
    }

    /**
     * {@code --print-uris} is what keeps this from installing: apt stops after its sums whatever the
     * user's apt.conf says, where {@code --assume-no} only answers questions apt may never ask.
     * Nothing is locked: a running install keeps its lock, and this writes only under {@code dir}.
     */
    @VisibleForTesting
    @NonNull
    static String script(@NonNull String dir, @NonNull List<String> packages) {
        return "d='" + dir.replace("'", "'\\''") + "'\n"
            + "mkdir -p \"$d/lists/partial\"\n"
            + "{ cat \"$PREFIX/etc/apt/sources.list\"; echo; "
            + "echo '" + X11_SOURCE + "'; } > \"$d/new.list\" 2>/dev/null\n"
            + "cmp -s \"$d/new.list\" \"$d/sources.list\" || { rm -f \"$d/fresh\"; mv \"$d/new.list\" \"$d/sources.list\"; }\n"
            + "cp \"$PREFIX/var/lib/apt/extended_states\" \"$d/extended_states\" 2>/dev/null\n"
            + "apt_() { limit=$1; shift; timeout -k 5 \"$limit\" apt-get -o Dir::State::Lists=\"$d/lists\" -o Dir::Etc::SourceList=\"$d/sources.list\""
            + " -o Dir::Etc::SourceParts=\"$d/none\" -o Dir::Cache::pkgcache= -o Dir::Cache::srcpkgcache="
            + " -o Dir::State::extended_states=\"$d/extended_states\" -o Debug::NoLocking=1 \"$@\"; }\n"
            + "if [ -z \"$(find \"$d/fresh\" -mmin -" + LISTS_FRESH_MINUTES + " 2>/dev/null)\" ]; then\n"
            + "if apt_ " + FETCH_LIMIT_SECONDS + " -qq -o Acquire::Retries=0 -o APT::Update::Error-Mode=any update >/dev/null 2>&1; then touch \"$d/fresh\"\n"
            + "elif ! ls \"$d\"/lists/*_Packages* >/dev/null 2>&1; then echo " + OFFLINE_LINE + "; exit; fi\n"
            + "fi\n"
            + "apt_ " + COUNT_LIMIT_SECONDS + " --print-uris install " + String.join(" ", packages) + "\n";
    }

    @VisibleForTesting
    @NonNull
    static PackageEstimate parse(@NonNull String output) {
        if (output.contains(OFFLINE_LINE)) return new PackageEstimate(State.OFFLINE, 0, 0);
        if (NOTHING.matcher(output).find()) return new PackageEstimate(State.INSTALLED, 0, 0);
        Matcher disk = DISK.matcher(output);
        if (!disk.find()) return new PackageEstimate(State.UNKNOWN, 0, 0);
        // No "Need to get" line: everything is downloaded and only waits to be unpacked.
        Matcher download = DOWNLOAD.matcher(output);
        return new PackageEstimate(State.SIZED, download.find() ? bytes(download.group(1), download.group(2)) : 0,
            disk.group(3).endsWith("freed") ? 0 : bytes(disk.group(1), disk.group(2)));
    }

    /** apt counts in thousands and groups the digits with commas. */
    private static long bytes(@Nullable String number, @Nullable String unit) {
        if (number == null || unit == null) return 0;
        double value = Double.parseDouble(number.replace(",", ""));
        for (int power = "BkMGT".indexOf(unit.charAt(0)); power > 0; power--) value *= 1000;
        return Math.round(value);
    }

    @NonNull
    private static String read(@NonNull InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
