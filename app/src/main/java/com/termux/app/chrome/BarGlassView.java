package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.window.WindowLayer;

/**
 * A bar's glass: the status strip, the window bar's main card and its second card. It draws the
 * stored pre-blurred wallpaper frame (the frost, {@link WallpaperFrostPainter}) at its own bounds
 * first, then its background, which is the bar's tint and rim laid over the frost. It used to
 * stand beside an ImageView that drew the frost; now one view is both, and registers one entry
 * with the window's glass service ({@link SlabAim}), whose frame hook redraws it when its place or
 * the wallpaper's pan moved.
 *
 * <p>The frost draws only while this view draws, so hiding the view hides it, and its alpha
 * fades both.</p>
 */
public class BarGlassView extends View {

    @Nullable private Drawable mFrost;
    @Nullable private ColorFilter mFrostFilter;
    private boolean mFrostShown;
    /** Made on each attach, once the id that names the entry is set. */
    @Nullable private SlabAim mAim;
    @Nullable private WallpaperParallax mParallax;
    /** Prototype #283: the ground of the page beneath, drawn over the frost ({@link GlassGround}). */
    @Nullable private GroundUnderGlass mGround;
    /** Whether the ground lays no Workspace tint, as base chrome ({@link #setGroundAsChrome}). */
    private boolean mGroundAsChrome;

    public BarGlassView(@NonNull Context context) {
        this(context, null);
    }

    public BarGlassView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /** The id's resource entry name, or a name of the view's own when it has none. */
    @NonNull
    private String elementName() {
        int id = getId();
        if (id != View.NO_ID) {
            try {
                return getContext().getResources().getResourceEntryName(id);
            } catch (android.content.res.Resources.NotFoundException ignored) {
                // Fall through to the identity name.
            }
        }
        return "bar@" + Integer.toHexString(System.identityHashCode(this));
    }

    /**
     * Whether this glass is base chrome in the Floating style, a hole in the Workspaces' tint as
     * the windows are ({@link WorkspaceGround#chromeAlpha}); false shows it whole (Docked's joined
     * frame, the strip over a sheet in the Dock's material).
     */
    public void setGroundAsChrome(boolean chrome) {
        if (chrome == mGroundAsChrome) return;
        mGroundAsChrome = chrome;
        if (mGround != null) mGround.setChrome(chrome);
    }

    /**
     * Whether this glass lays no Workspace tint now: it is chrome and its frost, over which it
     * draws the ground, is up. Without the frost the bar stands over the ground strip, a hole there
     * only once its card is told ({@code GroundStripView#setChromeCard}). What the bar's ink reads
     * ({@code Surfaces.barIsChromeHole}).
     */
    public boolean laysChromeGround() {
        return GlassGround.ON && mGroundAsChrome && mFrostShown && mFrost != null;
    }

    /** The wallpaper pan the frost follows; null for none. */
    public void setParallax(@Nullable WallpaperParallax parallax) {
        mParallax = parallax;
        if (mAim != null) mAim.setParallax(parallax);
    }

    /** Sets the frost drawable, or null for none. */
    public void setFrost(@Nullable Drawable frost) {
        if (frost == mFrost) return;
        if (mFrost != null) mFrost.setCallback(null);
        mFrost = frost;
        if (frost != null) {
            frost.setCallback(this);
            frost.setColorFilter(mFrostFilter);
        }
        invalidate();
    }

    @Nullable
    public Drawable getFrost() {
        return mFrost;
    }

    /** {@link #setFrostBlurDp}, kept for a ground made at the next attach. */
    private int mFrostBlurDp;

    /**
     * The frost's Blur: the ground over it draws a bare window's glass in its place only when that
     * is no less blurred ({@link GroundUnderGlass#setOwnBlurDp}).
     */
    public void setFrostBlurDp(int blurDp) {
        mFrostBlurDp = blurDp;
        if (mGround != null) mGround.setOwnBlurDp(blurDp);
    }

    /** The filter the frost is drawn through, restated on the drawable now and on a new frost. */
    public void setFrostColorFilter(@Nullable ColorFilter filter) {
        if (filter == mFrostFilter) return;
        mFrostFilter = filter;
        if (mFrost != null) mFrost.setColorFilter(filter);
        invalidate();
    }

    /** Whether the frost draws; a frost that is set but not shown is kept, not drawn. */
    public void setFrostShown(boolean shown) {
        if (shown == mFrostShown) return;
        mFrostShown = shown;
        invalidate();
    }

    public boolean frostShown() {
        return mFrostShown;
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == mFrost || super.verifyDrawable(who);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Drawable frost = mFrost;
        if (mFrostShown && frost != null) {
            frost.setBounds(0, 0, getWidth(), getHeight());
            frost.draw(canvas);
            // Prototype #283: the page's ground over the frost and under the tint, as the ink's
            // chain composites it (frost, dim, base layer).
            GroundUnderGlass ground = mGround;
            if (ground != null) {
                ground.setBounds(0, 0, getWidth(), getHeight());
                ground.draw(canvas);
            }
        }
        super.draw(canvas);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAim = new SlabAim(this, elementName(), WindowLayer.CHROME, GlassEntry.PRIORITY_DOCK);
        mAim.setParallax(mParallax);
        mAim.attach();
        if (GlassGround.ON) {
            if (mGround == null) mGround = new GroundUnderGlass(this, elementName());
            mGround.setChrome(mGroundAsChrome);
            mGround.setOwnBlurDp(mFrostBlurDp);
            mGround.attach();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mAim != null) mAim.detach();
        if (mGround != null) mGround.detach();
        super.onDetachedFromWindow();
    }
}
