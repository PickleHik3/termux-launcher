package com.termux.privileged.lane;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The command lines {@link RootLane} hands to {@code su}, built as pure strings so the quoting
 * and the order of the staging steps are tested. Every path and value is single-quoted; nothing
 * a catalog name or an argument holds can end a quote.
 */
final class RootLaneCommands {

    /** Printed last by a staging script that ran to the end; anything else is a failure. */
    static final String STAGED_MARKER = "tl-staged-ok";

    static final int SHELL_UID = 2000;

    /** The PATH su is looked up on, for the spawn and the group probe alike. */
    static final String SU_PATH = "/system/bin:/system/xbin";

    /**
     * Android's {@code readproc} group. {@code /proc} is mounted {@code hidepid=2,gid=3009}, so a
     * uid 2000 process outside it sees only its own processes; adb's shell carries it, and a bare
     * {@code su 2000} does not.
     */
    static final int READPROC_GID = 3009;

    private RootLaneCommands() {
    }

    /** {@code 'text'} with each embedded quote written as {@code '\''}. */
    @NonNull
    static String quote(@NonNull String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }

    /** The destination a staged copy of {@code name} with {@code digest} gets. */
    @NonNull
    static String stagedPath(@NonNull String name, @NonNull String digest) {
        return PrivilegedLaneService.BIN_DIR + "/" + name + "-"
            + digest.substring(0, PrivilegedLaneService.DIGEST_PREFIX_LENGTH);
    }

    /**
     * The one root command that stages {@code tempFile} as {@code name}: copies it in unless the
     * destination already has this digest, checks the digest of what landed, drops older copies,
     * then hands the tree to uid 2000 and makes every directory down to the bin directory 0700.
     * Runs as root, so these are the only uid 0 operations the lane has.
     *
     * @throws IllegalArgumentException for a name or digest that is not plain, before any command exists.
     */
    @NonNull
    static String stageScript(@NonNull String tempFile, @NonNull String name, @NonNull String sha256) {
        if (!PrivilegedLaneService.isPlainName(name)) {
            throw new IllegalArgumentException("refusing to stage a binary named '" + name + "'");
        }
        String digest = sha256.toLowerCase(Locale.ROOT);
        if (!PrivilegedCatalog.isHexDigest(digest)) {
            throw new IllegalArgumentException("stage() wants a hex sha256, not '" + sha256 + "'");
        }
        String root = quote(PrivilegedLaneService.ROOT_DIR);
        String bin = quote(PrivilegedLaneService.BIN_DIR);
        String dest = quote(stagedPath(name, digest));
        String fresh = quote(stagedPath(name, digest) + ".new");
        String temp = quote(tempFile);
        String older = quote(PrivilegedLaneService.BIN_DIR + "/" + name + "-") + "????????????";
        String d = quote(digest);
        StringBuilder s = new StringBuilder();
        s.append("umask 077");
        s.append(" && mkdir -p ").append(bin);
        s.append(" && if [ ").append(sum(dest)).append(" != ").append(d)
            .append(" ]; then cp ").append(temp).append(' ').append(fresh)
            .append(" && [ ").append(sum(fresh)).append(" = ").append(d)
            .append(" ] && mv -f ").append(fresh).append(' ').append(dest)
            .append(" || { rm -f ").append(fresh).append("; exit 1; }; fi");
        s.append(" && for f in ").append(older).append("; do [ \"$f\" = ").append(dest)
            .append(" ] || [ ! -f \"$f\" ] || rm -f \"$f\"; done");
        s.append(" && chown -R ").append(SHELL_UID).append(':').append(SHELL_UID).append(' ').append(root);
        s.append(" && chmod 0700 ").append(root).append(' ').append(bin);
        s.append(" && chmod 0755 ").append(dest);
        s.append(" && echo ").append(STAGED_MARKER);
        return s.toString();
    }

    @NonNull
    private static String sum(@NonNull String quotedPath) {
        return "\"$(sha256sum " + quotedPath + " 2>/dev/null | cut -d' ' -f1)\"";
    }

    /**
     * What {@code su} runs: the tool as uid 2000 in its own home, with the service's environment
     * ({@code extraEnv} entries override by key).
     */
    @NonNull
    static String spawnScript(@NonNull String path, String[] args, String[] extraEnv) {
        String name = PrivilegedLaneService.nameOf(path.substring(path.lastIndexOf('/') + 1));
        String home = PrivilegedLaneService.HOME_DIR + "/" + name;
        Map<String, String> env = new LinkedHashMap<>();
        env.put("HOME", home);
        env.put("TERM", LaneRequest.DEFAULT_TERM);
        env.put("LANG", "C.UTF-8");
        env.put("PATH", "/system/bin:/system/xbin");
        env.put("TMPDIR", "/data/local/tmp");
        if (extraEnv != null) {
            for (String entry : extraEnv) {
                int eq = entry == null ? -1 : entry.indexOf('=');
                if (eq > 0) env.put(entry.substring(0, eq), entry.substring(eq + 1));
            }
        }
        StringBuilder s = new StringBuilder();
        s.append("umask 077; mkdir -p ").append(quote(home)).append(" && cd ").append(quote(home))
            .append(" && exec env -i");
        for (Map.Entry<String, String> e : env.entrySet()) {
            s.append(' ').append(e.getKey()).append('=').append(quote(e.getValue()));
        }
        s.append(' ').append(quote(path));
        if (args != null) {
            for (String arg : args) s.append(' ').append(quote(arg == null ? "" : arg));
        }
        return s.toString();
    }

    /** {@code su 2000 -c <script>}. */
    @NonNull
    static String[] spawnArgv(@NonNull String path, String[] args, String[] extraEnv) {
        return spawnArgv(path, args, extraEnv, false);
    }

    /**
     * {@code su [-g 2000 -G 3009] 2000 -c <script>}: with {@code readproc}, the tool also gets
     * the group adb's shell has for reading every process. Only for an su that
     * {@link #groupProbeOk} said honours the group options.
     */
    @NonNull
    static String[] spawnArgv(@NonNull String path, String[] args, String[] extraEnv, boolean readproc) {
        List<String> argv = new ArrayList<>();
        addSuAsShell(argv, readproc);
        argv.add("-c");
        argv.add(spawnScript(path, args, extraEnv));
        return argv.toArray(new String[0]);
    }

    /**
     * Asks su for uid 2000 with {@code readproc} and prints the identity it actually got. Run
     * through {@code sh} with {@link #SU_PATH} as its PATH, so su is looked up the way the spawn's
     * {@code execvp} looks it up: a bare name given to {@code ProcessBuilder} is searched on the
     * launcher's own PATH instead.
     */
    @NonNull
    static String[] groupProbeArgv() {
        List<String> su = new ArrayList<>();
        addSuAsShell(su, true);
        su.add("-c");
        su.add("id -u; id -G");
        StringBuilder script = new StringBuilder("exec");
        for (String word : su) script.append(' ').append(quote(word));
        return new String[] {"/system/bin/sh", "-c", script.toString()};
    }

    /**
     * Whether the probe's output shows uid 2000 holding {@code readproc}. An su without the
     * group options fails, prints usage or ignores them, and each of those reads as no.
     */
    static boolean groupProbeOk(String output) {
        if (output == null) return false;
        String[] lines = output.trim().split("\\s*\\n\\s*");
        if (lines.length < 2 || !lines[0].trim().equals(String.valueOf(SHELL_UID))) return false;
        for (String gid : lines[1].trim().split("\\s+")) {
            if (gid.equals(String.valueOf(READPROC_GID))) return true;
        }
        return false;
    }

    private static void addSuAsShell(@NonNull List<String> argv, boolean readproc) {
        argv.add("su");
        if (readproc) {
            // -g sets the primary group; -G adds a supplementary one (Magisk and KernelSU).
            argv.add("-g");
            argv.add(String.valueOf(SHELL_UID));
            argv.add("-G");
            argv.add(String.valueOf(READPROC_GID));
        }
        argv.add(String.valueOf(SHELL_UID));
    }

    /** Starts {@code main} of the launcher's own APK as uid 2000; what it says besides its answers is dropped. */
    @NonNull
    static String[] programArgv(@NonNull String apk, @NonNull String main) {
        List<String> su = new ArrayList<>();
        addSuAsShell(su, false);
        su.add("-c");
        su.add("CLASSPATH=" + quote(apk) + " exec app_process /system/bin " + main + " 2>/dev/null");
        StringBuilder script = new StringBuilder("exec");
        for (String word : su) script.append(' ').append(quote(word));
        return new String[] {"/system/bin/sh", "-c", script.toString()};
    }

    /** Whether the staging command's output says it ran to the end. */
    static boolean stagedOk(String output) {
        return output != null && output.trim().endsWith(STAGED_MARKER);
    }
}
