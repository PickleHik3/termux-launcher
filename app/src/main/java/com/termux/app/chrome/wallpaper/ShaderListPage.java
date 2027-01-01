package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.chrome.scene.SceneThumbView;
import com.termux.app.chrome.scene.ShaderExamples;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.ShippedShaders;
import com.termux.app.chrome.scene.WallpaperMotion;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Shader half of the wallpaper picker: the saved shaders in one sideways-scrolling row, each a
 * {@link SceneThumbView} (phone-proportioned, or a Photo tile's shape in edit mode's card) with its name under it and a border on the one in
 * use, then New shader beside From a photo, and Back to photo while a video or a shader is in use. Tapping a shader
 * applies it ({@link Listener#onPick}); its pencil opens the editor ({@link Listener#onOpen}). The shaders are read off the main thread.
 */
public final class ShaderListPage {

    /** What the page asks of its host; on the main thread. */
    public interface Listener {
        /** A saved shader's tile was tapped: apply it. */
        void onPick(@NonNull String id);

        /** A bundled example's tile was tapped: apply a copy of it. */
        void onPickExample(@NonNull String slug);

        /** A saved shader's editor (its pencil). */
        void onOpen(@NonNull String id);

        /** A bundled example's editor, by slug (its pencil). */
        void onOpenExample(@NonNull String slug);

        void onNew();

        /** From a photo: the steps card. */
        void onFromPhoto();

        void onBackToPhoto();

        /** A gallery scene's tile was tapped: fetch it and open its card. */
        default void onGetScene(@NonNull SceneGallery.Entry entry) {}
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ShaderList");
        t.setDaemon(true);
        return t;
    });

    /** The gallery's fetches: its own thread, so a slow network never holds the saved tiles. */
    private static final ExecutorService NET = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ShaderGallery");
        t.setDaemon(true);
        return t;
    });
    /** The most gallery tiles the row shows: each holds a decoded poster while the page is open. */
    static final int MAX_GALLERY_TILES = 12;
    /** How long a fetched index serves the page before it is read again. */
    private static final long INDEX_FRESH_MS = 10 * 60 * 1000L;
    /** The last index read, and when: a few entries of text, kept so each showing does not refetch. */
    @Nullable private static List<SceneGallery.Entry> sIndex;
    private static long sIndexAt;

    /** One shader's source and texture, read for a tile. */
    private static final class Loaded {
        @NonNull final ShaderStore.Entry entry;
        @Nullable final String source;
        @Nullable final File texture;
        @Nullable final File depth;
        @NonNull final com.termux.app.chrome.scene.ShaderKnobs knobs;

        Loaded(@NonNull ShaderStore.Entry entry, @Nullable String source, @Nullable File texture,
               @Nullable File depth) {
            this(entry, source, texture, depth, com.termux.app.chrome.scene.ShaderKnobs.DEFAULT);
        }

        Loaded(@NonNull ShaderStore.Entry entry, @Nullable String source, @Nullable File texture,
               @Nullable File depth, @NonNull com.termux.app.chrome.scene.ShaderKnobs knobs) {
            this.knobs = knobs;
            this.entry = entry;
            this.source = source;
            this.texture = texture;
            this.depth = depth;
        }
    }

    /** A tile is as tall as the page has room for; its width follows the phone's aspect, up to this. */
    private static final int TILE_MAX_W_DP = 72;
    /** Never shorter than this thumbnail, whatever the font scale leaves. */
    private static final int TILE_MIN_H_DP = 56;
    private static final int TILE_GAP_DP = 8;
    /** The card's names, sp: full size, and the least they shrink to. */
    private static final int NAME_MAX_SP = 12;
    private static final int NAME_MIN_SP = 8;
    /**
     * The pencil's touch target: 48dp where the thumbnail is large enough, else at most half the
     * thumbnail each way, in its corner, so the picture's centre always applies the shader.
     */
    private static final int EDIT_DP = 48;
    /** The page's height before it is laid out: the picker's room under the kind row. */
    private static final int FALLBACK_ROOM_DP = 228;

    private final Context mContext;
    private final Listener mListener;
    private final View mRoot;
    private final ScrollView mScroll;
    private final LinearLayout mGrid;
    private final HorizontalScrollView mRowScroll;
    private final MaterialButton mBack;
    private float mRatio;
    /** In edit mode's card, which scrolls: a tile is as large as the Photo page's. */
    private boolean mCard;
    @Nullable private Runnable mContentChanged;
    private final List<View> mTiles = new ArrayList<>();
    /** The gallery's heading, tiles or offline line, at the row's end. */
    private final List<View> mGalleryViews = new ArrayList<>();
    /** The gallery's scenes once read; null while it is read, or when it could not be. */
    @Nullable private List<SceneGallery.Entry> mGallery;
    private boolean mGalleryFailed;
    /** The generation whose saved shaders are on the row: before that, the gallery waits for {@link #show}. */
    private int mShownGeneration = -1;
    /**
     * Posters decoded for the row's tiles, by slug: a rebuild of the row reuses them instead of
     * decoding again. At most {@link #MAX_GALLERY_TILES}, each at tile size; gone with the page.
     */
    private final java.util.Map<String, android.graphics.Bitmap> mPosters = new java.util.HashMap<>();
    /** Moves with every bind, so a late read for an older one is dropped. */
    private int mGeneration;
    private boolean mReleased;
    /** An apply is running: the tiles wait. */
    private boolean mBusy;
    /** The row's offset from its leading edge, waiting for the tiles and their layout; -1 none. */
    private int mWantX = -1;
    /** The page height (in the card, its width) the tiles were last sized for. */
    private int mFitRoom = -1;

    public ShaderListPage(@NonNull Context context, @NonNull Listener listener) {
        mContext = context;
        mListener = listener;
        mRoot = LayoutInflater.from(context).inflate(R.layout.shader_list_page, null, false);
        mScroll = mRoot.findViewById(R.id.shader_list_scroll);
        mGrid = mRoot.findViewById(R.id.shader_list_row);
        mRowScroll = mRoot.findViewById(R.id.shader_list_row_scroll);
        mBack = mRoot.findViewById(R.id.shader_list_back_to_photo);
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        mRatio = LiveSceneLogic.frameHeight(1000, dm.widthPixels, dm.heightPixels) / 1000f;
        mRoot.findViewById(R.id.shader_new).setOnClickListener(v -> mListener.onNew());
        mRoot.findViewById(R.id.shader_from_photo).setOnClickListener(v -> mListener.onFromPhoto());
        mBack.setOnClickListener(v -> mListener.onBackToPhoto());
        inset(context.getResources().getDimensionPixelSize(R.dimen.settings_gutter));
        // A height that arrives or changes later resizes the tiles (posted: no layout from layout).
        mRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((mCard ? r - l : b - t) != mFitRoom && !mTiles.isEmpty()) v.post(this::fitTiles);
        });
    }

    /** How far the buttons and the row's first and last tiles stay from the page's sides. */
    private void inset(int side) {
        ViewGroup.MarginLayoutParams buttons = (ViewGroup.MarginLayoutParams)
            mRoot.findViewById(R.id.shader_list_buttons).getLayoutParams();
        buttons.setMarginStart(side);
        buttons.setMarginEnd(side);
        // A tile ends in its own gap.
        int gap = Math.round(TILE_GAP_DP * mContext.getResources().getDisplayMetrics().density);
        mGrid.setPaddingRelative(side, 0, Math.max(0, side - gap), 0);
    }

    /** The page as edit mode's Wallpaper card holds it, on the card's own inset: its tiles match the Photo page's. */
    void forCard() {
        mCard = true;
        inset(0);
        mRatio = WallpaperPickerPage.GRID_TILE_RATIO;
        for (View tile : mTiles) shapeTile(tile);
        fitTiles();
        com.termux.app.surfaces.EditSurfaceLook.cardButton(mRoot.findViewById(R.id.shader_new));
        com.termux.app.surfaces.EditSurfaceLook.cardButton(mRoot.findViewById(R.id.shader_from_photo));
    }

    /** Runs when {@link #contentHeightPx} may have changed; null stops it. */
    void setContentChangedListener(@Nullable Runnable listener) {
        mContentChanged = listener;
    }

    /** The page's whole height at {@code widthPx}, measured from what it shows now; -1 before its tiles are in. */
    int contentHeightPx(int widthPx) {
        if (mTiles.isEmpty()) return -1;
        return blockHeight(mRoot.findViewById(R.id.shader_list_content), widthPx);
    }

    private void contentChanged() {
        Runnable changed = mContentChanged;
        if (changed != null) changed.run();
    }

    /** A tile's proportions and, in the card, the Photo tiles' corner and a name on up to two small lines. */
    private void shapeTile(@NonNull View tile) {
        LiveAspectFrame frame = tile.findViewById(R.id.live_scene_frame);
        frame.setRatio(mRatio);
        if (!mCard) return;
        frame.setCorner(corner());
        TextView name = tile.findViewById(R.id.live_scene_name);
        name.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
        name.setTextColor(com.google.android.material.color.MaterialColors.getColor(mContext,
            com.google.android.material.R.attr.colorOnSurface, 0));
        name.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        name.setMaxLines(2);
    }

    private float corner() {
        return (mCard ? WallpaperPickerPage.GRID_TILE_CORNER_DP : 16)
            * mContext.getResources().getDisplayMetrics().density;
    }

    @NonNull
    public View root() {
        return mRoot;
    }

    public void release() {
        mReleased = true;
        mGeneration++;
        // The posters are the gallery tiles' own; they go with the views.
        mGalleryViews.clear();
        mPosters.clear();
    }

    /** Working: the tiles and their pencils ignore taps until it is false again. */
    void setBusy(boolean busy) {
        mBusy = busy;
        for (View t : mTiles) t.setEnabled(!busy);
    }

    /** How far the list is scrolled, to put back when it returns from the editor. */
    int scrollY() {
        return mScroll.getScrollY();
    }

    /** Scrolls the list to {@code y}; a no-op when it is already there. */
    void restoreScrollY(int y) {
        if (mScroll.getScrollY() != y) mScroll.scrollTo(0, y);
    }

    /**
     * How far the row is scrolled from its leading edge (the right in RTL), px: what the user
     * sees of it whichever way the page runs. Still the one waiting for its tiles, if any.
     */
    int scrollX() {
        return mWantX >= 0 ? mWantX : lead();
    }

    /** Puts the row at {@code lead} from its leading edge once it has its tiles. */
    void restoreScrollX(int lead) {
        mWantX = Math.max(0, lead);
        applyWantedX();
    }

    private boolean rtl() {
        return mRowScroll.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    private int rowRange() {
        View child = mRowScroll.getChildAt(0);
        return child == null ? 0 : Math.max(0, child.getWidth() - mRowScroll.getWidth());
    }

    private int lead() {
        int x = mRowScroll.getScrollX();
        return rtl() ? Math.max(0, rowRange() - x) : x;
    }

    private void applyWantedX() {
        if (mWantX < 0 || mTiles.isEmpty()) return;
        if (mRowScroll.isLaidOut() && !mRowScroll.isLayoutRequested()) {
            scrollRowToWanted();
            return;
        }
        mRowScroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                // The row has its size now (its layout flag clears only after this call).
                scrollRowToWanted();
            }
        });
    }

    private void scrollRowToWanted() {
        int lead = mWantX;
        mWantX = -1;
        if (lead < 0) return;
        int range = rowRange();
        int x = Math.min(lead, range);
        if (rtl()) x = range - x;
        if (mRowScroll.getScrollX() != x) mRowScroll.scrollTo(x, 0);
    }

    /**
     * {@link #restoreScrollY} once the list has its size: a relaunch's list is not laid out yet,
     * and a scroll before then is clamped to nothing.
     */
    void restoreScrollYWhenLaidOut(int y) {
        if (mScroll.isLaidOut() && !mScroll.isLayoutRequested()) {
            restoreScrollY(y);
            return;
        }
        mScroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                restoreScrollY(y);
            }
        });
    }

    /** Back to photo shows while a video or a shader is in use. */
    private void applyBackState(@NonNull WallpaperMotion stored) {
        boolean back = LiveSceneLogic.showsBackToPhoto(stored);
        int backVis = back ? View.VISIBLE : View.GONE;
        if (mBack.getVisibility() == backVis) return;
        mBack.setVisibility(backVis);
        contentChanged();
    }

    /** Shows the saved shaders with the one in {@code stored} marked, and Back to photo while one moves. */
    public void bind(@NonNull WallpaperMotion stored) {
        applyBackState(stored);
        final int generation = ++mGeneration;
        final Context app = mContext.getApplicationContext();
        IO.execute(() -> {
            final List<Loaded> loaded = new ArrayList<>();
            final List<ShaderExamples.Example> bundled = ShaderExamples.load(app);
            String playing = null;
            for (ShaderStore.Entry e : ShaderStore.list(app)) {
                if (VisitShaders.isOff(e.id)) continue;
                String source = ShaderStore.readText(ShaderStore.sourceFile(app, e.id));
                // Cleared away since it was listed (ShippedShaders.sweep, on the host's worker).
                if (source == null && !ShaderStore.sourceFile(app, e.id).isFile()) continue;
                ShaderStore.Meta meta = ShaderStore.readMeta(app, e.id);
                boolean inUse = LiveSceneLogic.inUse(stored, e.id);
                // An untouched copy of a bundled shader is that shader: its own tile stands for it.
                ShippedShaders.Kind kind = ShippedShaders.kindOf(bundled, source, meta);
                if (kind == ShippedShaders.Kind.BUNDLED) {
                    for (ShaderExamples.Example b : bundled) {
                        if (inUse && ShippedShaders.isCopyOf(b, source, meta)) playing = b.slug;
                    }
                    continue;
                }
                if (kind == ShippedShaders.Kind.RETIRED && !inUse) continue;
                loaded.add(new Loaded(e, source, ShaderStore.textureFile(app, e.id, meta),
                    ShaderStore.depthFile(app, e.id, meta), meta.knobs));
            }
            final List<Loaded> examples = new ArrayList<>();
            File home = null;
            for (ShaderExamples.Example e : bundled) {
                // A scene drawn over the photo shows the Home photo it would take.
                if (e.overPhoto() && home == null) home = WallpaperSlots.homePhoto(app);
                examples.add(new Loaded(new ShaderStore.Entry(e.slug, e.name), e.source,
                    e.overPhoto() ? home : null, null));
            }
            final String playingSlug = playing;
            mRoot.post(() -> {
                if (mReleased || generation != mGeneration) return;
                mShownGeneration = generation;
                show(loaded, examples, stored, playingSlug);
            });
        });
        loadGallery(generation, app);
    }

    /** Reads the gallery's index (or takes the last one while it is fresh) and adds its row. */
    private void loadGallery(int generation, @NonNull Context app) {
        NET.execute(() -> {
            List<SceneGallery.Entry> index = null;
            synchronized (ShaderListPage.class) {
                if (sIndex != null && android.os.SystemClock.elapsedRealtime() - sIndexAt < INDEX_FRESH_MS) {
                    index = sIndex;
                }
            }
            if (index == null) {
                try {
                    byte[] bytes = SceneGallery.fetch(SceneGallery.INDEX_URL, SceneGallery.MAX_INDEX_BYTES);
                    if (bytes != null) {
                        List<String> bundled = new ArrayList<>();
                        for (ShaderExamples.Example e : ShaderExamples.load(app)) bundled.add(e.slug);
                        index = SceneGallery.parse(new String(bytes, java.nio.charset.StandardCharsets.UTF_8),
                            SceneGallery.INDEX_URL, com.termux.BuildConfig.VERSION_NAME, bundled);
                        synchronized (ShaderListPage.class) {
                            sIndex = index;
                            sIndexAt = android.os.SystemClock.elapsedRealtime();
                        }
                        prunePosters(app, index);
                    }
                } catch (IOException | RuntimeException e) {
                    index = null;
                }
            }
            final List<SceneGallery.Entry> got = index;
            mRoot.post(() -> {
                if (mReleased || generation != mGeneration) return;
                // The same index the row already shows (the kept one): nothing to rebuild.
                if (got != null && got == mGallery && !mGalleryViews.isEmpty()) return;
                mGallery = got;
                mGalleryFailed = got == null;
                // Before the saved shaders are on the row, show() builds the gallery with them: one
                // build, one decode per poster.
                if (mShownGeneration != generation) return;
                showGallery();
                fitTiles();
            });
        });
    }

    /** Removes cached posters no scene of {@code index} uses: the cache holds only what the row shows. */
    private static void prunePosters(@NonNull Context app, @NonNull List<SceneGallery.Entry> index) {
        File[] files = new File(app.getCacheDir(), "gallery").listFiles();
        if (files == null) return;
        java.util.Set<String> keep = new java.util.HashSet<>();
        int n = 0;
        for (SceneGallery.Entry e : index) {
            if (n++ >= MAX_GALLERY_TILES) break;
            keep.add(posterName(e));
        }
        long old = System.currentTimeMillis() - 60 * 60 * 1000L;
        for (File f : files) {
            String name = f.getName();
            if (name.endsWith(".jpg") && !keep.contains(name)) f.delete();
            // A downloaded scene is read whole when its card opens: an hour on, it is only weight.
            else if (name.endsWith(com.termux.app.chrome.scene.ScenePackage.EXTENSION) && f.lastModified() < old) f.delete();
        }
    }

    @NonNull
    private static String posterName(@NonNull SceneGallery.Entry e) {
        return e.slug + "-" + e.sha256.substring(0, 12) + ".jpg";
    }

    /**
     * The row's end: a Gallery heading and a tile per scene it offers, or one line saying it cannot
     * be reached. Nothing while it is read, or when it offers nothing.
     */
    private void showGallery() {
        for (View v : mGalleryViews) {
            mGrid.removeView(v);
            mTiles.remove(v);
        }
        mGalleryViews.clear();
        List<SceneGallery.Entry> scenes = mGallery;
        if (!mGalleryFailed && (scenes == null || scenes.isEmpty())) return;
        final DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        int gap = Math.round(TILE_GAP_DP * dm.density);
        TextView heading = rowText(R.string.shader_gallery_heading,
            com.google.android.material.R.style.TextAppearance_Material3_TitleMedium,
            com.google.android.material.R.attr.colorOnSurface);
        androidx.core.view.ViewCompat.setAccessibilityHeading(heading, true);
        // The tile before it already ends in the gap.
        heading.setPaddingRelative(0, 0, gap, 0);
        addGalleryView(heading);
        if (mGalleryFailed || scenes == null) {
            addGalleryView(rowText(R.string.shader_gallery_offline,
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(mContext);
        java.util.Set<String> shown = new java.util.HashSet<>();
        for (SceneGallery.Entry e : scenes) {
            if (shown.size() >= MAX_GALLERY_TILES) break;
            shown.add(e.slug);
            View tile = inflater.inflate(R.layout.live_scene_tile, null, false);
            LiveAspectFrame frame = tile.findViewById(R.id.live_scene_frame);
            shapeTile(tile);
            frame.findViewById(R.id.live_scene_thumb).setVisibility(View.GONE);
            android.widget.ImageView poster = new android.widget.ImageView(mContext);
            poster.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            poster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            frame.addView(poster, 0, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ((TextView) tile.findViewById(R.id.live_scene_name)).setText(e.name);
            tile.setContentDescription(mContext.getString(R.string.shader_gallery_tile, e.name));
            tile.setEnabled(!mBusy);
            tile.setOnClickListener(v -> {
                if (!mBusy) mListener.onGetScene(e);
            });
            tile.setPaddingRelative(0, 0, gap, 0);
            addGalleryView(tile);
            mTiles.add(tile);
            android.graphics.Bitmap decoded = mPosters.get(e.slug);
            if (decoded != null) poster.setImageBitmap(decoded);
            else loadPoster(e, tile, poster);
        }
        mPosters.keySet().retainAll(shown);
    }

    @NonNull
    private TextView rowText(int text, int appearance, int colorAttr) {
        TextView t = new TextView(mContext);
        t.setText(text);
        t.setTextAppearance(appearance);
        t.setTextColor(com.google.android.material.color.MaterialColors.getColor(mContext, colorAttr, 0));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    private void addGalleryView(@NonNull View v) {
        mGrid.addView(v, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mGalleryViews.add(v);
    }

    /**
     * Fetches {@code e}'s poster into the cache once, then decodes it at the tile's width for
     * {@code into}; a tile that has gone by then gets nothing.
     */
    private void loadPoster(@NonNull SceneGallery.Entry e, @NonNull View tile, @NonNull android.widget.ImageView into) {
        if (e.poster == null) return;
        final Context app = mContext.getApplicationContext();
        final int width = Math.round(TILE_MAX_W_DP * mContext.getResources().getDisplayMetrics().density);
        NET.execute(() -> {
            android.graphics.Bitmap bitmap = null;
            try {
                File dir = new File(app.getCacheDir(), "gallery");
                File file = new File(dir, posterName(e));
                if (!file.isFile()) {
                    byte[] bytes = SceneGallery.fetch(e.poster, SceneGallery.MAX_POSTER_BYTES);
                    if (bytes == null || (!dir.isDirectory() && !dir.mkdirs())) return;
                    try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
                        out.write(bytes);
                    }
                }
                bitmap = decodePoster(file, width, Math.round(width * mRatio));
            } catch (IOException | RuntimeException ex) {
                bitmap = null;
            }
            final android.graphics.Bitmap got = bitmap;
            if (got == null) return;
            into.post(() -> {
                if (mReleased || !mGalleryViews.contains(tile)) return;
                mPosters.put(e.slug, got);
                into.setImageBitmap(got);
            });
        });
    }

    /**
     * {@code file} at a tile's {@code width} x {@code height} (cropped to fill), in 16-bit colour:
     * about 150 KB on a phone. Null when it is not a picture or is too large.
     */
    @Nullable
    static android.graphics.Bitmap decodePoster(@NonNull File file, int width, int height) {
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0
            || (long) bounds.outWidth * bounds.outHeight > SceneImportActivity.MAX_POSTER_PIXELS) {
            return null;
        }
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
        o.inSampleSize = 1;
        while (bounds.outWidth / (o.inSampleSize * 2) >= width
            || bounds.outHeight / o.inSampleSize > 4 * width) {
            o.inSampleSize *= 2;
        }
        android.graphics.Bitmap sampled = android.graphics.BitmapFactory.decodeFile(file.getPath(), o);
        if (sampled == null || width <= 0 || height <= 0) return sampled;
        // Cropped to the tile's shape, then scaled to it: the tile keeps no pixel it does not show.
        float scale = Math.max(width / (float) sampled.getWidth(), height / (float) sampled.getHeight());
        int cw = Math.min(sampled.getWidth(), Math.round(width / scale));
        int ch = Math.min(sampled.getHeight(), Math.round(height / scale));
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(width, height,
            android.graphics.Bitmap.Config.RGB_565);
        android.graphics.Rect src = new android.graphics.Rect((sampled.getWidth() - cw) / 2,
            (sampled.getHeight() - ch) / 2, (sampled.getWidth() + cw) / 2, (sampled.getHeight() + ch) / 2);
        new android.graphics.Canvas(out).drawBitmap(sampled, src, new android.graphics.Rect(0, 0, width, height),
            new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        sampled.recycle();
        return out;
    }

    /** @param playingSlug the bundled shader whose copy is in use, or null */
    private void show(@NonNull List<Loaded> loaded, @NonNull List<Loaded> examples,
                      @NonNull WallpaperMotion stored, @Nullable String playingSlug) {
        LayoutInflater inflater = LayoutInflater.from(mContext);
        // A rebuild keeps where the row stood; a first fill opens on the leading end, whichever way
        // the page runs (an empty row has no position to keep).
        if (mWantX < 0) mWantX = mTiles.isEmpty() ? 0 : lead();
        mGrid.removeAllViews();
        mTiles.clear();
        // Fixed-width tiles in one row: the row scrolls sideways, so the picker keeps its height.
        // A thumbnail draws only while its tile is attached; each is small and owned by its view.
        final DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        final float radius = corner();
        final int accent = com.google.android.material.color.MaterialColors.getColor(mContext,
            androidx.appcompat.R.attr.colorPrimary, 0);
        int ownInUse = -1;
        for (int i = 0; i < loaded.size(); i++) if (LiveSceneLogic.inUse(stored, loaded.get(i).entry.id)) ownInUse = i;
        int bundledInUse = -1;
        for (int i = 0; i < examples.size(); i++) if (examples.get(i).entry.id.equals(playingSlug)) bundledInUse = i;
        for (ShaderEditorLogic.Slot slot
            : ShaderEditorLogic.listOrder(loaded.size(), examples.size(), ownInUse, bundledInUse)) {
            final boolean example = slot.bundled;
            final Loaded l = example ? examples.get(slot.index) : loaded.get(slot.index);
            final String id = l.entry.id;
            View tile = inflater.inflate(R.layout.live_scene_tile, null, false);
            shapeTile(tile);
            ((SceneThumbView) tile.findViewById(R.id.live_scene_thumb)).setShader(l.source, l.texture, l.depth, l.knobs);
            TextView name = tile.findViewById(R.id.live_scene_name);
            name.setText(l.entry.name);
            boolean inUse = slot.index == (example ? bundledInUse : ownInUse);
            // In use: a border round the thumbnail (the chip is too wide for a third of the page).
            tile.findViewById(R.id.live_scene_in_use).setVisibility(View.GONE);
            LiveAspectFrame frame = tile.findViewById(R.id.live_scene_frame);
            if (inUse) {
                android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
                ring.setCornerRadius(radius);
                ring.setStroke(Math.round(2f * mContext.getResources().getDisplayMetrics().density), accent);
                frame.setForeground(ring);
            } else {
                frame.setForeground(null);
            }
            tile.setContentDescription(inUse ? l.entry.name + ", " + mContext.getString(R.string.live_in_use)
                : l.entry.name);
            tile.setEnabled(!mBusy);
            tile.setOnClickListener(v -> {
                if (mBusy) return;
                if (example) mListener.onPickExample(id);
                else mListener.onPick(id);
            });
            View edit = tile.findViewById(R.id.live_scene_edit);
            edit.setVisibility(View.VISIBLE);
            edit.setContentDescription(mContext.getString(R.string.shader_edit_named, l.entry.name));
            edit.setOnClickListener(v -> {
                if (mBusy) return;
                if (example) mListener.onOpenExample(id);
                else mListener.onOpen(id);
            });
            // Padding only after the tile (its trailing side), so the first thumbnail sits on the card's inset.
            int gap = Math.round(TILE_GAP_DP * dm.density);
            tile.setPaddingRelative(0, 0, gap, 0);
            mGrid.addView(tile, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mTiles.add(tile);
        }
        showGallery();
        fitTiles();
        applyWantedX();
    }

    private int blockHeight(@NonNull View v, int width) {
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        return v.getMeasuredHeight() + m.topMargin + m.bottomMargin;
    }

    /**
     * Sizes every tile from the height the page has: that room less the two buttons
     * and one name line (at this font scale) is the thumbnail's height, and its width follows the
     * phone's aspect. In the card, which scrolls, a tile is a Photo tile's width instead. Sets a
     * tile's size only when it differs.
     */
    private void fitTiles() {
        if (mReleased || mTiles.isEmpty()) return;
        float density = mContext.getResources().getDisplayMetrics().density;
        int room = mRoot.getHeight() > 0 ? mRoot.getHeight() : Math.round(FALLBACK_ROOM_DP * density);
        mFitRoom = mCard ? mRoot.getWidth() : mRoot.getHeight();
        int width = mRoot.getWidth() > 0 ? mRoot.getWidth()
            : mContext.getResources().getDisplayMetrics().widthPixels;
        View content = mRoot.findViewById(R.id.shader_list_content);
        int fixed = content.getPaddingTop() + content.getPaddingBottom()
            + blockHeight(mRoot.findViewById(R.id.shader_list_buttons), width);
        if (mBack.getVisibility() != View.GONE) fixed += blockHeight(mBack, width);
        // The name's block is what a tile is taller than its thumbnail by, at this font scale.
        View probe = mTiles.get(0);
        probe.measure(View.MeasureSpec.makeMeasureSpec(Math.round(TILE_MAX_W_DP * density) + Math.round(TILE_GAP_DP * density),
            View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int label = probe.getMeasuredHeight() - probe.findViewById(R.id.live_scene_frame).getMeasuredHeight();
        int frameH = Math.max(Math.round(TILE_MIN_H_DP * density), room - fixed - label);
        int frameW = mCard ? WallpaperPickerPage.gridTileWidth(width, density)
            : Math.max(1, Math.min(Math.round(TILE_MAX_W_DP * density), (int) ((frameH - 1) / mRatio)));
        int tileW = frameW + Math.round(TILE_GAP_DP * density);
        int editMax = Math.round(EDIT_DP * density);
        int edit = Math.min(editMax, frameW / 2);
        int editH = Math.min(editMax, (int) (frameW * mRatio) / 2);
        if (mCard) fitNames(frameW);
        for (View tile : mTiles) {
            ViewGroup.LayoutParams lp = tile.getLayoutParams();
            if (lp.width != tileW) {
                lp.width = tileW;
                tile.setLayoutParams(lp);
            }
            View editView = tile.findViewById(R.id.live_scene_edit);
            ViewGroup.LayoutParams elp = editView.getLayoutParams();
            if (elp.width != edit || elp.height != editH) {
                elp.width = edit;
                elp.height = editH;
                editView.setLayoutParams(elp);
            }
        }
        contentChanged();
    }

    /** The card's names share one size: the largest at which every word fits its tile, so none breaks inside. */
    private void fitNames(int frameW) {
        int sp = NAME_MAX_SP;
        for (View tile : mTiles) {
            TextView name = tile.findViewById(R.id.live_scene_name);
            android.text.TextPaint paint = new android.text.TextPaint(name.getPaint());
            for (String word : name.getText().toString().split("\\s+")) {
                for (; sp > NAME_MIN_SP; sp--) {
                    paint.setTextSize(android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_SP, sp, mContext.getResources().getDisplayMetrics()));
                    if (paint.measureText(word) <= frameW) break;
                }
            }
        }
        for (View tile : mTiles) {
            ((TextView) tile.findViewById(R.id.live_scene_name))
                .setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        }
    }

    /** Fills the row with these saved names, for tests (no read off the main thread). */
    void showForTest(@NonNull List<String> names, @NonNull WallpaperMotion stored) {
        applyBackState(stored);
        List<Loaded> loaded = new ArrayList<>();
        for (String n : names) loaded.add(new Loaded(new ShaderStore.Entry(n, n), null, null, null));
        show(loaded, new ArrayList<>(), stored, null);
    }

    /** The gallery as read: {@code scenes}, or null with {@code failed} when it could not be; for tests. */
    void galleryForTest(@Nullable List<SceneGallery.Entry> scenes, boolean failed) {
        mGallery = scenes;
        mGalleryFailed = failed;
        showGallery();
        fitTiles();
    }

    int rowScrollX() {
        return mRowScroll.getScrollX();
    }

    @NonNull
    View rowScroll() {
        return mRowScroll;
    }

    @NonNull
    View tile(int i) {
        return mTiles.get(i);
    }

    @NonNull
    View scrollContent() {
        return mRoot.findViewById(R.id.shader_list_content);
    }


    int tileCount() {
        return mTiles.size();
    }

    @NonNull
    View newButton() {
        return mRoot.findViewById(R.id.shader_new);
    }

    @NonNull
    View fromPhotoButton() {
        return mRoot.findViewById(R.id.shader_from_photo);
    }

    @NonNull
    View backToPhotoButton() {
        return mBack;
    }
}
