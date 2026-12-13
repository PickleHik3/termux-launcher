package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AppEdition;
import com.termux.app.x11.GuiAppsSetup;

import java.util.ArrayList;
import java.util.List;

/** The Display card's plain decisions: which routes it offers, what it runs, how a run reads. */
final class DisplayCardLogic {

    private DisplayCardLogic() {}

    /**
     * Whether the wizard can run the distro route itself. It can because the page asks for the
     * username and password up front and the command takes them as literals (no
     * {@code read}, no interactive {@code passwd}); the run is headless and read-only.
     */
    static final boolean DISTRO_RUNNABLE = true;

    static final String DEFAULT_USER = "user";
    static final int USER_MAX_CHARS = 32;
    static final int PASSWORD_MIN_CHARS = 4;

    /** Lowercase letters, digits and underscores, not starting with a digit (useradd refuses that). */
    static boolean isValidUser(@Nullable String user) {
        if (user == null || user.isEmpty() || user.length() > USER_MAX_CHARS) return false;
        for (int i = 0; i < user.length(); i++) {
            char c = user.charAt(i);
            boolean letter = c >= 'a' && c <= 'z';
            boolean digit = c >= '0' && c <= '9';
            if (!(letter || c == '_' || (digit && i > 0))) return false;
        }
        return true;
    }

    /** At least {@link #PASSWORD_MIN_CHARS} characters and one line (chpasswd reads lines). */
    static boolean isValidPassword(@Nullable String password) {
        return password != null && password.length() >= PASSWORD_MIN_CHARS
            && password.indexOf('\n') < 0 && password.indexOf('\r') < 0;
    }

    /** The routes the card offers {@code edition}: the ones it has and the wizard can run. */
    @NonNull
    static List<GuiAppsSetup.Route> offeredRoutes(@NonNull AppEdition edition) {
        List<GuiAppsSetup.Route> out = new ArrayList<>();
        for (GuiAppsSetup.Route route : GuiAppsSetup.routesFor(edition)) {
            if (route == GuiAppsSetup.Route.DISTRO && !DISTRO_RUNNABLE) continue;
            out.add(route);
        }
        return out;
    }

    /** The stored route when it is still offered, else the first offered one; null when none. */
    @Nullable
    static GuiAppsSetup.Route resolveRoute(@Nullable String stored,
                                           @NonNull List<GuiAppsSetup.Route> offered) {
        for (GuiAppsSetup.Route route : offered) if (route.key.equals(stored)) return route;
        return offered.isEmpty() ? null : offered.get(0);
    }

    /** The command a run executes: the one the guide would copy, with the default starter apps. */
    @NonNull
    static String command(@NonNull GuiAppsSetup.Route route, @NonNull GuiAppsSetup.Distro distro,
                          @NonNull AppEdition edition, @Nullable String user,
                          @Nullable String password) {
        return command(route, distro, edition, user, password,
            com.termux.app.wayland.LinuxDisplayBackend.X11);
    }

    /** As above, for the display the user chose (Wayland Display adds Xwayland). */
    @NonNull
    static String command(@NonNull GuiAppsSetup.Route route, @NonNull GuiAppsSetup.Distro distro,
                          @NonNull AppEdition edition, @Nullable String user,
                          @Nullable String password,
                          @NonNull com.termux.app.wayland.LinuxDisplayBackend display) {
        return GuiAppsSetup.command(route, distro, GuiAppsSetup.defaultStarters(), edition,
            route == GuiAppsSetup.Route.DISTRO ? user : null,
            route == GuiAppsSetup.Route.DISTRO ? password : null, false, display);
    }
}
