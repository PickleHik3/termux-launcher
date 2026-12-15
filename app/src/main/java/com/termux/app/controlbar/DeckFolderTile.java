package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;

import java.util.ArrayList;
import java.util.List;

/**
 * A dock folder's tile on Trmx's App deck: a round plate in the bar's ink with its first apps'
 * icons in a two-by-two grid, as v1's dock row and Home draw a folder. The deck draws it where it
 * would draw an app's icon ({@link DeckDrawer}), at the icon's size.
 */
public final class DeckFolderTile extends Drawable {

    /** How many apps the tile previews. */
    public static final int PREVIEW = 4;
    /** A preview icon's side, as a share of the tile's. */
    static final float MINI_SHARE = 0.34f;
    /** The gap between preview icons, as a share of the tile's side. */
    static final float GAP_SHARE = 0.06f;
    /** The plate's fill and rim, as alphas of the ink. */
    static final float FILL_INK = 0.16f;
    static final float RIM_INK = 0.28f;

    @NonNull private final List<Drawable> mMinis;
    @NonNull private final Paint mPlate = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mInk;
    @NonNull private final Rect mMini = new Rect();
    private int mAlpha = 255;

    /** {@code icons}: the folder's apps' icons in order (only the first {@link #PREVIEW} show). */
    public DeckFolderTile(@NonNull List<Drawable> icons, int ink) {
        mMinis = new ArrayList<>(Math.min(PREVIEW, icons.size()));
        for (Drawable icon : icons) {
            if (mMinis.size() >= PREVIEW) break;
            if (icon == null) continue;
            Drawable.ConstantState state = icon.getConstantState();
            // An own instance: the tile sets its bounds, and Home may draw the same one.
            mMinis.add(state != null ? state.newDrawable().mutate() : icon);
        }
        mInk = ink;
    }

    /**
     * Dock folder {@code folder}'s pin on the deck: its tile of the first apps the catalogue knows,
     * named by its title ({@code fallbackName} when it has none). Null when none of its apps is
     * known yet.
     */
    @Nullable
    public static ControlBarView.PinnedApp pin(@NonNull PinnedFolderItem folder,
                                               @NonNull LauncherAppDataProvider provider, int ink,
                                               @NonNull String fallbackName) {
        List<Drawable> icons = new ArrayList<>(PREVIEW);
        for (PinnedAppItem member : folder.apps) {
            if (icons.size() >= PREVIEW) break;
            if (member == null) continue;
            LauncherAppEntry entry = provider.findByRef(member.appRef);
            if (entry == null) continue;
            Drawable icon = provider.icons().artwork(entry);
            if (icon != null) icons.add(icon);
        }
        if (icons.isEmpty()) return null;
        String name = folder.title == null || folder.title.trim().isEmpty() ? fallbackName : folder.title;
        return new ControlBarView.PinnedApp(new DeckFolderTile(icons, ink), name, null, null, folder.id);
    }

    /**
     * Where preview icon {@code index} of {@code count} stands in a tile {@code size} px square:
     * a two-by-two grid centred in the tile, a short last row centred too.
     */
    static void miniBounds(int index, int count, int size, @NonNull Rect out) {
        int mini = Math.round(size * MINI_SHARE);
        int gap = Math.round(size * GAP_SHARE);
        int rows = count > 2 ? 2 : 1;
        int row = index / 2;
        int inRow = Math.min(2, count - row * 2);
        int rowWidth = inRow * mini + (inRow - 1) * gap;
        int blockHeight = rows * mini + (rows - 1) * gap;
        int left = (size - rowWidth) / 2 + (index % 2) * (mini + gap);
        int top = (size - blockHeight) / 2 + row * (mini + gap);
        out.set(left, top, left + mini, top + mini);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        int size = Math.min(b.width(), b.height());
        if (size <= 0) return;
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float r = size / 2f;
        mPlate.setStyle(Paint.Style.FILL);
        mPlate.setColor(ColorUtils.setAlphaComponent(mInk, Math.round(mAlpha * FILL_INK)));
        canvas.drawCircle(cx, cy, r, mPlate);
        float stroke = Math.max(1f, size / 48f);
        mPlate.setStyle(Paint.Style.STROKE);
        mPlate.setStrokeWidth(stroke);
        mPlate.setColor(ColorUtils.setAlphaComponent(mInk, Math.round(mAlpha * RIM_INK)));
        canvas.drawCircle(cx, cy, r - stroke / 2f, mPlate);
        int count = mMinis.size();
        int left = Math.round(cx - r);
        int top = Math.round(cy - r);
        for (int i = 0; i < count; i++) {
            miniBounds(i, count, size, mMini);
            mMini.offset(left, top);
            Drawable mini = mMinis.get(i);
            mini.setBounds(mMini);
            mini.setAlpha(mAlpha);
            mini.draw(canvas);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mPlate.setColorFilter(colorFilter);
        for (Drawable mini : mMinis) mini.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /**
     * A carry draws its own copy ({@code IconCarry.ownCopy}): it moves the bounds and takes the
     * callback of what it is handed, so a tile with no state of its own was lent whole and the
     * deck's slot drew nothing when shown again.
     */
    @NonNull
    @Override
    public ConstantState getConstantState() {
        return new TileState(mMinis, mInk);
    }

    /** Builds a tile of its own from the same previews and ink. */
    private static final class TileState extends ConstantState {
        @NonNull private final List<Drawable> mIcons;
        private final int mInk;

        TileState(@NonNull List<Drawable> icons, int ink) {
            mIcons = new ArrayList<>(icons);
            mInk = ink;
        }

        @NonNull
        @Override
        public Drawable newDrawable() {
            return new DeckFolderTile(mIcons, mInk);
        }

        @Override
        public int getChangingConfigurations() {
            return 0;
        }
    }
}
