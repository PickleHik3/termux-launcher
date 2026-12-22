package com.termux.app.launcher.drawer;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Telephony;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What the phone's apps declare they can do, as drawer categories: the default browser, dialer and
 * camera, and every app that says it is a browser, a launcher, a VPN, a keyboard or a mail app.
 * It holds whatever the app is called and in whatever language. Every lookup is individually
 * guarded; a failing one contributes nothing rather than poisoning the map.
 *
 * <p>A full pass is some thirty PackageManager round trips, so it runs on a thread of its own,
 * started with each load of the catalogue ({@link #prepare}). The drawer reads the last answer; one
 * older than {@link #CACHE_TTL_MS}, or from before a package changed, is replaced behind it. Only a
 * drawer that opens before the first pass is done asks for the defaults itself.
 */
public final class AppDrawerSystemRoleResolver {

    static final long CACHE_TTL_MS = 10 * 60 * 1000L;

    @Nullable private static Map<String, AppDrawerCategory> sCached;
    private static long sCachedAtMs;
    private static boolean sStale;
    private static boolean sPreparing;

    private AppDrawerSystemRoleResolver() {}

    /** The last answer; off the main thread, a full one. */
    @NonNull
    public static Map<String, AppDrawerCategory> resolve(@NonNull Context context) {
        boolean onMain = Looper.myLooper() == Looper.getMainLooper();
        synchronized (AppDrawerSystemRoleResolver.class) {
            if (sCached != null && isFresh()) return sCached;
            if (sCached != null && onMain) {
                prepare(context);
                return sCached;
            }
        }
        if (!onMain) {
            // Before asking, so a package that changes meanwhile leaves the answer stale.
            synchronized (AppDrawerSystemRoleResolver.class) {
                sStale = false;
            }
            return publish(resolveUncached(context), true);
        }
        Map<String, AppDrawerCategory> defaults = publish(defaults(context), false);
        prepare(context);
        return defaults;
    }

    /** Asks for a full answer on a thread of its own; returns at once. */
    public static synchronized void prepare(@NonNull Context context) {
        if (sPreparing) return;
        sPreparing = true;
        sStale = false;
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        Thread thread = new Thread(() -> {
            try {
                publish(resolveUncached(app), true);
            } finally {
                synchronized (AppDrawerSystemRoleResolver.class) {
                    sPreparing = false;
                }
            }
        }, "drawer-app-roles");
        thread.setDaemon(true);
        thread.start();
    }

    /** The next {@link #resolve} asks the PackageManager again. */
    public static synchronized void invalidate() {
        sStale = true;
    }

    private static boolean isFresh() {
        long age = System.currentTimeMillis() - sCachedAtMs;
        return !sStale && age >= 0 && age < CACHE_TTL_MS;
    }

    /** Keeps {@code roles}; the same answer keeps the map it had, so a drawer built on it stands. */
    @NonNull
    private static synchronized Map<String, AppDrawerCategory> publish(
        @NonNull Map<String, AppDrawerCategory> roles, boolean full) {
        if (!roles.equals(sCached)) sCached = Collections.unmodifiableMap(roles);
        sCachedAtMs = full ? System.currentTimeMillis() : 0L;
        return sCached;
    }

    @NonNull
    static Map<String, AppDrawerCategory> resolveUncached(@NonNull Context context) {
        Map<String, AppDrawerCategory> roles = declared(context);
        roles.putAll(defaults(context));
        return roles;
    }

    /**
     * Every app by what it declares, the plainest statement first: an app keeps the first one that
     * fits it, so a browser that also fills in passwords is a browser.
     */
    @NonNull
    private static Map<String, AppDrawerCategory> declared(@NonNull Context context) {
        Map<String, AppDrawerCategory> roles = new HashMap<>();
        PackageManager packageManager;
        try {
            packageManager = context.getPackageManager();
        } catch (Throwable ignored) {
            return roles;
        }
        app(roles, packageManager, Intent.CATEGORY_APP_BROWSER, AppDrawerCategory.UTILITIES);
        app(roles, packageManager, Intent.CATEGORY_APP_CALCULATOR, AppDrawerCategory.UTILITIES);
        app(roles, packageManager, Intent.CATEGORY_APP_FILES, AppDrawerCategory.UTILITIES);
        app(roles, packageManager, Intent.CATEGORY_APP_MARKET, AppDrawerCategory.UTILITIES);
        app(roles, packageManager, "android.intent.category.APP_WEATHER", AppDrawerCategory.UTILITIES);
        app(roles, packageManager, Intent.CATEGORY_APP_CALENDAR, AppDrawerCategory.PRODUCTIVITY);
        app(roles, packageManager, Intent.CATEGORY_APP_EMAIL, AppDrawerCategory.PRODUCTIVITY);
        app(roles, packageManager, Intent.CATEGORY_APP_CONTACTS, AppDrawerCategory.SOCIAL);
        app(roles, packageManager, Intent.CATEGORY_APP_MESSAGING, AppDrawerCategory.SOCIAL);
        app(roles, packageManager, Intent.CATEGORY_APP_GALLERY, AppDrawerCategory.PHOTO_VIDEO);
        app(roles, packageManager, Intent.CATEGORY_APP_MUSIC, AppDrawerCategory.ENTERTAINMENT);
        app(roles, packageManager, Intent.CATEGORY_APP_MAPS, AppDrawerCategory.TRAVEL);
        app(roles, packageManager, "android.intent.category.APP_FITNESS", AppDrawerCategory.HEALTH);
        app(roles, packageManager, Intent.CATEGORY_HOME, AppDrawerCategory.UTILITIES);
        services(roles, packageManager, "android.net.VpnService", AppDrawerCategory.UTILITIES);
        services(roles, packageManager, "android.view.InputMethod", AppDrawerCategory.UTILITIES);
        services(roles, packageManager, "android.service.autofill.AutofillService", AppDrawerCategory.UTILITIES);
        activities(roles, packageManager, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:1")),
            AppDrawerCategory.SOCIAL);
        activities(roles, packageManager, new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:1")),
            AppDrawerCategory.SOCIAL);
        activities(roles, packageManager, new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")),
            AppDrawerCategory.PRODUCTIVITY);
        activities(roles, packageManager, new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")),
            AppDrawerCategory.TRAVEL);
        activities(roles, packageManager, new Intent(AlarmClock.ACTION_SET_ALARM), AppDrawerCategory.UTILITIES);
        activities(roles, packageManager, new Intent(Intent.ACTION_SET_WALLPAPER), AppDrawerCategory.UTILITIES);
        return roles;
    }

    private static void app(@NonNull Map<String, AppDrawerCategory> roles, @NonNull PackageManager packageManager,
                            @NonNull String intentCategory, @NonNull AppDrawerCategory category) {
        activities(roles, packageManager, new Intent(Intent.ACTION_MAIN).addCategory(intentCategory), category);
    }

    private static void activities(@NonNull Map<String, AppDrawerCategory> roles,
                                   @NonNull PackageManager packageManager, @NonNull Intent intent,
                                   @NonNull AppDrawerCategory category) {
        try {
            for (ResolveInfo info : packageManager.queryIntentActivities(intent, 0))
                if (info.activityInfo != null) putFirst(roles, info.activityInfo.packageName, category);
        } catch (Throwable ignored) {
        }
    }

    private static void services(@NonNull Map<String, AppDrawerCategory> roles,
                                 @NonNull PackageManager packageManager, @NonNull String action,
                                 @NonNull AppDrawerCategory category) {
        try {
            for (ResolveInfo info : packageManager.queryIntentServices(new Intent(action), 0))
                if (info.serviceInfo != null) putFirst(roles, info.serviceInfo.packageName, category);
        } catch (Throwable ignored) {
        }
    }

    private static void putFirst(@NonNull Map<String, AppDrawerCategory> roles,
                                 @Nullable String packageName, @NonNull AppDrawerCategory category) {
        if (packageName != null) roles.putIfAbsent(packageName.toLowerCase(Locale.US), category);
    }

    /** The phone's default apps, seven lookups. */
    @NonNull
    private static Map<String, AppDrawerCategory> defaults(@NonNull Context context) {
        Map<String, AppDrawerCategory> roles = new HashMap<>();
        PackageManager packageManager;
        try {
            packageManager = context.getPackageManager();
        } catch (Throwable ignored) {
            return roles;
        }
        put(roles, resolveDefault(packageManager,
            new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))),
            AppDrawerCategory.UTILITIES);
        put(roles, resolveDefault(packageManager, new Intent(Intent.ACTION_DIAL)),
            AppDrawerCategory.SOCIAL);
        put(roles, defaultSmsPackage(context), AppDrawerCategory.SOCIAL);
        put(roles, resolveDefault(packageManager, new Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
            AppDrawerCategory.PHOTO_VIDEO);
        Intent gallery = new Intent(Intent.ACTION_VIEW);
        gallery.setType("image/*");
        put(roles, resolveDefault(packageManager, gallery), AppDrawerCategory.PHOTO_VIDEO);
        put(roles, resolveDefault(packageManager,
            new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))), AppDrawerCategory.TRAVEL);
        put(roles, resolveDefault(packageManager,
            new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))),
            AppDrawerCategory.PRODUCTIVITY);
        return roles;
    }

    private static void put(@NonNull Map<String, AppDrawerCategory> roles,
                            @Nullable String packageName, @NonNull AppDrawerCategory category) {
        if (packageName != null) roles.put(packageName.toLowerCase(Locale.US), category);
    }

    @Nullable
    private static String resolveDefault(@NonNull PackageManager packageManager,
                                         @NonNull Intent intent) {
        try {
            ResolveInfo info = packageManager.resolveActivity(intent,
                PackageManager.MATCH_DEFAULT_ONLY);
            if (info == null || info.activityInfo == null) return null;
            String packageName = info.activityInfo.packageName;
            // The framework's disambiguation chooser answers when no default is set; it is not an
            // app and must never be classified as one.
            if (packageName == null || "android".equals(packageName)) return null;
            return packageName;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static String defaultSmsPackage(@NonNull Context context) {
        try {
            return Telephony.Sms.getDefaultSmsPackage(context);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
