package com.termux.app.x11;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.shared.termux.TermuxConstants;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What the Set up Linux apps guide asks, in which order, and what it remembers: pure policy, so
 * the screens only draw the answer. The choices are the launcher's ordinary preferences, under the
 * keys the screen has always used, so a pick made before the guide existed is still the pick.
 */
public final class GuiAppsSetupGuide {

    public static final String KEY_ROUTE = "gui_apps_route";
    public static final String KEY_DISTRO = "gui_apps_distro";
    public static final String KEY_STARTER_PREFIX = "gui_apps_starter_";
    /**
     * The desktop picked on the Termux route: a catalogue id, or {@link #DESKTOP_NONE}. Unset, the
     * old Desktop tick ({@code gui_apps_starter_desktop}) decides: ticked meant XFCE.
     */
    public static final String KEY_DESKTOP = "gui_apps_desktop";
    public static final String DESKTOP_NONE = "none";
    /**
     * Set once the command has been copied: only "the command is in hand". "Set up" means the
     * command's done marker ({@link GuiAppsSetup#markerFile()}) exists.
     */
    public static final String KEY_COPIED = "gui_apps_setup_copied";
    /** The Linux account name last typed for the distro route; shared with the first-launch setup. */
    public static final String KEY_USER = "setup_display_user";

    /** What the last install asked for ({@link #selection}), and when. */
    public static final String KEY_ASKED = "gui_apps_setup_asked";
    public static final String KEY_ASKED_AT = "gui_apps_setup_asked_at";
    /** The guide was finished or skipped since that install. */
    static final String KEY_SEEN = "gui_apps_setup_asked_seen";

    private GuiAppsSetupGuide() {}

    /** Whether fcitx5 is in the prefix, which the guide's command installs. Tests replace it. */
    public static final java.util.function.BooleanSupplier FCITX5_ON_DISK =
        () -> new java.io.File(X11CliInstaller.FCITX5_PATH).exists();
    public static java.util.function.BooleanSupplier fcitx5Installed = FCITX5_ON_DISK;

    /** Whether the command's done marker is on disk. Tests replace it. */
    public static final java.util.function.BooleanSupplier MARKER_ON_DISK =
        () -> GuiAppsSetup.markerFile().exists();
    public static java.util.function.BooleanSupplier markerPresent = MARKER_ON_DISK;

    /** When the command last finished: its marker's time, 0 without one. Tests replace it. */
    public static final java.util.function.LongSupplier MARKER_TIME_ON_DISK =
        () -> GuiAppsSetup.markerFile().lastModified();
    public static java.util.function.LongSupplier markerTime = MARKER_TIME_ON_DISK;

    /** Whether the distro's root filesystem exists, for migrating pre-marker installs. Tests replace it. */
    public static final java.util.function.Predicate<GuiAppsSetup.Distro> ROOTFS_ON_DISK =
        d -> new java.io.File(com.termux.shared.termux.TermuxConstants.TERMUX_PREFIX_DIR_PATH
            + "/var/lib/proot-distro/installed-rootfs/" + d.alias).isDirectory();
    public static java.util.function.Predicate<GuiAppsSetup.Distro> rootfsInstalled = ROOTFS_ON_DISK;

    /**
     * Whether the setup command finished: its marker exists. An install from before the marker
     * (command copied, fcitx5 installed, and the chosen distro's rootfs present on the distro
     * route) is taken as finished once, and gets its marker written then.
     */
    public static boolean finished(@NonNull SharedPreferences prefs, @NonNull AppEdition edition) {
        if (markerPresent.getAsBoolean()) return true;
        if (!prefs.getBoolean(KEY_COPIED, false) || !fcitx5Installed.getAsBoolean()) return false;
        Choices choices = read(prefs, edition);
        if (choices.route == GuiAppsSetup.Route.DISTRO && !rootfsInstalled.test(choices.distro)) return false;
        // An install asked for here says itself when it is done, by writing the marker.
        if (prefs.contains(KEY_ASKED)) return true;
        try {
            java.io.File file = GuiAppsSetup.markerFile();
            if (file.getParentFile().mkdirs() || file.getParentFile().isDirectory()) {
                java.nio.file.Files.write(file.toPath(),
                    (choices.route.key + " " + choices.distro.alias + "\n")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (java.io.IOException | RuntimeException ignored) {
            // Best effort: the answer is still yes this time.
        }
        return true;
    }

    /**
     * Whether Linux apps are set up as far as fcitx5-backed features care: the guide's command finished
     * (its done marker exists, the fact the Linux apps row reads) and fcitx5 is installed.
     * A stray fcitx5 left in the prefix alone does not count. An edition with no guide (nix) has nothing to wait
     * for, so it counts as set up.
     */
    public static boolean isSetUp(@NonNull Context context) {
        AppEdition edition = AppEdition.of(context.getPackageName());
        if (GuiAppsSetup.routesFor(edition).isEmpty()) return true;
        return finished(preferences(context), edition) && fcitx5Installed.getAsBoolean();
    }

    /** Where the install of the current choices stands. */
    public enum Stage {
        /** Never asked for as it is picked now. */
        NONE,
        /** Running, or waiting in line. */
        UNDER_WAY,
        INSTALLED,
        /** Asked for, no longer running, and it did not finish. */
        UNFINISHED
    }

    /** What an install of the current choices installs, to tell a changed pick from the same one. */
    @NonNull
    private static String selection(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                                    @NonNull com.termux.app.wayland.LinuxDisplayBackend display) {
        Choices choices = read(prefs, edition);
        return choices.route.key + '|' + (choices.route == GuiAppsSetup.Route.DISTRO ? choices.distro.alias : "")
            + '|' + choices.starters + '|' + (choices.desktop == null ? "" : choices.desktop.id) + '|' + display;
    }

    /** An install of the current choices was asked for. */
    public static void asked(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                             @NonNull com.termux.app.wayland.LinuxDisplayBackend display) {
        SharedPreferences.Editor edit = prefs.edit();
        // Written out, so what was installed stays the pick whatever a fresh guide starts with.
        Choices choices = read(prefs, edition);
        for (GuiAppsSetup.StarterApp app : startersOffered(edition, choices.route)) {
            edit.putBoolean(KEY_STARTER_PREFIX + app.key, choices.starters.contains(app));
        }
        edit.putString(KEY_ASKED, selection(prefs, edition, display))
            .putLong(KEY_ASKED_AT, System.currentTimeMillis()).putBoolean(KEY_SEEN, false).apply();
    }

    /**
     * Where the install stands, from what was asked and the marker the command writes when it ends
     * well: true after a restart too, and when the next job in line has already taken over.
     * {@code held}: it is running or in line now.
     */
    @NonNull
    public static Stage stage(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                              @NonNull com.termux.app.wayland.LinuxDisplayBackend display, boolean held) {
        if (held) return Stage.UNDER_WAY;
        if (!selection(prefs, edition, display).equals(prefs.getString(KEY_ASKED, null))) return Stage.NONE;
        return markerTime.getAsLong() >= prefs.getLong(KEY_ASKED_AT, Long.MAX_VALUE)
            ? Stage.INSTALLED : Stage.UNFINISHED;
    }

    /** The guide was finished or skipped: what was installed has no next step any more. */
    public static void seen(@NonNull SharedPreferences prefs) {
        prefs.edit().putBoolean(KEY_SEEN, true).apply();
    }

    /** Whether the user still has the guide's end to see for the last install. */
    public static boolean unseen(@NonNull SharedPreferences prefs) {
        return prefs.contains(KEY_ASKED) && !prefs.getBoolean(KEY_SEEN, false);
    }

    /** One screen of the guide. */
    public enum Step { SOURCE, DISTRO, STARTERS, COMMAND, GRAPHICS }

    /**
     * The steps that exist for {@code edition} once {@code route} is chosen, in order. A source
     * that is Termux's own apps has no Linux to pick; an edition with no route at all (nix) has no
     * guide, only its own page of advice.
     */
    @NonNull
    public static List<Step> stepsFor(@NonNull AppEdition edition, @Nullable GuiAppsSetup.Route route) {
        List<GuiAppsSetup.Route> routes = GuiAppsSetup.routesFor(edition);
        if (routes.isEmpty()) return Collections.emptyList();
        List<Step> steps = new ArrayList<>();
        if (routes.size() > 1) steps.add(Step.SOURCE);
        GuiAppsSetup.Route effective = route == null ? routes.get(0) : route;
        if (effective == GuiAppsSetup.Route.DISTRO) steps.add(Step.DISTRO);
        steps.add(Step.STARTERS);
        steps.add(Step.COMMAND);
        steps.add(Step.GRAPHICS);
        return steps;
    }

    /** The apps the guide has a place for, in order; the desktop follows on its own. */
    private static final List<GuiAppsSetup.StarterApp> APPS = java.util.Arrays.asList(
        GuiAppsSetup.StarterApp.BROWSER, GuiAppsSetup.StarterApp.FILE_MANAGER,
        GuiAppsSetup.StarterApp.TEXT_EDITOR, GuiAppsSetup.StarterApp.IMAGE_VIEWER,
        GuiAppsSetup.StarterApp.PDF_VIEWER);

    /** The starter apps {@code route} can install. */
    @NonNull
    public static List<GuiAppsSetup.StarterApp> startersOffered(@NonNull AppEdition edition,
                                                                @NonNull GuiAppsSetup.Route route) {
        List<GuiAppsSetup.StarterApp> offered = new ArrayList<>();
        for (GuiAppsSetup.StarterApp app : APPS) {
            if (GuiAppsSetup.packaged(edition, route, app)) offered.add(app);
        }
        // A container installs XFCE on a tick; Termux's route picks from the catalogue instead.
        if (route == GuiAppsSetup.Route.DISTRO) offered.add(GuiAppsSetup.StarterApp.DESKTOP);
        return offered;
    }

    /** The apps {@code route} does not have, which the guide still names and says where to get. */
    @NonNull
    public static List<GuiAppsSetup.StarterApp> startersUnavailable(@NonNull AppEdition edition,
                                                                    @NonNull GuiAppsSetup.Route route) {
        List<GuiAppsSetup.StarterApp> missing = new ArrayList<>(APPS);
        missing.removeAll(startersOffered(edition, route));
        return missing;
    }

    /**
     * Whether {@code app} starts ticked. The desktop is a big download and the viewers are extras.
     * The editor came later: an install from before it was offered did not ask for it.
     */
    private static boolean ticksByItself(@NonNull SharedPreferences prefs, @NonNull GuiAppsSetup.StarterApp app) {
        if (app == GuiAppsSetup.StarterApp.TEXT_EDITOR) {
            return !prefs.contains(KEY_ASKED) && !prefs.getBoolean(KEY_COPIED, false);
        }
        return app == GuiAppsSetup.StarterApp.BROWSER || app == GuiAppsSetup.StarterApp.FILE_MANAGER;
    }

    /**
     * The desktops the guide lets the user pick between on the Termux route: what this build
     * offers. Termux's x11 repository carries them; VAJ's has not been checked, so none there.
     */
    @NonNull
    public static List<DesktopCatalogue.Desktop> desktopsOffered(@NonNull AppEdition edition,
                                                                 @NonNull GuiAppsSetup.Route route) {
        if (route != GuiAppsSetup.Route.X11_REPO || edition == AppEdition.VAJ) {
            return Collections.emptyList();
        }
        return DesktopCatalogue.offered();
    }

    /** What the user has picked so far. */
    public static final class Choices {
        @NonNull public final GuiAppsSetup.Route route;
        @NonNull public final GuiAppsSetup.Distro distro;
        @NonNull public final Set<GuiAppsSetup.StarterApp> starters;
        /** The Termux route's desktop; null for none, and always null on the container route. */
        @Nullable public final DesktopCatalogue.Desktop desktop;

        Choices(@NonNull GuiAppsSetup.Route route, @NonNull GuiAppsSetup.Distro distro,
                @NonNull Set<GuiAppsSetup.StarterApp> starters,
                @Nullable DesktopCatalogue.Desktop desktop) {
            this.route = route;
            this.distro = distro;
            this.starters = starters;
            this.desktop = desktop;
        }
    }

    @NonNull
    public static SharedPreferences preferences(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
    }

    /** The stored choices, with this edition's own default where nothing (valid) is stored. */
    @NonNull
    public static Choices read(@NonNull SharedPreferences prefs, @NonNull AppEdition edition) {
        String stored = prefs.getString(KEY_ROUTE, null);
        GuiAppsSetup.Route route = null;
        for (GuiAppsSetup.Route candidate : GuiAppsSetup.routesFor(edition)) {
            if (candidate.key.equals(stored)) route = candidate;
        }
        if (route == null) route = GuiAppsSetup.defaultRoute(edition);
        if (route == null) route = GuiAppsSetup.Route.X11_REPO;
        GuiAppsSetup.Distro distro = GuiAppsSetup.Distro.of(prefs.getString(KEY_DISTRO, null));
        Set<GuiAppsSetup.StarterApp> starters = EnumSet.noneOf(GuiAppsSetup.StarterApp.class);
        for (GuiAppsSetup.StarterApp app : startersOffered(edition, route)) {
            if (prefs.getBoolean(KEY_STARTER_PREFIX + app.key, ticksByItself(prefs, app))) starters.add(app);
        }
        return new Choices(route, distro, starters, desktopChoice(prefs, edition, route));
    }

    /** The stored desktop pick, if it is one this build still offers; the old tick reads as XFCE. */
    @Nullable
    private static DesktopCatalogue.Desktop desktopChoice(@NonNull SharedPreferences prefs,
                                                          @NonNull AppEdition edition,
                                                          @NonNull GuiAppsSetup.Route route) {
        List<DesktopCatalogue.Desktop> offered = desktopsOffered(edition, route);
        if (offered.isEmpty()) return null;
        String id = prefs.getString(KEY_DESKTOP, null);
        if (id == null && prefs.getBoolean(KEY_STARTER_PREFIX + GuiAppsSetup.StarterApp.DESKTOP.key, false)) {
            id = DesktopCatalogue.XFCE.id;
        }
        for (DesktopCatalogue.Desktop desktop : offered) if (desktop.id.equals(id)) return desktop;
        return null;
    }

    /**
     * The display the guide shows as chosen: the stored choice, or Wayland Display while none was
     * ever stored (the recommended one, which the guide writes when its Install runs or a card is
     * tapped). X11 Display in a build without the Wayland host.
     */
    @NonNull
    public static com.termux.app.wayland.LinuxDisplayBackend chosenDisplay(
        boolean waylandBuilt, boolean stored, @Nullable String value) {
        if (!waylandBuilt) return com.termux.app.wayland.LinuxDisplayBackend.X11;
        if (!stored) return com.termux.app.wayland.LinuxDisplayBackend.WAYLAND;
        return com.termux.app.wayland.LinuxDisplayBackend.resolve(value, true);
    }

    /** {@link #chosenDisplay(boolean, boolean, String)} read from the launcher's preferences. */
    @NonNull
    public static com.termux.app.wayland.LinuxDisplayBackend chosenDisplay(@NonNull Context context) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences launcher =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
        return chosenDisplay(com.termux.app.wayland.WaylandSupport.available(), displayStored(context),
            launcher == null ? null : launcher.getLinuxDisplayBackend());
    }

    /** Whether a display choice was ever written (by the Display row or this guide); one kept from before is none. */
    public static boolean displayStored(@NonNull Context context) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences launcher =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
        android.content.SharedPreferences store = launcher == null ? null : launcher.getSharedPreferences();
        return store != null && !launcher.isLinuxDisplayKept() && store.contains(com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND);
    }

    /**
     * Stores {@code display} as the one Linux apps open under, as the Display row on the Linux apps
     * page does (that row's change listener starts the Wayland socket for Wayland Display).
     */
    public static void chooseDisplay(@NonNull Context context,
                                     @NonNull com.termux.app.wayland.LinuxDisplayBackend display) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences launcher =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
        if (launcher == null) return;
        boolean wayland = display == com.termux.app.wayland.LinuxDisplayBackend.WAYLAND;
        String value = wayland ? com.termux.app.wayland.LinuxDisplayBackend.VALUE_WAYLAND
            : com.termux.app.wayland.LinuxDisplayBackend.VALUE_X11;
        // Set up Linux apps is where the missing pieces get installed: its own change offers nothing. Only a
        // change is told, so one that stores what already stands leaves the next to be heard.
        if (!value.equals(launcher.getSharedPreferences().getString(com.termux.shared.termux.settings.preferences
            .TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND, null)))
            LinuxAppsMissingOffer.quietNextChange();
        launcher.setLinuxDisplayBackend(value);
        com.termux.app.wayland.WaylandAppRunner.shared(context).setWaylandChosen(wayland);
    }

    /**
     * The display an install is about to prepare: {@link #chosenDisplay(Context)}, with an untouched
     * default (Wayland Display, recommended) stored now, so Linux apps open on the display whose
     * parts were installed.
     */
    @NonNull
    public static com.termux.app.wayland.LinuxDisplayBackend settleDisplay(@NonNull Context context) {
        com.termux.app.wayland.LinuxDisplayBackend display = chosenDisplay(context);
        if (com.termux.app.wayland.WaylandSupport.available() && !displayStored(context)) chooseDisplay(context, display);
        return display;
    }

    /** The command for what is picked, or null when the edition builds none (nix). */
    @Nullable
    public static String command(@NonNull SharedPreferences prefs, @NonNull AppEdition edition) {
        return command(prefs, edition, Collections.<GuiAppsSetup.Distro>emptySet());
    }

    /** As above; a picked distro that is in {@code installed} gets no install step. */
    @Nullable
    public static String command(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                                 @NonNull Set<GuiAppsSetup.Distro> installed) {
        return command(prefs, edition, installed, com.termux.app.wayland.LinuxDisplayBackend.X11);
    }

    /** As above, for the display the user chose (Wayland Display adds Xwayland). */
    @Nullable
    public static String command(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                                 @NonNull Set<GuiAppsSetup.Distro> installed,
                                 @NonNull com.termux.app.wayland.LinuxDisplayBackend display) {
        return command(prefs, edition, installed, display, null, null);
    }

    /**
     * As above, run on the install screen: on the distro route {@code user} and {@code password}
     * set the account without a question (both or neither).
     */
    @Nullable
    public static String command(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                                 @NonNull Set<GuiAppsSetup.Distro> installed,
                                 @NonNull com.termux.app.wayland.LinuxDisplayBackend display,
                                 @Nullable String user, @Nullable String password) {
        if (GuiAppsSetup.routesFor(edition).isEmpty()) return null;
        Choices choices = read(prefs, edition);
        boolean distro = choices.route == GuiAppsSetup.Route.DISTRO;
        return GuiAppsSetup.command(choices.route, choices.distro, choices.starters, edition,
            distro ? user : null, distro ? password : null, installed.contains(choices.distro), display,
            choices.desktop);
    }

    /**
     * The install of what is picked, noted as asked for, with the display shown as chosen stored;
     * null when the edition builds none (nix). {@code user} and {@code password} are the account a
     * container gets; Termux's own apps take none.
     */
    @Nullable
    public static com.termux.app.install.InstallJob job(@NonNull Context context,
                                                        @NonNull Set<GuiAppsSetup.Distro> installed,
                                                        @Nullable String user, @Nullable String password) {
        SharedPreferences prefs = preferences(context);
        AppEdition edition = AppEdition.of(context.getPackageName());
        com.termux.app.wayland.LinuxDisplayBackend display = chosenDisplay(context);
        String command = command(prefs, edition, installed, display, user, password);
        if (command == null) return null;
        settleDisplay(context);
        asked(prefs, edition, display);
        // Starting the setup answers the Display place's offer, so the place stops making it.
        try {
            DistroSetupStore.dismissCurrent(context.getApplicationContext());
        } catch (RuntimeException e) {
            // Nothing the user asked for depends on this.
        }
        return LinuxAppsNeeds.setupJob(command, needsAccount(prefs, edition) ? password : null, edition);
    }

    /** Whether the picks install a full Linux, which asks for a username and a password first. */
    public static boolean needsAccount(@NonNull SharedPreferences prefs, @NonNull AppEdition edition) {
        return read(prefs, edition).route == GuiAppsSetup.Route.DISTRO;
    }

    /** The apps and the desktop picked, by name. */
    @NonNull
    public static List<String> names(@NonNull Choices choices) {
        List<String> names = new ArrayList<>();
        for (GuiAppsSetup.StarterApp app : choices.starters) {
            names.add(GuiAppsSetup.starterAppName(choices.route, choices.distro, app));
        }
        if (choices.desktop != null) names.add(choices.desktop.name);
        return names;
    }

    /** {@link #packages(SharedPreferences, AppEdition, com.termux.app.wayland.LinuxDisplayBackend)} for this phone. */
    @Nullable
    public static List<String> packages(@NonNull Context context) {
        return packages(preferences(context), AppEdition.of(context.getPackageName()), chosenDisplay(context));
    }

    /**
     * The packages installing the picks would ask Termux for, to work out their size; null when that
     * is not known beforehand (a container fetches its own packages once it is there; VAJ's
     * repository may lack what its setup asks for on the side).
     */
    @Nullable
    public static List<String> packages(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                                        @NonNull com.termux.app.wayland.LinuxDisplayBackend display) {
        Choices choices = read(prefs, edition);
        if (choices.route != GuiAppsSetup.Route.X11_REPO || edition != AppEdition.TERMUX) return null;
        List<String> packages = GuiAppsSetup.termuxPackages(choices.starters, edition, display, choices.desktop);
        for (String name : LinuxAppsNeeds.graphicsPackages(edition, null)) {
            if (!packages.contains(name)) packages.add(name);
        }
        return packages;
    }

    /**
     * The distros with a container under {@code containersDir} (proot-distro's own meaning of
     * installed: its {@code rootfs} directory exists). Reads the disk; call off the main thread.
     */
    @NonNull
    public static Set<GuiAppsSetup.Distro> installedDistros(@NonNull java.io.File containersDir) {
        Set<GuiAppsSetup.Distro> found = EnumSet.noneOf(GuiAppsSetup.Distro.class);
        for (ProotDistro.Container container : ProotDistro.containers(containersDir)) {
            for (GuiAppsSetup.Distro distro : GuiAppsSetup.Distro.values()) {
                if (distro.alias.equals(container.name)) found.add(distro);
            }
        }
        return found;
    }

    /** The name of the source or Linux the picks add up to. */
    @NonNull
    public static String systemName(@NonNull Context context, @NonNull Choices choices) {
        if (choices.route == GuiAppsSetup.Route.X11_REPO) {
            return context.getString(R.string.settings_gui_apps_source_termux);
        }
        return distroName(context, choices.distro);
    }

    @NonNull
    public static String distroName(@NonNull Context context, @NonNull GuiAppsSetup.Distro distro) {
        switch (distro) {
            case UBUNTU: return context.getString(R.string.settings_gui_apps_distro_ubuntu);
            case ARCH: return context.getString(R.string.settings_gui_apps_distro_arch);
            default: return context.getString(R.string.settings_gui_apps_distro_debian);
        }
    }

    /**
     * Whether a finished set-up lacks {@code missing} on the display Linux apps open in now: the
     * case the row, the display switch and a desktop offer Install what's missing for. Before
     * set-up has run there is nothing to offer, since the guide installs for the display chosen
     * then. File work ({@link #finished}); off the main thread.
     */
    public static boolean lacksPieces(@NonNull SharedPreferences prefs, @NonNull AppEdition edition,
                                      @Nullable LinuxAppsNeeds.Missing missing) {
        return missing != null && !missing.isEmpty() && !GuiAppsSetup.routesFor(edition).isEmpty()
            && finished(prefs, edition);
    }

    /**
     * The Linux apps row's summary: "Debian with Firefox ESR, PCManFM" once the command has
     * finished, "Command copied" until it has, "Not set up yet" before the copy.
     */
    @NonNull
    public static String rowSummary(@NonNull Context context, @NonNull SharedPreferences prefs,
                                    @NonNull AppEdition edition) {
        if (GuiAppsSetup.routesFor(edition).isEmpty()) {
            return context.getString(R.string.settings_gui_apps_row_summary_nix);
        }
        if (!finished(prefs, edition)) {
            return context.getString(prefs.getBoolean(KEY_COPIED, false)
                ? R.string.settings_gui_apps_row_summary_copied : R.string.settings_gui_apps_row_summary);
        }
        Choices choices = read(prefs, edition);
        String name = systemName(context, choices);
        List<String> apps = names(choices);
        if (!apps.isEmpty()) {
            return context.getString(R.string.settings_gui_apps_row_with, name, android.text.TextUtils.join(", ", apps));
        }
        return name;
    }
}
