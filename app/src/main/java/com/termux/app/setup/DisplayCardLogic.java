package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AppEdition;
import com.termux.app.x11.GuiAppsSetup;
import com.termux.app.x11.GuiAppsSetupGuide;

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

    static final String DEFAULT_USER = GuiAppsSetup.DEFAULT_USER;

    static boolean isValidUser(@Nullable String user) {
        return GuiAppsSetup.isValidUser(user);
    }

    static boolean isValidPassword(@Nullable String password) {
        return GuiAppsSetup.isValidPassword(password);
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

    /**
     * The display a run prepares, stored when it is a first choice: Linux apps already set up stay on
     * the display they open on, and the first set-up takes the guide's.
     */
    @NonNull
    static com.termux.app.wayland.LinuxDisplayBackend settleDisplay(@NonNull android.content.Context context) {
        return GuiAppsSetupGuide.markerPresent.getAsBoolean()
            ? com.termux.app.wayland.LinuxDisplayBackend.current(context)
            : GuiAppsSetupGuide.settleDisplay(context);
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
