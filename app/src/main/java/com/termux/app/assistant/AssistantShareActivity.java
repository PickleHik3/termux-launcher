package com.termux.app.assistant;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "Assistant" in Android's share sheet: what another app shares goes on to the launcher, which puts it in the field of a
 * new chat. It shows nothing itself. Off in the manifest, and on only while the wall has the Assistant's page ({@link #offer}).
 */
public final class AssistantShareActivity extends Activity {
    private static final String LOG_TAG = "AssistantShare";
    /** The share sheet's own shortcut to it, in its row of suggestions; the category is shortcuts.xml's. */
    private static final String SHORTCUT = "assistant", CATEGORY = "com.termux.category.ASSISTANT_SHARE";

    /** What {@link #offer} was last asked for; null for not yet in this process. */
    @Nullable private static Boolean offered;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        Intent shared = getIntent();
        // Android builds it again with the same intent, as after its process went: that was passed on already.
        if (state == null && shared != null) {
            String text = text(shared);
            List<Uri> files = files(shared);
            if (!text.isEmpty() || !files.isEmpty()) {
                try {
                    startActivity(AssistantEntry.share(this, text, files));
                } catch (RuntimeException e) {
                    // An address its app gives nobody the right to read.
                    Logger.logStackTraceWithMessage(LOG_TAG, "Not passed on", e);
                }
            }
        }
        finish();
    }

    @VisibleForTesting
    @NonNull
    static String text(@NonNull Intent shared) {
        CharSequence text = shared.getCharSequenceExtra(Intent.EXTRA_TEXT);
        return text == null ? "" : text.toString().trim();
    }

    @VisibleForTesting
    @NonNull
    static List<Uri> files(@NonNull Intent shared) {
        List<Uri> out = new ArrayList<>();
        try {
            if (Intent.ACTION_SEND_MULTIPLE.equals(shared.getAction())) {
                List<Uri> all = shared.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (all != null) for (Uri each : all) if (each != null) out.add(each);
            } else {
                Uri one = shared.getParcelableExtra(Intent.EXTRA_STREAM);
                if (one != null) out.add(one);
            }
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Files not read", e);
        }
        return out;
    }

    /** The share sheet has it while the Assistant has a page to go to. Asked often: Android hears of a change only. */
    public static void offer(@NonNull Context context, boolean on) {
        if (offered != null && offered == on) return;
        offered = on;
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            try {
                app.getPackageManager().setComponentEnabledSetting(new ComponentName(app, AssistantShareActivity.class),
                    on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
                if (on) ShortcutManagerCompat.addDynamicShortcuts(app, Collections.singletonList(shortcut(app)));
                else ShortcutManagerCompat.removeLongLivedShortcuts(app, Collections.singletonList(SHORTCUT));
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Not offered", e);
            }
        }, "assistant-share");
        thread.setDaemon(true);
        thread.start();
    }

    @NonNull
    private static ShortcutInfoCompat shortcut(@NonNull Context app) {
        ShortcutInfoCompat.Builder made = new ShortcutInfoCompat.Builder(app, SHORTCUT)
            .setShortLabel(app.getString(R.string.control_bar_kind_assistant))
            .setIcon(IconCompat.createWithResource(app, R.mipmap.ic_assistant))
            .setIntent(AssistantEntry.open(app))
            .setCategories(Collections.singleton(CATEGORY))
            .setLongLived(true);
        // For the share sheet alone; an older Android has it in the app icon's menu too, or not at all.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) made.setExcludedFromSurfaces(ShortcutInfoCompat.SURFACE_LAUNCHER);
        return made.build();
    }
}
