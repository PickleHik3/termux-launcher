package com.termux.app.setup;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.wallpaper.SetupWallpaper;
import com.termux.app.chrome.wallpaper.TrmxWallpapers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The flow's wallpaper choice: the app's own pictures, a photo of the person's and the phone's
 * wallpaper, as one row of small pictures. A tap shows the picture on the screen at once; it is set
 * when the flow ends ({@link SetupWallpaper}).
 */
final class FlowWallpaper {

    /** The tile of what the launcher wore before: a photo, a video or a shader of the person's. */
    static final String OWN = "own";

    private static final int PICTURE_DP = 64;
    private static final int GLYPH_DP = 24;
    private static final int CORNER_DP = 10;
    /** Under this width, or in large text, six names do not fit side by side. */
    private static final int ONE_ROW_MIN_DP = 340;
    private static final float ONE_ROW_MAX_FONT_SCALE = 1.3f;

    private FlowWallpaper() {}

    /** The tile the draft stands on; null while what Home wears is still being read. */
    @Nullable
    static String shown(@NonNull FlowPicks picks, @Nullable SetupWallpaper.Now now) {
        if (picks.wallpaper != null) return picks.wallpaper;
        if (now == null) return null;
        return now.trmx != null ? now.trmx : now.own ? OWN : SetupWallpaper.PHONE;
    }

    /** The draft {@code tile} makes: null when it is what Home wears anyway, so nothing is set again. */
    @Nullable
    static String pick(@NonNull String tile, @Nullable SetupWallpaper.Now now) {
        return tile.equals(OWN) || tile.equals(shown(new FlowPicks(), now)) ? null : tile;
    }

    /** Whether the draft ends on the phone's own wallpaper, which Android may keep from the launcher. */
    static boolean isPhones(@NonNull FlowPicks picks) {
        return SetupWallpaper.PHONE.equals(shown(picks, SetupWallpaper.now()));
    }

    @NonNull
    static List<String> tiles(@Nullable SetupWallpaper.Now now) {
        List<String> tiles = new ArrayList<>(TrmxWallpapers.ids());
        tiles.add(OWN);
        // With the launcher's photo on the phone too there is no other picture behind this one.
        if (now == null || !now.onPhone) tiles.add(SetupWallpaper.PHONE);
        return tiles;
    }

    /** The draft's wallpaper by name, for a summary. */
    @NonNull
    static String value(@NonNull Context context, @NonNull FlowPicks picks) {
        String shown = shown(picks, SetupWallpaper.now());
        return shown == null ? "" : name(context, shown, true);
    }

    @NonNull
    private static String name(@NonNull Context context, @NonNull String tile, boolean hasOwn) {
        if (tile.equals(OWN))
            return context.getString(hasOwn ? R.string.flow_wallpaper_own : R.string.flow_wallpaper_photo);
        return context.getString(tile.equals(SetupWallpaper.PHONE) ? R.string.flow_wallpaper_phone
            : TrmxWallpapers.nameRes(tile));
    }

    /** Puts the row on {@code page}; {@code picked} runs after a tap changed the draft. */
    static void add(@NonNull Context context, @NonNull LinearLayout page, @NonNull SetupState state,
                    int topMargin, @Nullable Runnable picked) {
        SetupState.Actions actions = state.actions();
        if (actions == null) return;
        FlowPicks picks = state.picks();
        SetupWallpaper.Now now = SetupWallpaper.now();
        boolean hasOwn = now != null && now.own && now.trmx == null;
        List<String> tiles = tiles(now);
        Configuration screen = context.getResources().getConfiguration();
        int perRow = screen.screenWidthDp >= ONE_ROW_MIN_DP && screen.fontScale < ONE_ROW_MAX_FONT_SCALE
            ? tiles.size() : 3;
        Map<String, View> cells = new LinkedHashMap<>();
        LinearLayout row = null;
        for (String tile : tiles) {
            if (row == null || row.getChildCount() == perRow) {
                row = new LinearLayout(context);
                row.setBaselineAligned(false);
                com.termux.app.editmode.ChipFit.even(row, false);
                page.addView(row, SetupUi.matchWrap(cells.isEmpty() ? topMargin : SetupUi.dp(context, 6)));
            }
            View cell = cell(context, page, tile, name(context, tile, hasOwn),
                tile.equals(OWN) && hasOwn ? now.thumbnail : null);
            cell.setOnClickListener(view -> {
                boolean again = tile.equals(shown(picks, SetupWallpaper.now()));
                // Your own: the first tap goes back to it, the next one changes it.
                if (tile.equals(OWN) && (!hasOwn || again)) {
                    actions.pickWallpaper();
                    return;
                }
                if (again) return;
                picks.wallpaper = pick(tile, SetupWallpaper.now());
                for (Map.Entry<String, View> entry : cells.entrySet())
                    dress(entry.getValue(), entry.getKey().equals(tile));
                actions.wearWallpaper();
                if (picked != null) picked.run();
            });
            dress(cell, tile.equals(shown(picks, now)));
            cells.put(tile, cell);
            // As tall as the row: a name that shrank to fit does not make its tile a shorter one.
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (row.getChildCount() > 0) params.setMarginStart(SetupUi.dp(context, 6));
            row.addView(cell, params);
        }
        // Five in rows of three: the last row's tiles keep the others' width.
        while (row != null && row.getChildCount() < perRow) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 1, 1f);
            params.setMarginStart(SetupUi.dp(context, 6));
            row.addView(new View(context), params);
        }
    }

    private static void dress(@NonNull View cell, boolean chosen) {
        SetupUi.dressChoice(cell, chosen);
        SetupUi.asRadio(cell, chosen);
    }

    @NonNull
    private static View cell(@NonNull Context context, @NonNull View page, @NonNull String tile,
                             @NonNull String name, @Nullable Bitmap own) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        int pad = SetupUi.dp(context, 4);
        cell.setPadding(pad, pad, pad, pad);
        cell.setFocusable(true);
        ImageView picture = new ImageView(context);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Bitmap thumbnail = own != null ? own
            : TrmxWallpapers.ids().contains(tile) ? TrmxWallpapers.thumbnail(context, tile) : null;
        if (thumbnail != null) {
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImageBitmap(thumbnail);
        } else {
            glyph(picture, tile.equals(OWN) ? R.drawable.ic_symbol_photo
                : R.drawable.ic_symbol_phone_portrait, page);
        }
        picture.setClipToOutline(true);
        picture.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), SetupUi.dp(context, CORNER_DP));
            }
        });
        cell.addView(picture, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            SetupUi.dp(context, PICTURE_DP)));
        TextView label = SetupUi.text(context, 12f, false, SetupUi.onSurface(page));
        label.setText(name);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        com.termux.app.editmode.ChipFit.apply(label, 8, 12);
        cell.addView(label, SetupUi.matchWrap(SetupUi.dp(context, 3)));
        return cell;
    }

    private static void glyph(@NonNull ImageView picture, @DrawableRes int glyph, @NonNull View page) {
        int inset = (SetupUi.dp(picture.getContext(), PICTURE_DP) - SetupUi.dp(picture.getContext(), GLYPH_DP)) / 2;
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picture.setPadding(0, inset, 0, inset);
        picture.setBackgroundColor(FlowRows.tonal(page));
        picture.setColorFilter(SetupUi.onSurfaceVariant(page));
        picture.setImageResource(glyph);
    }
}
