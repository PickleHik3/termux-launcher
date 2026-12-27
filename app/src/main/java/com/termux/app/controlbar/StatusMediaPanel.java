package com.termux.app.controlbar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.lang.ref.WeakReference;

/**
 * The status popover's Media tab: the album art (or the playing app's icon) beside the title and
 * artist, the live bars ({@link MediaBarsView}), the seek bar ({@link MediaSeekView}) and previous,
 * play or pause, and next as glyphs. Inked from the popover's surface spec. It keeps at most one
 * copy of the art, scaled to the tile's own pixels (never the feed's bitmap), and lets go of it when
 * it leaves the pane.
 */
final class StatusMediaPanel extends LinearLayout {

    static final float ART_DP = 64f;
    private static final float TEXT_GAP_DP = 12f;
    private static final float TITLE_SP = 15f;
    private static final float ARTIST_SP = 13f;
    /** The least the bars stand; they take the height the card's other pages leave over. */
    static final float BARS_DP = 32f;
    private static final float SEEK_DP = 28f;
    /** Touch room for each transport glyph: at least the 44 dp a finger needs. */
    private static final float TARGET_DP = 48f;
    private static final float GLYPH_DP = 24f;
    private static final float PLAY_GLYPH_DP = 32f;
    private static final float TRANSPORT_GAP_DP = 16f;
    /** How strong the tile under an icon is against the ink. */
    private static final int TILE_ALPHA = 18;
    /** The play glyph while the player is waiting on its stream. */
    private static final float WAITING_ALPHA = 0.5f;

    @NonNull private final ArtView mArt;
    @NonNull private final TextView mTitle;
    @NonNull private final TextView mArtist;
    @NonNull private final MediaBarsView mBars;
    @NonNull private final MediaSeekView mSeek;
    @NonNull private final ImageView mPlay;
    private final float mDensity;
    @Nullable private TopPaneMediaState mState;
    /** The play glyph shown now: null before the first bind. */
    @Nullable private Boolean mShownPlaying;
    private boolean mLive;

    /**
     * @param artRadiusPx the art's corner, concentric with the popover's
     */
    StatusMediaPanel(@NonNull Context context, @NonNull PhysicalSurface.Spec spec, int dim, float artRadiusPx) {
        super(context);
        setOrientation(VERTICAL);
        mDensity = context.getResources().getDisplayMetrics().density;
        int ink = spec.ink;

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        mArt = new ArtView(context, ColorUtils.setAlphaComponent(ink, TILE_ALPHA), artRadiusPx, px(ART_DP));
        head.addView(mArt, new LayoutParams(px(ART_DP), px(ART_DP)));
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        mTitle = line(context, TITLE_SP, ink);
        mTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mArtist = line(context, ARTIST_SP, dim);
        words.addView(mTitle);
        LayoutParams artist = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        artist.topMargin = px(2f);
        words.addView(mArtist, artist);
        LayoutParams wordsParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wordsParams.setMarginStart(px(TEXT_GAP_DP));
        head.addView(words, wordsParams);
        // The art and the words open the player, as the old media strip did.
        mArt.setOnClickListener(v -> openPlayer());
        words.setOnClickListener(v -> openPlayer());
        addView(head, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        mBars = new MediaBarsView(context, ink);
        mBars.setMinimumHeight(px(BARS_DP));
        LayoutParams bars = spaced(0, 14f);
        bars.weight = 1f;
        addView(mBars, bars);
        mSeek = new MediaSeekView(context, ink, dim);
        addView(mSeek, spaced(px(SEEK_DP), 10f));

        LinearLayout transport = new LinearLayout(context);
        transport.setOrientation(HORIZONTAL);
        transport.setGravity(Gravity.CENTER);
        int pressed = spec.pressed;
        transport.addView(glyph(context, R.drawable.ic_rl_skip_previous, R.string.launcher_media_previous,
            GLYPH_DP, ink, pressed, v -> TopPaneFeed.skipPrevious()), target(false));
        mPlay = glyph(context, R.drawable.ic_rl_play, R.string.launcher_media_play, PLAY_GLYPH_DP, ink,
            pressed, v -> togglePlay());
        transport.addView(mPlay, target(true));
        transport.addView(glyph(context, R.drawable.ic_rl_skip_next, R.string.launcher_media_next,
            GLYPH_DP, ink, pressed, v -> TopPaneFeed.skipNext()), target(true));
        addView(transport, spaced(ViewGroup.LayoutParams.WRAP_CONTENT, 4f));
    }

    @NonNull
    private TextView line(@NonNull Context context, float sp, int color) {
        TextView text = new TextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        text.setTextColor(color);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        return text;
    }

    @NonNull
    private ImageView glyph(@NonNull Context context, @DrawableRes int icon, @StringRes int name, float glyphDp,
                            int ink, int pressed, @NonNull OnClickListener onClick) {
        ImageView view = new ImageView(context);
        view.setImageDrawable(AppCompatResources.getDrawable(context, icon));
        view.setImageTintList(ColorStateList.valueOf(ink));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int inset = Math.max(0, (px(TARGET_DP) - px(glyphDp)) / 2);
        view.setPadding(inset, inset, inset, inset);
        view.setContentDescription(context.getString(name));
        // A borderless press: the glyph stands alone, with no button around it.
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(pressed), null, null));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(onClick);
        return view;
    }

    @NonNull
    private LayoutParams target(boolean gap) {
        LayoutParams params = new LayoutParams(px(TARGET_DP), px(TARGET_DP));
        if (gap) params.setMarginStart(px(TRANSPORT_GAP_DP));
        return params;
    }

    @NonNull
    private LayoutParams spaced(int height, float topDp) {
        LayoutParams params = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
        params.topMargin = px(topDp);
        return params;
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    /** Opens the app that is playing; nothing happens when it has no launch intent. */
    @VisibleForTesting
    void openPlayer() {
        TopPaneMediaState state = mState;
        if (state == null) return;
        try {
            android.content.Intent launch = getContext().getPackageManager()
                .getLaunchIntentForPackage(state.packageName);
            if (launch == null) return;
            launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(launch);
        } catch (RuntimeException ignored) {
            // A player that cannot be opened is not worth a crash on the home screen.
        }
    }

    private void togglePlay() {
        TopPaneMediaState state = mState;
        if (state == null) return;
        boolean play = !state.playing;
        TopPaneFeed.togglePlayPause(play);
        TopPaneFeed.applyOptimisticPlayState(play);
    }

    /** Shows {@code state}; {@code icon} is the playing app's, drawn when there is no art. */
    void bind(@NonNull TopPaneMediaState state, @Nullable Drawable icon) {
        // Only the art tile holds the bitmap; the state kept for the play toggle does not.
        mState = state.withoutArt();
        mArt.set(state.art, icon);
        setText(mTitle, state.title.isEmpty() ? state.appLabel : state.title);
        setText(mArtist, state.artist.isEmpty() ? (state.title.isEmpty() ? "" : state.appLabel) : state.artist);
        mSeek.setPlayback(state);
        // Buffering is playing but waiting: the pause glyph, dimmed, while the position holds still.
        mPlay.setAlpha(state.waiting ? WAITING_ALPHA : 1f);
        if (mShownPlaying == null || mShownPlaying != state.playing) {
            mShownPlaying = state.playing;
            mPlay.setImageDrawable(AppCompatResources.getDrawable(getContext(),
                state.playing ? R.drawable.ic_rl_pause : R.drawable.ic_rl_play));
            mPlay.setContentDescription(getContext().getString(
                state.playing ? R.string.launcher_media_pause : R.string.launcher_media_play));
        }
    }

    /**
     * Whether the panel is live: shown on its tab in an open popover while something plays. The bars
     * capture and the times move on only then.
     */
    void setLive(boolean live) {
        if (live && !mLive) {
            boolean lazy = lazyMode(getContext());
            mSeek.setLazy(lazy);
            mBars.setLazy(lazy);
        }
        mLive = live;
        mBars.setLive(live);
        mSeek.setTicking(live);
    }

    /** Lazy mode, read each time the panel goes live; off when the store cannot be read. */
    static boolean lazyMode(@NonNull Context context) {
        try {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
            return prefs != null && prefs.isLazyModeEnabled();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Lets go of what was bound: the art, the playback the seek bar holds, and the live feeds. */
    void clear() {
        mState = null;
        mShownPlaying = null;
        mArt.set(null, null);
        mSeek.clear();
        setLive(false);
    }

    /** Whether the panel or its seek bar still holds a playback state. */
    @VisibleForTesting
    boolean holdsPlayback() {
        return mState != null || mSeek.holdsPlayback();
    }

    /** Whether the art tile still holds a bitmap or its shader. */
    @VisibleForTesting
    boolean holdsArt() {
        return mArt.mBitmap != null || mArt.mShader != null;
    }

    @VisibleForTesting
    int heldArtWidth() {
        return mArt.mBitmap == null ? 0 : mArt.mBitmap.getWidth();
    }

    @VisibleForTesting
    int heldArtHeight() {
        return mArt.mBitmap == null ? 0 : mArt.mBitmap.getHeight();
    }

    @VisibleForTesting
    int heldArtBytes() {
        return mArt.mBitmap == null ? 0 : mArt.mBitmap.getAllocationByteCount();
    }

    @VisibleForTesting
    @Nullable
    Shader artPaintShader() {
        return mArt.mPaint.getShader();
    }

    private static void setText(@NonNull TextView view, @NonNull String text) {
        if (!TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // The popover is kept between openings: it lets go of the art until it is bound again.
        clear();
    }

    /** The art tile: the bitmap centre-cropped into the concentric corner, else the app's icon on a tile. */
    private static final class ArtView extends View {

        /** How far an icon stands in from the tile's edge, as a share of its side. */
        private static final float ICON_INSET = 0.18f;

        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint mTile = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix mMatrix = new Matrix();
        private final RectF mRect = new RectF();
        private final float mRadius;
        private final int mSidePx;
        /** The one copy kept, tile-sized; never the feed's bitmap. */
        @Nullable private Bitmap mBitmap;
        /** The feed's bitmap this copy was made from, held weakly so it is never kept alive. */
        @Nullable private WeakReference<Bitmap> mSource;
        @Nullable private BitmapShader mShader;
        @Nullable private Drawable mIcon;

        ArtView(@NonNull Context context, int tile, float radiusPx, int sidePx) {
            super(context);
            mSidePx = Math.max(1, sidePx);
            mTile.setColor(tile);
            mRadius = radiusPx;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(@Nullable Bitmap bitmap, @Nullable Drawable icon) {
            Bitmap source = bitmap != null && !bitmap.isRecycled() && bitmap.getWidth() > 0
                && bitmap.getHeight() > 0 ? bitmap : null;
            Bitmap was = mSource == null ? null : mSource.get();
            if (source == null ? mBitmap == null : (source == was && mBitmap != null)) {
                if (icon != mIcon) {
                    mIcon = icon;
                    invalidate();
                }
                return;
            }
            // The paint lets go of the old shader and copy, so nothing pins old art.
            mPaint.setShader(null);
            Bitmap old = mBitmap;
            mBitmap = source == null ? null : tileCopy(source);
            mSource = mBitmap == null ? null : new WeakReference<>(source);
            mShader = mBitmap == null ? null
                : new BitmapShader(mBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (old != null && old != mBitmap) old.recycle();
            fit();
            mIcon = icon;
            invalidate();
        }

        /**
         * The art centre-cropped into one square of the tile's own pixels, drawn straight from the
         * source so no intermediate larger than the tile is made; null when it cannot be drawn.
         */
        @Nullable
        private Bitmap tileCopy(@NonNull Bitmap source) {
            try {
                Bitmap copy = Bitmap.createBitmap(mSidePx, mSidePx, Bitmap.Config.ARGB_8888);
                float scale = mSidePx / (float) Math.min(source.getWidth(), source.getHeight());
                Matrix matrix = new Matrix();
                matrix.setScale(scale, scale);
                matrix.postTranslate((mSidePx - source.getWidth() * scale) / 2f,
                    (mSidePx - source.getHeight() * scale) / 2f);
                new Canvas(copy).drawBitmap(source, matrix, mPaint);
                return copy;
            } catch (Throwable ignored) {
                return null;
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            fit();
        }

        /** Centre-crops the bitmap into the tile through the shader's matrix. */
        private void fit() {
            Bitmap bitmap = mBitmap;
            BitmapShader shader = mShader;
            if (bitmap == null || shader == null || getWidth() <= 0 || getHeight() <= 0) return;
            float side = Math.min(getWidth(), getHeight());
            float scale = side / Math.min(bitmap.getWidth(), bitmap.getHeight());
            mMatrix.setScale(scale, scale);
            mMatrix.postTranslate((getWidth() - bitmap.getWidth() * scale) / 2f,
                (getHeight() - bitmap.getHeight() * scale) / 2f);
            shader.setLocalMatrix(mMatrix);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            mRect.set(0f, 0f, getWidth(), getHeight());
            Bitmap bitmap = mBitmap;
            if (mShader != null && bitmap != null && !bitmap.isRecycled()) {
                mPaint.setShader(mShader);
                canvas.drawRoundRect(mRect, mRadius, mRadius, mPaint);
                // Held only for the draw: the paint never keeps the art between frames.
                mPaint.setShader(null);
                return;
            }
            canvas.drawRoundRect(mRect, mRadius, mRadius, mTile);
            Drawable icon = mIcon;
            if (icon == null) return;
            int inset = Math.round(Math.min(getWidth(), getHeight()) * ICON_INSET);
            icon.setBounds(inset, inset, getWidth() - inset, getHeight() - inset);
            icon.draw(canvas);
        }
    }
}
