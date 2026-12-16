package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;

import java.util.ArrayList;
import java.util.List;

/**
 * A dock folder's tile on Trmx's App deck: its first apps fanned out, the cascade of the 2026-12-16
 * spec ({@code project-docs/active/dock-folders-workspace-view-2026-12-16.md}). No plate and no
 * name: the first app stands at the back, smaller and a little faded, up and to the left; the
 * second a little smaller, to the right; the third in front, lowest. A folder of two fans the back
 * and the front. The deck draws it where it would draw an app's icon ({@link DeckDrawer}), at the
 * icon's size, and the whole fan fits inside that square.
 */
public final class DeckFolderTile extends Drawable {

    /** How many apps the tile fans. */
    public static final int PREVIEW = 3;

    // The fan in the design's units (cascade_wireframe.html): a 23-unit icon; each slot's centre
    // offset from it, its scale and its alpha. Slot 0 is the back, slot 2 the front.
    static final float ICON = 23f;
    static final float[] DX = {-6f, 5f, 0f};
    static final float[] DY = {-4f, -1f, 4f};
    static final float[] SCALE = {0.8f, 0.9f, 1f};
    static final float[] ALPHA = {0.85f, 1f, 1f};
    /** The slots a fan of one, two and three apps uses, back to front. */
    private static final int[][] SLOTS = {{2}, {0, 2}, {0, 1, 2}};
    /** The shadow under each icon: its reach past the icon and its drop, as shares of the icon. */
    static final float SHADOW_REACH = 0.08f;
    static final float SHADOW_DROP = 0.05f;
    private static final int SHADOW = 0x66000000;

    @NonNull private final List<Drawable> mMinis;
    @NonNull private final Paint mShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Rect mMini = new Rect();
    /** The shader of each shadow, rebuilt only when the bounds change. */
    /** The shadows, built about the origin for one tile size: a move (a carry) keeps them. */
    @NonNull final Shader[] mShadows = new Shader[PREVIEW];
    /** The tile size the shadows were built for, px; 0 before any. */
    private int mShadowSize;
    private int mAlpha = 255;

    /** {@code icons}: the folder's apps' icons in order (only the first {@link #PREVIEW} show). */
    public DeckFolderTile(@NonNull List<Drawable> icons) {
        mMinis = new ArrayList<>(Math.min(PREVIEW, icons.size()));
        for (Drawable icon : icons) {
            if (mMinis.size() >= PREVIEW) break;
            if (icon == null) continue;
            Drawable.ConstantState state = icon.getConstantState();
            // An own instance: the tile sets its bounds, and Home may draw the same one.
            mMinis.add(state != null ? state.newDrawable().mutate() : icon);
        }
    }

    /**
     * Dock folder {@code folder}'s pin on the deck: its tile of the first apps the catalogue knows,
     * named by its title ({@code fallbackName} when it has none). Null when none of its apps is
     * known yet.
     */
    @Nullable
    public static ControlBarView.PinnedApp pin(@NonNull PinnedFolderItem folder,
                                               @NonNull LauncherAppDataProvider provider,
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
        return new ControlBarView.PinnedApp(new DeckFolderTile(icons), name, null, null, folder.id);
    }

    /** The slot app {@code index} of a fan of {@code count} stands in, 0 the back to 2 the front. */
    static int slot(int index, int count) {
        int[] slots = SLOTS[Math.max(1, Math.min(PREVIEW, count)) - 1];
        return slots[Math.max(0, Math.min(slots.length - 1, index))];
    }

    /**
     * Where app {@code index} of a fan of {@code count} stands in a tile {@code size} px square.
     * The full fan of three fits the square, so every fan has one scale; a fan of fewer apps is
     * centred on its own extent.
     */
    static void iconBounds(int index, int count, int size, @NonNull Rect out) {
        int fan = Math.max(1, Math.min(PREVIEW, count)) - 1;
        float scale = size / FULL_EXTENT;
        int s = slot(index, count);
        float cx = size / 2f + (DX[s] - FAN_CX[fan]) * scale;
        float cy = size / 2f + (DY[s] - FAN_CY[fan]) * scale;
        float half = ICON * SCALE[s] * scale / 2f;
        out.set(Math.round(cx - half), Math.round(cy - half), Math.round(cx + half), Math.round(cy + half));
    }

    /** Each fan's centre, by its size less one, and the full fan's larger side: design units. */
    private static final float[] FAN_CX = new float[PREVIEW];
    private static final float[] FAN_CY = new float[PREVIEW];
    private static final float FULL_EXTENT;

    static {
        float extent = 0f;
        for (int fan = 0; fan < PREVIEW; fan++) {
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int s : SLOTS[fan]) {
                float half = ICON * SCALE[s] / 2f;
                minX = Math.min(minX, DX[s] - half);
                maxX = Math.max(maxX, DX[s] + half);
                minY = Math.min(minY, DY[s] - half);
                maxY = Math.max(maxY, DY[s] + half);
            }
            FAN_CX[fan] = (minX + maxX) / 2f;
            FAN_CY[fan] = (minY + maxY) / 2f;
            extent = Math.max(maxX - minX, maxY - minY);
        }
        FULL_EXTENT = extent;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        int size = Math.min(b.width(), b.height());
        if (size <= 0) return;
        if (size != mShadowSize) {
            java.util.Arrays.fill(mShadows, null);
            mShadowSize = size;
        }
        int count = mMinis.size();
        int left = Math.round(b.exactCenterX() - size / 2f);
        int top = Math.round(b.exactCenterY() - size / 2f);
        for (int i = 0; i < count; i++) {
            iconBounds(i, count, size, mMini);
            mMini.offset(left, top);
            int alpha = Math.round(mAlpha * ALPHA[slot(i, count)]);
            drawShadow(canvas, i, alpha);
            Drawable mini = mMinis.get(i);
            mini.setBounds(mMini);
            mini.setAlpha(alpha);
            mini.draw(canvas);
        }
    }

    /** The soft shadow under icon {@code i}, standing at {@link #mMini}: it parts the fanned icons. */
    private void drawShadow(@NonNull Canvas canvas, int i, int alpha) {
        float r = mMini.width() / 2f * (1f + SHADOW_REACH);
        float cx = mMini.exactCenterX();
        float cy = mMini.exactCenterY() + mMini.height() * SHADOW_DROP;
        if (r <= 0f) return;
        if (mShadows[i] == null) {
            mShadows[i] = new RadialGradient(0f, 0f, r, new int[]{SHADOW, SHADOW, 0},
                new float[]{0f, 0.8f, 1f}, Shader.TileMode.CLAMP);
        }
        mShadow.setShader(mShadows[i]);
        mShadow.setAlpha(alpha);
        int saved = canvas.save();
        canvas.translate(cx, cy);
        canvas.drawCircle(0f, 0f, r, mShadow);
        canvas.restoreToCount(saved);
    }

    /** How many apps the tile fans. */
    int shown() {
        return mMinis.size();
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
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
        return new TileState(mMinis);
    }

    /** Builds a tile of its own from the same icons. */
    private static final class TileState extends ConstantState {
        @NonNull private final List<Drawable> mIcons;

        TileState(@NonNull List<Drawable> icons) {
            mIcons = new ArrayList<>(icons);
        }

        @NonNull
        @Override
        public Drawable newDrawable() {
            return new DeckFolderTile(mIcons);
        }

        @Override
        public int getChangingConfigurations() {
            return 0;
        }
    }
}
