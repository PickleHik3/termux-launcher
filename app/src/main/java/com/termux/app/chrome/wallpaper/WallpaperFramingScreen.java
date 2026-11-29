package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.notice.TerminalDress;
import com.termux.app.page.PageKind;
import com.termux.app.statusbar.StatusBarLensView;

/**
 * The framing step's screen: the {@link WallpaperFramingView} over a bar holding Cancel, a glyph
 * that shows the home view full size (and back), and Apply. Dressed in the launcher's own fill,
 * text and Home accent ({@link TerminalDress}), so light, dark, black, Material You and the
 * launcher's scheme all arrive through the dress. The labels are single-line and share the bar's
 * width with the glyph, so a large font scale ellipsizes them rather than overlapping.
 */
public final class WallpaperFramingScreen {

    private static final int BAR_PADDING_DP = 8;
    private static final int TARGET_DP = 48;

    @NonNull public final LinearLayout root;
    @NonNull public final WallpaperFramingView framing;
    @NonNull public final TextView cancel;
    @NonNull public final ImageButton preview;
    @NonNull public final TextView apply;

    public WallpaperFramingScreen(@NonNull Context context) {
        TerminalDress dress = TerminalDress.stored(context);
        int fill = ColorUtils.setAlphaComponent(dress.fillColor, 255);
        int accent = StatusBarLensView.accentFor(context, PageKind.HOME);
        float density = context.getResources().getDisplayMetrics().density;
        int target = Math.round(TARGET_DP * density);
        int pad = Math.round(BAR_PADDING_DP * density);

        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(fill);
        root.setFitsSystemWindows(true);

        framing = new WallpaperFramingView(context);
        framing.setId(R.id.wallpaper_framing_view);
        framing.setContentDescription(context.getString(R.string.wallpaper_framing_picture));
        root.addView(framing, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(pad, pad, pad, pad);
        root.addView(bar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        cancel = label(context, R.string.wallpaper_framing_cancel, dress.textColor, target);
        cancel.setId(R.id.wallpaper_framing_cancel);
        cancel.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        bar.addView(cancel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        preview = new ImageButton(context);
        preview.setId(R.id.wallpaper_framing_preview);
        preview.setBackground(selectable(context));
        preview.setImageTintList(ColorStateList.valueOf(dress.textColor));
        preview.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        bar.addView(preview, new LinearLayout.LayoutParams(target, target));

        apply = label(context, R.string.action_apply, accent, target);
        apply.setId(R.id.wallpaper_framing_apply);
        apply.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        bar.addView(apply, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        showPreview(context, false);
    }

    /** The glyph and its description follow whether the home view is shown full size. */
    public void showPreview(@NonNull Context context, boolean previewing) {
        framing.setPreview(previewing);
        preview.setImageResource(previewing ? R.drawable.ic_ms_fit_screen : R.drawable.ic_ms_fullscreen);
        preview.setContentDescription(context.getString(previewing
            ? R.string.wallpaper_framing_back_to_framing : R.string.wallpaper_framing_see_home));
    }

    /** Whether the picture is ready to frame: until it is, only Cancel answers. */
    public void setReady(boolean ready) {
        apply.setEnabled(ready);
        preview.setEnabled(ready);
        apply.setAlpha(ready ? 1f : 0.38f);
        preview.setAlpha(ready ? 1f : 0.38f);
    }

    @NonNull
    private static TextView label(@NonNull Context context, int text, int color, int minHeight) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        view.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        // One line without horizontal scrolling, so an end-aligned label is not scrolled away.
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setMinHeight(minHeight);
        view.setMinWidth(0);
        int side = Math.round(12 * context.getResources().getDisplayMetrics().density);
        view.setPadding(side, 0, side, 0);
        view.setBackground(selectable(context));
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    @androidx.annotation.Nullable
    private static android.graphics.drawable.Drawable selectable(@NonNull Context context) {
        TypedArray a = context.obtainStyledAttributes(new int[] {android.R.attr.selectableItemBackground});
        try {
            return a.getDrawable(0);
        } finally {
            a.recycle();
        }
    }

    /** The bar under the picture, for tests. */
    @NonNull
    View bar() {
        return (View) cancel.getParent();
    }
}
