package com.termux.app.assistant;

import android.content.Context;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.termux.app.launcher.icon.PackageIcons;

import java.util.concurrent.Executor;

/** The apps' icons on a summary's card: the launcher's, read off the main thread and kept while the page shows. */
final class AssistantAppIcons {

    private static final int KEPT = 2 * AssistantMissed.MAX_APPS;

    private final PackageIcons icons;
    private final Executor io;
    private final int px;
    private final Handler main = new Handler(Looper.getMainLooper());

    AssistantAppIcons(int px, @NonNull Executor io) {
        this.px = px;
        this.io = io;
        icons = new PackageIcons(KEPT * 4 * px * px);
    }

    /** {@code packageName}'s icon in {@code view}: the one held at once, then as it is now. */
    void show(@NonNull ImageView view, @NonNull String packageName) {
        // A summary being written is bound again with each of its lines.
        if (packageName.equals(view.getTag()) && view.getDrawable() != null) return;
        read(view, packageName);
        // Right after a start the drawer has no apps yet, and an icon is the app's own.
        PackageIcons.readAgainOnceListed(view.getContext(), () -> {
            if (packageName.equals(view.getTag())) read(view, packageName);
        });
    }

    private void read(@NonNull ImageView view, @NonNull String packageName) {
        BitmapDrawable held = icons.peek(packageName);
        view.setTag(packageName);
        view.setImageDrawable(held);
        Context context = view.getContext().getApplicationContext();
        io.execute(() -> {
            BitmapDrawable read = icons.read(context, packageName, px);
            // An app removed since has the system's stand-in.
            Drawable shown = read != null ? read : context.getPackageManager().getDefaultActivityIcon();
            main.post(() -> {
                if (packageName.equals(view.getTag())) view.setImageDrawable(shown);
            });
        });
    }

    void clear() {
        icons.clear();
    }
}
