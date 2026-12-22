package com.termux.app.statusbar;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherIconResolver;
import com.termux.app.launcher.model.AppRef;

import java.util.HashMap;
import java.util.Map;

/**
 * App icons for pinned notification rows, resolved through the launcher's icon pipeline so a themed
 * icon pack applies here too. Falls back to the raw application icon when the package has no
 * launchable activity. A pinned card stays up while apps and packs are updated around it, so what
 * is held is let go whenever the launcher's own icons change.
 */
final class PinnedNotificationIconCache implements LauncherAppDataProvider.IconArtworkListener {

    private final Context mContext;
    private final LauncherIconResolver mResolver;
    private final Map<String, Drawable> mCache = new HashMap<>();
    private final Runnable mChanged;
    private boolean mListening;

    /** {@code changed} runs when icons already handed out are old: ask for them again. */
    PinnedNotificationIconCache(@NonNull Context context, @NonNull Runnable changed) {
        mChanged = changed;
        mContext = context.getApplicationContext();
        mResolver = new LauncherIconResolver(mContext);
    }

    @Nullable
    Drawable get(@Nullable String packageName) {
        if (packageName == null || packageName.isEmpty()) return null;
        if (mCache.containsKey(packageName)) return mCache.get(packageName);
        if (!mListening) {
            // Nothing was held before this icon. The provider holds its listeners weakly.
            mListening = true;
            LauncherAppDataProvider.getInstance(mContext).addIconArtworkListener(this);
        }
        LauncherIconResolver.ResolvedIcon icon = load(packageName);
        // A stand-in, drawn while the icon pack is read, is asked again next time.
        if (!icon.provisional) mCache.put(packageName, icon.drawable);
        return icon.drawable;
    }

    @Override
    public void onIconArtworkInvalidated() {
        mCache.clear();
        mChanged.run();
    }

    @Override
    public void onAppIconsUpdated() {
        onIconArtworkInvalidated();
    }

    @NonNull
    private LauncherIconResolver.ResolvedIcon load(@NonNull String packageName) {
        boolean provisional = false;
        try {
            Intent launch = mContext.getPackageManager().getLaunchIntentForPackage(packageName);
            ComponentName component = launch == null ? null : launch.getComponent();
            if (component != null) {
                LauncherIconResolver.ResolvedIcon resolved = mResolver.resolveDetailed(
                    new AppRef(packageName, component.getClassName()), null, null);
                if (resolved.drawable != null) return resolved;
                provisional = resolved.provisional;
            }
            return new LauncherIconResolver.ResolvedIcon(
                mContext.getPackageManager().getApplicationIcon(packageName), false, provisional);
        } catch (Exception ignored) {
            return new LauncherIconResolver.ResolvedIcon(null, false, provisional);
        }
    }
}
