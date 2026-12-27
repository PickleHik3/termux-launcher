package com.termux.app.launcher.icon;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.data.IconPackChoices;
import com.termux.app.launcher.data.IconPackRepository;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.IconPackInfo;
import com.termux.app.launcher.model.LauncherAppEntry;

/**
 * Apps' icons drawn once, at the size a list of notifications draws them, within a budget of
 * pixels: the artwork the Dock and the drawer show (the icon pack's, grey under Monochrome icons),
 * the app's own where it has no place in the drawer. Each is held with the version of the app and
 * the look it was drawn from, so a read after either changed draws the new one.
 */
public final class PackageIcons {

    private static final class Held {
        final long version;
        /** Which artwork it was: the icon packs in force, and the drawer's entry; null for a stand-in, drawn again. */
        @Nullable final String look;
        @NonNull final BitmapDrawable icon;

        Held(long version, @Nullable String look, @NonNull BitmapDrawable icon) {
            this.version = version;
            this.look = look;
            this.icon = icon;
        }
    }

    /** An icon pack one place draws its apps from, in place of the launcher's. */
    public static final class Pack {
        /** The pack's package, "" for the system's icons. */
        @NonNull final String name;
        /** The pack and its installed version. */
        @NonNull final String identity;

        private Pack(@NonNull String name, @NonNull String identity) {
            this.name = name;
            this.identity = identity;
        }

        /**
         * What {@code choice} ({@link IconPackChoices#ownEntries}) draws from now; null where it
         * follows the launcher: nothing chosen, or a pack that is no longer installed.
         */
        @Nullable
        public static Pack of(@NonNull Context context, @NonNull String choice) {
            if (choice.isEmpty()) return null;
            if (IconPackChoices.SYSTEM.equals(choice)) return new Pack("", choice);
            IconPackInfo pack = IconPackRepository.getInstance(context).installedPack(choice);
            return pack == null ? null : new Pack(choice, choice + ":" + pack.versionCode);
        }
    }

    @NonNull private final LruCache<String, Held> held;

    public PackageIcons(int budgetBytes) {
        held = new LruCache<String, Held>(budgetBytes) {
            @Override protected int sizeOf(String key, Held value) {
                return value.icon.getBitmap().getByteCount();
            }
        };
    }

    /** The icon held for {@code packageName}, however old; null for none. Never loads. */
    @Nullable
    public BitmapDrawable peek(@NonNull String packageName) {
        Held known = held.get(packageName);
        return known == null ? null : known.icon;
    }

    /** {@code packageName}'s icon as installed now, {@code px} square; null when it cannot be drawn. */
    @WorkerThread
    @Nullable
    public BitmapDrawable read(@NonNull Context context, @NonNull String packageName, int px) {
        return read(context, packageName, px, null);
    }

    /** As {@link #read(Context, String, int)}, from {@code pack}; null for the launcher's own icons. */
    @WorkerThread
    @Nullable
    public BitmapDrawable read(@NonNull Context context, @NonNull String packageName, int px, @Nullable Pack pack) {
        if (px <= 0) return null;
        PackageManager packages = context.getPackageManager();
        long version = LauncherAppDataProvider.artworkVersionOf(packages, packageName);
        LauncherAppDataProvider apps = LauncherAppDataProvider.getInstance(context);
        LauncherAppEntry entry = apps.findDefaultByPackage(packageName);
        String look = apps.iconPackIdentity() + (entry == null ? "" : "|" + entry.artworkId())
            + (apps.icons().isMonochrome() ? "|grey" : "") + (pack == null ? "" : "|" + pack.identity);
        Held known = held.get(packageName);
        if (known != null && known.version == version && look.equals(known.look)
            && known.icon.getBitmap().getWidth() == px) return known.icon;
        try {
            LauncherIconStore.Artwork artwork = pack == null || entry == null ? apps.icons().artworkDetailed(entry)
                : LauncherIconStore.Artwork.kept(apps.artworkFrom(entry, pack.name));
            Drawable source = drawable(context, apps, artwork, packageName);
            Bitmap bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            Rect was = source.copyBounds();
            source.setBounds(0, 0, px, px);
            source.draw(new Canvas(bitmap));
            source.setBounds(was);
            BitmapDrawable icon = new BitmapDrawable(context.getResources(), bitmap);
            // A stand-in, until the icon pack is read, shows and is drawn again at the next read.
            held.put(packageName, new Held(version, artwork.provisional ? null : look, icon));
            return icon;
        } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * Calls {@code again} on the main thread once the apps are listed, if they are not yet: until then
     * an icon read is the app's own, since the drawer has none for it, and the first listing tells no
     * artwork listener. For every place that reads icons as it comes up.
     */
    public static void readAgainOnceListed(@NonNull Context context, @NonNull Runnable again) {
        LauncherAppDataProvider apps = LauncherAppDataProvider.getInstance(context);
        if (!apps.hasLoadedApps()) apps.warmAsync(again);
    }

    /** {@code packageName}'s icon as the Dock and the drawer show it, for one place that draws it at its own size; null for none. */
    @Nullable
    public static Drawable artwork(@NonNull Context context, @NonNull String packageName) {
        LauncherAppDataProvider apps = LauncherAppDataProvider.getInstance(context);
        try {
            return drawable(context, apps, apps.icons().artworkDetailed(apps.findDefaultByPackage(packageName)), packageName);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /** {@code artwork} to be drawn at any bounds; the app's own icon where the drawer has none for it. */
    @NonNull
    private static Drawable drawable(@NonNull Context context, @NonNull LauncherAppDataProvider apps,
                                     @NonNull LauncherIconStore.Artwork artwork, @NonNull String packageName)
        throws PackageManager.NameNotFoundException {
        // The store's artwork is shared, and may be drawn elsewhere at this moment.
        return artwork.drawable != null ? DockIconCache.drawingCopy(context.getResources(), artwork.drawable)
            : apps.icons().dressed(context.getPackageManager().getApplicationIcon(packageName));
    }

    public void clear() {
        held.evictAll();
    }
}
