package com.termux.app.x11;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.AppEdition;
import com.termux.app.sound.SoundOverlay;
import com.termux.app.store.InstalledPackageVersion;
import com.termux.app.store.StoreCatalogue;
import com.termux.app.store.TlstoreInstaller;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.wayland.MesaWaylandOverlay;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Set;

/**
 * Reads the {@link LinuxAppsNeeds.Facts} of this phone and prefix: the package database once, the
 * GPU, the add-ons and tlstore's catalogues. File work, off the main thread; never throws.
 */
public final class LinuxAppsNeedsProbe {

    private LinuxAppsNeedsProbe() {}

    @WorkerThread
    @NonNull
    public static LinuxAppsNeeds.Facts facts(@NonNull Context context) {
        return facts(context, LinuxDisplayBackend.current(context));
    }

    /** The facts for {@code display}: an app's own Display choice rather than the global one. */
    @WorkerThread
    @NonNull
    public static LinuxAppsNeeds.Facts facts(@NonNull Context context, @NonNull LinuxDisplayBackend display) {
        AppEdition edition = AppEdition.of(context.getPackageName());
        Set<String> installed = InstalledPackageVersion.installedNames();
        X11GpuProbe.Profile driver = edition == AppEdition.TERMUX ? GraphicsGuard.get(context).wanted() : null;
        String refreshed = readText(TlstoreInstaller.refreshedCatalogFile());
        String shipped = readText(TlstoreInstaller.shippedCatalogFile());
        MesaWaylandOverlay.Answer graphics = MesaWaylandOverlay.check();
        boolean graphicsFits = MesaWaylandOverlay.listedFits(
            StoreCatalogue.version(MesaWaylandOverlay.ITEM_ID, refreshed, shipped),
            InstalledPackageVersion.installed("mesa"));
        boolean soundFits = LinuxAppsNeeds.fits(
            StoreCatalogue.version(SoundOverlay.ITEM_ID, refreshed, shipped),
            InstalledPackageVersion.installed("pulseaudio"));
        return new LinuxAppsNeeds.Facts(edition, display, installed, driver, X11GpuProbe.hasTurnip(),
            graphics.state, graphicsFits, SoundOverlay.check(), soundFits);
    }

    /** Whether the graphics test should install the store's graphics add-on: not usable here yet, and one that fits is listed. */
    @WorkerThread
    static boolean graphicsAddOnMissingButFits(@NonNull Context context) {
        if (AppEdition.of(context.getPackageName()) != AppEdition.TERMUX
            || MesaWaylandOverlay.check().state == MesaWaylandOverlay.State.USE) return false;
        String listed = StoreCatalogue.version(MesaWaylandOverlay.ITEM_ID,
            readText(TlstoreInstaller.refreshedCatalogFile()), readText(TlstoreInstaller.shippedCatalogFile()));
        String mesa = InstalledPackageVersion.installed("mesa");
        // The test brings Mesa itself where there is none yet.
        return listed != null && (mesa == null || MesaWaylandOverlay.listedFits(listed, mesa));
    }

    /** What is missing now. */
    @WorkerThread
    @NonNull
    public static LinuxAppsNeeds.Missing missing(@NonNull Context context) {
        return LinuxAppsNeeds.missing(facts(context));
    }

    /**
     * "Install what's missing" as an install-screen job, or null when nothing is. It worked when a
     * fresh look finds nothing missing.
     */
    @WorkerThread
    @Nullable
    public static com.termux.app.install.InstallJob missingJob(@NonNull Context context) {
        return missingJob(context, LinuxDisplayBackend.current(context));
    }

    /** {@link #missingJob(Context)} for {@code display}: what an app opening there lacks. */
    @WorkerThread
    @Nullable
    public static com.termux.app.install.InstallJob missingJob(@NonNull Context context,
                                                               @NonNull LinuxDisplayBackend display) {
        Context app = context.getApplicationContext();
        LinuxAppsNeeds.Facts facts = facts(app, display);
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(facts);
        if (missing.isEmpty()) return null;
        return com.termux.app.install.InstallJob.of(com.termux.app.install.InstallJob.Kind.MISSING,
                LinuxAppsNeeds.command(missing, facts.edition))
            .checkedBy(() -> LinuxAppsNeeds.missing(facts(app, display)).packages.isEmpty());
    }

    @Nullable
    private static String readText(@NonNull File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
