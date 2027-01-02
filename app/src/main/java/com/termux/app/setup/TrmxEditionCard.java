package com.termux.app.setup;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.termux.BuildConfig;
import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.chrome.ShapeTokens;
import com.termux.app.notice.AppNotice;
import com.termux.app.page.UseAs;
import com.termux.app.settings.WhatsNewNotes;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The one card that introduces the Trmx edition to someone on the Nix or the VAJ edition, which both
 * end with version 2.0: what it is, why now, Dismiss, Try Trmx (the guide for moving over). In the
 * style of the other one-time cards ({@link ExtraKeysMovedCard}); either button settles it, so it
 * shows once. Every other edition ignores it, and it goes with the two editions it is for.
 */
public final class TrmxEditionCard {

    /** The shown-once flag: 1 once the card was dismissed or its action taken. */
    @VisibleForTesting
    static final String KEY_SETTLED = "trmx_edition_card_settled";

    private TrmxEditionCard() {}

    /** Whether the card waits to be shown in the app that ships under {@code packageName}. */
    public static boolean isDue(@NonNull String packageName, @Nullable TermuxAppSharedPreferences prefs) {
        SharedPreferences store = prefs == null ? null : prefs.getSharedPreferences();
        return store != null && AppEdition.of(packageName).retires() && store.getInt(KEY_SETTLED, 0) == 0;
    }

    /**
     * Whether the card may come over the page in front. On a Home page it waits for a card that goes
     * before it ({@code earlierCardDue}). Off one it waits for Home, as the other cards do, but not
     * for someone who opens the app on the terminal: they may never go to a Home page, where the
     * earlier card would then wait for good too.
     */
    public static boolean mayStandOver(@NonNull UseAs useAs, boolean homePageInFront, boolean earlierCardDue) {
        return homePageInFront ? !earlierCardDue : useAs != UseAs.HOME;
    }

    /**
     * The guide for moving over, as it was when this version was released: a tag stays where it is
     * for as long as someone keeps an app that gets no more updates.
     */
    @VisibleForTesting
    @NonNull
    static String guideUrl(@NonNull String versionName, @NonNull String packageName) {
        return "https://github.com/PickleHik3/termux-launcher/blob/" + WhatsNewNotes.tag(versionName, packageName)
            + "/docs/en/Moving_To_Trmx.md";
    }

    private static void settle(@Nullable TermuxAppSharedPreferences prefs) {
        SharedPreferences store = prefs == null ? null : prefs.getSharedPreferences();
        if (store != null) store.edit().putInt(KEY_SETTLED, 1).apply();
    }

    /**
     * Shows the card over the launcher when it is due and not already up; the caller has checked
     * what is in front. {@code onSettled} runs once either button took it away.
     *
     * @return whether the card is up
     */
    public static boolean showIfDue(@NonNull Activity activity, @Nullable TermuxAppSharedPreferences prefs,
                                    @NonNull Runnable onSettled) {
        String packageName = activity.getPackageName();
        if (!isDue(packageName, prefs)) return false;
        ViewGroup content = com.termux.app.window.WindowLayers.host(activity, com.termux.app.window.WindowLayer.NOTICES);
        if (content == null) return false;
        if (content.findViewWithTag(TrmxEditionCard.class) != null) return true;
        boolean nix = AppEdition.of(packageName) == AppEdition.NIX;

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setTag(TrmxEditionCard.class);
        scrim.setBackgroundColor(Color.argb(96, 0, 0, 0));
        scrim.setClickable(true);

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        GradientDrawable background = new GradientDrawable();
        background.setColor(ColorUtils.setAlphaComponent(SetupUi.surface(scrim), 255));
        float radius = SetupUi.dp(activity, 26f);
        background.setCornerRadii(new float[] {radius, radius, radius, radius, 0f, 0f, 0f, 0f});
        sheet.setBackground(background);
        sheet.setElevation(ShapeTokens.elevationPx(activity, 3));

        // The words scroll and the buttons stay: large text on a phone turned on its side.
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(words(activity, sheet,
            nix ? R.string.trmx_edition_card_line_nix : R.string.trmx_edition_card_line_vaj,
            nix ? R.string.trmx_edition_card_retires_nix : R.string.trmx_edition_card_retires_vaj));
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
        MaterialButton dismiss = new MaterialButton(activity, null,
            androidx.appcompat.R.attr.borderlessButtonStyle);
        dismiss.setText(R.string.trmx_edition_card_dismiss);
        dismiss.setAllCaps(false);
        footer.addView(dismiss, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        MaterialButton open = new MaterialButton(activity);
        open.setText(R.string.trmx_edition_card_open);
        open.setAllCaps(false);
        LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        openParams.leftMargin = SetupUi.dp(activity, 8);
        footer.addView(open, openParams);
        sheet.addView(footer, SetupUi.matchWrap(SetupUi.dp(activity, 8)));

        FrameLayout.LayoutParams sheetParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        scrim.addView(sheet, sheetParams);

        dismiss.setOnClickListener(v -> {
            settle(prefs);
            content.removeView(scrim);
            onSettled.run();
        });
        open.setOnClickListener(v -> {
            settle(prefs);
            content.removeView(scrim);
            openGuide(activity, guideUrl(BuildConfig.VERSION_NAME, packageName));
            onSettled.run();
        });
        SetupUi.showSheet(content, scrim, sheet, SetupUi.dp(activity, 20), SetupUi.dp(activity, 16));
        return true;
    }

    /** The Trmx edition's icon beside the title, then what it is and why now. */
    @NonNull
    private static View words(@NonNull Context context, @NonNull View themed, int line, int retires) {
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        LinearLayout heading = new LinearLayout(context);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_trmx_edition);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SetupUi.dp(context, 48);
        heading.addView(icon, new LinearLayout.LayoutParams(size, size));
        TextView title = SetupUi.text(context, 22f, true, SetupUi.onSurface(themed));
        title.setText(R.string.trmx_edition_card_title);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = SetupUi.dp(context, 14);
        heading.addView(title, titleParams);
        words.addView(heading, SetupUi.matchWrap(0));
        for (int text : new int[] {line, retires}) {
            TextView view = SetupUi.text(context, 14f, false, SetupUi.onSurfaceVariant(themed));
            view.setText(text);
            words.addView(view, SetupUi.matchWrap(SetupUi.dp(context, text == line ? 12 : 8)));
        }
        return words;
    }

    private static void openGuide(@NonNull Context context, @NonNull String url) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            // No browser: the address, to type elsewhere.
            AppNotice.show(context, url, true);
        }
    }
}
