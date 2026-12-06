package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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

        Loaded(@NonNull ShaderStore.Entry entry, @Nullable String source, @Nullable File texture,
               @Nullable File depth) {
            this.entry = entry;
            this.source = source;
            this.texture = texture;
            this.depth = depth;
        }
    }

    /** A tile's thumbnail width: the row shows about four across the card, and a phone-tall one fits the picker's height. */
    private static final int TILE_W_DP = 64;
    private static final int TILE_GAP_DP = 8;
    private static final int EDIT_DP = 40;

    private final Context mContext;
    private final Listener mListener;
    private final View mRoot;
    private final ScrollView mScroll;
    private final LinearLayout mGrid;
    private final MaterialButton mBack;
    private final float mRatio;
    private final List<View> mTiles = new ArrayList<>();
    /** Moves with every bind, so a late read for an older one is dropped. */
    private int mGeneration;
    private boolean mReleased;
    /** An apply is running: the tiles wait. */
    private boolean mBusy;

    public ShaderListPage(@NonNull Context context, @NonNull Listener listener) {
        mContext = context;
        mListener = listener;
        mRoot = LayoutInflater.from(context).inflate(R.layout.shader_list_page, null, false);
        mScroll = mRoot.findViewById(R.id.shader_list_scroll);
        mGrid = mRoot.findViewById(R.id.shader_list_row);
        mBack = mRoot.findViewById(R.id.shader_list_back_to_photo);
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        mRatio = LiveSceneLogic.frameHeight(1000, dm.widthPixels, dm.heightPixels) / 1000f;
        mRoot.findViewById(R.id.shader_new).setOnClickListener(v -> mListener.onNew());
        mRoot.findViewById(R.id.shader_from_photo).setOnClickListener(v -> mListener.onFromPhoto());
        mBack.setOnClickListener(v -> mListener.onBackToPhoto());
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

    /** Shows the saved shaders with the one in {@code stored} marked, and Back to photo while one moves. */
    public void bind(@NonNull WallpaperMotion stored) {
        mBack.setVisibility(LiveSceneLogic.showsBackToPhoto(stored) ? View.VISIBLE : View.GONE);
        final int generation = ++mGeneration;
        final Context app = mContext.getApplicationContext();
        IO.execute(() -> {
            final List<Loaded> loaded = new ArrayList<>();
            for (ShaderStore.Entry e : ShaderStore.list(app)) {
                String source = ShaderStore.readText(ShaderStore.sourceFile(app, e.id));
                ShaderStore.Meta meta = ShaderStore.readMeta(app, e.id);
                loaded.add(new Loaded(e, source, ShaderStore.textureFile(app, e.id, meta),
                    ShaderStore.depthFile(app, e.id, meta)));
            }
            final List<Loaded> examples = new ArrayList<>();
            for (ShaderExamples.Example e : ShaderExamples.load(app)) {
                examples.add(new Loaded(new ShaderStore.Entry(e.slug, e.name), e.source, null, null));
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
                heading.setPadding(0, 0, Math.round(TILE_GAP_DP * dm.density), 0);
                mGrid.addView(heading, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                continue;
            }
            final boolean example = slot.kind == ShaderEditorLogic.Slot.EXAMPLE;
            final Loaded l = example ? examples.get(slot.index) : loaded.get(slot.index);
            final String id = l.entry.id;
            View tile = inflater.inflate(R.layout.live_scene_tile, null, false);
            ((LiveAspectFrame) tile.findViewById(R.id.live_scene_frame)).setRatio(mRatio);
            ((SceneThumbView) tile.findViewById(R.id.live_scene_thumb)).setShader(l.source, l.texture, l.depth);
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
            // Padding only after the tile, so the first thumbnail sits on the card's inset.
            int gap = Math.round(TILE_GAP_DP * dm.density);
            tile.setPadding(0, 0, gap, 0);
            ViewGroup.LayoutParams editLp = edit.getLayoutParams();
            editLp.width = editLp.height = Math.round(EDIT_DP * dm.density);
            edit.setLayoutParams(editLp);
            mGrid.addView(tile, new LinearLayout.LayoutParams(
                Math.round(TILE_W_DP * dm.density) + gap, ViewGroup.LayoutParams.WRAP_CONTENT));
            mTiles.add(tile);
        }
    }

    // --- tests ---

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
