package com.termux.app.store;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Puts {@code tlstore} (and its {@code tl}/{@code tls} aliases) in the prefix, the way the
 * launcher already puts {@code launcherctl} and {@code termux-x11} there.
 *
 * <p>It refuses to overwrite a {@code tlstore}, {@code tl} or {@code tls} it did not write.
 * Someone who already has a command by one of those names has made a choice, and a home screen
 * must not quietly take it out from under them. Every file is written beside its destination and
 * moved into place, so a reader never sees a half-written command, and a destination that is a
 * foreign symlink is never followed.
 *
 * <p>It also drops {@code ~/.termux/motd.sh}, the greeting Termux's {@code login} script prints
 * on every new session, so a user meets {@code tlstore} without having to go looking for it. The
 * file follows the same never-overwrite-a-user's-own-thing rule as the CLI: it is written the
 * first time and rewritten only while its sha256 still matches what this class wrote last time
 * (recorded in {@code .motd-sha256} beside the marker); a file that has drifted from that — the
 * user edited or replaced it — is left alone for good.
 *
 * <p>It also ships {@code tlstore-ui}, the full-screen store UI, the same way: one asset per ABI
 * ({@code tlstore/tlstore-ui-<abi>}, plain assets rather than a {@code jniLibs} entry, since this
 * is a regular program a shell execs, not a library the app dlopens). The
 * device's first supported ABI with a matching asset wins; a device with none bundled gets nothing
 * written and keeps whatever was there before, so {@code tlstore} falls back to printing the list.
 * A binary already in place that this class did not write (no matching {@code .tlstore-ui-sha256}
 * record) is left alone, the same as a foreign {@code tlstore}/{@code tl}/{@code tls}.
 *
 * <p>All of it is disk I/O; {@link #installAsync} keeps it off the main thread.
 */
public final class TlstoreInstaller {

    private static final String LOG_TAG = "TlstoreInstaller";

    /** Bumped whenever the written files change, so an upgrade rewrites them once. */
    @VisibleForTesting static final int VERSION = 1;

    private static final String PREFIX = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
    private static final String BIN_DIR = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;
    private static final String LIBEXEC_DIR = PREFIX + "/libexec/termux-launcher/tlstore";
    private static final String DATA_HOME_DIR = TermuxConstants.TERMUX_DATA_HOME_DIR_PATH;
    /** The engine's {@code DATA_DIR}: where a refreshed catalog and the installed state live. */
    private static final String USER_DATA_DIR = TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/share/tlstore";

    /** The catalog this class writes from the APK: the engine's {@code BASE_CATALOG}. */
    @NonNull
    public static File shippedCatalogFile() {
        return new File(LIBEXEC_DIR, "catalog.tsv");
    }

    /** The catalog {@code tlstore refresh} downloads: the engine's {@code USER_CATALOG}, which wins when newer. */
    @NonNull
    public static File refreshedCatalogFile() {
        return new File(USER_DATA_DIR, "catalog.tsv");
    }

    private static final String TLSTORE_ASSET = "tlstore/tlstore";
    private static final String CATALOG_ASSET = "tlstore/catalog.tsv";
    private static final String TRUSTED_KEY_ASSET = "tlstore/trusted.pub";
    /** {@code motd.sh} ships at the assets root, not under {@code tlstore/}: it is the launcher's
     *  own welcome text, not part of the pinned tlstore release (see {@code app/tlstore.lock}). */
    private static final String MOTD_ASSET = "motd.sh";
    /** The welcome's logo as it arrives, made by {@code scripts/welcome-motion.py}; {@code motd.sh} prints them. */
    private static final String[] MOTION_ASSETS = {"motd/play-dark", "motd/play-light", "motd/settle"};
    /** Where they go in the store's folder. */
    @VisibleForTesting static final String MOTION_DIR = "welcome";
    /** {@code tlstore/tlstore-ui-<abi>}, e.g. {@code tlstore/tlstore-ui-arm64-v8a}. */
    private static final String TLSTORE_UI_ASSET_PREFIX = "tlstore/tlstore-ui-";

    /** The name every alias points at; also the {@code #!}-less command itself. */
    private static final String TLSTORE_NAME = "tlstore";

    /** Every marker this launcher has ever written, so "is this ours?" survives an upgrade. */
    @VisibleForTesting static final String MARKER_PREAMBLE = "# written by termux-launcher";

    /** One thread for the prefix writes: they are rare and must never overlap. */
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tlstore-installer");
        thread.setDaemon(true);
        return thread;
    });

    /** What the install attempt found. */
    public static final class Result {

        public enum Kind { NO_PREFIX, UP_TO_DATE, FOREIGN_COMMAND, INSTALLED, FAILED }

        /** The prefix is not there yet — the bootstrap has not run. */
        public static final Result NO_PREFIX = new Result(Kind.NO_PREFIX, null);
        /** Nothing to do: the same version is already written. */
        public static final Result UP_TO_DATE = new Result(Kind.UP_TO_DATE, null);
        /** {@code tlstore} (or an alias) is in place and ours. */
        public static final Result INSTALLED = new Result(Kind.INSTALLED, null);
        public static final Result FAILED = new Result(Kind.FAILED, null);

        @NonNull public final Kind kind;
        /**
         * Which existing command blocked the install ({@code "tlstore"}, {@code "tl"} or
         * {@code "tls"}); {@code null} unless {@link #kind} is {@link Kind#FOREIGN_COMMAND}.
         */
        @Nullable public final String foreignCommand;

        private Result(@NonNull Kind kind, @Nullable String foreignCommand) {
            this.kind = kind;
            this.foreignCommand = foreignCommand;
        }

        @NonNull
        private static Result foreignCommand(@NonNull String name) {
            return new Result(Kind.FOREIGN_COMMAND, name);
        }

        @NonNull
        @Override
        public String toString() {
            return foreignCommand == null ? kind.toString() : kind + "(" + foreignCommand + ")";
        }
    }

    /** Where the shipped files' bytes come from: the app's assets, or a fixture. */
    interface AssetSource {
        @NonNull InputStream open(@NonNull String name) throws IOException;
    }

    @NonNull private final File binDir;
    @NonNull private final File libexecDir;
    /** {@code ~/.termux}, where {@code motd.sh} goes; its parent is the user's home directory. */
    @NonNull private final File dataHomeDir;
    @NonNull private final String applicationId;
    /** The app's versionName: every release rewrites the files, so a changed asset ships. */
    @NonNull private final String release;
    @NonNull private final AssetSource assets;
    /** ABIs to try for {@code tlstore-ui}, most preferred first; {@link Build#SUPPORTED_ABIS}. */
    @NonNull private final String[] abis;

    @VisibleForTesting
    TlstoreInstaller(@NonNull File binDir, @NonNull File libexecDir, @NonNull File dataHomeDir,
                     @NonNull String applicationId, @NonNull String release,
                     @NonNull AssetSource assets) {
        this(binDir, libexecDir, dataHomeDir, applicationId, release, assets, Build.SUPPORTED_ABIS);
    }

    @VisibleForTesting
    TlstoreInstaller(@NonNull File binDir, @NonNull File libexecDir, @NonNull File dataHomeDir,
                     @NonNull String applicationId, @NonNull String release,
                     @NonNull AssetSource assets, @NonNull String[] abis) {
        this.binDir = binDir;
        this.libexecDir = libexecDir;
        this.dataHomeDir = dataHomeDir;
        this.applicationId = applicationId;
        this.release = release;
        this.assets = assets;
        this.abis = abis;
    }

    /** The installer for this launcher's own prefix. */
    @NonNull
    static TlstoreInstaller forPrefix(@NonNull Context context) {
        Context app = context.getApplicationContext();
        // versionName plus the APK's install time: a release rewrites the files, and so does
        // any reinstall of the same version during development, when the assets may have moved.
        String release;
        try {
            android.content.pm.PackageInfo info =
                app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
            release = (info.versionName == null ? "unknown" : info.versionName)
                + "/" + info.lastUpdateTime;
        } catch (Exception e) {
            release = "unknown";
        }
        return new TlstoreInstaller(new File(BIN_DIR), new File(LIBEXEC_DIR),
            new File(DATA_HOME_DIR), app.getPackageName(), release + "/"
                + app.getResources().getConfiguration().getLocales().get(0).getLanguage(),
            name -> MOTD_ASSET.equals(name) ? MotdScript.open(app, new File(LIBEXEC_DIR, MOTION_DIR)) : app.getAssets().open(name));
    }

    // ---- The static face the launcher uses -------------------------------------------------

    /**
     * Write the CLI and its aliases if they are missing or out of date, off the main thread, and
     * report on it. Safe to call on every app start: an up-to-date install is one file read.
     */
    public static void installAsync(@NonNull Context context, @NonNull Consumer<Result> onResult) {
        TlstoreInstaller installer = forPrefix(context);
        Handler main = new Handler(Looper.getMainLooper());
        EXECUTOR.execute(() -> {
            Result result = installer.install();
            main.post(() -> onResult.accept(result));
        });
    }

    // ---- The work ---------------------------------------------------------------------------

    @NonNull File tlstoreScript() { return new File(binDir, "tlstore"); }
    @NonNull File tlAlias() { return new File(binDir, "tl"); }
    @NonNull File tlsAlias() { return new File(binDir, "tls"); }
    @NonNull File catalogFile() { return new File(libexecDir, "catalog.tsv"); }
    @NonNull File trustedKeyFile() { return new File(libexecDir, "trusted.pub"); }
    @NonNull File markerFile() { return new File(libexecDir, ".installed"); }
    @NonNull File motdFile() { return new File(dataHomeDir, "motd.sh"); }
    @NonNull File motdShaFile() { return new File(libexecDir, ".motd-sha256"); }
    @NonNull File tlstoreUiFile() { return new File(libexecDir, "tlstore-ui"); }
    @NonNull File tlstoreUiShaFile() { return new File(libexecDir, ".tlstore-ui-sha256"); }

    @NonNull
    Result install() {
        if (!binDir.isDirectory()) return Result.NO_PREFIX;
        String marker = MARKER_PREAMBLE + " v" + VERSION + " " + applicationId + " " + release + "\n";
        if (marker.equals(read(markerFile()))) {
            // The CLI, its aliases, the catalog and the key are already this release's; nothing
            // there can have changed without the marker changing too. tlstore-ui is different:
            // two builds can share the same applicationId/versionName (a debug rebuild during
            // development, or a reinstall Android does not consider an update) while shipping a
            // different binary, and installTlstoreUi() already tells "unchanged" from "changed"
            // from "foreign" by the bundled asset's own bytes, not by this marker. So it always
            // runs here too — cheap (a sha256 of one small file) when nothing changed.
            if (libexecDir.isDirectory()) {
                try {
                    installTlstoreUi();
                } catch (Exception e) {
                    Logger.logErrorExtended(LOG_TAG, "Failed to refresh tlstore-ui: " + e.getMessage());
                }
            }
            return Result.UP_TO_DATE;
        }
        String foreign = foreignCommandName();
        if (foreign != null) {
            Logger.logInfo(LOG_TAG, "Leaving a " + foreign + " we did not write alone");
            return Result.foreignCommand(foreign);
        }
        try {
            if (!libexecDir.isDirectory() && !libexecDir.mkdirs()) {
                throw new IOException("Failed to create " + libexecDir);
            }
            byte[] bundled;
            try (InputStream in = assets.open(TLSTORE_ASSET)) {
                bundled = readAll(in);
            }
            // tlstore updates itself from its own releases, independently of this APK. A copy
            // already newer than the one bundled here is kept, and tlstore-ui with it, since the
            // two are updated as a pair; putting the older script back under a newer UI is what
            // broke the store once.
            String installedVersion = tlstoreVersion(readHead(tlstoreScript(), 4096));
            String bundledVersion = tlstoreVersion(new String(bundled, 0, Math.min(bundled.length, 4096), StandardCharsets.UTF_8));
            boolean keepInstalled = isNewerVersion(installedVersion, bundledVersion);
            if (keepInstalled) {
                Logger.logInfo(LOG_TAG, "Keeping tlstore " + installedVersion + ", newer than the bundled " + bundledVersion);
            } else {
                writeAtomically(tlstoreScript(), new java.io.ByteArrayInputStream(bundled), true, true);
            }
            writeSymlinkAtomically(tlAlias(), TLSTORE_NAME);
            writeSymlinkAtomically(tlsAlias(), TLSTORE_NAME);
            try (InputStream in = assets.open(CATALOG_ASSET)) {
                writeAtomically(catalogFile(), in, true, false);
            }
            // The signing key may ship in a later build; an install must not fail for its sake.
            try (InputStream in = assets.open(TRUSTED_KEY_ASSET)) {
                writeAtomically(trustedKeyFile(), in, true, false);
            } catch (IOException e) {
                Logger.logInfo(LOG_TAG, "No trusted.pub asset yet; installing tlstore without it");
            }
            installMotion();
            installMotd();
            if (!keepInstalled) installTlstoreUi();
            writeAtomically(markerFile(), bytes(marker), true, false);
            return Result.INSTALLED;
        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to install tlstore: " + e.getMessage());
            return Result.FAILED;
        }
    }

    /**
     * The name of a {@code tlstore}/{@code tl}/{@code tls} in {@code bin} that is not ours, or
     * {@code null} if all that exist there are ours (or none exist).
     */
    @Nullable
    String foreignCommandName() {
        if (isForeignScript(tlstoreScript())) return "tlstore";
        if (isForeignAlias(tlAlias())) return "tl";
        if (isForeignAlias(tlsAlias())) return "tls";
        return null;
    }

    /** True while a {@code tlstore} exists that is not our marker-carrying, non-symlink script. */
    private boolean isForeignScript(@NonNull File file) {
        if (Files.isSymbolicLink(file.toPath())) return true;
        if (!file.exists()) return false;
        String head = readHead(file, 4096);
        return head == null || !head.contains(MARKER_PREAMBLE);
    }

    /** True while a {@code tl}/{@code tls} exists that is not our symlink to {@code tlstore}. */
    private boolean isForeignAlias(@NonNull File file) {
        if (!Files.isSymbolicLink(file.toPath())) return file.exists();
        try {
            return !TLSTORE_NAME.equals(Files.readSymbolicLink(file.toPath()).toString());
        } catch (IOException e) {
            return true;
        }
    }

    // ---- The greeting ------------------------------------------------------------------------

    /** The welcome's animation; without it the welcome shows its logo still. */
    private void installMotion() {
        File dir = new File(libexecDir, MOTION_DIR);
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Failed to create " + dir);
            for (String asset : MOTION_ASSETS) try (InputStream in = assets.open(asset)) {
                writeAtomically(new File(dir, new File(asset).getName()), in, true, false);
            }
        } catch (IOException e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to install the welcome's animation: " + e.getMessage());
        }
    }

    /**
     * Write {@code ~/.termux/motd.sh} the first time, and rewrite it on an asset change only
     * while its sha256 still matches the sha256 this class recorded the last time it wrote the
     * file — proof the user never touched it. Anything else about the existing file (missing
     * record, mismatched sha) means someone else owns it now, so it is left alone; the whole
     * install still counts as {@link Result.Kind#INSTALLED}. A missing home directory (the
     * bootstrap has not run) is not an error: there is nowhere to put the file yet.
     */
    private void installMotd() {
        File home = dataHomeDir.getParentFile();
        if (home == null || !home.isDirectory()) {
            Logger.logDebug(LOG_TAG, "Skipping motd.sh: " + home + " does not exist yet");
            return;
        }
        try {
            byte[] asset;
            try (InputStream in = assets.open(MOTD_ASSET)) {
                asset = readAll(in);
            }
            String assetSha = sha256Hex(asset);
            File motd = motdFile();
            if (motd.isFile()) {
                String currentSha = sha256Hex(Files.readAllBytes(motd.toPath()));
                String previousSha = read(motdShaFile());
                if (previousSha == null || !previousSha.equals(currentSha)) {
                    Logger.logDebug(LOG_TAG, "Leaving " + motd + " alone; its content does not "
                        + "match what this launcher last wrote there");
                    return;
                }
                if (currentSha.equals(assetSha)) return; // already the current asset
            }
            if (!dataHomeDir.isDirectory() && !dataHomeDir.mkdirs()) {
                throw new IOException("Failed to create " + dataHomeDir);
            }
            writeAtomically(motd, new java.io.ByteArrayInputStream(asset), true, true);
            writeAtomically(motdShaFile(), bytes(assetSha), true, false);
        } catch (IOException e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to install motd.sh: " + e.getMessage());
        }
    }

    // ---- The store UI binary ------------------------------------------------------------------

    /**
     * Write {@code tlstore-ui} for this device's ABI, if the APK carries one. Rewritten whenever
     * the bundled asset's bytes change (a release ships a newer build). Unlike everything else
     * this class writes, that check runs on <em>every</em> {@link #install()} call, including one
     * the outer marker already calls {@link Result.Kind#UP_TO_DATE} — this method's own sha256
     * comparison is what decides freshness here, since two builds can share the same
     * applicationId/versionName while shipping a different binary (a debug rebuild, or a
     * reinstall Android does not treat as an update). Left alone — the way an edited
     * {@code motd.sh} is — once a file is there whose sha256 does not match
     * {@code .tlstore-ui-sha256}, meaning either a foreign file sits there or the on-disk copy has
     * already drifted from what was written; either way it is not this class's to overwrite. A
     * symlink at the destination counts as foreign too, the same rule {@link #writeAtomically}
     * enforces for every other file here.
     */
    private void installTlstoreUi() {
        byte[] asset;
        try {
            asset = findTlstoreUiAsset();
        } catch (IOException e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to read a bundled tlstore-ui: " + e.getMessage());
            return;
        }
        if (asset == null) {
            Logger.logDebug(LOG_TAG, "No tlstore-ui bundled for this device's ABI; "
                + "tlstore falls back to printing the list");
            return;
        }
        try {
            File binary = tlstoreUiFile();
            if (Files.isSymbolicLink(binary.toPath())) {
                Logger.logInfo(LOG_TAG, "Leaving tlstore-ui alone; a symlink is there");
                return;
            }
            String assetSha = sha256Hex(asset);
            if (binary.isFile()) {
                String currentSha = sha256Hex(Files.readAllBytes(binary.toPath()));
                if (currentSha.equals(assetSha)) return; // already the current build
                String previousSha = read(tlstoreUiShaFile());
                if (previousSha == null || !previousSha.equals(currentSha)) {
                    Logger.logDebug(LOG_TAG, "Leaving " + binary + " alone; its content does not "
                        + "match what this launcher last wrote there");
                    return;
                }
            }
            writeAtomically(binary, new java.io.ByteArrayInputStream(asset), true, true);
            writeAtomically(tlstoreUiShaFile(), bytes(assetSha), true, false);
        } catch (IOException e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to install tlstore-ui: " + e.getMessage());
        }
    }

    /**
     * The bundled {@code tlstore-ui} bytes for the first ABI in {@link #abis} the APK carries one
     * for, or {@code null} when none of them do.
     */
    @Nullable
    private byte[] findTlstoreUiAsset() throws IOException {
        for (String abi : abis) {
            try (InputStream in = assets.open(TLSTORE_UI_ASSET_PREFIX + abi)) {
                return readAll(in);
            } catch (java.io.FileNotFoundException e) {
                // Not bundled for this ABI; try the next.
            }
        }
        return null;
    }

    @NonNull
    static byte[] readAll(@NonNull InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    @NonNull
    private static String sha256Hex(@NonNull byte[] data) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is a required Java algorithm", e);
        }
    }

    // ---- Files ------------------------------------------------------------------------------

    /**
     * Write {@code content} to a temporary file beside {@code destination}, give it its final
     * mode, and move it into place in one step. A destination that is a symlink is refused rather
     * than followed: the launcher writes its own files, never through someone else's link.
     *
     * @param ownerWritable whether the owner keeps write access
     * @param executable    whether everyone may execute it (the {@code tlstore} script)
     */
    private static void writeAtomically(@NonNull File destination, @NonNull InputStream content,
                                        boolean ownerWritable, boolean executable)
            throws IOException {
        if (Files.isSymbolicLink(destination.toPath())) {
            throw new IOException(destination + " is a symlink; refusing to write through it");
        }
        File dir = destination.getParentFile();
        if (dir == null) throw new IOException(destination + " has no directory");
        File temp = File.createTempFile(".termux-tlstore-", ".tmp", dir);
        try {
            try (OutputStream out = new FileOutputStream(temp, false)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = content.read(buffer)) > 0) out.write(buffer, 0, read);
            }
            // Mode first, then move, so the file is never observable half-permissioned.
            temp.setReadable(false, false);
            temp.setWritable(false, false);
            temp.setExecutable(false, false);
            temp.setReadable(true, false);
            if (ownerWritable) temp.setWritable(true, true);
            if (executable) temp.setExecutable(true, false);
            Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    /**
     * Create a relative symlink pointing at {@code target} beside {@code destination}, and move it
     * into place atomically, replacing whatever is there. Only called once the caller has already
     * established that an existing destination is ours, so replacing it is safe.
     */
    private static void writeSymlinkAtomically(@NonNull File destination, @NonNull String target)
            throws IOException {
        File dir = destination.getParentFile();
        if (dir == null) throw new IOException(destination + " has no directory");
        File temp = new File(dir, ".termux-tlstore-" + UUID.randomUUID() + ".tmp");
        try {
            Path link = Files.createSymbolicLink(temp.toPath(), Paths.get(target));
            Files.move(link, destination.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp.toPath());
        }
    }

    @NonNull
    private static InputStream bytes(@NonNull String content) {
        return new java.io.ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    /** The {@code TLSTORE_VERSION=} a script declares in its opening lines, or null. */
    @Nullable
    @VisibleForTesting
    static String tlstoreVersion(@Nullable String head) {
        if (head == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^TLSTORE_VERSION=([0-9][0-9.]*)$").matcher(head);
        return m.find() ? m.group(1) : null;
    }

    /** True when dotted version {@code a} is newer than {@code b}; false when either is unknown. */
    public static boolean isNewerVersion(@Nullable String a, @Nullable String b) {
        if (a == null || b == null) return false;
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length && !x[i].isEmpty() ? Long.parseLong(x[i]) : 0;
            long q = i < y.length && !y[i].isEmpty() ? Long.parseLong(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    /** The first {@code limit} bytes as text: the marker sits in a script's opening lines. */
    @Nullable
    private static String readHead(@NonNull File file, int limit) {
        if (!file.isFile()) return null;
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] buffer = new byte[limit];
            int total = 0;
            int read;
            while (total < limit && (read = in.read(buffer, total, limit - total)) > 0) total += read;
            return new String(buffer, 0, total, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    private static String read(@NonNull File file) {
        if (!file.isFile() || file.length() > 64 * 1024) return null;
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
