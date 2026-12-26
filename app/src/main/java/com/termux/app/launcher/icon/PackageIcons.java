package com.termux.app.launcher.icon;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.data.LauncherAppDataProvider;

/**
 * Apps' own icons drawn once, at the size a list of notifications draws them, within a budget of
 * pixels. Each is held with the version of the app it was drawn from, so a read after the app was
 * updated draws the new one.
 */
public final class PackageIcons {

    private static final class Held {
        final long version;
        @NonNull final BitmapDrawable icon;

        Held(long version, @NonNull BitmapDrawable icon) {
            this.version = version;
            this.icon = icon;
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
        if (px <= 0) return null;
        PackageManager packages = context.getPackageManager();
        long version = LauncherAppDataProvider.artworkVersionOf(packages, packageName);
        Held known = held.get(packageName);
        if (known != null && known.version == version && known.icon.getBitmap().getWidth() == px) return known.icon;
        try {
            Drawable source = packages.getApplicationIcon(packageName);
            Bitmap bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            source.setBounds(0, 0, px, px);
            source.draw(new Canvas(bitmap));
            BitmapDrawable icon = new BitmapDrawable(context.getResources(), bitmap);
            held.put(packageName, new Held(version, icon));
            return icon;
        } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    public void clear() {
        held.evictAll();
    }
}
