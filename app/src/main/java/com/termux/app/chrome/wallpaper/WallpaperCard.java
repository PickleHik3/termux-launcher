package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.surfaces.AppearanceSurfaceController;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingProvider;

import java.io.File;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The Wallpaper card in edit mode: Photo | Video | Shader with the recent pictures and the photo
 * picker ({@link WallpaperLiveHost} and {@link WallpaperPickerPage}, hosted in the card), the crop
 * glyph that frames the picture on the live screen ({@link WallpaperFramer}), the Depth effects
 * row Depth effects hands over, and the card's looks (Dim, Drift, Theme, Colours from wallpaper).
 * The live screen is the preview: a pick is tried at once and is one Undo step, and Done sets it.
 *
 * <p>It is also a thing provider with no things, only for {@link #leaving}: Done commits a video
 * or shader the picker previewed (a photo is the wallpaper engine's), and leaving any other way
 * puts it back when the card lets go ({@link #released}).</p>
 */
public final class WallpaperCard implements ThingCard, ThingProvider {

    /** What the card needs from the launcher. */
    public interface Host {
        /**
         * Builds the picker's page for the card, handing it to {@code ready} on the main thread;
         * never when it could not be built. Only called while edit mode is open.
         */
        void buildPicker(@NonNull AppearanceSurfaceController.Navigator navigator,
                         @NonNull Consumer<AppearanceSurfaceController.OverviewPage> ready);

        /** Puts {@code view} over the live screen under edit mode's touch owner; null takes it away. */
        void mount(@Nullable View view);

        /** A page sits left of Home page 1 now (the framing's left reach). */
        boolean pageLeftOfHome();

        /** Where the framed picture is written; the host takes it with {@link #framed}. Worker thread. */
        @NonNull File framedOutput();

        /** The framed picture was written ({@code ok}) or not: the host takes it as a pick. */
        void framed(boolean ok);
    }

    /** The picker's height in the card, dp: its tabs and one strip of pictures. */
    static final int PICKER_HEIGHT_DP = 280;
    private static final int CRIMP_DP = 8;

    @NonNull private final Host mHost;
    @NonNull private final EditWallpaper mWallpaper;
    @NonNull private final Function<Context, View> mLooks;
    @NonNull private final WallpaperFramer mFramer;

    @Nullable private LinearLayout mRoot;
    @Nullable private FrameLayout mPickerFrame;
    @Nullable private LinearLayout mDepthHolder;
    @Nullable private ImageView mCrop;
    @Nullable private AppearanceSurfaceController.OverviewPage mPage;
    private boolean mLoading;
    /** Bumped on every release, so a late page of an older visit lets go at once. */
    private int mVisit;

    public WallpaperCard(@NonNull Context context, @NonNull Host host,
                         @NonNull EditWallpaper wallpaper, @NonNull Function<Context, View> looks) {
        mHost = host;
        mWallpaper = wallpaper;
        mLooks = looks;
        mFramer = new WallpaperFramer(context, new WallpaperFramer.Host() {
            @Override public File picture() {
                return mWallpaper.depthPhoto();
            }

            @Override public boolean pageLeftOfHome() {
                return mHost.pageLeftOfHome();
            }

            @NonNull @Override public File output() {
                return mHost.framedOutput();
            }

            @Override public void mount(@Nullable View view) {
                mHost.mount(view);
            }

            @Override public void framed(boolean ok) {
                mHost.framed(ok);
            }

            @Override public void ended() {
                showCropOn(false);
            }
        });
    }

    // ------------------------------------------------------------------ the card

    @NonNull @Override public View build(@NonNull Context context, @NonNull Thing thing) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        root.setPadding(pad, pad, pad, dp(context, CRIMP_DP));
        mRoot = root;

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(context);
        title.setText(R.string.edit_mode_card_wallpaper);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTextColor(EditSurfaceLook.ink(context));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView crop = new ImageView(context);
        crop.setImageResource(R.drawable.ic_ms_crop);
        crop.setContentDescription(context.getString(R.string.edit_mode_wallpaper_crop));
        crop.setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8));
        crop.setClickable(true);
        crop.setOnClickListener(v -> toggleCrop());
        mCrop = crop;
        showCropOn(false);
        int size = dp(context, 40);
        head.addView(crop, new LinearLayout.LayoutParams(size, size));
        root.addView(head);

        FrameLayout frame = new FrameLayout(context);
        mPickerFrame = frame;
        root.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            dp(context, PICKER_HEIGHT_DP)));

        LinearLayout depth = new LinearLayout(context);
        depth.setOrientation(LinearLayout.VERTICAL);
        mDepthHolder = depth;
        root.addView(depth, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mountDepthRow();

        root.addView(mLooks.apply(context));
        return root;
    }

    @Override public void shown(@NonNull Thing thing) {
        mountDepthRow();
        if (mPage != null || mLoading || mRoot == null) return;
        mLoading = true;
        final int visit = mVisit;
        mHost.buildPicker(new AppearanceSurfaceController.Navigator() {
            @Override public boolean isLive() {
                return visit == mVisit;
            }

            // The card has no frame of its own to close or finish: edit mode's bar does both.
            @Override public void close() {
            }

            @Override public void done() {
            }

            @Override public void back() {
            }
        }, page -> onPage(visit, page));
    }

    @MainThread
    private void onPage(int visit, @NonNull AppearanceSurfaceController.OverviewPage page) {
        FrameLayout frame = mPickerFrame;
        if (visit != mVisit || frame == null) {
            mLoading = false;
            page.release();
            return;
        }
        mLoading = false;
        mPage = page;
        View root = page.root();
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
        frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        page.onShown();
    }

    @Override public void hidden() {
        // Another thing is selected: a framing in progress is cut as it stands.
        mFramer.end(true);
        showCropOn(false);
        AppearanceSurfaceController.OverviewPage page = mPage;
        if (page != null) page.onHidden();
    }

    @Override public void released() {
        mFramer.end(false);
        mVisit++;
        mLoading = false;
        AppearanceSurfaceController.OverviewPage page = mPage;
        mPage = null;
        if (page != null) {
            View root = page.root();
            if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
            page.onHidden();
            page.release();
        }
        mRoot = null;
        mPickerFrame = null;
        mDepthHolder = null;
        mCrop = null;
    }

    /** Mounts Depth effects' row under the photo controls (it may register after the card is built). */
    private void mountDepthRow() {
        LinearLayout holder = mDepthHolder;
        if (holder == null) return;
        View row = mWallpaper.depthRow();
        if (row == null) {
            if (holder.getChildCount() != 0) holder.removeAllViews();
            return;
        }
        if (row.getParent() == holder) return;
        if (row.getParent() instanceof ViewGroup) ((ViewGroup) row.getParent()).removeView(row);
        holder.removeAllViews();
        holder.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ---------------------------------------------------------------- crop and back

    private void toggleCrop() {
        if (mFramer.isOn()) {
            mFramer.end(true);
            showCropOn(false);
        } else {
            mFramer.start();
            showCropOn(true);
        }
    }

    /** The crop glyph's look carries its state: an accent disc while framing is on. */
    private void showCropOn(boolean on) {
        ImageView crop = mCrop;
        if (crop == null) return;
        Context context = crop.getContext();
        int ink = EditSurfaceLook.ink(context);
        int accent = EditSurfaceLook.accent(context);
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(on ? accent : (ink & 0x00FFFFFF) | (0x24 << 24));
        crop.setBackground(disc);
        crop.setImageTintList(ColorStateList.valueOf(on ? com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF) : ink));
        crop.setSelected(on);
    }

    /** Back before the card: the framing off without cutting, else the picker's own page back. */
    @MainThread
    public boolean back() {
        if (mFramer.isOn()) {
            mFramer.end(false);
            showCropOn(false);
            return true;
        }
        AppearanceSurfaceController.OverviewPage page = mPage;
        return page != null && page.consumeBack();
    }

    /** The picker's page while it is up; null otherwise. */
    @Nullable
    public AppearanceSurfaceController.OverviewPage page() {
        return mPage;
    }

    /** Whether a pick or framing step the picker launched has not answered yet. */
    public boolean awaitingResult() {
        AppearanceSurfaceController.OverviewPage page = mPage;
        return page != null && page.awaitingResult();
    }

    /**
     * Whether edit mode stays up through the launcher's stop: only while a pick or framing step
     * the card launched is out ({@code photoOut}: the photo picker's; {@code videoOut}: a video's
     * framing; {@code pageAwaiting}: one its page launched), so the answer finds it.
     */
    public static boolean staysThroughStop(boolean pickerUp, boolean photoOut, boolean videoOut,
                                           boolean pageAwaiting) {
        return pickerUp && (photoOut || videoOut || pageAwaiting);
    }

    // --------------------------------------------------------------- the provider

    @Nullable @Override public Thing hitTest(float x, float y) {
        return null;
    }

    @Override public void things(@NonNull List<Thing> out) {
    }

    /** Done commits a previewed video or shader; any other leaving lets {@link #released} put it back. */
    @MainThread
    @Override public void leaving(boolean done) {
        mFramer.end(false);
        AppearanceSurfaceController.OverviewPage page = mPage;
        if (done && page != null && page.hasPendingChanges()) page.commit(() -> { }, () -> { });
    }

    private static int dp(@NonNull Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /** For a test: whether the picker is on its way up. */
    boolean loading() {
        return mLoading;
    }
}
