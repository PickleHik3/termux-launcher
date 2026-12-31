package com.termux.app.assistant;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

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
public class AssistantShareActivity extends Activity {
    private static final String LOG_TAG = "AssistantShare";
    /** The share sheet's own shortcut to it, in its row of suggestions; the category is shortcuts.xml's. */
    private static final String SHORTCUT = "assistant", CATEGORY = "com.termux.category.ASSISTANT_SHARE";

    /** What {@link #offer} was last asked for; null for not yet in this process. */
    @Nullable private static volatile Boolean offered;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        Intent shared = getIntent();
        // Android builds it again with the same intent, as after its process went: that was passed on already.
        if (state == null && shared != null) {
            String text = "";
            List<Uri> files = Collections.emptyList();
            boolean read = true;
            try {
                text = text(shared);
                files = files(shared);
            } catch (RuntimeException e) {
                // Any app can share, and one may add what this app cannot unpack.
                Logger.logStackTraceWithMessage(LOG_TAG, "Not read", e);
                read = false;
            }
            if (!read || (!text.isEmpty() || !files.isEmpty()) && !passOn(text, files)) {
                // An address its app gives nobody the right to read, too: the words go on without it.
                Toast.makeText(getApplicationContext(), R.string.assistant_files_failed, Toast.LENGTH_LONG).show();
                if (!text.isEmpty()) passOn(text, Collections.emptyList());
            }
        }
        finish();
    }

    private boolean passOn(@NonNull String text, @NonNull List<Uri> files) {
        try {
            startActivity(AssistantEntry.share(this, text, files));
            return true;
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Not passed on", e);
            return false;
        }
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
        if (Intent.ACTION_SEND_MULTIPLE.equals(shared.getAction())) {
            List<Uri> all = shared.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (all != null) for (Uri each : all) if (each != null) out.add(each);
        } else {
            Uri one = shared.getParcelableExtra(Intent.EXTRA_STREAM);
            if (one != null) out.add(one);
        }
        return out;
    }

    /** The share sheet has it while the Assistant has a page to go to. Asked often: Android hears of a change only. */
    public static void offer(@NonNull Context context, boolean on) {
        if (offered != null && offered == on) return;
        offered = on;
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> tell(app), "assistant-share");
        thread.setDaemon(true);
        thread.start();
    }

    /** One at a time, and each tells what was asked for last: two in a row may come in the other order. */
    private static synchronized void tell(@NonNull Context app) {
        boolean on = Boolean.TRUE.equals(offered);
        try {
            app.getPackageManager().setComponentEnabledSetting(new ComponentName(app, AssistantShareActivity.class),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
            if (on) ShortcutManagerCompat.addDynamicShortcuts(app, Collections.singletonList(shortcut(app)));
            else ShortcutManagerCompat.removeLongLivedShortcuts(app, Collections.singletonList(SHORTCUT));
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Not offered", e);
        }
    }

    @NonNull
    private static ShortcutInfoCompat shortcut(@NonNull Context app) {
        // Kept off the menu of the app's icon, it would be kept off the share sheet too.
        return new ShortcutInfoCompat.Builder(app, SHORTCUT)
            .setShortLabel(app.getString(R.string.control_bar_kind_assistant))
            .setIcon(IconCompat.createWithResource(app, R.mipmap.ic_assistant))
            .setIntent(AssistantEntry.open(app))
            .setCategories(Collections.singleton(CATEGORY))
            .setLongLived(true)
            .build();
    }
}
