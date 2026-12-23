package com.termux.app.setup;

import androidx.annotation.NonNull;

import com.termux.app.wall.UseAs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What Android has to allow, by where the first launch asks for it. Pure; {@link AccessRows} shows it. */
final class PermissionRows {

    private PermissionRows() {}

    enum Id { FILES, NOTIFICATIONS, NOTIFICATION_ACCESS, LOCATION, PRIVILEGED, HOME_APP, MICROPHONE, ACCESSIBILITY, WALLPAPER }

    /** Beside the shortcuts on Home; a layout without Home has none. */
    @NonNull
    static List<Id> home(@NonNull UseAs useAs, boolean weatherShown) {
        List<Id> rows = new ArrayList<>();
        if (!useAs.showsHomePage()) return rows;
        rows.add(Id.NOTIFICATION_ACCESS);
        if (weatherShown) rows.add(Id.LOCATION);
        return rows;
    }

    /** Beside the terminal's tools; the weather stands in the top bar, so it is here without a Home. */
    @NonNull
    static List<Id> terminal(@NonNull UseAs useAs, boolean weatherShown) {
        List<Id> rows = new ArrayList<>();
        rows.add(Id.FILES);
        if (weatherShown && !useAs.showsHomePage()) rows.add(Id.LOCATION);
        rows.add(Id.PRIVILEGED);
        return rows;
    }

    /** Whether the last page offers to make this the phone's Home app: a layout without Home is none. */
    static boolean homeApp(@NonNull UseAs useAs) {
        return useAs.showsHomePage();
    }

    /**
     * What the choices made need before they work, for the last page: never the whole inventory.
     * The default home app is not among them: it stands at the page's top ({@link #homeApp}).
     *
     * @param blur the Look blurs a wallpaper Android keeps from the launcher
     * @param working something installs or downloads once the flow ends, which notifications tell of
     */
    @NonNull
    static List<Id> chosen(@NonNull UseAs useAs, boolean blur, boolean working, boolean dictation, boolean sleep) {
        List<Id> rows = new ArrayList<>();
        if (blur) rows.add(Id.WALLPAPER);
        if (working) rows.add(Id.NOTIFICATIONS);
        if (dictation) rows.add(Id.MICROPHONE);
        if (sleep && useAs.showsHomePage()) rows.add(Id.ACCESSIBILITY);
        return Collections.unmodifiableList(rows);
    }
}
