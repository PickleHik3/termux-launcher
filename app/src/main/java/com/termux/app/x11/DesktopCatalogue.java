package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * The desktops the launcher knows, one {@link Desktop} entry each; adding a desktop is adding an
 * entry to {@link #ALL}. Pure: callers supply the file test and read answers back. "Installed" is
 * decided from files, never from a package database, because apt-based and pacman-based Termux
 * installs disagree on package revisions.
 */
public final class DesktopCatalogue {
    private DesktopCatalogue() {}

    /** The windowing system a desktop is made for. */
    public enum Kind { X11, WAYLAND }

    /** Where a desktop is, as far as the supplied file tests can tell. */
    public enum State { NOT_INSTALLED, INSTALLED, INSTALLED_IN_CONTAINER }

    /** One package of a desktop and the files, relative to the prefix, that show it is there. */
    public static final class Piece {
        @NonNull public final String packageName;
        @NonNull private final String[] files;

        Piece(@NonNull String packageName, @NonNull String... files) {
            this.packageName = packageName;
            this.files = files;
        }

        /** Any one of these files is enough; a copy. */
        @NonNull
        public String[] files() {
            return files.clone();
        }

        boolean presentIn(@NonNull Predicate<String> exists) {
            for (String file : files) if (exists.test(file)) return true;
            return false;
        }
    }

    /**
     * A Wayland desktop's starter config: the desktop's own stock file, copied at install, with
     * one line that sets the output scale. Written only where the user has no file yet.
     */
    public static final class Starter {
        /** The user's file, relative to the home folder. */
        @NonNull public final String configPath;
        /** The package's stock file, relative to the prefix, copied first when it exists. */
        @NonNull public final String stockPath;
        /** The scale line, with {@code %s} where the scale goes. */
        @NonNull public final String scaleLine;
        /** Written above the scale line as a comment. */
        @NonNull public final String scaleComment;

        Starter(@NonNull String configPath, @NonNull String stockPath,
                @NonNull String scaleLine, @NonNull String scaleComment) {
            this.configPath = configPath;
            this.stockPath = stockPath;
            this.scaleLine = scaleLine;
            this.scaleComment = scaleComment;
        }

        /** The scale line for {@code scale}: {@code 2}, {@code 1.75}, never {@code 2.0}. */
        @NonNull
        public String scaleLine(float scale) {
            float shown = Float.isFinite(scale) && scale > 0f ? scale : 1f;
            String text = Float.toString(shown);
            if (text.endsWith(".0")) text = text.substring(0, text.length() - 2);
            return scaleLine.replace("%s", text);
        }
    }

    /**
     * Whether the Wayland desktops (sway, labwc) are offered at all. Off: they stay in the
     * catalogue, so a session found in a drawer is still known as a Wayland desktop, but the page
     * and the set-up guide do not list them. Turning them on also needs a Wayland Display build.
     */
    static final boolean WAYLAND_DESKTOPS_OFFERED = false;

    /** One desktop. Fields are the table; the methods are answers read off it. */
    public static final class Desktop {
        @NonNull public final String id;
        @NonNull public final String name;
        @NonNull public final Kind kind;
        /** In install order; the first is the desktop itself and is its proof of install. */
        @NonNull private final Piece[] pieces;
        /** Files, relative to a distro's root, that show the desktop inside a container. */
        @NonNull private final String[] containerFiles;
        /** Folders and files in the user's home, relative to it, that hold the desktop's settings. */
        @NonNull private final String[] settingsPaths;
        /** The command the desktop's own documentation starts it with. */
        @NonNull public final String startCommand;
        /** The starter config the install writes, or null for a desktop that needs none (X11 ones). */
        @Nullable public final Starter starterConfig;
        /** Whether this build offers it; false holds an entry back. */
        public final boolean offered;

        Desktop(@NonNull String id, @NonNull String name, @NonNull Kind kind,
                @NonNull Piece[] pieces, @NonNull String[] containerFiles,
                @NonNull String[] settingsPaths, @NonNull String startCommand,
                @Nullable Starter starterConfig, boolean offered) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.pieces = pieces;
            this.containerFiles = containerFiles;
            this.settingsPaths = settingsPaths;
            this.startCommand = startCommand;
            this.starterConfig = starterConfig;
            this.offered = offered;
        }

        /** The package names, in install order. */
        @NonNull
        public String[] packages() {
            String[] out = new String[pieces.length];
            for (int i = 0; i < out.length; i++) out[i] = pieces[i].packageName;
            return out;
        }

        /** The pieces, in install order. */
        @NonNull
        public List<Piece> pieces() {
            return java.util.Arrays.asList(pieces.clone());
        }

        @NonNull
        public String[] settingsPaths() {
            return settingsPaths.clone();
        }

        /**
         * Installed in the prefix when {@code prefixFile} finds any file of the desktop's own
         * package (relative to the prefix); else installed in a container when
         * {@code containerFile} finds one of its container files (relative to a distro root).
         */
        @NonNull
        public State state(@NonNull Predicate<String> prefixFile,
                           @NonNull Predicate<String> containerFile) {
            if (pieces[0].presentIn(prefixFile)) return State.INSTALLED;
            for (String file : containerFiles) {
                if (containerFile.test(file)) return State.INSTALLED_IN_CONTAINER;
            }
            return State.NOT_INSTALLED;
        }

        @Nullable
        Piece piece(@Nullable String packageName) {
            for (Piece piece : pieces) if (piece.packageName.equals(packageName)) return piece;
            return null;
        }
    }

    /**
     * XFCE from Termux's x11 repository. Its {@code xfce4} metapackage has no xfdesktop (a black
     * desktop with no wallpaper), so the pieces of a whole desktop are named: panel plugins,
     * whisker menu, file and archive tools, screenshots, clipboard, image viewer, editor and an
     * icon theme. An install that predates the full list has only {@code xfce4}.
     */
    public static final Desktop XFCE = new Desktop("xfce", "XFCE", Kind.X11,
        new Piece[]{
            new Piece("xfce4", "bin/startxfce4", "bin/xfce4-session"),
            new Piece("xfdesktop", "bin/xfdesktop"),
            new Piece("xfce4-pulseaudio-plugin",
                "lib/xfce4/panel/plugins/libpulseaudio-plugin.so",
                "share/xfce4/panel/plugins/pulseaudio.desktop"),
            new Piece("pavucontrol", "bin/pavucontrol"),
            new Piece("xfce4-whiskermenu-plugin",
                "lib/xfce4/panel/plugins/libwhiskermenu.so",
                "share/xfce4/panel/plugins/whiskermenu.desktop"),
            new Piece("tumbler", "lib/tumbler-1", "libexec/tumbler-1",
                "share/dbus-1/services/org.xfce.Tumbler.Thumbnailer1.service"),
            new Piece("thunar-archive-plugin", "lib/thunarx-3/thunar-archive-plugin.so"),
            new Piece("xarchiver", "bin/xarchiver"),
            new Piece("xfce4-screenshooter", "bin/xfce4-screenshooter"),
            new Piece("xfce4-clipman-plugin", "bin/xfce4-clipman",
                "lib/xfce4/panel/plugins/libclipman.so"),
            new Piece("ristretto", "bin/ristretto"),
            new Piece("mousepad", "bin/mousepad"),
            new Piece("papirus-icon-theme", "share/icons/Papirus")},
        new String[]{"usr/bin/startxfce4", "usr/bin/xfce4-session"},
        new String[]{".config/xfce4"}, "startxfce4", null, true);

    /**
     * LXQt from Termux's x11 repository. {@code lxqt} is a metapackage (checked against
     * termux-packages x11-packages/lxqt/build.sh, 2026-11-26) that depends on lxqt-session,
     * lxqt-panel, lxqt-runner, lxqt-config, pcmanfm-qt, qterminal and the rest of a usable
     * desktop; it ships no files of its own, so its proof of install is the session's:
     * {@code bin/startlxqt} and {@code share/xsessions/lxqt.desktop} from lxqt-session (upstream's
     * install layout; the drawer finds the desktop through that xsessions entry). gvfs comes with
     * it: pcmanfm-qt's desktop puts Computer and Network icons on it that open
     * {@code computer:///} and {@code network:///}, which GIO serves only through gvfs, and
     * nothing in the metapackage pulls it in (without it they fail with "Operation not
     * supported"; seen on pong 2026-12-18). Its proof is the daemon and GIO's module for it.
     */
    public static final Desktop LXQT = new Desktop("lxqt", "LXQt", Kind.X11,
        new Piece[]{
            new Piece("lxqt", "bin/startlxqt", "share/xsessions/lxqt.desktop"),
            new Piece("gvfs", "libexec/gvfsd", "lib/gio/modules/libgvfsdbus.so")},
        new String[]{"usr/bin/startlxqt", "usr/bin/lxqt-session"},
        new String[]{".config/lxqt"}, "startlxqt", null, true);

    /**
     * MATE from Termux's x11 repository. {@code mate} is a metapackage (termux-packages
     * x11-packages/mate/build.sh, checked 2026-11-26) that depends on caja, marco, mate-panel,
     * mate-session-manager, mate-settings-daemon, mate-control-center, mate-desktop, the icon
     * theme, themes, backgrounds, menus and the notification daemon; it ships no files, so its
     * proof is mate-session-manager's: {@code bin/mate-session} (named by that package's
     * x-session-manager alternative) and {@code share/xsessions/mate.desktop} (upstream layout,
     * not read from a package file list). mate-terminal is a separate package and is not
     * installed.
     */
    public static final Desktop MATE = new Desktop("mate", "MATE", Kind.X11,
        new Piece[]{
            new Piece("mate", "bin/mate-session", "share/xsessions/mate.desktop")},
        new String[]{"usr/bin/mate-session"},
        new String[]{".config/mate", ".config/caja"}, "mate-session", null, true);

    /**
     * Plasma's X11 session only, never Plasma Wayland. Termux's x11 repository has a
     * {@code plasma} metapackage (x11-packages/plasma/build.sh, checked 2026-11-26) that depends
     * on plasma-workspace, plasma-desktop, kwin-x11 (the X11 window manager), breeze,
     * systemsettings, kscreen, plasma-nm, plasma-pa and the rest of a usable session, so the one
     * package is installed. Its proof is plasma-workspace's: {@code bin/startplasma-x11} (named
     * by that package's x-session-manager alternative) and
     * {@code share/xsessions/plasmax11.desktop} (upstream name, not read from a package file
     * list). Settings live in a few folders and in loose files under {@code .config} (kdeglobals,
     * kwinrc, plasmarc and the like) that a folder list cannot name. The metapackage has no file
     * manager, while Plasma's own default for folders is Dolphin ({@code kde-mimeapps.list}
     * names {@code org.kde.dolphin.desktop}), so Dolphin comes with it.
     */
    public static final Desktop PLASMA = new Desktop("plasma", "Plasma", Kind.X11,
        new Piece[]{
            new Piece("plasma", "bin/startplasma-x11", "share/xsessions/plasmax11.desktop"),
            new Piece("dolphin", "bin/dolphin", "share/applications/org.kde.dolphin.desktop")},
        new String[]{"usr/bin/startplasma-x11"},
        new String[]{".config/kdedefaults", ".local/share/plasma", ".local/share/kwin",
            ".local/share/kactivitymanagerd",
            ".config/kdeglobals", ".config/kwinrc", ".config/plasmarc", ".config/plasmashellrc",
            ".config/plasma-org.kde.plasma.desktop-appletsrc", ".config/kscreenlockerrc",
            ".config/ksmserverrc", ".config/kactivitymanagerdrc", ".config/kglobalshortcutsrc",
            ".config/kcminputrc", ".config/kded5rc", ".config/kwinrulesrc", ".config/breezerc",
            ".config/plasmanotifyrc", ".config/powermanagementprofilesrc", ".config/ktimezonedrc",
            ".config/plasma-localerc", ".config/plasma-welcomerc"},
        "startplasma-x11", null, true);

    /**
     * sway, from Termux's x11 repository (x11-packages/sway/build.sh, checked 2026-11-27; the
     * files are upstream's layout: {@code bin/sway}, {@code share/wayland-sessions/sway.desktop}).
     * Its stock config is {@code $PREFIX/etc/sway/config} (sysconfdir), the user's is
     * {@code ~/.config/sway/config}; {@code output * scale N} is sway-output(5). The stock config's
     * terminal is foot, so foot comes with it.
     */
    public static final Desktop SWAY = new Desktop("sway", "Sway", Kind.WAYLAND,
        new Piece[]{
            new Piece("sway", "bin/sway", "share/wayland-sessions/sway.desktop"),
            new Piece("foot", "bin/foot")},
        new String[]{"usr/bin/sway"},
        new String[]{".config/sway"}, "sway",
        new Starter(".config/sway/config", "etc/sway/config", "output * scale %s",
            "Output scale, set when this file was made."),
        true);

    /**
     * labwc, from Termux's x11 repository (x11-packages/labwc/build.sh, checked 2026-11-27;
     * upstream layout: {@code bin/labwc}, {@code share/wayland-sessions/labwc.desktop}). Its
     * rc.xml has no output scale: labwc's own documentation sets outputs from the autostart
     * file with wlr-randr or kanshi, so the starter is {@code ~/.config/labwc/autostart} (stock:
     * {@code $PREFIX/etc/xdg/labwc/autostart}) and wlr-randr comes with it. The output is the
     * first one wlr-randr lists; the launcher's host has one.
     */
    public static final Desktop LABWC = new Desktop("labwc", "labwc", Kind.WAYLAND,
        new Piece[]{
            new Piece("labwc", "bin/labwc", "share/wayland-sessions/labwc.desktop"),
            new Piece("wlr-randr", "bin/wlr-randr"),
            new Piece("foot", "bin/foot")},
        new String[]{"usr/bin/labwc"},
        new String[]{".config/labwc"}, "labwc",
        new Starter(".config/labwc/autostart", "etc/xdg/labwc/autostart",
            "wlr-randr --output \"$(wlr-randr | awk 'NR==1 {print $1}')\" --scale %s >/dev/null 2>&1 &",
            "Output scale, set when this file was made."),
        true);

    /** Every desktop, in the order they are listed. */
    private static final Desktop[] ALL = {XFCE, LXQT, MATE, PLASMA, SWAY, LABWC};

    /**
     * Where a desktop's install manifest is, relative to the prefix, beside the launcher's other
     * set-up state ({@code GuiAppsSetup.markerFile}). One file per desktop, named by
     * {@link #manifestFileName}: UTF-8 text, one package name per line, the packages of the
     * desktop that were not present before its first install attempt, in install order. The
     * file is written before anything is installed and a retry only adds names; an empty file
     * means everything was there already, and no file means no install ran through the page.
     */
    public static final String MANIFEST_DIR = "var/lib/termux-launcher/desktops";

    /** The manifest's file name in {@link #MANIFEST_DIR}. */
    @NonNull
    public static String manifestFileName(@NonNull Desktop desktop) {
        return desktop.id + ".manifest";
    }

    /** Every entry, offered or not. */
    @NonNull
    public static List<Desktop> all() {
        return java.util.Arrays.asList(ALL.clone());
    }

    /** The entries this build offers. */
    @NonNull
    public static List<Desktop> offered() {
        return offered(WAYLAND_DESKTOPS_OFFERED, com.termux.app.wayland.WaylandSupport.available());
    }

    /**
     * The entries offered when the Wayland desktops are {@code waylandSwitch} on and the build
     * {@code waylandBuilt} has a Wayland Display; a Wayland desktop needs both.
     */
    @NonNull
    static List<Desktop> offered(boolean waylandSwitch, boolean waylandBuilt) {
        List<Desktop> out = new ArrayList<>();
        for (Desktop desktop : ALL) {
            if (!desktop.offered) continue;
            if (desktop.kind == Kind.WAYLAND && !(waylandSwitch && waylandBuilt)) continue;
            out.add(desktop);
        }
        return out;
    }

    /** The entry with {@code id}, or null. */
    @Nullable
    public static Desktop byId(@Nullable String id) {
        for (Desktop desktop : ALL) if (desktop.id.equals(id)) return desktop;
        return null;
    }

    /** The piece named {@code packageName} in any desktop, or null. */
    @Nullable
    static Piece pieceFor(@Nullable String packageName) {
        for (Desktop desktop : ALL) {
            Piece piece = desktop.piece(packageName);
            if (piece != null) return piece;
        }
        return null;
    }

    /** The packages of {@code wanted} whose files {@code exists} finds none of, in order. */
    @NonNull
    static List<String> missing(@Nullable String[] wanted, @NonNull Predicate<String> exists) {
        if (wanted == null) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (String name : wanted) {
            Piece piece = pieceFor(name);
            if (piece != null && !piece.presentIn(exists)) out.add(name);
        }
        return out;
    }
}
