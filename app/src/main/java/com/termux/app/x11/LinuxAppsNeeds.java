package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AppEdition;
import com.termux.app.sound.SoundOverlay;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.wayland.MesaWaylandOverlay;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * What Linux apps need, whatever was picked, and which of it a prefix lacks: the one list "Set up
 * Linux apps" installs and "Install what's missing" checks against, so every place that finds a
 * piece missing agrees on what it is.
 *
 * <ul>
 *   <li>{@link GuiAppsSetup#basePackages}: the keyboard data, the session bus, the display's own
 *       packages, the window manager, the input method, the sound server.
 *   <li>Graphics, Termux edition: Mesa, and Turnip on a phone with an Adreno GPU (Mesa does not
 *       bring it, and without it the graphics pick falls back to software).
 *   <li>tlstore's add-ons, Termux edition: the graphics add-on under Wayland Display and the sound
 *       add-on, each only when the store's copy fits the installed package (otherwise installing
 *       it changes nothing, and offering it again and again helps no one).
 * </ul>
 *
 * Pure: {@link Facts} come in, an answer comes out. The nix edition needs nothing from here.
 */
public final class LinuxAppsNeeds {

    private LinuxAppsNeeds() {}

    /** What a prefix holds, read once ({@code LinuxAppsNeedsProbe}). */
    public static final class Facts {
        @NonNull final AppEdition edition;
        @NonNull final LinuxDisplayBackend display;
        /** The installed packages among {@link #wanted}'s names. */
        @NonNull final Collection<String> installed;
        /** The phone has an Adreno GPU ({@link X11GpuProbe#KGSL_DEVICE}). */
        final boolean adreno;
        /** The prefix holds a Turnip driver file ({@link X11GpuProbe#hasTurnip}). */
        final boolean turnip;
        @NonNull final MesaWaylandOverlay.State graphicsAddOn;
        /** The store's graphics add-on fits the installed Mesa (or Mesa comes with this run). */
        final boolean graphicsAddOnFits;
        final boolean soundAddOnUsable;
        /** The store's sound add-on fits the installed PulseAudio. */
        final boolean soundAddOnFits;

        public Facts(@NonNull AppEdition edition, @NonNull LinuxDisplayBackend display,
                     @NonNull Collection<String> installed, boolean adreno, boolean turnip,
                     @NonNull MesaWaylandOverlay.State graphicsAddOn, boolean graphicsAddOnFits,
                     boolean soundAddOnUsable, boolean soundAddOnFits) {
            this.edition = edition;
            this.display = display;
            this.installed = installed;
            this.adreno = adreno;
            this.turnip = turnip;
            this.graphicsAddOn = graphicsAddOn;
            this.graphicsAddOnFits = graphicsAddOnFits;
            this.soundAddOnUsable = soundAddOnUsable;
            this.soundAddOnFits = soundAddOnFits;
        }
    }

    /** The missing part; empty when nothing is. */
    public static final class Missing {
        @NonNull public final List<String> packages;
        public final boolean graphicsAddOn;
        public final boolean soundAddOn;

        Missing(@NonNull List<String> packages, boolean graphicsAddOn, boolean soundAddOn) {
            this.packages = Collections.unmodifiableList(packages);
            this.graphicsAddOn = graphicsAddOn;
            this.soundAddOn = soundAddOn;
        }

        /** This and {@code more} packages besides (a desktop's own), each once. */
        @NonNull
        Missing with(@NonNull Collection<String> more) {
            java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(packages);
            all.addAll(more);
            return new Missing(new ArrayList<>(all), graphicsAddOn, soundAddOn);
        }

        public boolean isEmpty() {
            return packages.isEmpty() && !graphicsAddOn && !soundAddOn;
        }
    }

    /** The graphics packages {@code edition} sets up: Mesa, with Turnip on an Adreno phone. */
    @NonNull
    static List<String> graphicsPackages(@NonNull AppEdition edition, boolean adreno) {
        if (edition != AppEdition.TERMUX) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        out.add("mesa");
        if (adreno) out.add(X11GpuProbe.TURNIP_PACKAGE);
        return out;
    }

    /** Every package Linux apps need on {@code edition} and {@code display}, in install order. */
    @NonNull
    public static List<String> wanted(@NonNull AppEdition edition, @NonNull LinuxDisplayBackend display,
                                      boolean adreno) {
        if (edition == AppEdition.NIX) return Collections.emptyList();
        List<String> out = new ArrayList<>(GuiAppsSetup.basePackages(edition, display));
        out.addAll(graphicsPackages(edition, adreno));
        return out;
    }

    /** What {@code facts}' prefix lacks of {@link #wanted}. */
    @NonNull
    public static Missing missing(@NonNull Facts facts) {
        List<String> packages = new ArrayList<>();
        for (String name : wanted(facts.edition, facts.display, facts.adreno)) {
            // Turnip counts by its driver file, as the graphics pick does.
            boolean present = name.equals(X11GpuProbe.TURNIP_PACKAGE)
                ? facts.turnip || facts.installed.contains(name) : facts.installed.contains(name);
            if (!present) packages.add(name);
        }
        boolean termux = facts.edition == AppEdition.TERMUX;
        // With Mesa or PulseAudio coming in this same run there is no installed version to fit
        // yet: the add-on is tried, and a miss stops nothing ({@link #command}).
        boolean graphics = termux && facts.display == LinuxDisplayBackend.WAYLAND
            && facts.graphicsAddOn != MesaWaylandOverlay.State.USE
            && (facts.graphicsAddOnFits || packages.contains("mesa"));
        boolean sound = termux && !facts.soundAddOnUsable
            && (facts.soundAddOnFits || packages.contains("pulseaudio"));
        return new Missing(packages, graphics, sound);
    }

    /**
     * The command that installs {@code missing} on {@code edition}; empty when nothing is missing.
     * The add-ons come from the store, which does not need the package manager, so they are
     * tried after the packages whatever the packages did.
     */
    @NonNull
    public static String command(@NonNull Missing missing, @NonNull AppEdition edition) {
        String packages = "";
        if (!missing.packages.isEmpty()) {
            // The upgrade first, so a package is not installed onto stale libraries; when it fails
            // (a repository mid-change) the install is still tried, and says which package failed.
            String repo = edition == AppEdition.TERMUX ? "pkg install x11-repo && " : "";
            String names = String.join(" ", missing.packages);
            packages = repo + com.termux.app.install.InstallScript.carryOnIfFails("pkg upgrade") + " && "
                + com.termux.app.install.InstallScript.sayWhichIfFails("pkg install " + names, names);
        }
        List<String> addOns = new ArrayList<>();
        if (missing.graphicsAddOn) {
            // With Mesa already installed the add-on is the whole of this step and a miss fails
            // it (the job's check never looks at add-ons); with Mesa arriving in this run it is
            // tried and a miss stops nothing.
            addOns.add(missing.packages.contains("mesa")
                ? com.termux.app.install.InstallScript.addOnIfInstalled("mesa", MesaWaylandOverlay.ITEM_ID)
                : com.termux.app.install.InstallScript.addOnIfInstalledStrict("mesa", MesaWaylandOverlay.ITEM_ID));
        }
        // The sound add-on is a fix on top: a store without it stops nothing.
        if (missing.soundAddOn) addOns.add(com.termux.app.install.InstallScript.addOnIfInstalled("pulseaudio", SoundOverlay.ITEM_ID));
        if (addOns.isEmpty()) return packages;
        return com.termux.app.install.InstallScript.thenAddOns(packages.isEmpty() ? "true" : packages,
            String.join("; ", addOns));
    }

    /**
     * The graphics part "Set up Linux apps" adds to its command on the Termux edition: Mesa and
     * Turnip on an Adreno phone, then the graphics add-on under Wayland Display (a store that does
     * not have it for this Mesa yet stops nothing: "Install what's missing" offers it later).
     * It runs only after a setup that worked, apart from the add-on ({@link #setupJob}).
     * Empty on other editions.
     */
    @NonNull
    public static String graphicsPackagesStep(@NonNull AppEdition edition, boolean adreno) {
        List<String> packages = graphicsPackages(edition, adreno);
        return packages.isEmpty() ? "" : "pkg install " + String.join(" ", packages);
    }

    /** The graphics add-on step of {@link #setupJob}: empty unless Wayland Display on the Termux edition. */
    @NonNull
    public static String graphicsAddOnStep(@NonNull AppEdition edition, @NonNull LinuxDisplayBackend display,
                                           boolean adreno) {
        if (graphicsPackages(edition, adreno).isEmpty() || display != LinuxDisplayBackend.WAYLAND) return "";
        return com.termux.app.install.InstallScript.addOnIfInstalled("mesa", MesaWaylandOverlay.ITEM_ID);
    }

    /**
     * The version a tlstore catalogue lists {@code item} at (its third column), or null. The
     * refreshed catalogue first, then the shipped one.
     */
    @Nullable
    public static String catalogueVersion(@NonNull String item, @Nullable String... catalogues) {
        for (String text : catalogues) {
            if (text == null) continue;
            for (String line : text.split("\n")) {
                if (!line.startsWith(item + "\t")) continue;
                String[] f = line.split("\t", 4);
                if (f.length >= 3 && !f[2].trim().isEmpty()) return f[2].trim();
            }
        }
        return null;
    }

    /**
     * Whether an add-on listed at {@code listed} (say {@code 26.3.1+tl.2}) fits the installed
     * package at {@code installed} (say {@code 26.3.1-0}): the same upstream release.
     */
    public static boolean fits(@Nullable String listed, @Nullable String installed) {
        if (listed == null || installed == null) return false;
        int plus = listed.indexOf('+');
        String upstream = plus > 0 ? listed.substring(0, plus) : listed;
        return MesaWaylandOverlay.upstreamVersion(upstream).equals(MesaWaylandOverlay.upstreamVersion(installed));
    }

    /**
     * Set up Linux apps as one install-screen job: {@code setupCommand} (GuiAppsSetup's), then
     * the graphics for this phone ({@link #graphicsPackagesStep}), which may fail without failing the setup
     * (the graphics page and the first-launch setup offer it again). It worked when the setup's
     * marker file is there; {@code password} is kept out of sight.
     */
    @NonNull
    public static com.termux.app.install.InstallJob setupJob(@NonNull String setupCommand,
                                                             @Nullable String password,
                                                             @NonNull AppEdition edition,
                                                             @NonNull LinuxDisplayBackend display,
                                                             boolean adreno) {
        String graphics = graphicsPackagesStep(edition, adreno);
        String addOn = graphicsAddOnStep(edition, display, adreno);
        // A setup that failed ends the run as it did: its "Could not install X." stays the last
        // word, so the packages step does not run after it; only the store add-on (which needs
        // no package manager, and keeps an installed one then) may.
        String command = graphics.isEmpty() ? setupCommand
            : "{ " + setupCommand + "\n}; tl_setup_rc=$?; tl_rc=$tl_setup_rc;"
                + " if [ \"$tl_rc\" = 0 ]; then { " + graphics + " || tl_rc=1; }; fi;"
                + (addOn.isEmpty() ? "" : " " + addOn + ";")
                + " [ \"$tl_setup_rc\" = 0 ]";
        return com.termux.app.install.InstallJob.of(com.termux.app.install.InstallJob.Kind.LINUX_APPS, command)
            .secret(password == null || password.isEmpty() ? null : password)
            .checkedBy(() -> GuiAppsSetup.markerFile().exists());
    }
}
