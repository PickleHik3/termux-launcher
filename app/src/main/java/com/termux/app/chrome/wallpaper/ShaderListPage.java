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
import com.termux.app.chrome.scene.WallpaperMotion;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Shader half of the wallpaper picker: the saved shaders in one sideways-scrolling row, each a
 * phone-proportioned {@link SceneThumbView} with its name under it and a border on the one in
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
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ShaderList");
        t.setDaemon(true);
        return t;
    });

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
    /**
     * The pencil's touch target: 48dp where the thumbnail is large enough, else at most half the
     * thumbnail each way, in its corner, so the picture's centre always applies the shader.
     */
    private static final int EDIT_DP = 48;
    private static final int LABEL_GAP_DP = 8;
    /** The page's height before it is laid out: the picker's room under the kind row. */
    private static final int FALLBACK_ROOM_DP = 228;

    private final Context mContext;
    private final Listener mListener;
    private final View mRoot;
    private final ScrollView mScroll;
    private final LinearLayout mGrid;
    private final HorizontalScrollView mRowScroll;
    private final MaterialButton mBack;
    private final float mRatio;
    private final List<View> mTiles = new ArrayList<>();
    /** Moves with every bind, so a late read for an older one is dropped. */
    private int mGeneration;
    private boolean mReleased;
    /** An apply is running: the tiles wait. */
    private boolean mBusy;
    /** The row's offset from its leading edge, waiting for the tiles and their layout; -1 none. */
    private int mWantX = -1;
    /** The page height the tiles were last sized for. */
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
        // A height that arrives or changes later resizes the tiles (posted: no layout from layout).
        mRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != mFitRoom && !mTiles.isEmpty()) v.post(this::fitTiles);
        });
    }

    @NonNull
    public View root() {
        return mRoot;
    }

    public void release() {
        mReleased = true;
        mGeneration++;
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

    /** Back to photo shows while a video or a shader is in use; the heading gives its room to the row then. */
    private void applyBackState(@NonNull WallpaperMotion stored) {
        boolean back = LiveSceneLogic.showsBackToPhoto(stored);
        int backVis = back ? View.VISIBLE : View.GONE;
        if (mBack.getVisibility() != backVis) mBack.setVisibility(backVis);
        View heading = mRoot.findViewById(R.id.shader_list_heading);
        int headingVis = back ? View.GONE : View.VISIBLE;
        if (heading.getVisibility() != headingVis) heading.setVisibility(headingVis);
    }

    /** Shows the saved shaders with the one in {@code stored} marked, and Back to photo while one moves. */
    public void bind(@NonNull WallpaperMotion stored) {
        applyBackState(stored);
        final int generation = ++mGeneration;
        final Context app = mContext.getApplicationContext();
        IO.execute(() -> {
            final List<Loaded> loaded = new ArrayList<>();
            for (ShaderStore.Entry e : ShaderStore.list(app)) {
                String source = ShaderStore.readText(ShaderStore.sourceFile(app, e.id));
                ShaderStore.Meta meta = ShaderStore.readMeta(app, e.id);
                loaded.add(new Loaded(e, source, ShaderStore.textureFile(app, e.id, meta),
                    ShaderStore.depthFile(app, e.id, meta), meta.knobs));
            }
            final List<Loaded> examples = new ArrayList<>();
            File home = null;
            for (ShaderExamples.Example e : ShaderExamples.load(app)) {
                // A scene drawn over the photo shows the Home photo it would take.
                if (e.overPhoto() && home == null) home = WallpaperSlots.read(app).home.photoFile;
                examples.add(new Loaded(new ShaderStore.Entry(e.slug, e.name), e.source,
                    e.overPhoto() ? home : null, null));
            }
            mRoot.post(() -> {
                if (mReleased || generation != mGeneration) return;
                show(loaded, examples, stored);
            });
        });
    }

    private void show(@NonNull List<Loaded> loaded, @NonNull List<Loaded> examples,
                      @NonNull WallpaperMotion stored) {
        LayoutInflater inflater = LayoutInflater.from(mContext);
        // A rebuild keeps where the row stood; a first fill opens on the leading end, whichever way
        // the page runs (an empty row has no position to keep).
        if (mWantX < 0) mWantX = mTiles.isEmpty() ? 0 : lead();
        mGrid.removeAllViews();
        mTiles.clear();
        // Fixed-width tiles in one row: the row scrolls sideways, so the picker keeps its height.
        // A thumbnail draws only while its tile is attached; each is small and owned by its view.
        final DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        final float radius = 16f * dm.density;
        final int accent = com.google.android.material.color.MaterialColors.getColor(mContext,
            androidx.appcompat.R.attr.colorPrimary, 0);
        for (ShaderEditorLogic.Slot slot : ShaderEditorLogic.listOrder(loaded.size(), examples.size())) {
            if (slot.kind == ShaderEditorLogic.Slot.EXAMPLES_HEADING) {
                TextView heading = new TextView(mContext);
                heading.setText(R.string.shader_examples_heading);
                heading.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
                heading.setTextColor(com.google.android.material.color.MaterialColors.getColor(mContext,
                    com.google.android.material.R.attr.colorOnSurface, 0));
                heading.setSingleLine(true);
                heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
                heading.setAccessibilityHeading(true);
                heading.setPaddingRelative(0, 0, Math.round(TILE_GAP_DP * dm.density), 0);
                mGrid.addView(heading, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                continue;
            }
            final boolean example = slot.kind == ShaderEditorLogic.Slot.EXAMPLE;
            final Loaded l = example ? examples.get(slot.index) : loaded.get(slot.index);
            final String id = l.entry.id;
            View tile = inflater.inflate(R.layout.live_scene_tile, null, false);
            ((LiveAspectFrame) tile.findViewById(R.id.live_scene_frame)).setRatio(mRatio);
            ((SceneThumbView) tile.findViewById(R.id.live_scene_thumb)).setShader(l.source, l.texture, l.depth, l.knobs);
            TextView name = tile.findViewById(R.id.live_scene_name);
            name.setText(l.entry.name);
            boolean inUse = !example && LiveSceneLogic.inUse(stored, id);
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
     * Sizes every tile from the height the page has: that room less the heading, the two buttons
     * and one name line (at this font scale) is the thumbnail's height, and its width follows the
     * phone's aspect. Sets a tile's size only when it differs.
     */
    private void fitTiles() {
        if (mReleased || mTiles.isEmpty()) return;
        float density = mContext.getResources().getDisplayMetrics().density;
        int room = mRoot.getHeight() > 0 ? mRoot.getHeight() : Math.round(FALLBACK_ROOM_DP * density);
        mFitRoom = mRoot.getHeight();
        int width = mRoot.getWidth() > 0 ? mRoot.getWidth()
            : mContext.getResources().getDisplayMetrics().widthPixels;
        View content = mRoot.findViewById(R.id.shader_list_content);
        int fixed = content.getPaddingTop() + content.getPaddingBottom()
            + blockHeight(mRoot.findViewById(R.id.shader_list_buttons), width);
        View heading = mRoot.findViewById(R.id.shader_list_heading);
        if (heading.getVisibility() != View.GONE) fixed += blockHeight(heading, width);
        if (mBack.getVisibility() != View.GONE) fixed += blockHeight(mBack, width);
        // The name's block is what a tile is taller than its thumbnail by, at this font scale.
        View probe = mTiles.get(0);
        probe.measure(View.MeasureSpec.makeMeasureSpec(Math.round(TILE_MAX_W_DP * density) + Math.round(TILE_GAP_DP * density),
            View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int label = probe.getMeasuredHeight() - probe.findViewById(R.id.live_scene_frame).getMeasuredHeight();
        int frameH = Math.max(Math.round(TILE_MIN_H_DP * density), room - fixed - label);
        int frameW = Math.max(1, Math.min(Math.round(TILE_MAX_W_DP * density), (int) ((frameH - 1) / mRatio)));
        int tileW = frameW + Math.round(TILE_GAP_DP * density);
        int editMax = Math.round(EDIT_DP * density);
        int edit = Math.min(editMax, frameW / 2);
        int editH = Math.min(editMax, (int) (frameW * mRatio) / 2);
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
    }

    /** Fills the row with these saved names, for tests (no read off the main thread). */
    void showForTest(@NonNull List<String> names, @NonNull WallpaperMotion stored) {
        applyBackState(stored);
        List<Loaded> loaded = new ArrayList<>();
        for (String n : names) loaded.add(new Loaded(new ShaderStore.Entry(n, n), null, null, null));
        show(loaded, new ArrayList<>(), stored);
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
