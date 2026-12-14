package com.termux.app.setup;

import androidx.annotation.NonNull;

import com.termux.app.wall.UseAs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Which rows the Permissions card shows, and in what order. Pure; the card builds what it says. */
final class PermissionRows {

    private PermissionRows() {}

    /** The card's rows, in the developer's order. */
    enum Id { FILES, NOTIFICATIONS, NOTIFICATION_ACCESS, LOCATION, PRIVILEGED, HOME_APP, MICROPHONE }

    /**
     * @param useAs the picked layout
     * @param weatherShown whether the status shows weather
     * @param voiceDictate whether Voice Dictate was picked on First time setup
     */
    @NonNull
    static List<Id> rows(@NonNull UseAs useAs, boolean weatherShown, boolean voiceDictate) {
        boolean home = useAs != UseAs.TERMINAL;
        List<Id> rows = new ArrayList<>();
        rows.add(Id.FILES);
        rows.add(Id.NOTIFICATIONS);
        if (home) rows.add(Id.NOTIFICATION_ACCESS);
        if (weatherShown) rows.add(Id.LOCATION);
        rows.add(Id.PRIVILEGED);
        if (home) rows.add(Id.HOME_APP);
        if (voiceDictate) rows.add(Id.MICROPHONE);
        return Collections.unmodifiableList(rows);
    }
}
