package com.termux.app.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.widget.CheckBox;
import android.widget.FrameLayout;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;

import java.util.Collection;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Asks whether to delete chats, and has a tick for what was made in them where there is anything: a chat's files are
 * the user's, and stay unless they say so here.
 */
public final class AssistantDeleteDialog {
    /** A folder with a whole project in it takes longer to count than anyone waits for a question. */
    private static final long COUNT_MS = 300L;

    /** A second tap on the way to a question asks no second one. */
    private static boolean counts;

    private AssistantDeleteDialog() {
    }

    /**
     * @param chats   those that would go; null for all, with what is left of the ones deleted before
     * @param ticked  how the tick stands at first
     * @param wanted  whether the question is still to be asked, once the files are counted
     * @param deletes told whether the files go too
     */
    @MainThread
    public static void ask(@NonNull Context context, @NonNull CharSequence title, @NonNull CharSequence message,
                           @Nullable Collection<Long> chats, boolean ticked, @NonNull BooleanSupplier wanted,
                           @NonNull Consumer<Boolean> deletes) {
        if (counts) return;
        counts = true;
        AssistantStorage storage = AssistantEngine.getInstance(context).storage();
        Handler main = new Handler(Looper.getMainLooper());
        Thread count = new Thread(() -> {
            AssistantStorage.Tally files = storage.files(chats, COUNT_MS);
            main.post(() -> {
                counts = false;
                if (wanted.getAsBoolean()) show(context, title, message, files, chats == null, ticked, deletes);
            });
        }, "assistant-count");
        count.setDaemon(true);
        count.start();
    }

    private static void show(Context context, CharSequence title, CharSequence message, AssistantStorage.Tally files,
                             boolean all, boolean ticked, Consumer<Boolean> deletes) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context).setTitle(title).setMessage(message)
            .setNegativeButton(R.string.assistant_cancel, null);
        CheckBox too = files.files == 0 ? null : new MaterialCheckBox(context);
        if (too != null) {
            too.setText(files.whole ? context.getResources().getQuantityString(
                all ? R.plurals.assistant_delete_files_in_chats : R.plurals.assistant_delete_files_there, files.files, files.files,
                Formatter.formatShortFileSize(context, files.bytes)) : context.getString(R.string.assistant_delete_files_uncounted));
            too.setChecked(ticked);
            FrameLayout holder = new FrameLayout(context);
            TypedValue padding = new TypedValue();
            int inset = context.getTheme().resolveAttribute(androidx.appcompat.R.attr.dialogPreferredPadding, padding, true)
                ? TypedValue.complexToDimensionPixelSize(padding.data, context.getResources().getDisplayMetrics()) : 0;
            // The box itself, not the room around it, stands in line with the words above.
            holder.setPadding(Math.max(0, inset - AssistantUi.dp(context, 7)), 0, inset, 0);
            holder.addView(too);
            dialog.setView(holder);
        }
        dialog.setPositiveButton(R.string.assistant_delete, (d, which) -> deletes.accept(too != null && too.isChecked())).show();
    }
}
