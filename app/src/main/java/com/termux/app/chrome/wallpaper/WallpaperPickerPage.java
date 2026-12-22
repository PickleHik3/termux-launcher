package com.termux.app.chrome.wallpaper;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.termux.R;
import com.termux.app.layouteditor.EditorM3;
import com.termux.app.surfaces.AppearanceSurfaceController;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The Appearance surface's Overview (it began as the wallpaper picker page): the fixed heading
 * Appearance, two slot previews (Lock, then Home, each under a small label) in a snap pager over
 * the thumbnail strip.
 *
 * <p>The page reads and writes the slots only through {@link Slots}, which in the app wraps
 * {@link WallpaperSlots}; it never names WallpaperManager or a slot preference. Tapping a
 * thumbnail sets the centred slot's pending choice and previews it there. Swiping keeps each
 * slot's pending choice. The surface's Done applies each card's own pending choice to its own slot
 * ({@link #commit}); Back and HOME ask first when one is pending.</p>
 *
 * <p>It is a page of the surface ({@link AppearanceSurfaceController.OverviewPage}), not a
 * window: built once per session, hidden (not destroyed) while Look, Layout or Icons shows, and
 * released when the surface closes. What it reads from disk (the slots, the recent photos) is read
 * off the main thread ({@link #load}, then {@link Io}). Look, Layout and Icon pack go to
 * the surface through {@link Listener}; Photo… hands the host a {@link ReturnState} and the page
 * stays up under Android's photo picker and the crop. The cropped photo comes back as that slot's
 * pending choice ({@link #takePhoto}), previewed in its card and set only by Done; an activity
 * rebuilt during the crop opens a new page from the {@link ReturnState} instead
 * ({@link ReturnState#withPhoto}). Leaving without Done discards a pending photo's file.</p>
 *
 * <p>Photos are first-class on every API level: a slot holding a photo shows it in its card, and
 * the strip holds Same as Home (Lock only) then the photos last applied, evenly spaced across the
 * row; edit mode's card holds the app's own wallpapers ({@link TrmxWallpapers}) in a row under
 * them. More settings opens the old Look page.</p>
 *
 * <p>While the launcher is not the phone's home app the pager holds one card instead, the Home
 * slot labelled as the launcher's own, with "Also set as phone wallpaper" under it: unticked
 * (the default, remembered), Done sets the picture for the launcher alone
 * ({@link Slots#applyAppOnly}); ticked, it goes to the phone as a Home apply always did.</p>
 *
 * <p>Tests build the page on its own with
 * {@link #WallpaperPickerPage(Context, Slots, Listener, Runnable, ReturnState)}, which loads
 * synchronously.</p>
 */
public final class WallpaperPickerPage implements AppearanceSurfaceController.OverviewPage {

    /** The page's one door to the slots. The app's is {@link #systemSlots}; tests pass a fake. */
    public interface Slots {
        @NonNull WallpaperSlots.State read();

        void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                   @Nullable WallpaperSlots.Callback cb);

        /** The recent photos, newest first. */
        @NonNull
        default List<File> recents() {
            return Collections.emptyList();
        }

        /** The app's own wallpapers as files, by id ({@link TrmxWallpapers}). Blocking. */
        @WorkerThread
        @NonNull
        default Map<String, File> trmx() {
            return Collections.emptyMap();
        }

        /** A pending photo the page will not apply: its file goes (only a pending file ever does). */
        default void discardPhoto(@NonNull File photo) {}

        /**
         * Whether the launcher is the phone's home app: the page shows the Home and Lock pair only
         * then, and otherwise the launcher's own card. Read off the main thread, with the slots.
         */
        default boolean isHomeApp() {
            return true;
        }

        /** The remembered "Also set as phone wallpaper". */
        default boolean alsoSetPhone() {
            return false;
        }

        default void setAlsoSetPhone(boolean on) {}

        /** Sets {@code choice}'s picture for the launcher alone; the phone's wallpapers stay. */
        default void applyAppOnly(@NonNull WallpaperSlots.Choice choice, @Nullable WallpaperSlots.Callback cb) {
            if (cb != null) cb.onDone(false, "unsupported");
        }
    }

    /** What the host does. Every call is on the main thread. */
    public interface Listener {
        /**
         * Photo… was tapped for {@code slot}; the page stays up. Run the photo picker and the crop,
         * then hand the result to {@link #takePhoto}. Should the page be gone by then (the
         * activity was rebuilt), open the surface again with
         * {@link ReturnState#withPhoto}{@code (back, …)}, or with {@code back} itself when the
         * pick or the crop was cancelled.
         */
        void onPickPhoto(@NonNull WallpaperSlots.Slot slot, @NonNull ReturnState back);

        /** Apply succeeded for {@code slot}; the page stays open. Home refreshes the glass. */
        void onApplied(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice);

        /** The Look shortcut: the surface shows the editor in its Look mode. */
        void onOpenLook();

        /** The Icon pack shortcut: the surface shows the Icons page. */
        void onOpenIcons();
    }

    /** What the page comes back to after Photo…: the centred slot and both pending choices. */
    public static final class ReturnState {
        @NonNull public final WallpaperSlots.Slot centred;
        @NonNull public final WallpaperSlots.Choice pendingHome;
        @NonNull public final WallpaperSlots.Choice pendingLock;

        public ReturnState(@NonNull WallpaperSlots.Slot centred, @NonNull WallpaperSlots.Choice pendingHome,
                           @NonNull WallpaperSlots.Choice pendingLock) {
            this.centred = centred;
            this.pendingHome = pendingHome;
            this.pendingLock = pendingLock;
        }

        /**
         * {@code back} with the cropped {@code photo} as {@code slot}'s pending choice, centred on
         * that slot. With no {@code back} (the activity was recreated during the crop) the other
         * slot keeps what {@code stored} has.
         */
        @NonNull
        public static ReturnState withPhoto(@Nullable ReturnState back, @NonNull WallpaperSlots.Slot slot,
                                            @NonNull File photo, @NonNull WallpaperSlots.State stored) {
            WallpaperSlots.Choice home = back != null ? back.pendingHome : stored.home;
            WallpaperSlots.Choice lock = back != null ? back.pendingLock : stored.lock;
            WallpaperSlots.Choice picked = WallpaperSlots.Choice.photo(photo);
            if (slot == WallpaperSlots.Slot.HOME) home = picked;
            else lock = picked;
            return new ReturnState(slot, home, lock);
        }

        /**
         * A fresh page centred on {@code slot}, with nothing pending: where the Appearance surface
         * reopens when it remembers the card the person last had in the middle.
         */
        @NonNull
        public static ReturnState centredOn(@NonNull WallpaperSlots.Slot slot, @NonNull Loaded loaded) {
            return new ReturnState(slot, loaded.state.home, loaded.state.lock);
        }
    }

    /** {@link WallpaperSlots} for this activity. */
    @NonNull
    public static Slots systemSlots(@NonNull Activity activity) {
        return new Slots() {
            @NonNull @Override public WallpaperSlots.State read() {
                return WallpaperSlots.read(activity);
            }

            @Override public void apply(@NonNull WallpaperSlots.Slot slot,
                                        @NonNull WallpaperSlots.Choice choice,
                                        @Nullable WallpaperSlots.Callback cb) {
                WallpaperSlots.apply(activity, slot, choice, cb);
            }

            @NonNull @Override public List<File> recents() {
                return WallpaperSlots.recentPhotos(activity);
            }

            @NonNull @Override public Map<String, File> trmx() {
                return TrmxWallpapers.portraits(activity);
            }

            @Override public void discardPhoto(@NonNull File photo) {
                WallpaperSlots.discardPendingPhoto(activity, photo);
            }

            @Override public boolean isHomeApp() {
                return WallpaperSlots.launcherIsHomeApp(activity);
            }

            @Override public boolean alsoSetPhone() {
                return WallpaperSlots.alsoSetPhone(activity);
            }

            @Override public void setAlsoSetPhone(boolean on) {
                WallpaperSlots.setAlsoSetPhone(activity, on);
            }

            @Override public void applyAppOnly(@NonNull WallpaperSlots.Choice choice,
                                               @Nullable WallpaperSlots.Callback cb) {
                WallpaperSlots.applyAppOnly(activity, choice, cb);
            }
        };
    }

    /**
     * Runs slow reads off the main thread and hands the result back on it. The surface's is
     * {@link #background}; tests run both halves inline.
     */
    public interface Io {
        <T> void run(@NonNull Supplier<T> work, @NonNull Consumer<T> onMain);

        default void shutdown() {}

        /** Both halves inline, on the calling thread. */
        Io INLINE = new Io() {
            @Override public <T> void run(@NonNull Supplier<T> work, @NonNull Consumer<T> onMain) {
                onMain.accept(work.get());
            }
        };

        /** One daemon thread, results posted to the main looper. */
        @NonNull
        static Io background() {
            final Handler main = new Handler(Looper.getMainLooper());
            final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "wallpaper-picker-io");
                t.setDaemon(true);
                return t;
            });
            return new Io() {
                @Override public <T> void run(@NonNull Supplier<T> work, @NonNull Consumer<T> onMain) {
                    try {
                        executor.execute(() -> {
                            T result = null;
                            try {
                                result = work.get();
                            } catch (RuntimeException e) {
                                Logger.logStackTraceWithMessage(LOG_TAG, "A background read failed", e);
                            }
                            final T value = result;
                            main.post(() -> onMain.accept(value));
                        });
                    } catch (RejectedExecutionException ignored) {
                        // Released while this was being asked: nothing wants the answer.
                    }
                }

                @Override public void shutdown() {
                    executor.shutdown();
                }
            };
        }
    }

    /**
     * What the page needs from disk before it can draw: the slots and the recent photos. Read by
     * {@link #load} off the main thread.
     */
    public static final class Loaded {
        @NonNull final WallpaperSlots.State state;
        @NonNull final List<File> recents;
        /** The launcher is the home app: the Home and Lock pair; otherwise the launcher's own card. */
        final boolean homeApp;
        /** The remembered "Also set as phone wallpaper". */
        final boolean alsoPhone;
        /** {@link Slots#trmx}. */
        @NonNull final Map<String, File> trmx;

        Loaded(@NonNull WallpaperSlots.State state, @NonNull List<File> recents) {
            this(state, recents, true, false, Collections.emptyMap());
        }

        Loaded(@NonNull WallpaperSlots.State state, @NonNull List<File> recents, boolean homeApp,
               boolean alsoPhone, @NonNull Map<String, File> trmx) {
            this.state = state;
            this.recents = recents;
            this.homeApp = homeApp;
            this.alsoPhone = alsoPhone;
            this.trmx = trmx;
        }
    }

    /**
     * Reads everything the page opens with. Blocking: the surface calls it on its worker, tests
     * call it inline.
     */
    @WorkerThread
    @NonNull
    public static Loaded load(@NonNull Slots slots) {
        WallpaperSlots.State state;
        try {
            state = slots.read();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the wallpaper slots failed", e);
            state = new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
        }
        List<File> recents;
        try {
            recents = slots.recents();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the recent photos failed", e);
            recents = Collections.emptyList();
        }
        boolean homeApp = true;
        boolean alsoPhone = false;
        try {
            homeApp = slots.isHomeApp();
            alsoPhone = slots.alsoSetPhone();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the home app failed", e);
        }
        Map<String, File> trmx = Collections.emptyMap();
        try {
            trmx = slots.trmx();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the app's wallpapers failed", e);
        }
        return new Loaded(state, new ArrayList<>(recents), homeApp, alsoPhone, trmx);
    }

    private static final String LOG_TAG = "WallpaperPickerPage";
    private static final int THUMB_HEIGHT_DP = 112;
    private static final int CARD_VERTICAL_PAD_DP = 8;
    private static final int CARD_GAP_DP = 12;
    /** The small label over each preview card, and the gap under it. */
    private static final int CARD_LABEL_DP = 24;
    private static final int CARD_LABEL_GAP_DP = 2;
    private static final float CARD_MAX_WIDTH_FRACTION = 0.62f;
    private static final int TILE_STROKE_DP = 3;
    /** The card's picture grid: tile size and how many stand in a row. */
    private static final int GRID_TILE_W_DP = 56;
    private static final int GRID_TILE_H_DP = 72;
    /** The gap between two tiles of the card's grid, dp. */
    private static final int GRID_GAP_DP = 8;
    static final int GRID_COLUMNS = 5;
    /** Height over width of a tile in the card's grid. */
    static final float GRID_TILE_RATIO = GRID_TILE_H_DP / (float) GRID_TILE_W_DP;
    /** The corner radius of a tile in the card's grid (the theme's medium corner), dp. */
    static final int GRID_TILE_CORNER_DP = 12;

    /** The width of one of the card grid's tiles in a row {@code rowWidth} px wide. */
    static int gridTileWidth(int rowWidth, float density) {
        return Math.max(1, (rowWidth - (GRID_COLUMNS - 1) * Math.round(GRID_GAP_DP * density)) / GRID_COLUMNS);
    }

    /** Pager positions: Lock first. */
    static final int POS_LOCK = 0;
    static final int POS_HOME = 1;

    private final Context mContext;
    private final Slots mSlots;
    private final Listener mListener;
    /** The back arrow: the surface closes. */
    private final Runnable mClose;
    private final Io mIo;
    private final float mDensity;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final WallpaperThumbs mThumbs;

    private final View mRoot;
    private final LinearProgressIndicator mProgress;
    private final RecyclerView mPager;
    private final LinearLayoutManager mPagerLayout;
    private final PagerSnapHelper mSnap = new PagerSnapHelper();
    private final LinearLayout mStrip;
    private final MaterialButton mPhoto;
    private final View mStripCard;
    /** "Set your wallpaper here…": shown while the launcher's own wallpaper is not on screen. */
    private final View mGlassHint;
    /**
     * The launcher is not the home app: one card (the Home slot, labelled as the launcher's own)
     * and under it {@link #mAlsoPhone}. Fixed for the page's life.
     */
    private final boolean mLauncherOnly;
    /** "Also set as phone wallpaper": unticked, the launcher's card goes to the launcher alone. */
    private final CompoundButton mAlsoPhone;
    @Nullable private Drawable mBackground;

    @NonNull private WallpaperSlots.State mStored;
    /** Pending choices by {@link WallpaperSlots.Slot#ordinal()}. */
    private final WallpaperSlots.Choice[] mPending = new WallpaperSlots.Choice[2];
    /** The page opens on Home: what the user does first goes to the home screen. */
    @NonNull private WallpaperSlots.Slot mCentred = WallpaperSlots.Slot.HOME;
    private boolean mBusy;
    /** The page was built from a return state holding a picked photo (a photo trip came back). */
    private boolean mRestored;
    /** The surface closed: nothing here may touch a view or a callback any more. */
    private boolean mReleased;
    /** On screen. False while another page shows. */
    private boolean mShown = true;
    /** Out for Photo…: a page let go meanwhile keeps its pending photos for the next one. */
    private boolean mHandedOff;
    /** Held busy by the surface after its apply, while the new colours land. */
    private boolean mHeld;
    private final WallpaperPreviewView[] mCards = new WallpaperPreviewView[2];
    /**
     * Per pager position: the card's picture has arrived, or there is none to wait for (no file,
     * a decode that failed). A card that holds its placeholder glyph only while it loads.
     */
    private final boolean[] mPictureSettled = new boolean[2];
    /** What {@link #whenReady} runs once the centred card can draw; null when nothing waits. */
    @Nullable private Runnable mWhenReady;
    @Nullable private ViewTreeObserver.OnGlobalLayoutListener mReadyListener;
    private int mCardW;
    private int mCardH;
    /** Strip thumbnail size: shrunk to fit the row once its width is known ({@link #fitStripThumbs}). */
    private int mThumbW;
    private int mThumbH;
    private List<File> mStripRecents = Collections.emptyList();
    private int mStripFitWidth = -1;
    /** The app's own wallpapers, offered in the card's grid. */
    private final Map<String, File> mTrmx;

    /** The strip's tiles, in order: Same as Home first, then the recently applied photos. */
    private final List<Tile> mTiles = new ArrayList<>();
    @Nullable private Tile mSameAsHomeTile;
    private int mRecentTiles;

    private static final class Tile {
        @NonNull final WallpaperSlots.Choice choice;
        @NonNull final View view;
        @NonNull final ShapeableImageView image;

        Tile(@NonNull WallpaperSlots.Choice choice, @NonNull View view, @NonNull ShapeableImageView image) {
            this.choice = choice;
            this.view = view;
            this.image = image;
        }
    }

    @VisibleForTesting
    public WallpaperPickerPage(@NonNull Context context, @NonNull Slots slots, @NonNull Listener listener,
                               @NonNull Runnable close) {
        this(context, slots, listener, close, null);
    }

    @VisibleForTesting
    public WallpaperPickerPage(@NonNull Context context, @NonNull Slots slots, @NonNull Listener listener,
                               @NonNull Runnable close, @Nullable ReturnState restore) {
        this(context, slots, listener, close, restore, new WallpaperThumbs());
    }

    /** Loads on the calling thread: what a test wants. The app builds the page with {@link #load} and {@link Io#background}. */
    @VisibleForTesting
    public WallpaperPickerPage(@NonNull Context context, @NonNull Slots slots, @NonNull Listener listener,
                               @NonNull Runnable close, @Nullable ReturnState restore,
                               @NonNull WallpaperThumbs thumbs) {
        this(context, slots, listener, close, restore, thumbs, load(slots), Io.INLINE);
    }

    public WallpaperPickerPage(@NonNull Context context, @NonNull Slots slots, @NonNull Listener listener,
                               @NonNull Runnable close, @Nullable ReturnState restore,
                               @NonNull WallpaperThumbs thumbs, @NonNull Loaded loaded, @NonNull Io io) {
        mContext = context;
        mSlots = slots;
        mListener = listener;
        mThumbs = thumbs;
        mClose = close;
        mIo = io;
        mDensity = context.getResources().getDisplayMetrics().density;
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        mThumbH = dp(THUMB_HEIGHT_DP);
        mThumbW = WallpaperPickerLogic.thumbWidth(mThumbH, dm.widthPixels, dm.heightPixels);

        mTrmx = loaded.trmx;
        mStored = loaded.state;
        mLauncherOnly = !loaded.homeApp;
        mPending[WallpaperSlots.Slot.HOME.ordinal()] = mStored.home;
        mPending[WallpaperSlots.Slot.LOCK.ordinal()] = mStored.lock;
        mRestored = restore != null && (WallpaperPickerLogic.photoWithPicture(restore.pendingHome)
            || WallpaperPickerLogic.photoWithPicture(restore.pendingLock));
        if (restore != null) {
            mPending[WallpaperSlots.Slot.HOME.ordinal()] = restore.pendingHome;
            mPending[WallpaperSlots.Slot.LOCK.ordinal()] = restore.pendingLock;
            mCentred = restore.centred;
        }
        // The launcher's own card is the Home slot; there is no Lock card to stand on.
        if (mLauncherOnly) mCentred = WallpaperSlots.Slot.HOME;

        mRoot = LayoutInflater.from(context).inflate(R.layout.wallpaper_picker_page, null, false);
        mStripCard = mRoot.findViewById(R.id.wallpaper_picker_strip_card);
        mProgress = mRoot.findViewById(R.id.wallpaper_picker_progress);
        mPager = mRoot.findViewById(R.id.wallpaper_picker_pager);
        mStrip = mRoot.findViewById(R.id.wallpaper_picker_strip);
        mPhoto = mRoot.findViewById(R.id.wallpaper_picker_photo);
        mGlassHint = mRoot.findViewById(R.id.wallpaper_picker_glass_hint);
        mAlsoPhone = mRoot.findViewById(R.id.wallpaper_picker_also_phone);
        applyGlassHint();
        bindAlsoPhone(loaded.alsoPhone);

        // The bar (back, the Wallpaper | Look | Layout pill, Done) is the surface's shared frame:
        // Done applies what the cards hold; the page has nothing above or under them but the strip.
        mPhoto.setOnClickListener(v -> pickPhoto());

        mPagerLayout = new LinearLayoutManager(context, RecyclerView.HORIZONTAL, false);
        mPager.setLayoutManager(mPagerLayout);
        mPager.setAdapter(new CardAdapter());
        // Start laid out at the centred card (Home): the first layout pass must not centre the
        // Lock card at position 0, which is bound and played for a frame before sizeCards scrolls.
        mPagerLayout.scrollToPositionWithOffset(posOf(mCentred), 0);
        mSnap.attachToRecyclerView(mPager);
        mPager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                // A layout pass reports a scroll too, before the side padding that centres the
                // cards is set, and Home can be nearest the middle then: follow real scrolls only.
                if (rv.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) return;
                centreFromScroll();
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) centreFromScroll();
            }
        });
        mPager.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) sizeCards(r - l, b - t);
        });

        buildStrip(loaded.recents);
        mStrip.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitStripThumbs(r - l));
        applyCentred();
    }

    // --- the surface's page ---

    @NonNull
    @Override
    public CharSequence title() {
        return mContext.getString(R.string.wallpaper_picker_title);
    }

    /** On screen again (or for the first time). */
    @Override
    public void onShown() {
        if (mReleased) return;
        mShown = true;
    }

    /** Another page is showing; nothing is released. */
    @Override
    public void onHidden() {
        if (mReleased) return;
        mShown = false;
    }

    /**
     * The centred card once it stands at its real size. Before the cards are sized they are bound
     * at 1x1 px, and a hop that grew the launcher's frame out of that rect started it at a
     * thousandth of its size; null then, and the frame grows from full size instead.
     */
    @Nullable
    public View sharedCard() {
        WallpaperPreviewView card = card(mCentred);
        if (card == null) card = card(WallpaperSlots.Slot.HOME);
        if (card == null) card = card(WallpaperSlots.Slot.LOCK);
        return card != null && isSized(card) ? card : null;
    }

    private boolean isSized(@NonNull View card) {
        return mCardW > 0 && card.getWidth() == mCardW && card.getHeight() == mCardH;
    }

    /**
     * Runs {@code ready} once the centred card stands at its size with its picture (or with
     * nothing to load): the first layout pass binds the cards before they are sized, and a page
     * shown then is empty. Runs at once when it already can; the surface bounds the wait.
     */
    @Override
    public void whenReady(@NonNull Runnable ready) {
        if (mReleased) return;
        mWhenReady = ready;
        if (checkReady()) return;
        if (mReadyListener == null) {
            mReadyListener = this::checkReady;
            mPager.getViewTreeObserver().addOnGlobalLayoutListener(mReadyListener);
        }
    }

    /** Runs the waiting {@link #whenReady} when the centred card can draw. Never inside a layout pass's bind. */
    private boolean checkReady() {
        Runnable ready = mWhenReady;
        if (mReleased || ready == null) {
            dropReadyListener();
            return false;
        }
        int pos = posOf(mCentred);
        WallpaperPreviewView card = pos < 0 ? null : mCards[pos];
        if (card == null || !isSized(card) || !mPictureSettled[pos]) return false;
        mWhenReady = null;
        dropReadyListener();
        ready.run();
        return true;
    }

    private void dropReadyListener() {
        ViewTreeObserver.OnGlobalLayoutListener listener = mReadyListener;
        mReadyListener = null;
        if (listener == null) return;
        ViewTreeObserver observer = mPager.getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnGlobalLayoutListener(listener);
    }

    @NonNull
    public List<View> leavingViews() {
        return Collections.singletonList(mStripCard);
    }

    @NonNull
    public List<View> fadingViews() {
        return Arrays.asList(mProgress, mPager);
    }

    public void setBackgroundAlpha(float alpha) {
        if (mBackground == null) {
            Drawable background = mRoot.getBackground();
            if (background == null) return;
            mBackground = background.mutate();
        }
        mBackground.setAlpha(Math.round(255f * Math.max(0f, Math.min(1f, alpha))));
    }

    @NonNull
    public View root() {
        return mRoot;
    }

    /** The card standing in the middle: the one Photo… and the strip act on. */
    @NonNull
    public WallpaperSlots.Slot centredSlot() {
        return mCentred;
    }

    @Nullable
    @Override
    public String centredSlotName() {
        return mCentred.name();
    }

    /** The photo picker for the centred card: the Photo button, or a tap on an empty card. */
    private void pickPhoto() {
        if (mBusy || mReleased) return;
        WallpaperSlots.Slot slot = mCentred;
        ReturnState back = returnState();
        // The page stays up under the pick; the host hands the cropped photo to takePhoto.
        mHandedOff = true;
        mListener.onPickPhoto(slot, back);
    }

    /**
     * The photo pick for {@code slot} ended: {@code photo}, cropped, becomes that card's pending
     * choice and the card comes to the middle; null (cancelled) leaves the page as it was.
     */
    @MainThread
    public void takePhoto(@NonNull WallpaperSlots.Slot slot, @Nullable File photo) {
        mHandedOff = false;
        if (mReleased || photo == null) return;
        WallpaperSlots.Slot target = mLauncherOnly ? WallpaperSlots.Slot.HOME : slot;
        mPending[target.ordinal()] = WallpaperSlots.Choice.photo(photo);
        refreshCards();
        refreshSameAsHomeThumb();
        centre(target);
        refreshSelection();
        applyNow(target);
    }

    /**
     * The page as edit mode's Wallpaper card holds it: the live screen is the preview, so the Lock
     * and Home cards go, the page draws on the card's glass, and a pick (a thumbnail, or a photo
     * from Android's picker) is tried at once instead of waiting for a Done.
     */
    @MainThread
    public void forCard() {
        mApplyAtOnce = true;
        mPager.setVisibility(View.GONE);
        mProgress.setVisibility(View.GONE);
        mRoot.setBackground(null);
        // The strip is the card's picture grid: no panel, no Choose photo button (the grid's last
        // tile is the picker's door), no glass hint, and "Also set as phone wallpaper" moves to the
        // card's own rows ({@link #alsoPhoneRow}).
        if (mPhoto.getParent() instanceof View) ((View) mPhoto.getParent()).setVisibility(View.GONE);
        mGlassHint.setVisibility(View.GONE);
        mRoot.findViewById(R.id.wallpaper_picker_app_only_row).setVisibility(View.GONE);
        if (mStripCard instanceof com.google.android.material.card.MaterialCardView) {
            com.google.android.material.card.MaterialCardView panel =
                (com.google.android.material.card.MaterialCardView) mStripCard;
            panel.setCardBackgroundColor(0);
            panel.setStrokeWidth(0);
            panel.setCardElevation(0f);
        }
        ViewGroup.MarginLayoutParams panelMargins = (ViewGroup.MarginLayoutParams) mStripCard.getLayoutParams();
        panelMargins.setMargins(0, dp(8), 0, 0);
        // The layout's 16dp side margins are relative (start/end) and would win over setMargins.
        panelMargins.setMarginStart(0);
        panelMargins.setMarginEnd(0);
        mStripCard.setLayoutParams(panelMargins);
        if (mStripCard instanceof ViewGroup && ((ViewGroup) mStripCard).getChildCount() > 0) {
            ((ViewGroup) mStripCard).getChildAt(0).setPadding(0, 0, 0, 0);
        }
        mStrip.setPadding(0, 0, 0, 0);
        mStrip.setOrientation(LinearLayout.VERTICAL);
        mThumbW = dp(GRID_TILE_W_DP);
        mThumbH = dp(GRID_TILE_H_DP);
        buildStrip(mStripRecents);
        applyCentred();
        // Rebuilt while Android's picker or the framing was out: the photo it returned came back
        // as this page's pending choice, and is tried now like one handed to takePhoto.
        if (mRestored && hasPendingChanges()) applyNow(mCentred);
    }

    /** A pick is tried at once (the page sits in edit mode's card). */
    private boolean mApplyAtOnce;

    /** Whether a picture picked here now is for the launcher alone: its one card, not set on the phone. */
    public boolean forLauncherAlone() {
        return mLauncherOnly && !mAlsoPhone.isChecked();
    }

    /**
     * Tries {@code slot}'s pick at once (the page sits in edit mode's card). Only that slot: the
     * other one's pending choice is what the page last read, which a Home try may have moved (a
     * Lock that follows Home reads as the phone's own under an app-only Home), and is no pick.
     */
    private void applyNow(@NonNull WallpaperSlots.Slot slot) {
        if (!mApplyAtOnce || mReleased || mBusy) return;
        if (mLauncherOnly) {
            commitPending(() -> { }, () -> { });
            return;
        }
        if (!WallpaperPickerLogic.pendingApplies(slot, mPending[slot.ordinal()], stored(slot))) return;
        setBusy(true);
        applyPending(slot, () -> {
            if (mReleased) return;
            setBusy(false);
            refreshCards();
            refreshSameAsHomeThumb();
            refreshSelection();
        }, () -> { });
    }

    /** Where the page is now, for {@link Listener#onOpenLook}. */
    @NonNull
    ReturnState returnState() {
        return new ReturnState(mCentred, mPending[WallpaperSlots.Slot.HOME.ordinal()],
            mPending[WallpaperSlots.Slot.LOCK.ordinal()]);
    }

    /** The pending choice for {@code slot}. */
    @NonNull
    WallpaperSlots.Choice pending(@NonNull WallpaperSlots.Slot slot) {
        return mPending[slot.ordinal()];
    }

    /** Centres {@code slot}'s card, as a swipe that settled there would. */
    @MainThread
    public void centre(@NonNull WallpaperSlots.Slot slot) {
        int pos = posOf(slot);
        if (pos < 0) return;
        if (mCardW > 0) {
            // The neighbour is already in view, so a plain smoothScrollToPosition would not move:
            // scroll by the snap helper's own distance to centre it.
            View target = mPagerLayout.findViewByPosition(pos);
            int[] d = target == null ? null : mSnap.calculateDistanceToFinalSnap(mPagerLayout, target);
            if (d != null) mPager.smoothScrollBy(d[0], d[1]);
            else mPagerLayout.scrollToPositionWithOffset(pos, 0);
        }
        setCentred(slot);
    }

    /** A tap on the strip tile for {@code choice}, as the user would. */
    @MainThread
    void choose(@NonNull WallpaperSlots.Choice choice) {
        if (mBusy || mReleased) return;
        if (choice.sameAsHome && mCentred != WallpaperSlots.Slot.LOCK) return;
        mPending[mCentred.ordinal()] = choice;
        refreshCards();
        refreshSameAsHomeThumb();
        refreshSelection();
        applyNow(mCentred);
    }

    // --- state ---

    @NonNull
    private WallpaperSlots.State readSafe() {
        try {
            return mSlots.read();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the wallpaper slots failed", e);
            return new WallpaperSlots.State(WallpaperSlots.Choice.photo(), WallpaperSlots.Choice.sameAsHome());
        }
    }

    /**
     * Reads the slots again off the main thread, then runs {@code then} with {@code mStored} fresh:
     * the binder calls under {@link WallpaperSlots#read} never run on a frame.
     */
    private void reloadStored(@NonNull Runnable then) {
        mIo.run(this::readSafe, state -> {
            if (mReleased || state == null) return;
            mStored = state;
            applyGlassHint();
            then.run();
        });
    }

    /**
     * Reads the slots again (off the main thread) and shows them: what Live changed behind the
     * page. A slot with a choice of the user's own, not yet applied, keeps it; every other slot
     * takes what is stored now.
     */
    @MainThread
    void refreshStored() {
        if (mReleased) return;
        final WallpaperSlots.State before = mStored;
        mIo.run(this::readSafe, state -> {
            if (mReleased || state == null) return;
            for (WallpaperSlots.Slot slot : WallpaperSlots.Slot.values()) {
                WallpaperSlots.Choice was = slot == WallpaperSlots.Slot.HOME ? before.home : before.lock;
                if (!WallpaperPickerLogic.pendingApplies(slot, mPending[slot.ordinal()], was)) {
                    mPending[slot.ordinal()] = slot == WallpaperSlots.Slot.HOME ? state.home : state.lock;
                }
            }
            mStored = state;
            applyGlassHint();
            refreshCards();
            refreshSameAsHomeThumb();
            refreshSelection();
        });
    }

    /**
     * The hint under Choose photo shows while the Home slot holds no picture of the launcher's
     * own: {@link WallpaperSlots#read} names the managed copy only while the system still shows
     * it, the same fact as {@code WallpaperSourceFacts.managedOnScreen()}. Follows every read.
     */
    private void applyGlassHint() {
        int visibility = !mApplyAtOnce && WallpaperPickerLogic.showsGlassHint(mStored) ? View.VISIBLE : View.GONE;
        if (mGlassHint.getVisibility() != visibility) mGlassHint.setVisibility(visibility);
    }

    /**
     * Shows "Also set as phone wallpaper" under the launcher's card, round and tinted like the
     * page's other controls, at its remembered state; every tick is remembered at once. Hidden
     * while the page shows the Home and Lock pair.
     */
    private void bindAlsoPhone(boolean checked) {
        View row = mRoot.findViewById(R.id.wallpaper_picker_app_only_row);
        row.setVisibility(mLauncherOnly ? View.VISIBLE : View.GONE);
        androidx.core.widget.CompoundButtonCompat.setButtonTintList(mAlsoPhone, new ColorStateList(
            new int[][] {{android.R.attr.state_checked}, {}},
            new int[] {
                MaterialColors.getColor(mContext, androidx.appcompat.R.attr.colorPrimary, 0),
                MaterialColors.getColor(mContext, com.google.android.material.R.attr.colorOnSurfaceVariant, 0),
            }));
        mAlsoPhone.setChecked(checked);
        mAlsoPhone.setOnCheckedChangeListener((button, on) -> {
            if (mReleased) return;
            if (mAlsoPhoneMirror != null && mAlsoPhoneMirror.isChecked() != on) mAlsoPhoneMirror.setChecked(on);
            try {
                mSlots.setAlsoSetPhone(on);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Remembering Also set as phone wallpaper failed", e);
            }
        });
    }

    /** "Also set as phone wallpaper", for tests. */
    @VisibleForTesting
    @NonNull
    CompoundButton alsoPhone() {
        return mAlsoPhone;
    }

    /** Whether the page shows the launcher's one card instead of the Home and Lock pair. */
    @VisibleForTesting
    boolean launcherOnly() {
        return mLauncherOnly;
    }

    /** The hint line under Choose photo, for tests. */
    @VisibleForTesting
    @NonNull
    View glassHint() {
        return mGlassHint;
    }

    @NonNull
    private WallpaperSlots.Choice stored(@NonNull WallpaperSlots.Slot slot) {
        return slot == WallpaperSlots.Slot.HOME ? mStored.home : mStored.lock;
    }

    /** What a slot's card shows: Lock's Same as Home shows Home's pending choice. */
    @NonNull
    private WallpaperSlots.Choice shown(@NonNull WallpaperSlots.Slot slot) {
        WallpaperSlots.Choice c = mPending[slot.ordinal()];
        if (slot == WallpaperSlots.Slot.LOCK && c.sameAsHome) return mPending[WallpaperSlots.Slot.HOME.ordinal()];
        return c;
    }

    private void setCentred(@NonNull WallpaperSlots.Slot slot) {
        if (slot == mCentred) return;
        mCentred = slot;
        applyCentred();
    }

    private void applyCentred() {
        if (mSameAsHomeTile != null) {
            mSameAsHomeTile.view.setVisibility(
                WallpaperPickerLogic.showsSameAsHome(mCentred) ? View.VISIBLE : View.GONE);
        }
        refreshSelection();
        stripChanged();
    }

    private void setBusy(boolean busy) {
        mBusy = busy;
        boolean shown = busy || mHeld;
        // In the card the live screen shows the try: no progress line under the segments.
        mProgress.setVisibility(mApplyAtOnce ? View.GONE : shown ? View.VISIBLE : View.INVISIBLE);
        mStrip.setAlpha(shown ? 0.5f : 1f);
    }

    /** The surface holds the page busy after its apply, until the new colours have landed. */
    @Override
    public void holdBusy(boolean held) {
        if (mReleased) return;
        mHeld = held;
        setBusy(held);
    }

    // --- apply, photo, shortcuts ---

    /** Whether either card holds a choice that is not what the slots store: what Done would apply. */
    @Override
    public boolean hasPendingChanges() {
        if (mReleased) return false;
        if (mLauncherOnly) {
            return WallpaperPickerLogic.launcherCardApplies(mPending[WallpaperSlots.Slot.HOME.ordinal()],
                mStored, mAlsoPhone.isChecked());
        }
        return (WallpaperPickerLogic.pendingApplies(WallpaperSlots.Slot.HOME,
                    mPending[WallpaperSlots.Slot.HOME.ordinal()], mStored.home)
                || WallpaperPickerLogic.pendingApplies(WallpaperSlots.Slot.LOCK,
                    mPending[WallpaperSlots.Slot.LOCK.ordinal()], mStored.lock));
    }

    /**
     * Done: each card's own pending choice goes to its own slot, Home first (Lock's Same as Home
     * copies Home's picture, and a Home set already covers a Lock that follows it). Runs
     * {@code onDone} when every slot is set and {@code onFailed} when one is not (after the error
     * toast), with the page usable again either way. Nothing pending runs {@code onDone} at once.
     */
    @Override
    public void commit(@NonNull Runnable onDone, @NonNull Runnable onFailed) {
        commitPending(onDone, onFailed);
    }

    @VisibleForTesting
    void commitPending(@NonNull Runnable onDone, @NonNull Runnable onFailed) {
        if (mReleased || mBusy) {
            onFailed.run();
            return;
        }
        if (!hasPendingChanges()) {
            onDone.run();
            return;
        }
        setBusy(true);
        Runnable finished = () -> {
            if (mReleased) return;
            setBusy(false);
            refreshCards();
            refreshSameAsHomeThumb();
            refreshSelection();
            onDone.run();
        };
        if (mLauncherOnly) {
            applyLauncherCard(finished, onFailed);
            return;
        }
        applyPending(WallpaperSlots.Slot.HOME, () -> applyPending(WallpaperSlots.Slot.LOCK, finished,
            onFailed), onFailed);
    }

    /**
     * The launcher's one card: to the launcher alone, or with Also set as phone wallpaper ticked,
     * to the phone the way a Home apply always went (the Lock slot following it when it is Same
     * as Home). Ticked over the stored app-only picture, that picture goes to the phone.
     */
    private void applyLauncherCard(@NonNull Runnable next, @NonNull Runnable failed) {
        final WallpaperSlots.Slot slot = WallpaperSlots.Slot.HOME;
        final WallpaperSlots.Choice choice = mPending[slot.ordinal()];
        final boolean toPhone = mAlsoPhone.isChecked();
        if (!WallpaperPickerLogic.launcherCardApplies(choice, mStored, toPhone)) {
            next.run();
            return;
        }
        runApply(slot, choice, !toPhone, () -> {
            mPending[slot.ordinal()] = choice.photo ? stored(slot) : choice;
            next.run();
        }, failed);
    }

    /** Applies {@code slot}'s pending choice when it differs from what is stored, then {@code next}. */
    private void applyPending(@NonNull WallpaperSlots.Slot slot, @NonNull Runnable next,
                              @NonNull Runnable failed) {
        final WallpaperSlots.Choice choice = mPending[slot.ordinal()];
        if (!WallpaperPickerLogic.pendingApplies(slot, choice, stored(slot))) {
            next.run();
            return;
        }
        runApply(slot, choice, false, () -> {
            // A photo is stored as the slot's own kept copy, not the pending file.
            mPending[slot.ordinal()] = choice.photo ? stored(slot) : choice;
            next.run();
        }, failed);
    }

    /**
     * Applies one slot; {@code next} runs on success, and a failure ends the run with an error.
     * {@code launcherAlone} sets the picture for the launcher only (the Home slot, while the
     * launcher is not the home app and Also set as phone wallpaper is not ticked).
     */
    private void runApply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                          boolean launcherAlone, @NonNull Runnable next, @NonNull Runnable failed) {
        WallpaperSlots.Callback done = (ok, error) -> {
            if (!ok) {
                Logger.logError(LOG_TAG, "Applying to " + slot + " failed: " + error);
                if (!mReleased) {
                    setBusy(false);
                    reloadStored(() -> { });
                    showError(R.string.wallpaper_picker_apply_failed);
                }
                failed.run();
                return;
            }
            mListener.onApplied(slot, choice);
            // In the card a pick is only tried: it leads the strip now, as a set photo would.
            if (mApplyAtOnce && choice.photo && choice.photoFile != null && !mTrmx.containsValue(choice.photoFile))
                stripTried(choice.photoFile);
            reloadStored(next);
        };
        try {
            if (launcherAlone) mSlots.applyAppOnly(choice, done);
            else mSlots.apply(slot, choice, done);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Applying to " + slot + " failed", e);
            done.onDone(false, e.getMessage());
        }
    }

    /** The picker sits in the editor layer; the notice layer is above it, so the pill shows. */
    private void showError(int messageRes) {
        com.termux.app.notice.AppNotice.show(mContext, com.termux.app.notice.AppNoticeItem.Kind.ERROR,
            R.drawable.ic_rl_wallpaper, mContext.getString(messageRes), null, true);
    }

    /**
     * The surface closed (back, the arrow, or Photo…): the page lets go of everything. Thumbnails
     * are recycled here and only here, so no view may still hold one.
     */
    @Override
    public void release() {
        if (mReleased) return;
        mReleased = true;
        mShown = false;
        mWhenReady = null;
        dropReadyListener();
        for (WallpaperPreviewView card : mCards) {
            if (card == null) continue;
            card.show(null, false);
        }
        for (Tile tile : mTiles) tile.image.setImageDrawable(null);
        mThumbs.release();
        mIo.shutdown();
        if (!mHandedOff) discardPendingPhotos();
    }

    /** Closed for good (back, or the arrow): a photo never applied loses its pending file. */
    private void discardPendingPhotos() {
        for (WallpaperSlots.Choice c : mPending) {
            if (c == null || !WallpaperPickerLogic.photoWithPicture(c) || c.photoFile == null) continue;
            if (WallpaperPickerLogic.sameChoice(c, mStored.home) || WallpaperPickerLogic.sameChoice(c, mStored.lock)) {
                continue;
            }
            try {
                mSlots.discardPhoto(c.photoFile);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Discarding a pending photo failed", e);
            }
        }
    }

    // --- pager ---

    /** The pager position a page opens at: the centred slot's card (Home unless restored on Lock). */
    static int initialPosition(@NonNull WallpaperSlots.Slot centred) {
        return centred == WallpaperSlots.Slot.LOCK ? POS_LOCK : POS_HOME;
    }

    /** {@code slot}'s pager position; -1 for Lock while the launcher's one card stands alone. */
    private int posOf(@NonNull WallpaperSlots.Slot slot) {
        if (mLauncherOnly) return slot == WallpaperSlots.Slot.HOME ? 0 : -1;
        return initialPosition(slot);
    }

    /** The slot at pager position {@code pos}. */
    @NonNull
    private WallpaperSlots.Slot slotAt(int pos) {
        if (mLauncherOnly) return WallpaperSlots.Slot.HOME;
        return pos == POS_LOCK ? WallpaperSlots.Slot.LOCK : WallpaperSlots.Slot.HOME;
    }

    private void sizeCards(int pagerW, int pagerH) {
        if (pagerW <= 0 || pagerH <= 0) return;
        // The small label over the card takes its own height out of the card's.
        int[] size = WallpaperPickerLogic.cardSize(pagerW, pagerH, dp(CARD_VERTICAL_PAD_DP),
            labelBlockPx(), WallpaperPreviewView.OVERLAY_W, WallpaperPreviewView.OVERLAY_H,
            CARD_MAX_WIDTH_FRACTION);
        int cardW = size[0];
        int cardH = size[1];
        mCardW = cardW;
        mCardH = cardH;
        int itemW = cardW + 2 * dp(CARD_GAP_DP / 2);
        int side = Math.max(0, (pagerW - itemW) / 2);
        mPager.post(() -> {
            if (mReleased) return;
            mPager.setPaddingRelative(side, 0, side, 0);
            RecyclerView.Adapter<?> adapter = mPager.getAdapter();
            if (adapter != null) adapter.notifyDataSetChanged();
            mPagerLayout.scrollToPositionWithOffset(posOf(mCentred), 0);
        });
    }

    private void centreFromScroll() {
        View snap = mSnap.findSnapView(mPagerLayout);
        if (snap == null) return;
        int pos = mPagerLayout.getPosition(snap);
        if (pos == RecyclerView.NO_POSITION) return;
        setCentred(slotAt(pos));
    }

    /** The label over a card and the gap under it, px. */
    private int labelBlockPx() {
        return dp(CARD_LABEL_DP) + dp(CARD_LABEL_GAP_DP);
    }

    private final class CardAdapter extends RecyclerView.Adapter<CardHolder> {
        @NonNull @Override
        public CardHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context context = parent.getContext();
            // A column centred in the cell: the label (Home screen / Lock screen) over the card.
            LinearLayout cell = new LinearLayout(context);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            TextView label = new TextView(context);
            label.setTextAppearance(resolveStyle(com.google.android.material.R.attr.textAppearanceLabelLarge));
            label.setTextColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant, 0));
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(1);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(CARD_LABEL_DP));
            labelParams.bottomMargin = dp(CARD_LABEL_GAP_DP);
            cell.addView(label, labelParams);
            WallpaperPreviewView card = new WallpaperPreviewView(context);
            cell.addView(card, new LinearLayout.LayoutParams(1, 1));
            return new CardHolder(cell, card, label);
        }

        @Override
        public void onBindViewHolder(@NonNull CardHolder holder, int position) {
            int itemW = Math.max(1, mCardW + 2 * dp(CARD_GAP_DP / 2));
            holder.itemView.setLayoutParams(new RecyclerView.LayoutParams(itemW,
                ViewGroup.LayoutParams.MATCH_PARENT));
            // The first layout pass binds the cells before the pager's width is known: a 1x1 card
            // under a 12dp-wide label, which showed as the labels' first letters ("LH") at the
            // page's edge. Nothing shows until sizeCards binds the cells again at their size.
            holder.itemView.setVisibility(mCardW > 0 ? View.VISIBLE : View.INVISIBLE);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) holder.card.getLayoutParams();
            lp.width = Math.max(1, mCardW);
            lp.height = Math.max(1, mCardH);
            holder.card.setLayoutParams(lp);
            final WallpaperSlots.Slot slot = slotAt(position);
            for (int i = 0; i < mCards.length; i++) if (mCards[i] == holder.card) mCards[i] = null;
            mCards[position] = holder.card;
            // The launcher's one card stands where Home screen and Lock screen do, in their style.
            int label = mLauncherOnly ? R.string.wallpaper_picker_slot_launcher
                : slot == WallpaperSlots.Slot.LOCK ? R.string.wallpaper_picker_slot_lock
                : R.string.wallpaper_picker_slot_home;
            holder.label.setText(label);
            holder.card.setLock(slot == WallpaperSlots.Slot.LOCK);
            holder.card.setContentDescription(mContext.getString(label));
            holder.card.setOnClickListener(v -> {
                if (mCentred != slot) centre(slot);
                // A card with no photo of the app's on it has nothing to show but the way to one.
                if (!shown(slot).photo) pickPhoto();
            });
            bindCard(position);
        }

        @Override
        public int getItemCount() {
            return mLauncherOnly ? 1 : 2;
        }
    }

    private static final class CardHolder extends RecyclerView.ViewHolder {
        @NonNull final WallpaperPreviewView card;
        @NonNull final TextView label;

        CardHolder(@NonNull View itemView, @NonNull WallpaperPreviewView card, @NonNull TextView label) {
            super(itemView);
            this.card = card;
            this.label = label;
        }
    }

    private void refreshCards() {
        for (int i = 0; i < mCards.length; i++) if (mCards[i] != null) bindCard(i);
    }

    private void bindCard(int position) {
        final WallpaperPreviewView card = mCards[position];
        if (card == null) return;
        WallpaperSlots.Slot slot = slotAt(position);
        WallpaperSlots.Choice c = shown(slot);
        if (c.photo) {
            bindPhotoCard(position, card, slot, c);
            return;
        }
        // Nothing else a slot can hold has a picture here: an empty card.
        card.show(null, true);
        mPictureSettled[position] = true;
    }

    /** A photo card: its picture centre-cropped, as the system shows it; the photo glyph while it loads. */
    private void bindPhotoCard(int position, @NonNull WallpaperPreviewView card,
                               @NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice c) {
        final File file = c.photoFile;
        Bitmap still = file == null || mCardW <= 0 ? null : mThumbs.cachedPhoto(file, mCardW, mCardH);
        card.show(still, true);
        mPictureSettled[position] = file == null || still != null;
        if (file == null || still != null || mCardW <= 0 || mCardH <= 0) return;
        mThumbs.requestPhoto(file, mCardW, mCardH, bmp -> {
            if (mReleased || mCards[position] != card) return;
            WallpaperSlots.Choice now = shown(slot);
            if (now.photo && now.photoFile != null && now.photoFile.equals(file)) card.setStill(bmp);
            // Answered, with a picture or without one: the card draws what it will draw.
            mPictureSettled[position] = true;
            checkReady();
        });
    }

    // --- strip ---

    /**
     * Same as Home first (Lock only), then the photos last applied, as tiles of equal cells across
     * the row: each tile centred in its own share of the width, so the row reads as evenly spaced
     * whether it holds two tiles or four. No heading and no badge says what the photos are.
     */
    private void buildStrip(@NonNull List<File> recents) {
        mStripRecents = recents;
        mStrip.removeAllViews();
        mTiles.clear();
        // The card has one slot (Home): no Same as Home tile to count in a row.
        mSameAsHomeTile = mApplyAtOnce ? null : addTile(WallpaperSlots.Choice.sameAsHome(),
            mContext.getString(R.string.wallpaper_picker_same_as_home), true);
        refreshSameAsHomeThumb();
        mRecentTiles = 0;
        for (File photo : recents) {
            if (mRecentTiles >= RecentWallpapers.MAX) break;
            // The card's grid is one row: the plus tile takes the last of its columns.
            if (mApplyAtOnce && mRecentTiles >= GRID_COLUMNS - 1) break;
            mRecentTiles++;
            Tile tile = addTile(WallpaperSlots.Choice.photo(photo),
                mContext.getString(R.string.wallpaper_picker_recent_photo, mRecentTiles), false);
            final ShapeableImageView image = tile.image;
            final String key = photo.getAbsolutePath();
            image.setTag(key);
            mThumbs.requestPhoto(photo, mThumbW, mThumbH, bmp -> {
                if (key.equals(image.getTag())) image.setImageBitmap(bmp);
            });
        }
        if (mApplyAtOnce) {
            addPlusTile();
            // With no photos yet the app's own share the plus tile's row.
            if (mRecentTiles > 0 || mTrmx.isEmpty()) fillGridRow();
            addTrmxTiles();
        }
        stripChanged();
    }

    /** The wallpapers that come with the app, in a row of their own under the photos. */
    private void addTrmxTiles() {
        for (Map.Entry<String, File> entry : mTrmx.entrySet()) {
            Tile tile = addTile(WallpaperSlots.Choice.photo(entry.getValue()),
                mContext.getString(TrmxWallpapers.nameRes(entry.getKey())), false);
            tile.image.setImageBitmap(TrmxWallpapers.thumbnail(mContext, entry.getKey()));
        }
        if (!mTrmx.isEmpty()) fillGridRow();
    }

    /** The photo row's last tile: Android's picker, as Choose photo opens it. */
    private void addPlusTile() {
        ShapeableImageView plus = new ShapeableImageView(mContext);
        plus.setShapeAppearanceModel(EditorM3.shape(mContext,
            com.google.android.material.R.attr.shapeAppearanceCornerMedium));
        plus.setBackgroundColor(MaterialColors.getColor(mContext,
            com.google.android.material.R.attr.colorSurfaceContainerHighest, 0));
        plus.setScaleType(ImageView.ScaleType.CENTER);
        plus.setImageResource(R.drawable.ic_symbol_add);
        plus.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(mContext,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0)));
        String label = mContext.getString(R.string.wallpaper_picker_photo);
        plus.setContentDescription(label);
        plus.setClickable(true);
        plus.setFocusable(true);
        plus.setOnClickListener(v -> pickPhoto());
        FrameLayout cell = new GridCell(mContext);
        cell.addView(plus, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        addToGrid(cell);
    }

    /** Puts {@code cell} in the grid's open row, an equal share of it, with one gap before it (none at the row's start). */
    private void addToGrid(@NonNull View cell) {
        LinearLayout row = gridRow();
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) params.setMarginStart(dp(GRID_GAP_DP));
        row.addView(cell, params);
    }

    /**
     * A grid cell: as wide as its share of the row and as tall as a tile is for that width
     * ({@link #GRID_TILE_W_DP} by {@link #GRID_TILE_H_DP}), so the row fills the card's width with
     * equal gaps. Only measures; it asks for no layout of its own.
     */
    private static final class GridCell extends FrameLayout {
        GridCell(@NonNull Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                return;
            }
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = Math.round(width * GRID_TILE_RATIO);
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }

    /** The grid's row the next tile goes in: a new one once the last holds {@link #GRID_COLUMNS}. */
    @NonNull
    private LinearLayout gridRow() {
        int rows = mStrip.getChildCount();
        if (rows > 0) {
            LinearLayout last = (LinearLayout) mStrip.getChildAt(rows - 1);
            if (last.getChildCount() < GRID_COLUMNS) return last;
        }
        LinearLayout row = new LinearLayout(mContext);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rows > 0) params.topMargin = dp(8);
        mStrip.addView(row, params);
        return row;
    }

    /** Pads the last row with empty cells so every tile stands in the same column as the row above. */
    private void fillGridRow() {
        LinearLayout last = (LinearLayout) mStrip.getChildAt(mStrip.getChildCount() - 1);
        while (last.getChildCount() < GRID_COLUMNS) {
            addToGrid(new GridCell(mContext));
        }
    }

    /**
     * "Also set as phone wallpaper" as one switch row for the card's own rows, label only; null
     * where the page shows the Home and Lock pair. It and the page's check are one setting.
     */
    @MainThread
    @Nullable
    public View alsoPhoneRow() {
        if (!mLauncherOnly) return null;
        int ink = com.termux.app.surfaces.EditSurfaceLook.ink(mContext);
        int accent = com.termux.app.surfaces.EditSurfaceLook.accent(mContext);
        com.google.android.material.materialswitch.MaterialSwitch toggle = com.termux.app.surfaces.EditSurfaceLook.newSwitch(mContext, ink, accent);
        toggle.setText(R.string.wallpaper_picker_also_set_phone);
        toggle.setTextColor(ink);
        toggle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        toggle.setMinHeight(dp(48));
        toggle.setMinWidth(0);
        toggle.setMaxLines(1);
        toggle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        toggle.setChecked(mAlsoPhone.isChecked());
        toggle.setOnCheckedChangeListener((button, on) -> {
            if (!mReleased && mAlsoPhone.isChecked() != on) mAlsoPhone.setChecked(on);
        });
        // One setting: a tick made elsewhere (the shader editor's) shows on the switch.
        mAlsoPhoneMirror = toggle;
        return toggle;
    }

    @Nullable private com.google.android.material.materialswitch.MaterialSwitch mAlsoPhoneMirror;

    /** {@code photo}, tried in the card, leads the strip (once, the row still at most {@link RecentWallpapers#MAX}). */
    private void stripTried(@NonNull File photo) {
        if (mReleased) return;
        List<File> recents = new java.util.ArrayList<>(RecentWallpapers.MAX);
        recents.add(photo);
        for (File f : mStripRecents) {
            if (recents.size() >= RecentWallpapers.MAX) break;
            if (!f.getAbsolutePath().equals(photo.getAbsolutePath())) recents.add(f);
        }
        buildStrip(recents);
        applyCentred();
    }

    /**
     * Sizes the thumbnails to the strip's real width ({@link WallpaperPickerLogic#stripThumbSize}):
     * never clipped, aspect kept. Rebuilds the row only when the size actually changes.
     */
    private void fitStripThumbs(int stripWidth) {
        if (stripWidth <= 0 || stripWidth == mStripFitWidth || mReleased || mApplyAtOnce) return;
        mStripFitWidth = stripWidth;
        int avail = stripWidth - mStrip.getPaddingStart() - mStrip.getPaddingEnd();
        DisplayMetrics dm = mContext.getResources().getDisplayMetrics();
        int[] size = WallpaperPickerLogic.stripThumbSize(avail,
            WallpaperPickerLogic.stripTileCount(mStripRecents.size(), RecentWallpapers.MAX),
            dm.widthPixels, dm.heightPixels, dp(THUMB_HEIGHT_DP), dp(4));
        if (size[0] == mThumbW && size[1] == mThumbH) return;
        mThumbW = size[0];
        mThumbH = size[1];
        // Rebuilding inside a layout pass is not allowed: post it.
        mMain.post(() -> {
            if (mReleased) return;
            buildStrip(mStripRecents);
            applyCentred();
        });
    }

    @NonNull
    private Tile addTile(@NonNull WallpaperSlots.Choice choice, @NonNull String label, boolean link) {
        FrameLayout cell = mApplyAtOnce ? new GridCell(mContext) : new FrameLayout(mContext);
        ShapeableImageView image = new ShapeableImageView(mContext);
        image.setShapeAppearanceModel(EditorM3.shape(mContext,
            com.google.android.material.R.attr.shapeAppearanceCornerMedium));
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundColor(MaterialColors.getColor(mContext,
            com.google.android.material.R.attr.colorSurfaceContainerHighest, 0));
        int inset = dp(TILE_STROKE_DP) / 2 + 1;
        image.setPadding(inset, inset, inset, inset);
        image.setStrokeColor(ColorStateList.valueOf(MaterialColors.getColor(mContext,
            androidx.appcompat.R.attr.colorPrimary, 0)));
        image.setStrokeWidth(0f);
        cell.addView(image, mApplyAtOnce
            ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            : new FrameLayout.LayoutParams(mThumbW, mThumbH, Gravity.CENTER_HORIZONTAL));
        if (link) {
            ImageView badge = new ImageView(mContext);
            badge.setImageResource(R.drawable.ic_symbol_link);
            badge.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(mContext,
                com.google.android.material.R.attr.colorOnSecondaryContainer, 0)));
            badge.setScaleType(ImageView.ScaleType.CENTER);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(32), dp(32),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            blp.bottomMargin = dp(6);
            cell.addView(badge, blp);
            badge.setBackground(EditorM3.surface(badge,
                com.google.android.material.R.attr.shapeAppearanceCornerExtraLarge,
                com.google.android.material.R.attr.colorSecondaryContainer));
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        cell.setContentDescription(label);
        cell.setTooltipText(label);
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setOnClickListener(v -> choose(choice));
        // Equal shares of the row, the tile centred in each.
        if (mApplyAtOnce) {
            addToGrid(cell);
        } else {
            mStrip.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        Tile tile = new Tile(choice, cell, image);
        mTiles.add(tile);
        return tile;
    }

    /** A theme attribute's style resource, or 0. */
    private int resolveStyle(int attr) {
        android.util.TypedValue tv = new android.util.TypedValue();
        return mContext.getTheme().resolveAttribute(attr, tv, true) ? tv.resourceId : 0;
    }

    /** Same as Home is drawn as the Home slot's thumbnail: its photo. */
    private void refreshSameAsHomeThumb() {
        if (mSameAsHomeTile == null) return;
        final ShapeableImageView image = mSameAsHomeTile.image;
        WallpaperSlots.Choice home = mPending[WallpaperSlots.Slot.HOME.ordinal()];
        if (home.photo && home.photoFile != null) {
            final File file = home.photoFile;
            final String key = file.getAbsolutePath();
            image.setTag(key);
            Bitmap cached = mThumbs.cachedPhoto(file, mThumbW, mThumbH);
            image.setImageBitmap(cached);
            if (cached == null) {
                mThumbs.requestPhoto(file, mThumbW, mThumbH, bmp -> {
                    if (key.equals(image.getTag())) image.setImageBitmap(bmp);
                });
            }
            return;
        }
        image.setTag(null);
        image.setImageDrawable(null);
    }

    private void refreshSelection() {
        WallpaperSlots.Choice pending = mPending[mCentred.ordinal()];
        for (Tile tile : mTiles) {
            boolean selected = WallpaperPickerLogic.sameChoice(tile.choice, pending);
            tile.image.setStrokeWidth(selected ? dp(TILE_STROKE_DP) : 0f);
            tile.view.setSelected(selected);
        }
    }

    // --- test seams ---

    @VisibleForTesting
    @NonNull
    View sameAsHomeTile() {
        if (mSameAsHomeTile == null) throw new IllegalStateException("no strip");
        return mSameAsHomeTile.view;
    }

    @VisibleForTesting
    int tileCount() {
        return mTiles.size();
    }

    /**
     * The page's height at {@code widthPx} as the card holds it (no pager): what its strip card and
     * the phone-wallpaper row ask for, measured, so no band stands empty and nothing is clipped.
     */
    public int contentHeightPx(int widthPx) {
        int total = 0;
        for (int id : new int[] {R.id.wallpaper_picker_app_only_row, R.id.wallpaper_picker_strip_card}) {
            View view = mRoot.findViewById(id);
            if (view == null || view.getVisibility() == View.GONE) continue;
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            int inner = Math.max(0, widthPx - lp.leftMargin - lp.rightMargin);
            view.measure(View.MeasureSpec.makeMeasureSpec(inner, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            total += view.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
        }
        return total;
    }

    @Nullable private Runnable mStripChanged;

    /** Runs when the strip's tiles were rebuilt or shown or hidden (the card's height may change). */
    void setStripChangedListener(@Nullable Runnable listener) {
        mStripChanged = listener;
    }

    private void stripChanged() {
        Runnable changed = mStripChanged;
        if (changed != null && !mReleased) changed.run();
    }

    @VisibleForTesting
    int recentTileCount() {
        return mRecentTiles;
    }

    /** {@code slot}'s preview card while it is bound, or null. */
    @VisibleForTesting
    @Nullable
    WallpaperPreviewView card(@NonNull WallpaperSlots.Slot slot) {
        int pos = posOf(slot);
        return pos < 0 ? null : mCards[pos];
    }

    /** Back, as the arrow would close the surface. */
    @VisibleForTesting
    void close() {
        mClose.run();
    }

    /** The small label over {@code slot}'s card, or null while it is not bound. */
    @VisibleForTesting
    @Nullable
    TextView cardLabel(@NonNull WallpaperSlots.Slot slot) {
        WallpaperPreviewView card = card(slot);
        if (card == null || !(card.getParent() instanceof LinearLayout)) return null;
        View first = ((LinearLayout) card.getParent()).getChildAt(0);
        return first instanceof TextView ? (TextView) first : null;
    }

    private int dp(int v) {
        return Math.round(v * mDensity);
    }
}
