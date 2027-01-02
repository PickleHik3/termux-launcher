package com.termux.app;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Runs Termux's own packages under this edition's application id, which is exactly as long as
 * {@code com.termux}. {@code tl-repath} rewrites their paths: once through the bootstrap, then in
 * {@code dpkg-deb}'s place for every later install. {@code as-termux} and its shell hook run what
 * was written for the Termux app and never went through a package. Their sources are in
 * {@code repath/}.
 *
 * <p>All of it lives in the prefix, which an app update does not touch, so each update brings its
 * own copies along: a fix would otherwise never reach an existing install.
 */
final class RepathTool {

    /** The app's copy of one of {@link #FILES}, by asset name. */
    interface Bundled { @NonNull byte[] read(@NonNull String asset) throws IOException; }

    private static final String LOG_TAG = "RepathTool";
    private static final String STOCK_PACKAGE = "com.termux";
    /** Termux itself runs its packages as they are, and on ABIs there is no tool for. */
    private static final boolean IS_STOCK = STOCK_PACKAGE.equals(TermuxConstants.TERMUX_PACKAGE_NAME);
    /** Stands for this edition's application id in the scripts among the assets. */
    private static final String ID_MARK = "@APP_ID@";

    private static final String TOOL_ASSET = "tl-repath";
    private static final String TOOL = "libexec/tl-repath/tl-repath";
    private static final String STAMP = "libexec/tl-repath/from-app";
    private static final String DPKG_DEB = "bin/dpkg-deb";
    private static final String STOCK_DPKG_DEB = DPKG_DEB + ".distrib";
    /** Sourced by login before it starts whichever shell; the user's to edit, so written only once. */
    private static final String LOGIN_HOOK = "etc/termux-login.sh";

    /**
     * Termux's am calls itself com.termux, which Android refuses from this app: every broadcast and
     * activity a command asks for, termux-reload-settings, termux-open and the API add-on's among them.
     */
    private static final String AM = "bin/am";
    private static final String AM_ASSET = "am";

    /** Asset name, place in the prefix. No package owns any of these places. */
    private static final String[][] FILES = {
        {TOOL_ASSET, TOOL},
        {"libtl-as-termux.so", "lib/libtl-as-termux.so"},
        {"as-termux", "bin/as-termux"},
        {"am.jar", "libexec/tl-repath/am.jar"},
        {"login.sh", "libexec/tl-repath/login.sh"},
        {"tl-as-termux.sh", "etc/profile.d/tl-as-termux.sh"},
        {"tl-as-termux.fish", "share/fish/vendor_conf.d/tl-as-termux.fish"},
    };

    /**
     * What the termux-api package calls the API add-on from. One installed before the tool rewrote
     * the add-on's address is brought along by the next app update.
     */
    private static final String[] ADD_ON_CALLERS = {"lib/libtermux-api.so", "libexec/termux-api-broadcast"};

    private RepathTool() {}

    /** A stock symlink target, on this edition's paths. */
    @NonNull
    static String moved(@NonNull String target, @NonNull String packageName) {
        return target.replace("data/data/" + STOCK_PACKAGE + "/", "data/data/" + packageName + "/");
    }

    /** Moves the extracted stock bootstrap in {@code staging} to this edition's id. */
    static void moveBootstrap(@NonNull Context context, @NonNull File staging, @NonNull String prefixPath) throws Exception {
        if (IS_STOCK) return;
        long started = android.os.SystemClock.elapsedRealtime();
        Bundled assets = assets(context);
        replace(new File(staging, TOOL), assets.read(TOOL_ASSET));
        run(new File(staging, TOOL).getPath(), "--tree", staging.getPath());
        // After the rewrite, which would take com.termux out of the scripts that mean it.
        place(staging, assets);
        divert(staging, prefixPath, assets, stamp(context));
        Logger.logInfo(LOG_TAG, "Moved the stock bootstrap to " + context.getPackageName() + " in "
            + (android.os.SystemClock.elapsedRealtime() - started) + " ms");
    }

    /**
     * The bootstrap's checksum lists describe its files as shipped, before they were rewritten. Only
     * {@code dpkg --verify} reads them, so failing here does not fail a setup that is complete.
     */
    static void recordChecksums(@NonNull String prefixPath) {
        if (IS_STOCK) return;
        try {
            writeChecksums(prefixPath);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Recording the bootstrap's checksums", e);
        }
    }

    private static void writeChecksums(@NonNull String prefixPath) throws Exception {
        run(prefixPath + "/bin/bash", "-c", "export PATH=" + prefixPath + "/bin; cd \"$PATH/../var/lib/dpkg/info\" || exit 1; "
            + "for f in *.md5sums; do cut -c35- \"$f\" | (cd / && xargs -r -d '\\n' md5sum) > \"$f.new\" && mv \"$f.new\" \"$f\" || exit 1; done");
    }

    /**
     * After an app update, gives the installed prefix this app's files. Belongs to the process
     * start, which every update causes: a start with no terminal open never asks for the bootstrap.
     */
    static void refreshAtStart(@NonNull Context context) {
        if (IS_STOCK) return;
        try {
            File prefix = TermuxConstants.TERMUX_PREFIX_DIR;
            if (!refresh(prefix, prefix.getPath(), stamp(context), assets(context))) return;
            Logger.logInfo(LOG_TAG, "Updated tl-repath in the prefix");
            for (String caller : ADD_ON_CALLERS) {
                File file = new File(prefix, caller);
                if (file.isFile()) run(new File(prefix, TOOL).getPath(), "--tree", file.getPath());
            }
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Updating tl-repath in the prefix", e);
        }
    }

    static void place(@NonNull File prefix, @NonNull Bundled bundled) throws IOException {
        for (String[] file : FILES) replace(new File(prefix, file[1]), bundled.read(file[0]));
    }

    /**
     * Stands the tool in for {@code staging}'s dpkg-deb and this app's am for its am, and has login
     * load as-termux's hook. The diversions, on the paths the prefix will have, keep an upgrade of
     * their packages from writing its own back over them, or from asking about a config file the user
     * never touched.
     */
    static void divert(@NonNull File staging, @NonNull String prefixPath, @NonNull Bundled bundled, @NonNull String stamp) throws IOException {
        for (String path : new String[]{DPKG_DEB, LOGIN_HOOK, AM}) moveAside(staging, prefixPath, path);
        replace(new File(staging, AM), bundled.read(AM_ASSET));
        replace(new File(staging, DPKG_DEB), bundled.read(TOOL_ASSET));
        Files.write(new File(staging, LOGIN_HOOK).toPath(), ("##\n## This script is sourced by " + prefixPath
            + "/bin/login before executing shell.\n##\n. " + prefixPath + "/libexec/tl-repath/login.sh\n")
            .getBytes(StandardCharsets.UTF_8));
        writeStamp(staging, stamp);
    }

    /**
     * Moves {@code path}'s file to its .distrib name, where dpkg keeps the package's own from then on.
     * One the user diverted elsewhere stays. dpkg refuses every install when a file is diverted twice.
     */
    private static void moveAside(@NonNull File root, @NonNull String prefixPath, @NonNull String path) throws IOException {
        String diverted = prefixPath + "/" + path;
        String aside = diverted + ".distrib";
        File diversions = new File(root, "var/lib/dpkg/diversions");
        String to = null;
        if (diversions.isFile()) {
            // Three lines each: the file, where the package's goes, and the package that asked.
            List<String> lines = Files.readAllLines(diversions.toPath(), StandardCharsets.UTF_8);
            for (int i = 0; i + 2 < lines.size(); i += 3) if (lines.get(i).equals(diverted)) to = lines.get(i + 1);
        }
        if (to != null && !to.equals(aside)) return;
        if (to == null) try (FileOutputStream out = new FileOutputStream(diversions, true)) {
            out.write((diverted + "\n" + aside + "\n:\n").getBytes(StandardCharsets.UTF_8));
        }
        Files.move(new File(root, path).toPath(), new File(root, path + ".distrib").toPath());
    }

    /** Puts this app's am in front of the package's, also in a prefix set up before the app had one. */
    private static void takeAmOver(@NonNull File prefix, @NonNull String prefixPath, @NonNull Bundled bundled) throws IOException {
        File am = new File(prefix, AM);
        File stock = new File(prefix, AM + ".distrib");
        // Without the package's beside it, it may still be this app's: the package was removed.
        boolean ours = stock.isFile() || am.isFile()
            && new String(Files.readAllBytes(am.toPath()), StandardCharsets.ISO_8859_1).contains(AM + ".distrib");
        if (!ours && am.isFile()) {
            moveAside(prefix, prefixPath, AM);
            ours = stock.isFile();
        }
        if (ours) replace(am, bundled.read(AM_ASSET));
    }

    /**
     * Brings an installed prefix's copies up to this app's, once per {@code stamp}. A prefix whose
     * dpkg-deb was never diverted is left alone: overwriting it would lose the real one.
     *
     * @return whether they were replaced
     */
    static boolean refresh(@NonNull File prefix, @NonNull String prefixPath, @NonNull String stamp, @NonNull Bundled bundled) throws IOException {
        if (!new File(prefix, STOCK_DPKG_DEB).isFile() || stamp.equals(readStamp(prefix))) return false;
        place(prefix, bundled);
        replace(new File(prefix, DPKG_DEB), bundled.read(TOOL_ASSET));
        takeAmOver(prefix, prefixPath, bundled);
        writeStamp(prefix, stamp);
        return true;
    }

    /** By rename: an install running now keeps the file it started with, and none sees half of one. */
    private static void replace(@NonNull File target, @NonNull byte[] content) throws IOException {
        Files.createDirectories(target.getParentFile().toPath());
        File next = new File(target.getPath() + ".tl-new");
        Files.write(next.toPath(), content);
        if (!next.setExecutable(true, true)) throw new IOException("chmod " + next);
        Files.move(next.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String readStamp(@NonNull File prefix) {
        try {
            return new String(Files.readAllBytes(new File(prefix, STAMP).toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void writeStamp(@NonNull File prefix, @NonNull String stamp) throws IOException {
        Files.write(new File(prefix, STAMP).toPath(), stamp.getBytes(StandardCharsets.UTF_8));
    }

    private static String stamp(@NonNull Context context) throws Exception {
        return Long.toString(context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime);
    }

    /** Compiled files come from the ABI's folder; scripts get this edition's id. */
    private static Bundled assets(@NonNull Context context) {
        return name -> {
            boolean script = name.equals(AM_ASSET) || name.startsWith("as-termux") || name.endsWith(".sh") || name.endsWith(".fish");
            boolean anyAbi = script || name.endsWith(".jar");
            byte[] content = read(context, "repath/" + (anyAbi ? "" : Build.SUPPORTED_ABIS[0] + "/") + name);
            return script ? new String(content, StandardCharsets.UTF_8).replace(ID_MARK, context.getPackageName())
                .getBytes(StandardCharsets.UTF_8) : content;
        };
    }

    private static byte[] read(@NonNull Context context, @NonNull String asset) throws IOException {
        try (InputStream in = context.getAssets().open(asset); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            return out.toByteArray();
        }
    }

    private static void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream in = process.getInputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) output.write(buffer, 0, read);
        }
        int code = process.waitFor();
        if (code != 0) throw new IOException(command[0] + " exited " + code + "\n" + output.toString("UTF-8"));
    }
}
