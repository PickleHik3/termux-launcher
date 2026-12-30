package com.termux.app.assistant.phone;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The phone's apps for the page where the user closes some to Phone control. */
public final class PhoneClosedApps {

    public static final class Entry {
        @NonNull public final String name;
        @NonNull public final String label;
        @NonNull public final Drawable icon;
        /** Closed by {@link PhoneRules}, whatever the user says. */
        public final boolean always;
        public final boolean closed;

        private Entry(@NonNull String name, @NonNull String label, @NonNull Drawable icon, boolean always, boolean closed) {
            this.name = name;
            this.label = label;
            this.icon = icon;
            this.always = always;
            this.closed = closed;
        }
    }

    private PhoneClosedApps() {
    }

    /** All with an icon, by their names. */
    @WorkerThread
    @NonNull
    public static List<Entry> read(@NonNull Context app) {
        PhoneControl control = PhoneControl.forApp(app);
        PackageManager pm = app.getPackageManager();
        Set<String> users = new PhoneSettings(app).closed();
        Map<String, Entry> all = new TreeMap<>();
        for (ResolveInfo each : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String name = each.activityInfo.packageName;
            if (name.equals(app.getPackageName()) || all.containsKey(name)) continue;
            PhoneRules.App is = control.apps.of(name);
            boolean always = control.rules.closed(is, Collections.emptySet()) != null;
            all.put(name, new Entry(name, is.label, each.activityInfo.applicationInfo.loadIcon(pm), always, users.contains(name)));
        }
        List<Entry> out = new ArrayList<>(all.values());
        Collator order = Collator.getInstance();
        out.sort((a, b) -> order.compare(a.label, b.label));
        return out;
    }

    @WorkerThread
    public static void close(@NonNull Context app, @NonNull String name, boolean closed) {
        PhoneSettings settings = new PhoneSettings(app);
        Set<String> users = settings.closed();
        if (closed ? users.add(name) : users.remove(name)) settings.setClosed(users);
    }
}
