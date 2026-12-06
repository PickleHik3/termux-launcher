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
 * <p>Done is the wallpaper's ({@link EditWallpaper#leaving}): the card hands it its part
 * ({@link EditWallpaper.Motion}), a previewed video, shader or Back to Photo, which Done commits
 * only when it is the last choice, and a crop still up, which Done cuts first. Leaving any other
 * way puts the preview back when the card lets go ({@link #released}). It is also a thing provider
 * with no things, only to hear the visit end.</p>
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

        /** Whether a framed picture is for the launcher alone (the picker's launcher card, not set on the phone). */
        boolean framedForLauncherAlone();
    }

    /** The picker's height in the card, dp, on Video and Shader (Photo measures its own). */
    static final int PICKER_HEIGHT_DP = 280;
    private static final int CRIMP_DP = 8;
    private static final int CARD_PAD_DP = 16;

    @NonNull private final Host mHost;
    @NonNull private final EditWallpaper mWallpaper;
    @NonNull private final Function<Context, View> mLooks;
    /** The Theme and Colours rows, after Depth effects (null: none). */
    @Nullable private final Function<Context, View> mTheme;
    @NonNull private final WallpaperFramer mFramer;

    @Nullable private LinearLayout mRoot;
    @Nullable private FrameLayout mPickerFrame;
    @Nullable private LinearLayout mDepthHolder;
    /** Where the picker's own last row (Also set as phone wallpaper) goes: after the looks. */
    @Nullable private LinearLayout mTrailHolder;
    @Nullable private ImageView mCrop;
    @Nullable private AppearanceSurfaceController.OverviewPage mPage;
    private boolean mLoading;
    /** The card is on screen (shown and not hidden since): only then does Back reach its page. */
    private boolean mShowing;
    /** Bumped on every release, so a late page of an older visit lets go at once. */
    private int mVisit;

    public WallpaperCard(@NonNull Context context, @NonNull Host host,
                         @NonNull EditWallpaper wallpaper, @NonNull Function<Context, View> looks) {
        this(context, host, wallpaper, looks, null, null, null, null);
    }

    /** With the Theme and Colours rows the card ends with, after Depth effects. */
    public WallpaperCard(@NonNull Context context, @NonNull Host host,
                         @NonNull EditWallpaper wallpaper, @NonNull Function<Context, View> looks,
                         @Nullable Function<Context, View> theme) {
        this(context, host, wallpaper, looks, theme, null, null, null);
    }

    /** With the framer's worker, main thread and pictures a test stands in (null: the app's). */
    WallpaperCard(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper,
                  @NonNull Function<Context, View> looks, @Nullable java.util.concurrent.Executor worker,
                  @Nullable java.util.concurrent.Executor main, @Nullable WallpaperFramer.Pictures pictures) {
        this(context, host, wallpaper, looks, null, worker, main, pictures);
    }

    WallpaperCard(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper,
                  @NonNull Function<Context, View> looks, @Nullable Function<Context, View> theme,
                  @Nullable java.util.concurrent.Executor worker,
                  @Nullable java.util.concurrent.Executor main, @Nullable WallpaperFramer.Pictures pictures) {
        mHost = host;
        mTheme = theme;
        mWallpaper = wallpaper;
        mLooks = looks;
        mFramer = new WallpaperFramer(context, new WallpaperFramer.Host() {
            @Override public File picture() {
                return mWallpaper.depthPhoto();
            }

            @Override public boolean pageLeftOfHome() {
                return mHost.pageLeftOfHome();
            }

            @Override public void mount(@Nullable View view) {
                mHost.mount(view);
            }

            // The cut is made on the wallpaper's worker within this visit: a pick like any other.
            @Override public void cut(@NonNull EditWallpaper.Cut cut) {
                mWallpaper.tryCut(cut, mHost.framedForLauncherAlone());
            }

            @Override public void ended() {
                showCropOn(false);
            }
        }, worker, main, pictures);
        mWallpaper.setMotion(new EditWallpaper.Motion() {
            @Override public void beforeLeaving(boolean done) {
                // Done keeps a crop still up: it is cut first and is the newest pick.
                mFramer.end(done);
                showCropOn(false);
            }

            @Override public boolean pending() {
                AppearanceSurfaceController.OverviewPage page = mPage;
                return page != null && page.hasPendingChanges();
            }

            @Override public void commit() {
                AppearanceSurfaceController.OverviewPage page = mPage;
                if (page != null) page.commit(() -> { }, () -> { });
            }

            // A photo tried (or undone) while the crop is up: the crop frames the one now shown.
            @Override public void shown(@Nullable File tried) {
                mFramer.reframe();
            }
        });
    }

    // ------------------------------------------------------------------ the card

    @NonNull @Override public View build(@NonNull Context context, @NonNull Thing thing) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, CARD_PAD_DP);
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
        // A width that arrives after the card opens refits the height (posted: no layout from layout).
        frame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.post(this::fitPickerHeight);
        });
        root.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            dp(context, PICKER_HEIGHT_DP)));

        // Dim and Drift, then Depth effects, then Theme and Colours, then the phone-wallpaper switch.
        root.addView(mLooks.apply(context));
        LinearLayout depth = new LinearLayout(context);
        depth.setOrientation(LinearLayout.VERTICAL);
        mDepthHolder = depth;
        // Starts on the tab the card opens on; fitPickerHeight keeps it right after.
        if (!showsDepthRow(openingKind(context))) depth.setVisibility(View.GONE);
        root.addView(depth, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mountDepthRow();
        if (mTheme != null) root.addView(mTheme.apply(context));
        LinearLayout trail = new LinearLayout(context);
        trail.setOrientation(LinearLayout.VERTICAL);
        mTrailHolder = trail;
        root.addView(trail, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    @Override public void shown(@NonNull Thing thing) {
        mShowing = true;
        mountDepthRow();
        if (mPage != null || mLoading || mRoot == null) return;
        mLoading = true;
        final int visit = mVisit;
        mHost.buildPicker(new AppearanceSurfaceController.Navigator() {
            @Override public boolean isLive() {
                return visit == mVisit;
            }

            // The card has no frame of its own to close or finish: edit mode's bar does both. A
            // picker that could not load closes: the next show builds it again.
            @Override public void close() {
                if (visit == mVisit && mPage == null) mLoading = false;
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
        page.setContentChangedListener(this::fitPickerHeight);
        View root = page.root();
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
        frame.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        fitPickerHeight();
        LinearLayout trail = mTrailHolder;
        View row = page.trailingRow();
        if (trail != null && row != null) {
            if (row.getParent() instanceof ViewGroup) ((ViewGroup) row.getParent()).removeView(row);
            trail.removeAllViews();
            trail.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        page.onShown();
    }

    /** Sets the picker frame's height for what Photo shows; compared first, so nothing relays out for the same one. */
    private void fitPickerHeight() {
        FrameLayout frame = mPickerFrame;
        AppearanceSurfaceController.OverviewPage page = mPage;
        if (frame == null || page == null) return;
        Context context = frame.getContext();
        // Photo is as tall as its own controls need; Video and Shader fill the fixed height.
        int width = frame.getWidth() > 0 ? frame.getWidth()
            : context.getResources().getDisplayMetrics().widthPixels - 2 * dp(context, CARD_PAD_DP);
        int content = page.contentHeightPx(width);
        int height = content >= 0 ? content : dp(context, PICKER_HEIGHT_DP);
        // Depth effects is built from a photo's cut-out: its row shows with Photo only.
        LinearLayout depth = mDepthHolder;
        int depthVisibility = showsDepthRow(content) ? View.VISIBLE : View.GONE;
        if (depth != null && depth.getVisibility() != depthVisibility) depth.setVisibility(depthVisibility);
        ViewGroup.LayoutParams params = frame.getLayoutParams();
        if (params == null || params.height == height) return;
        params.height = height;
        frame.setLayoutParams(params);
    }

    @Override public void hidden() {
        mShowing = false;
        // Another thing is selected: a framing in progress is cut as it stands.
        mFramer.end(true);
        showCropOn(false);
        AppearanceSurfaceController.OverviewPage page = mPage;
        if (page != null) page.onHidden();
    }

    @Override public void released() {
        mShowing = false;
        mFramer.end(false);
        mVisit++;
        mLoading = false;
        AppearanceSurfaceController.OverviewPage page = mPage;
        mPage = null;
        if (page != null) {
            page.setContentChangedListener(null);
            View root = page.root();
            if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
            page.onHidden();
            page.release();
        }
        mRoot = null;
        mPickerFrame = null;
        mDepthHolder = null;
        mTrailHolder = null;
        mCrop = null;
    }

    /** The tab the card opens on: the stored wallpaper's kind where motion runs, else Photo; Photo when unreadable. */
    @NonNull
    private static com.termux.app.chrome.scene.WallpaperMotion.Kind openingKind(@NonNull Context context) {
        try {
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences p =
                com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(
                    context.getApplicationContext(), false);
            if (p == null) return com.termux.app.chrome.scene.WallpaperMotion.Kind.PHOTO;
            return LiveSceneLogic.startKind(
                com.termux.app.chrome.scene.ShaderStore.readMotion(p.getSharedPreferences()),
                com.termux.app.chrome.scene.LiveWallpaperChoice.isSupported());
        } catch (RuntimeException e) {
            return com.termux.app.chrome.scene.WallpaperMotion.Kind.PHOTO;
        }
    }

    /** Depth effects shows on the Photo tab only. */
    static boolean showsDepthRow(@NonNull com.termux.app.chrome.scene.WallpaperMotion.Kind openingKind) {
        return openingKind == com.termux.app.chrome.scene.WallpaperMotion.Kind.PHOTO;
    }

    /** Depth effects shows on the Photo tab only: {@code pickerContentPx} is -1 on Video and Shader. */
    static boolean showsDepthRow(int pickerContentPx) {
        return pickerContentPx >= 0;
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

    /**
     * Back before the card: the framing off without cutting, else the picker's own page back;
     * nothing while the card is not the one on screen.
     */
    @MainThread
    public boolean back() {
        if (!mShowing) return false;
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

    /**
     * The visit ends. Done already ran through the wallpaper ({@link EditWallpaper#leaving} commits
     * the last choice, this card's part included); any other leaving lets {@link #released} put a
     * previewed video or shader back.
     */
    @MainThread
    @Override public void leaving(boolean done) {
        mFramer.end(false);
    }

    private static int dp(@NonNull Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /** For a test: whether the picker is on its way up. */
    boolean loading() {
        return mLoading;
    }

    /** For a test: the crop's framer. */
    @NonNull
    WallpaperFramer framer() {
        return mFramer;
    }
}
