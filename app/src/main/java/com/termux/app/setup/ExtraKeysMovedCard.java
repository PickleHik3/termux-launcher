package com.termux.app.setup;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.chrome.ShapeTokens;
import com.termux.app.settings.ExtraKeysMoved;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The one notice after the extra-keys strip moved into the Dock (ADR 0051), for someone who had the
 * strip switched on: the line, Dismiss, Open (the Dock editor). It is the Appearance reset card's
 * kind (a sheet on the notices layer): that card is a single notice with a button, persisted once
 * settled, where {@code AppNotice.offer} is a transient line that settles nothing. Either button
 * settles it, so it shows once; merely being scheduled or shown writes nothing.
 */
public final class ExtraKeysMovedCard {

    /** The shown-once flag: 1 once the notice was dismissed or its action taken. */
    public static final String KEY_SETTLED = "terl_extra_keys_moved_notice_settled";

    private ExtraKeysMovedCard() {}

    /** Whether the notice waits to be shown: Terl on, the old strip was on, not settled yet. */
    public static boolean isDue(@Nullable TermuxAppSharedPreferences prefs) {
        if (prefs == null) return false;
        SharedPreferences store = prefs.getSharedPreferences();
        return store != null && ExtraKeysMoved.noticeDue(prefs.isTerlDesktopEnabled(),
            prefs.isTerlExtraKeysRowShown(), store.getInt(KEY_SETTLED, 0) != 0);
    }

    /** Settles the notice for good (null-tolerant; apply(), no disk wait on the main thread). */
    public static void settle(@Nullable TermuxAppSharedPreferences prefs) {
        SharedPreferences store = prefs == null ? null : prefs.getSharedPreferences();
        if (store != null) store.edit().putInt(KEY_SETTLED, 1).apply();
    }

    /**
     * Shows the notice over the launcher when it is due and not already up; the caller has checked
     * that a Home page is in front and the setup wizard is done. Open runs {@code openDockEditor}.
     *
     * @return whether the notice is up
     */
    public static boolean showIfDue(@NonNull Activity activity,
                                    @Nullable TermuxAppSharedPreferences prefs,
                                    @NonNull Runnable openDockEditor) {
        if (!isDue(prefs)) return false;
        ViewGroup content = com.termux.app.window.WindowLayers.host(activity, com.termux.app.window.WindowLayer.NOTICES);
        if (content == null) return false;
        if (content.findViewWithTag(ExtraKeysMovedCard.class) != null) return true;
        Context context = activity;

        FrameLayout scrim = new FrameLayout(context);
        scrim.setTag(ExtraKeysMovedCard.class);
        scrim.setBackgroundColor(Color.argb(96, 0, 0, 0));
        scrim.setClickable(true);

        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        GradientDrawable background = new GradientDrawable();
        background.setColor(ColorUtils.setAlphaComponent(SetupUi.surface(scrim), 255));
        float radius = SetupUi.dp(context, 26f);
        background.setCornerRadii(new float[] {radius, radius, radius, radius, 0f, 0f, 0f, 0f});
        sheet.setBackground(background);
        sheet.setElevation(ShapeTokens.elevationPx(context, 3));
        int side = SetupUi.dp(context, 20);
        sheet.setPadding(side, SetupUi.dp(context, 16), side, SetupUi.dp(context, 16));
        SetupUi.header(sheet, R.string.extra_keys_moved_title, R.string.extra_keys_moved_line);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        MaterialButton dismiss = new MaterialButton(context, null,
            androidx.appcompat.R.attr.borderlessButtonStyle);
        dismiss.setText(R.string.extra_keys_moved_dismiss);
        dismiss.setAllCaps(false);
        footer.addView(dismiss, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        MaterialButton open = new MaterialButton(context);
        open.setText(R.string.extra_keys_moved_open);
        open.setAllCaps(false);
        LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        openParams.leftMargin = SetupUi.dp(context, 8);
        footer.addView(open, openParams);
        sheet.addView(footer, SetupUi.matchWrap(SetupUi.dp(context, 8)));

        FrameLayout.LayoutParams sheetParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM);
        scrim.addView(sheet, sheetParams);
        scrim.setOnApplyWindowInsetsListener((v, insets) -> {
            sheet.setPadding(side, SetupUi.dp(context, 16), side,
                SetupUi.dp(context, 16) + insets.getSystemWindowInsetBottom());
            return insets;
        });

        dismiss.setOnClickListener(v -> {
            settle(prefs);
            content.removeView(scrim);
        });
        open.setOnClickListener(v -> {
            settle(prefs);
            content.removeView(scrim);
            openDockEditor.run();
        });
        content.addView(scrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.requestApplyInsets();
        return true;
    }
}
