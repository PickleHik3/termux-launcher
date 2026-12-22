package com.termux.app;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.material.M3;

import java.lang.ref.WeakReference;

/**
 * What the launcher knows of a terminal setup that failed, and the dialog that explains it. The
 * failure is kept until the person asks for another try: starting the setup again by itself, as
 * the launcher does on every return Home, showed the same error over the home screen for good.
 */
final class BootstrapRecovery {

    /** The part of the setup that was under way, named in the dialog. */
    enum Step {
        PREPARE(R.string.bootstrap_step_prepare),
        DOWNLOAD(R.string.bootstrap_step_download),
        INSTALL(R.string.bootstrap_step_install),
        CONFIGURE(R.string.bootstrap_step_configure);

        @StringRes final int label;

        Step(@StringRes int label) {
            this.label = label;
        }
    }

    /** Why the terminal is not set up. */
    static final class Failure {
        /** The step that failed, or null when this phone or user cannot run the terminal at all. */
        @Nullable final Step step;
        /** The report for the details, or, without a step, the explanation itself. */
        @NonNull final String text;

        private Failure(@Nullable Step step, @NonNull String text) {
            this.step = step;
            this.text = text;
        }

        static Failure at(@NonNull Step step, @NonNull String details) {
            return new Failure(step, details);
        }

        /** Nothing a second try changes: the dialog offers none. */
        static Failure unsupported(@NonNull String explanation) {
            return new Failure(null, explanation);
        }

        boolean canRetry() {
            return step != null;
        }

        /** The phone could not reach the server: a connection is all it needs. */
        boolean offline() {
            return step == Step.DOWNLOAD && (text.contains("UnknownHostException")
                || text.contains("ConnectException") || text.contains("SocketTimeoutException"));
        }
    }

    @Nullable private static WeakReference<AlertDialog> sShown;

    private BootstrapRecovery() {}

    /** Explains {@code failure} over {@code activity}, unless it is explained there already. */
    static void show(@NonNull Activity activity, @NonNull Failure failure, @NonNull Runnable retry) {
        AlertDialog shown = sShown == null ? null : sShown.get();
        if (shown != null && shown.isShowing() && !activity.isFinishing()
            && shown.getOwnerActivity() == activity) return;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.bootstrap_error_title)
            .setView(body(activity, failure))
            .setNegativeButton(failure.canRetry() ? R.string.bootstrap_error_not_now : android.R.string.ok, null)
            .setNeutralButton(R.string.bootstrap_error_home_app, (d, which) -> HomeAppChooser.open(activity));
        if (failure.canRetry())
            builder.setPositiveButton(R.string.bootstrap_error_try_again, (d, which) -> retry.run());
        AlertDialog dialog = builder.create();
        dialog.setOwnerActivity(activity);
        dialog.show();
        sShown = new WeakReference<>(dialog);
    }

    @NonNull
    private static View body(@NonNull Activity activity, @NonNull Failure failure) {
        float density = activity.getResources().getDisplayMetrics().density;
        int side = Math.round(24 * density);
        int gap = Math.round(12 * density);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(side, gap, side, 0);
        TextView message = new TextView(activity);
        M3.textAppearance(message, com.google.android.material.R.attr.textAppearanceBodyMedium);
        message.setText(failure.step == null ? failure.text
            : failure.offline() ? activity.getString(R.string.bootstrap_error_offline)
            : activity.getString(R.string.bootstrap_error_step_body, activity.getString(failure.step.label)));
        body.addView(message);
        if (failure.step != null) addDetails(activity, body, failure.text, gap);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        return scroll;
    }

    private static void addDetails(@NonNull Activity activity, @NonNull LinearLayout body,
                                   @NonNull String text, int gap) {
        TextView details = new TextView(activity);
        details.setId(R.id.bootstrap_error_details);
        details.setTypeface(Typeface.MONOSPACE);
        details.setTextSize(11f);
        details.setTextIsSelectable(true);
        // The report is Markdown for the crash page; its fences mean nothing here.
        details.setText(text.replaceAll("(?m)^(```|#+ ?.*)$\\n?", "").trim());
        details.setVisibility(View.GONE);
        MaterialButton toggle = new MaterialButton(activity, null,
            androidx.appcompat.R.attr.borderlessButtonStyle);
        toggle.setText(R.string.bootstrap_error_show_details);
        toggle.setPaddingRelative(0, toggle.getPaddingTop(), 0, toggle.getPaddingBottom());
        toggle.setMinWidth(0);
        toggle.setMinimumWidth(0);
        toggle.setOnClickListener(v -> {
            boolean open = details.getVisibility() != View.VISIBLE;
            details.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(open ? R.string.bootstrap_error_hide_details : R.string.bootstrap_error_show_details);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = gap;
        body.addView(toggle, params);
        body.addView(details);
    }
}
