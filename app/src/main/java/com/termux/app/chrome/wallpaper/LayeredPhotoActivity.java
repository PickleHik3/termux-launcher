package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.View;
import android.widget.SeekBar;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.ai.LayeredMaker;
import com.termux.ai.LayeredRecut;
import com.termux.ai.LayeredStore;
import com.termux.ai.LayeredTapping;
import com.termux.ai.LayeredTaps;
import com.termux.ai.TaiLayeredPhoto;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.notice.AppNotice;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallFraming;
import com.termux.app.wall.WallpaperClockPolicy;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The Layered photo making screen (ticket #470, ADR 0044, ADR 0047). From the picker's entry it
 * opens Android's photo picker, then the framing step with the photo kept whole
 * ({@link WallpaperFramingActivity.Request#layered}), then makes the photo: the size of the first
 * download is stated and fetched only on the user's word, each step is named on the preview with
 * its progress, the depth map and then the front show as they are found, and Stop, Try again and
 * Apply answer. Back leaves; the make goes on in the {@link LayeredMaker}, which outlives this
 * screen, and {@link LayeredPhotoNotice} says when it is ready and opens this screen on it again.
 *
 * <p>What it shows is {@link LayeredMaking}'s answer to the maker's state, observed through its
 * listener (attached while started), and to what the photo's folder holds. A made photo opens
 * on its files without making anything again. The current wallpaper is set only by Apply.</p>
 *
 * <p>An activity rather than a page of the Appearance surface: it must open from the notice
 * without the surface, and the photo picker and the framing step are activities it waits on.
 * Previews are decoded to the screen's size on a worker and recycled when the screen ends.</p>
 */
public final class LayeredPhotoActivity extends AppCompatActivity {

    static final String EXTRA_ID = "com.termux.app.wallpaper.layered.ID";
    static final String EXTRA_SCREEN_WIDTH = "com.termux.app.wallpaper.layered.SCREEN_WIDTH";
    static final String EXTRA_SCREEN_HEIGHT = "com.termux.app.wallpaper.layered.SCREEN_HEIGHT";
    static final String EXTRA_LEFT_OF_HOME = "com.termux.app.wallpaper.layered.LEFT_OF_HOME";

    private static final String STATE_ID = "layered_id";
    private static final String STATE_HAS_PHOTO = "layered_has_photo";
    private static final String STATE_AGREED = "layered_agreed";
    private static final String STATE_PICKING = "layered_picking";
    private static final String STATE_SLIDER_MOVED = "layered_slider_moved";
    private static final String STATE_SLIDER = "layered_slider";
    private static final String STATE_TILT = "layered_tilt";
    private static final String STATE_LOCK = "layered_lock";
    private static final String STATE_CLOCK_ON = "layered_clock_on";
    private static final String STATE_CLOCK_FACE = "layered_clock_face";
    private static final String STATE_CLOCK_SIZE = "layered_clock_size";
    private static final String STATE_CLOCK_HEIGHT = "layered_clock_height";
    private static final String STATE_CLOCK_ACROSS = "layered_clock_across";
    private static final String STATE_STRENGTH = "layered_parallax";
    private static final String STATE_CLOCK_COLOUR = "layered_clock_colour";
    private static final String STATE_CLOCK_DATE = "layered_clock_date";
    private static final String STATE_TAPS = "layered_taps";
    private static final String STATE_TAP_NEXT = "layered_tap_next";

    /** The longest side the depth map and the front are held at for the preview. */
    private static final int OVERLAY_MAX_SIDE = 1024;
    /** How long the slider rests before the front is cut again. */
    private static final long RECUT_DELAY_MS = 80L;

    /** Taps run here, one at a time, beside the worker so a tap never waits behind a picture load. */
    private static final ExecutorService TAPS = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>());

    /** One worker for every instance; its thread ends when idle. */
    private static final ExecutorService WORKER = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>());

    /** Tells the launcher a Home wallpaper landed, as the picker's own apply does. */
    public interface Landing {
        void onLanded(@NonNull Context app);
    }

    @Nullable private static volatile Landing sLanding;

    /**
     * The launcher's answer to an Apply here; set by the host before it opens the screen, so this
     * package never names the activity. Without one the launcher picks the wallpaper up on its
     * next wallpaper change or resume.
     */
    public static void setLanding(@Nullable Landing landing) {
        sLanding = landing;
    }

    /** Opens the screen on the Layered photo {@code id} (the notice's tap). */
    @NonNull
    public static Intent openIntent(@NonNull Context context, @NonNull String id) {
        return new Intent(context, LayeredPhotoActivity.class).putExtra(EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /**
     * The picker's entry: a make in flight or the Layered photo on the wallpaper opens as it is,
     * else the photo picker opens. The home view is shaped for a portrait screen {@code width x
     * height}, with left reach when a page sits left of Home page 1.
     */
    @NonNull
    public static Intent pickIntent(@NonNull Context context, int width, int height, boolean pageLeftOfHome) {
        return new Intent(context, LayeredPhotoActivity.class).putExtra(EXTRA_SCREEN_WIDTH, width)
            .putExtra(EXTRA_SCREEN_HEIGHT, height).putExtra(EXTRA_LEFT_OF_HOME, pageLeftOfHome);
    }

    /** The plain reason a make did not finish. */
    @StringRes
    static int reasonText(@Nullable LayeredMaking.Reason reason) {
        if (reason == null) return R.string.layered_photo_failed_other;
        switch (reason) {
            case CONNECTION: return R.string.layered_photo_failed_connection;
            case NO_SPACE: return R.string.layered_photo_failed_space;
            case WAITING_FOR_WIFI: return R.string.layered_photo_failed_wifi;
            case BUSY: return R.string.layered_photo_failed_busy;
            case MEMORY: return R.string.layered_photo_failed_memory;
            case PHOTO: return R.string.layered_photo_failed_photo;
            case SAVE: return R.string.layered_photo_failed_save;
            default: return R.string.layered_photo_failed_other;
        }
    }

    @StringRes
    static int stepText(@NonNull LayeredMaking.Step step) {
        switch (step) {
            case DOWNLOAD: return R.string.layered_photo_step_download;
            case DEPTH: return R.string.layered_photo_step_depth;
            case SUBJECT: return R.string.layered_photo_step_subject;
            case OBJECTS: return R.string.layered_photo_step_objects;
            case FILL: return R.string.layered_photo_step_fill;
            case SAVE: return R.string.layered_photo_step_save;
            default: return R.string.layered_photo_step_starting;
        }
    }

    /** The framed photo waiting to be made, with its home view record beside it. */
    @NonNull
    static File pendingPhoto(@NonNull Context context) {
        return new File(context.getCacheDir(), "layered-photo-pick");
    }

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Runnable mRecut = this::recut;
    private final LayeredMaker.Listener mMakerListener = this::onMakerState;

    private LayeredPhotoScreen mScreen;
    private ActivityResultLauncher<PickVisualMediaRequest> mPickLauncher;
    private ActivityResultLauncher<WallpaperFramingActivity.Request> mFramingLauncher;
    private int mScreenWidth;
    private int mScreenHeight;
    private boolean mLeftOfHome;

    /** The Layered photo this screen shows (its make or its folder), or null before a make starts. */
    @Nullable private String mId;
    private boolean mHasPhoto;
    private boolean mAgreed;
    private boolean mPicking;
    private boolean mApplying;
    private boolean mSliderMoved;
    /** What the first download fetches; negative until known. */
    private long mMissing = -1L;
    @Nullable private LayeredMaking.Make mMake;
    @Nullable private LayeredMaking.Made mMade;
    /** A start the maker refused, as its code. */
    @Nullable private String mStartFailure;
    /** The make the waiting framed photo was handed to: its end, and only its end, deletes that file. */
    @Nullable private String mPendingFedId;
    private float mMadeLevel = Float.NaN;
    /** The wallpaper clock as the controls set it; null until the made photo's choices are read. */
    @Nullable private LayeredStore.Clock mClockDraft;
    /** Wallpaper tilt as its switch sets it; null until the made photo's choices are read. */
    @Nullable private Boolean mTiltDraft;
    /** Parallax's strength as chosen here, 0..1; null until the photo's choices are read. */
    @Nullable private Float mStrengthDraft;
    /** The lock screen option as its switch sets it; null until the made photo's choices are read. */
    @Nullable private Boolean mLockDraft;
    /** The colour measured from the photo under the clock's box; 0 before a photo is there. */
    private int mMeasured;
    /** The photo's average colour under the clock's box, which the face's ground is toned from; 0 before a photo. */
    private int mUnderClock;
    private final float[] mClockBoxes = new float[WallpaperClockPolicy.OUT_SIZE];
    private final float[] mClockPoints = new float[WallpaperClockPolicy.SAMPLE_COUNT * 2];

    // The preview's pictures, main thread.
    @Nullable private Bitmap mPhoto;
    @Nullable private Bitmap mDepth;
    @Nullable private Bitmap mFront;
    @Nullable private byte[] mDepthPlane;
    private int mDepthWidth;
    private int mDepthHeight;
    /** 0 nothing, 1 the photo, 2 the depth map too, 3 the front too. */
    private int mLoaded;
    /** The most a load has been asked for since the make last moved on; a missing file is not read again until it does. */
    private int mAsked;
    @NonNull private String mLastStep = "";
    private boolean mLoading;
    private boolean mDestroyed;

    // Tap-to-choose (ticket 475), main thread.
    /**
     * The automatic subject, each tap's object and the taps before Apply; null until the made
     * photo's choices are read (or restored).
     */
    @Nullable private LayeredTapSession mTapSession;
    @Nullable private java.util.List<LayeredTaps.Tap> mRestoredTaps;
    private int mRestoredNextId;
    /** Bumped when a new photo replaces the shown one, so nothing made for the old one lands. */
    private int mPhotoGeneration;
    /** Bumped per combine, so only the newest one lands. */
    private int mCombineGeneration;
    /** What the tap in flight is doing (a string), or 0. */
    @StringRes private int mTapStatus;
    /** Why the last tap did not change the front (a string), or 0. */
    @StringRes private int mTapFailure;
    private final LayeredPhotoPreviewView.TapListener mTapListener = this::onPreviewTap;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mScreen = new LayeredPhotoScreen(this);
        setContentView(mScreen.root);
        mPickLauncher = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::onPicked);
        mFramingLauncher = registerForActivityResult(new WallpaperFramingActivity.Contract(), this::onFramed);
        mScreen.start.setOnClickListener(v -> onStartButton());
        mScreen.end.setOnClickListener(v -> onEndButton());
        mScreen.slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                mSliderMoved = true;
                mMain.removeCallbacks(mRecut);
                mMain.postDelayed(mRecut, RECUT_DELAY_MS);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}

            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        wireClock();
        mScreen.undo.setOnClickListener(v -> {
            LayeredTapSession session = mTapSession;
            if (session != null && session.undo()) onTapsChanged();
        });
        mScreen.reset.setOnClickListener(v -> {
            LayeredTapSession session = mTapSession;
            if (session != null && session.reset()) onTapsChanged();
        });

        Intent intent = getIntent();
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        mScreenWidth = intent.getIntExtra(EXTRA_SCREEN_WIDTH, Math.min(dm.widthPixels, dm.heightPixels));
        mScreenHeight = intent.getIntExtra(EXTRA_SCREEN_HEIGHT, Math.max(dm.widthPixels, dm.heightPixels));
        mLeftOfHome = intent.getBooleanExtra(EXTRA_LEFT_OF_HOME, false);

        if (savedInstanceState != null) {
            mId = savedInstanceState.getString(STATE_ID);
            mHasPhoto = savedInstanceState.getBoolean(STATE_HAS_PHOTO);
            mAgreed = savedInstanceState.getBoolean(STATE_AGREED);
            mPicking = savedInstanceState.getBoolean(STATE_PICKING);
            mSliderMoved = savedInstanceState.getBoolean(STATE_SLIDER_MOVED);
            if (mSliderMoved) mScreen.slider.setProgress(savedInstanceState.getInt(STATE_SLIDER));
            if (savedInstanceState.containsKey(STATE_TILT)) {
                mTiltDraft = savedInstanceState.getBoolean(STATE_TILT);
            }
            if (savedInstanceState.containsKey(STATE_LOCK)) {
                mLockDraft = savedInstanceState.getBoolean(STATE_LOCK);
            }
            if (savedInstanceState.containsKey(STATE_STRENGTH)) {
                mStrengthDraft = savedInstanceState.getFloat(STATE_STRENGTH);
            }
            if (savedInstanceState.containsKey(STATE_CLOCK_FACE)) {
                mClockDraft = new LayeredStore.Clock(savedInstanceState.getBoolean(STATE_CLOCK_ON),
                    savedInstanceState.getString(STATE_CLOCK_FACE, LayeredStore.Clock.DEFAULT_FACE),
                    savedInstanceState.getFloat(STATE_CLOCK_SIZE), savedInstanceState.getFloat(STATE_CLOCK_HEIGHT),
                    savedInstanceState.getFloat(STATE_CLOCK_ACROSS, LayeredStore.Clock.DEFAULT_ACROSS),
                    savedInstanceState.getInt(STATE_CLOCK_COLOUR), 0,
                    savedInstanceState.getBoolean(STATE_CLOCK_DATE));
            }
            if (savedInstanceState.containsKey(STATE_TAPS)) {
                mRestoredTaps = LayeredTaps.fromText(savedInstanceState.getString(STATE_TAPS));
                mRestoredNextId = savedInstanceState.getInt(STATE_TAP_NEXT);
            }
            if (mId != null || mHasPhoto) load();
            if (mHasPhoto && mId == null) queryMissing();
        } else {
            mId = openingId(intent.getStringExtra(EXTRA_ID));
            if (mId != null) load();
            else pick();
        }
        render();
    }

    /** The make in flight, else the Layered photo on the wallpaper, when nothing is named. */
    @Nullable
    private String openingId(@Nullable String named) {
        if (named != null && !named.trim().isEmpty()) return named.trim();
        LayeredMaker.State state = LayeredMaker.get(this).state();
        if (state.phase == LayeredMaker.Phase.RUNNING) return state.id;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(this, false);
        String active = prefs == null ? "" : LayeredPhotoWallpaper.activeId(prefs.getSharedPreferences());
        return active.isEmpty() ? null : active;
    }

    @Override
    protected void onStart() {
        super.onStart();
        LayeredMaker.get(this).addListener(mMakerListener);
        LayeredPhotoNotice.showing(this, mId);
    }

    @Override
    protected void onStop() {
        super.onStop();
        LayeredMaker.get(this).removeListener(mMakerListener);
        LayeredPhotoNotice.showing(this, null);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_ID, mId);
        out.putBoolean(STATE_HAS_PHOTO, mHasPhoto);
        out.putBoolean(STATE_AGREED, mAgreed);
        out.putBoolean(STATE_PICKING, mPicking);
        out.putBoolean(STATE_SLIDER_MOVED, mSliderMoved);
        out.putInt(STATE_SLIDER, mScreen.slider.getProgress());
        if (mTiltDraft != null) out.putBoolean(STATE_TILT, mTiltDraft);
        if (mLockDraft != null) out.putBoolean(STATE_LOCK, mLockDraft);
        if (mStrengthDraft != null) out.putFloat(STATE_STRENGTH, mStrengthDraft);
        LayeredStore.Clock clock = mClockDraft;
        if (clock != null) {
            out.putBoolean(STATE_CLOCK_ON, clock.on);
            out.putString(STATE_CLOCK_FACE, clock.face);
            out.putFloat(STATE_CLOCK_SIZE, clock.size);
            out.putFloat(STATE_CLOCK_HEIGHT, clock.height);
            out.putFloat(STATE_CLOCK_ACROSS, clock.across);
            out.putInt(STATE_CLOCK_COLOUR, clock.colour);
            out.putBoolean(STATE_CLOCK_DATE, clock.date);
        }
        LayeredTapDraft draft = mTapSession != null ? mTapSession.draft() : null;
        if (draft != null) {
            out.putString(STATE_TAPS, LayeredTaps.toText(draft.taps()));
            out.putInt(STATE_TAP_NEXT, draft.nextId());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mDestroyed = true;
        mMain.removeCallbacks(mRecut);
        LayeredTapDraft draft = mTapSession != null ? mTapSession.draft() : null;
        if (draft != null && draft.running() && isFinishing()) {
            // Leaving: the tap in flight is for nobody; nothing of it stays in the runtime.
            Context app = getApplicationContext();
            WORKER.execute(() -> LayeredTapping.cancel(app));
        }
        if (draft != null && isFinishing()) {
            // Done tapping: the decoder and the photo's features kept warm between taps are let go.
            Context app = getApplicationContext();
            WORKER.execute(() -> LayeredTapping.endTaps(app));
        }
        mScreen.preview.setTapListener(null);
        mScreen.preview.setPhoto(null, null);
        mScreen.preview.setDepth(null);
        mScreen.preview.setFront(null);
        recycle(mPhoto);
        recycle(mDepth);
        recycle(mFront);
        mPhoto = null;
        mDepth = null;
        mFront = null;
        mDepthPlane = null;
        mTapSession = null;
    }

    // ---- The maker ----------------------------------------------------------------------------

    @MainThread
    private void onMakerState(@NonNull LayeredMaker.State state) {
        if (mDestroyed || mId == null || !state.id.equals(mId)) return;
        mMake = LayeredMaking.Make.of(state);
        String moved = state.phase + state.step;
        if (!moved.equals(mLastStep)) {
            // The make moved on: files it writes may be there now.
            mLastStep = moved;
            mAsked = mLoaded;
        }
        if (state.phase == LayeredMaker.Phase.CANCELLED) {
            mMade = null;
        } else if (state.phase == LayeredMaker.Phase.DONE
            && LayeredMaking.pendingPhotoMayGo(state.id, mPendingFedId)) {
            // Once: this state is told again on every start, and by then the file may be a new pick's.
            mPendingFedId = null;
            WORKER.execute(() -> {
                File pending = pendingPhoto(getApplicationContext());
                //noinspection ResultOfMethodCallIgnored
                pending.delete();
                //noinspection ResultOfMethodCallIgnored
                WallCanvasRecord.fileFor(pending).delete();
            });
        }
        load();
        render();
    }

    private void startNew() {
        File pending = pendingPhoto(this);
        mStartFailure = null;
        LayeredMaker.Started started = LayeredMaker.get(this).start(pending, null, Float.NaN, true);
        if (!started.accepted) {
            mStartFailure = started.code;
            render();
            return;
        }
        mId = started.id;
        mPendingFedId = started.id;
        mMake = null;
        mMade = null;
        LayeredPhotoNotice.watch(this);
        LayeredPhotoNotice.showing(this, mId);
        Context app = getApplicationContext();
        String id = started.id;
        WORKER.execute(() -> LayeredPhotoWallpaper.keepHomeView(pending, LayeredStore.dir(app, id)));
        render();
    }

    private void retry() {
        mStartFailure = null;
        LayeredMaking.Make make = mMake;
        String id = mId;
        if (id != null && (make == null || make.phase != LayeredMaker.Phase.CANCELLED)
            && LayeredStore.dir(this, id).isDirectory()) {
            LayeredMaker.Started started = LayeredMaker.get(this).start(null, id, Float.NaN, true);
            if (!started.accepted) mStartFailure = started.code;
            else LayeredPhotoNotice.watch(this);
            render();
            return;
        }
        if (mHasPhoto && pendingPhoto(this).isFile()) {
            forgetPhoto();
            mId = null;
            mMake = null;
            startNew();
        }
    }

    /** Starts the make once a framed photo waits and the download is agreed or not needed. */
    private void maybeStart() {
        if (!mHasPhoto || mId != null || mMissing < 0L || mStartFailure != null) return;
        if (mMissing > 0L && !mAgreed) return;
        startNew();
    }

    // ---- Picking and framing ------------------------------------------------------------------

    private void pick() {
        mPicking = true;
        try {
            mPickLauncher.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        } catch (RuntimeException e) {
            mPicking = false;
            AppNotice.show(this, R.string.error_wallpaper_set_failed, false);
            if (nothingShown()) finish();
        }
    }

    private void onPicked(@Nullable Uri uri) {
        mPicking = false;
        if (uri == null) {
            if (nothingShown()) finish();
            return;
        }
        File pending = pendingPhoto(this);
        //noinspection ResultOfMethodCallIgnored
        pending.delete();
        //noinspection ResultOfMethodCallIgnored
        WallCanvasRecord.fileFor(pending).delete();
        mFramingLauncher.launch(WallpaperFramingActivity.Request.layered(uri, mScreenWidth, mScreenHeight,
            mLeftOfHome, pending));
    }

    private void onFramed(@Nullable Integer resultCode) {
        int code = resultCode == null ? RESULT_CANCELED : resultCode;
        File pending = pendingPhoto(this);
        if (code != RESULT_OK || !pending.isFile()) {
            if (code != RESULT_CANCELED) AppNotice.show(this, R.string.error_wallpaper_set_failed, false);
            if (nothingShown()) finish();
            return;
        }
        forgetPhoto();
        mHasPhoto = true;
        mId = null;
        mMake = null;
        mMade = null;
        mAgreed = false;
        mStartFailure = null;
        mMissing = -1L;
        mSliderMoved = false;
        mLoaded = 0;
        load();
        queryMissing();
        render();
    }

    /**
     * A new photo replaces the one shown: everything kept for the old one goes (its front and depth
     * pictures, its tap session and any tap in flight, its clock, tilt and lock choices, its measured
     * colour), and a combine, recut or tap still running for it lands nowhere.
     */
    @MainThread
    private void forgetPhoto() {
        LayeredTapSession session = mTapSession;
        if (session != null) {
            Context app = getApplicationContext();
            boolean running = session.draft().running();
            WORKER.execute(() -> {
                if (running) LayeredTapping.cancel(app);
                LayeredTapping.endTaps(app);
            });
        }
        mTapSession = null;
        mRestoredTaps = null;
        mRestoredNextId = 0;
        mCombineGeneration++;
        mPhotoGeneration++;
        mTapStatus = 0;
        mTapFailure = 0;
        mMain.removeCallbacks(mRecut);
        mScreen.preview.setFront(null);
        mScreen.preview.setDepth(null);
        recycle(mFront);
        recycle(mDepth);
        mFront = null;
        mDepth = null;
        mDepthPlane = null;
        mClockDraft = null;
        mTiltDraft = null;
        mStrengthDraft = null;
        mLockDraft = null;
        mMeasured = 0;
        mUnderClock = 0;
        mMadeLevel = Float.NaN;
        mScreen.preview.setClock(null, 0, 0, false, 0L);
        // The photo itself may stay (a retry makes it again); its depth map and front are read anew.
        mLoaded = Math.min(mLoaded, 1);
        mAsked = 0;
        mLastStep = "";
    }

    /** Nothing to show: no photo picked and no Layered photo open. */
    private boolean nothingShown() {
        return mId == null && !mHasPhoto;
    }

    private void queryMissing() {
        Context app = getApplicationContext();
        WORKER.execute(() -> {
            long missing = Math.max(0L, TaiLayeredPhoto.status(app).optLong("missingBytes", 0L));
            mMain.post(() -> {
                if (mDestroyed) return;
                mMissing = missing;
                render();
                maybeStart();
            });
        });
    }

    // ---- The buttons --------------------------------------------------------------------------

    private void onStartButton() {
        LayeredMaking.Kind kind = shown().kind;
        if (kind == LayeredMaking.Kind.DOWNLOADING || kind == LayeredMaking.Kind.MAKING) {
            // Only this screen's make: a folder still opening is no make to stop.
            if (mId != null && LayeredMaker.get(this).isMaking(mId)) LayeredMaker.get(this).cancel();
        } else {
            pick();
        }
    }

    private void onEndButton() {
        switch (shown().kind) {
            case ASK_DOWNLOAD:
                mAgreed = true;
                render();
                maybeStart();
                break;
            case READY:
                apply();
                break;
            case FAILED:
            case CANCELLED:
                retry();
                break;
            default:
                break;
        }
    }

    private void apply() {
        String id = mId;
        LayeredMaking.Made made = mMade;
        if (mApplying || id == null) return;
        mApplying = true;
        render();
        float level = mSliderMoved && made != null && made.depthCut
            ? LayeredMaking.levelOf((float) mScreen.slider.getProgress() / LayeredPhotoScreen.SLIDER_MAX)
            : Float.NaN;
        Context app = getApplicationContext();
        LayeredStore.Clock clock = clockToSave();
        Boolean tilt = mTiltDraft;
        Float strength = mStrengthDraft;
        LayeredTapDraft draft = mTapSession != null ? mTapSession.draft() : null;
        java.util.List<LayeredTaps.Tap> taps = draft != null && draft.changed() && made != null && !made.depthCut
            ? draft.taps() : null;
        Boolean lock = mLockDraft;
        WORKER.execute(() -> {
            // This screen's slider shows the plain cut, so that is what it writes: taps chosen over the
            // cut in edit mode go with the cut they stood on.
            boolean ok = Float.isNaN(level)
                || LayeredTapping.commit(app, id, level, java.util.Collections.<LayeredTaps.Tap>emptyList());
            // The front made again from the automatic subject and the taps, before the clock is saved.
            if (ok && taps != null) ok = LayeredTapping.commit(app, id, taps);
            // The clock is saved with the wallpaper before it is set, so the set draws it.
            if (ok && clock != null) ok = LayeredStore.writeClock(LayeredStore.dir(app, id), clock);
            if (ok && tilt != null) ok = LayeredStore.writeTilt(LayeredStore.dir(app, id), tilt);
            if (ok && strength != null) ok = LayeredStore.writeParallax(LayeredStore.dir(app, id), strength);
            if (ok && lock != null) ok = LayeredStore.writeLock(LayeredStore.dir(app, id), lock);
            String error = ok ? LayeredPhotoWallpaper.applyNow(app, id) : "recut_failed";
            mMain.post(() -> {
                Landing landing = sLanding;
                if (error == null && landing != null) landing.onLanded(app);
                if (mDestroyed) return;
                mApplying = false;
                if (error == null) {
                    finish();
                } else {
                    AppNotice.show(this, R.string.layered_photo_apply_failed, false);
                    render();
                }
            });
        });
    }

    // ---- Showing ------------------------------------------------------------------------------

    @NonNull
    private LayeredMaking.Shown shown() {
        LayeredMaking.Make make = mMake;
        if (mStartFailure != null) {
            make = new LayeredMaking.Make(LayeredMaker.Phase.FAILED, "", 0, 0, mStartFailure, "", false);
        }
        // A folder opened by id holds its photo: it never asks to pick.
        boolean hasPhoto = mHasPhoto || mId != null;
        long missing = mId != null ? 0L : mMissing;
        return LayeredMaking.of(make, mMade, hasPhoto, missing < 0L ? 0L : missing, mAgreed);
    }

    private void render() {
        if (mDestroyed) return;
        LayeredPhotoScreen screen = mScreen;
        LayeredMaking.Shown s = shown();
        boolean working = s.kind == LayeredMaking.Kind.DOWNLOADING || s.kind == LayeredMaking.Kind.MAKING;
        String title;
        String message;
        int start;
        int end;
        switch (s.kind) {
            case ASK_DOWNLOAD:
                title = getString(R.string.layered_photo_title);
                message = getString(R.string.layered_photo_download_text,
                    Formatter.formatShortFileSize(this, s.downloadBytes));
                start = R.string.layered_photo_choose;
                end = R.string.layered_photo_download;
                break;
            case DOWNLOADING:
            case MAKING:
                title = s.step == LayeredMaking.Step.STARTING ? getString(stepText(s.step))
                    : getString(R.string.layered_photo_step_percent, getString(stepText(s.step)), s.percent);
                message = getString(R.string.layered_photo_leave_hint);
                start = R.string.layered_photo_stop;
                end = 0;
                break;
            case READY:
                title = getString(R.string.layered_photo_title);
                message = getString(s.frontEmpty ? R.string.layered_photo_ready_empty : R.string.layered_photo_ready);
                start = R.string.layered_photo_choose;
                end = mApplying ? 0 : R.string.action_apply;
                break;
            case FAILED:
                title = getString(R.string.layered_photo_title);
                message = getString(reasonText(s.reason));
                start = R.string.layered_photo_choose;
                end = R.string.layered_photo_retry;
                break;
            case CANCELLED:
                title = getString(R.string.layered_photo_title);
                message = getString(R.string.layered_photo_stopped);
                start = R.string.layered_photo_choose;
                end = s.canRetry ? R.string.layered_photo_retry : 0;
                break;
            default:
                title = getString(R.string.layered_photo_title);
                message = "";
                start = R.string.layered_photo_choose;
                end = 0;
                break;
        }
        if (s.tapTool && mTapStatus != 0) message = getString(mTapStatus);
        else if (s.tapTool && mTapFailure != 0) message = getString(mTapFailure);
        LayeredPhotoScreen.setText(screen.step, title);
        LayeredPhotoScreen.setText(screen.message, message);
        setVisible(screen.progress, working);
        if (working) {
            screen.progress.setIndeterminate(s.step == LayeredMaking.Step.STARTING);
            if (screen.progress.getProgress() != s.percent) screen.progress.setProgress(s.percent);
        }
        setVisible(screen.sliderBox, s.slider && mDepthPlane != null);
        setVisible(screen.extras, s.clockControls() && mClockDraft != null);
        LayeredTapSession session = mTapSession;
        boolean tapping = s.tapTool && session != null;
        setVisible(screen.tapBox, tapping);
        screen.preview.setTapListener(tapping && !mApplying ? mTapListener : null);
        if (tapping) screen.showTapButtons(session.draft().canUndo(), session.draft().canUndo());
        LayeredPhotoScreen.setButton(screen.start, start);
        LayeredPhotoScreen.setButton(screen.end, end);
        screen.preview.setShown(s.showDepth, s.showFront);
        if (wanted(s) > Math.max(mLoaded, mAsked)) load();
    }

    /** The pictures the preview needs: 1 the photo, 2 the depth map, 3 the front. */
    private static int wanted(@NonNull LayeredMaking.Shown s) {
        return s.showFront ? 3 : s.showDepth ? 2 : 1;
    }

    private static void setVisible(@NonNull View view, boolean visible) {
        int v = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != v) view.setVisibility(v);
    }

    // ---- The pictures -------------------------------------------------------------------------

    /** What one load read, handed to the main thread. */
    static final class Loaded {
        @Nullable Bitmap photo;
        @Nullable RectF home;
        @Nullable Bitmap depth;
        @Nullable byte[] depthPlane;
        int depthWidth;
        int depthHeight;
        @Nullable Bitmap front;
        @Nullable LayeredMaking.Made made;
        @Nullable LayeredStore.Clock clock;
        boolean tilt;
        float strength = LayeredStore.Choices.DEFAULT_PARALLAX;
        boolean lock = true;
        float level = Float.NaN;
        boolean unfinished;
        // Tap-to-choose: the subject found at preview size (null where the make found none: the
        // size is still the front's), the saved taps and every tap's object.
        @Nullable byte[] autoPlane;
        int autoWidth;
        int autoHeight;
        /** The objects found in the photo are saved: a tap needs no encoder run. */
        boolean tapFeatures;
        @Nullable java.util.List<LayeredTaps.Tap> savedTaps;
        @Nullable java.util.Map<Integer, byte[]> objects;
    }

    /** Reads what the photo's folder (or the pending photo) holds now, off the main thread. */
    private void load() {
        if (mLoading || mDestroyed) return;
        mLoading = true;
        Context app = getApplicationContext();
        String id = mId;
        boolean running = mMake != null && mMake.phase == LayeredMaker.Phase.RUNNING;
        int want = Math.max(wanted(shown()), mMade != null ? 3 : 1);
        mAsked = Math.max(mAsked, want);
        int have = mLoaded;
        int width = mScreenWidth;
        int height = mScreenHeight;
        boolean wantTaps = mTapSession == null;
        WORKER.execute(() -> {
            Loaded loaded = read(app, id, have, want, width, height, running, wantTaps);
            mMain.post(() -> onLoaded(id, loaded));
        });
    }

    @WorkerThread
    @NonNull
    private static Loaded read(@NonNull Context app, @Nullable String id, int have, int want, int width,
                               int height, boolean running, boolean wantTaps) {
        Loaded out = new Loaded();
        File dir = null;
        if (id != null) {
            try {
                dir = LayeredStore.dir(app, id);
            } catch (IllegalArgumentException e) {
                dir = null;
            }
        }
        File photo = dir == null ? null : LayeredStore.photoIn(dir);
        File homeOf = photo == null ? null : new File(dir, LayeredPhotoWallpaper.HOME_VIEW_NAME);
        if (photo == null) {
            photo = pendingPhoto(app);
            homeOf = photo;
        }
        if (dir != null) {
            LayeredStore.Choices choices = LayeredStore.readChoices(dir);
            if (choices != null && choices.made && LayeredStore.isMade(dir)) {
                boolean tappable = choices.front == LayeredStore.Front.SUBJECT;
                out.made = new LayeredMaking.Made(choices.front == LayeredStore.Front.DEPTH, choices.empty, tappable);
                out.level = choices.level;
                out.clock = choices.clock;
                out.tilt = choices.tilt;
                out.strength = choices.parallax;
                if (tappable && wantTaps) readTaps(dir, choices, out);
                out.lock = choices.lock;
            } else if (!running && !LayeredMaker.get(app).isMaking(id)) {
                out.unfinished = true;
            }
        }
        if (have < 1 && photo.isFile()) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(photo.getPath(), bounds);
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = WallFraming.sampleSize(bounds.outWidth, bounds.outHeight,
                    (long) Math.max(1, width) * Math.max(1, height));
                out.photo = decode(photo, options);
                WallCanvasRecord record = WallCanvasRecord.read(homeOf, bounds.outWidth, bounds.outHeight);
                if (out.photo != null && record != null) {
                    float sx = (float) out.photo.getWidth() / bounds.outWidth;
                    float sy = (float) out.photo.getHeight() / bounds.outHeight;
                    out.home = new RectF(record.home[WallCanvas.LEFT] * sx, record.home[WallCanvas.TOP] * sy,
                        record.home[WallCanvas.RIGHT] * sx, record.home[WallCanvas.BOTTOM] * sy);
                }
            }
        }
        if (dir != null && have < 2 && (want >= 2 || out.made != null)) {
            File depth = new File(dir, LayeredStore.DEPTH_FILE);
            Gray gray = depth.isFile() ? gray(depth) : null;
            if (gray != null) {
                out.depthPlane = gray.pixels;
                out.depthWidth = gray.width;
                out.depthHeight = gray.height;
                out.depth = alpha(gray.pixels, gray.width, gray.height);
            }
        }
        if (dir != null && have < 3 && (want >= 3 || out.made != null)) {
            File subject = new File(dir, LayeredStore.SUBJECT_FILE);
            Gray gray = subject.isFile() ? gray(subject) : null;
            if (gray != null) out.front = alpha(gray.pixels, gray.width, gray.height);
        }
        return out;
    }

    /** The subject found (where the make found one) and every tap's object the folder holds, for the tap tool. */
    @WorkerThread
    static void readTaps(@NonNull File dir, @NonNull LayeredStore.Choices choices, @NonNull Loaded out) {
        File auto = new File(dir, LayeredStore.SUBJECT_AUTO_FILE);
        if (!auto.isFile()) auto = new File(dir, LayeredStore.SUBJECT_FILE);
        Gray gray = auto.isFile() ? gray(auto) : null;
        if (gray == null) return;
        // A depth cut with no subject behind it: the front file gives the size, not a subject.
        out.autoPlane = choices.foundSubject() ? gray.pixels : null;
        out.tapFeatures = LayeredTapping.hasFeatures(dir);
        out.autoWidth = gray.width;
        out.autoHeight = gray.height;
        out.savedTaps = choices.taps;
        out.objects = new java.util.HashMap<>();
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            int tapId = LayeredTaps.idOfFile(file.getName());
            if (tapId <= 0 || out.objects.size() >= 2 * LayeredTaps.MAX_TAPS) continue;
            Gray object = gray(file);
            if (object != null) {
                out.objects.put(tapId, LayeredTaps.fit(object.pixels, object.width, object.height, gray.width,
                    gray.height));
            }
        }
    }

    @MainThread
    private void onLoaded(@Nullable String id, @NonNull Loaded loaded) {
        mLoading = false;
        boolean stale = mDestroyed || !java.util.Objects.equals(id, mId);
        if (stale) {
            recycle(loaded.photo);
            recycle(loaded.depth);
            recycle(loaded.front);
            if (!mDestroyed) {
                mAsked = mLoaded;
                load();
            }
            return;
        }
        if (loaded.photo != null) {
            recycle(mPhoto);
            mPhoto = loaded.photo;
            mScreen.preview.setPhoto(mPhoto, loaded.home);
            mLoaded = Math.max(mLoaded, 1);
        }
        if (loaded.depth != null) {
            recycle(mDepth);
            mDepth = loaded.depth;
            mDepthPlane = loaded.depthPlane;
            mDepthWidth = loaded.depthWidth;
            mDepthHeight = loaded.depthHeight;
            mScreen.preview.setDepth(mDepth);
            mLoaded = Math.max(mLoaded, 2);
        }
        if (loaded.front != null) {
            Bitmap old = mFront;
            mFront = loaded.front;
            mScreen.preview.setFront(mFront);
            recycle(old);
            mLoaded = 3;
        }
        if (loaded.made != null) {
            // Made: everything is on disk, so the pictures read now are the last.
            boolean first = mMade == null;
            mMade = loaded.made;
            mMadeLevel = loaded.level;
            if (mClockDraft == null) mClockDraft = LayeredMaking.openingClock(loaded.clock);
            if (mTiltDraft == null) mTiltDraft = loaded.tilt;
            if (mStrengthDraft == null) mStrengthDraft = loaded.strength;
            mScreen.showTilt(mTiltDraft, mStrengthDraft);
            if (mLockDraft == null) mLockDraft = loaded.lock;
            mScreen.showLock(mLockDraft);
            if (first && !mSliderMoved) {
                mScreen.slider.setProgress(Math.round(LayeredMaking.sliderOf(mMadeLevel)
                    * LayeredPhotoScreen.SLIDER_MAX));
            }
            if (mSliderMoved) recut();
            if (loaded.autoPlane != null && loaded.objects != null && mTapSession == null) {
                java.util.List<LayeredTaps.Tap> saved = loaded.savedTaps == null
                    ? java.util.Collections.<LayeredTaps.Tap>emptyList() : loaded.savedTaps;
                LayeredTapDraft draft = new LayeredTapDraft(saved, mRestoredTaps != null ? mRestoredTaps : saved,
                    mRestoredNextId);
                mTapSession = new LayeredTapSession(loaded.autoPlane, loaded.autoWidth, loaded.autoHeight,
                    loaded.objects, draft);
                mRestoredTaps = null;
                combine();
            }
        } else if (loaded.unfinished && mMake == null && mStartFailure == null) {
            // A folder whose make ended without this screen: it can be made again from what it holds.
            mStartFailure = "unfinished";
        }
        refreshClock();
        render();
    }

    // ---- Tap to choose -------------------------------------------------------------------------

    /** A tap on the preview while the tap tool shows: runs now, or waits in place of any waiting tap. */
    @MainThread
    private void onPreviewTap(float x, float y) {
        LayeredTapSession session = mTapSession;
        if (session == null || mApplying || mDestroyed) return;
        // A tap on what an earlier tap changed takes that tap back whole, with no model run.
        if (session.takeBack(x, y)) {
            mTapFailure = 0;
            combine();
            render();
            return;
        }
        if (session.draft().full()) {
            mTapFailure = R.string.layered_photo_tap_failed_too_many;
            render();
            return;
        }
        LayeredTapSession.Run run = session.offer(x, y);
        if (run != null) runTap(session, run);
    }

    /**
     * Runs one tap off the main thread: whether it adds or removes was read from the front as it is
     * now; the object comes back at the automatic plane's size and the front is combined again.
     */
    @MainThread
    private void runTap(@NonNull LayeredTapSession session, @NonNull LayeredTapSession.Run run) {
        String id = mId;
        if (id == null) return;
        int w = session.width();
        int h = session.height();
        int tapId = run.tap.id;
        float x = run.tap.x;
        float y = run.tap.y;
        mTapStatus = R.string.layered_photo_tap_finding;
        mTapFailure = 0;
        render();
        Context app = getApplicationContext();
        TAPS.execute(() -> {
            LayeredTapping.Outcome outcome = LayeredTapping.tap(app, id, tapId, x, y,
                () -> mMain.post(() -> {
                    if (mDestroyed) return;
                    mTapStatus = R.string.layered_photo_tap_objects;
                    render();
                }));
            byte[] object = null;
            if (outcome.ok && outcome.object != null) {
                Gray gray = gray(outcome.object);
                if (gray != null) object = LayeredTaps.fit(gray.pixels, gray.width, gray.height, w, h);
            }
            byte[] found = object;
            mMain.post(() -> onTapDone(id, session, run, found, outcome.code));
        });
    }

    @MainThread
    private void onTapDone(@NonNull String id, @NonNull LayeredTapSession session, @NonNull LayeredTapSession.Run run,
                           @Nullable byte[] object, @NonNull String code) {
        if (mDestroyed || session != mTapSession || !id.equals(mId)) return;
        mTapStatus = 0;
        mTapFailure = object != null ? 0 : tapFailureText(LayeredMaking.tapReasonOf(code));
        LayeredTapDraft.Point next = session.finish(run, object);
        if (object != null) combine();
        render();
        if (next == null) return;
        // The tap that waited takes back what a tap changed, this one's object included; else it runs.
        LayeredTapSession.Run after = session.next(next);
        if (after != null) {
            runTap(session, after);
        } else {
            // It ran nothing: it took a tap back, or the list has no room for another.
            if (session.draft().full()) mTapFailure = R.string.layered_photo_tap_failed_too_many;
            combine();
            render();
        }
    }

    @StringRes
    static int tapFailureText(@NonNull LayeredMaking.TapReason reason) {
        switch (reason) {
            case NOTHING_FOUND: return R.string.layered_photo_tap_failed_nothing;
            case BUSY: return R.string.layered_photo_failed_busy;
            case MEMORY: return R.string.layered_photo_failed_memory;
            case MISSING: return R.string.layered_photo_tap_failed_missing;
            case TOO_MANY: return R.string.layered_photo_tap_failed_too_many;
            default: return R.string.layered_photo_tap_failed_other;
        }
    }

    /** Undo or reset changed the taps: the front is combined again, no model runs. */
    @MainThread
    private void onTapsChanged() {
        mTapFailure = 0;
        combine();
        render();
    }

    /**
     * The front from the automatic subject and the taps as they stand, made on the worker into a
     * picture no larger than the automatic plane ({@link #OVERLAY_MAX_SIDE}); only the newest lands.
     */
    @MainThread
    private void combine() {
        LayeredTapSession session = mTapSession;
        if (session == null || mDestroyed) return;
        LayeredTapSession.Plan plan = session.plan();
        int generation = ++mCombineGeneration;
        WORKER.execute(() -> {
            byte[] plane = plan.make();
            Bitmap front = alpha(plane, plan.width, plan.height);
            mMain.post(() -> {
                if (mDestroyed || generation != mCombineGeneration || front == null || session != mTapSession) {
                    recycle(front);
                    return;
                }
                session.shown(plane);
                Bitmap old = mFront;
                mFront = front;
                mScreen.preview.setFront(front);
                recycle(old);
                mLoaded = Math.max(mLoaded, 3);
            });
        });
    }

    // ---- The wallpaper clock ------------------------------------------------------------------

    /** Wires the clock's controls: each change makes a new draft and shows it at once. */
    private void wireClock() {
        LayeredPhotoScreen screen = mScreen;
        screen.tiltSwitch.setOnCheckedChangeListener((button, checked) -> {
            mTiltDraft = checked;
            mScreen.showTilt(checked, mStrengthDraft != null ? mStrengthDraft : LayeredStore.Choices.DEFAULT_PARALLAX);
        });
        screen.strength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) mStrengthDraft = DepthCards.strengthOf((float) progress / LayeredPhotoScreen.CLOCK_SLIDER_MAX);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        screen.lockSwitch.setOnCheckedChangeListener((button, checked) -> mLockDraft = checked);
        screen.clockSwitch.setOnCheckedChangeListener((button, checked) -> {
            LayeredStore.Clock d = mClockDraft;
            if (d == null || d.on == checked) return;
            setClockDraft(d.withOn(checked).withMeasured(0));
        });
        screen.dateSwitch.setOnCheckedChangeListener((button, checked) -> {
            LayeredStore.Clock d = mClockDraft;
            if (d == null || d.date == checked) return;
            setClockDraft(d.withDate(checked).withMeasured(0));
        });
        for (int i = 0; i < screen.faces.getChildCount(); i++) {
            View chip = screen.faces.getChildAt(i);
            chip.setOnClickListener(v -> {
                LayeredStore.Clock d = mClockDraft;
                if (d == null) return;
                setClockDraft(d.withFace((String) v.getTag()).withMeasured(0));
                mScreen.preview.showClockHint();
            });
        }
        for (int i = 0; i < screen.colours.getChildCount(); i++) {
            final boolean photo = i == 0;
            screen.colours.getChildAt(i).setOnClickListener(v -> {
                LayeredStore.Clock d = mClockDraft;
                if (d == null) return;
                int colour = photo ? 0 : (Integer) v.getTag();
                setClockDraft(d.withColour(colour));
                mScreen.preview.showClockHint();
            });
        }
        SeekBar.OnSeekBarChangeListener drag = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                LayeredStore.Clock d = mClockDraft;
                if (!fromUser || d == null) return;
                float share = (float) progress / LayeredPhotoScreen.CLOCK_SLIDER_MAX;
                boolean size = bar == mScreen.clockSize;
                setClockDraft((size ? d.withSize(share) : d.withPlace(d.across, share)).withMeasured(0));
            }

            // While the clock is dragged its whole outline shows over the subject, then fades to the true cut.
            @Override public void onStartTrackingTouch(SeekBar bar) {
                mScreen.preview.setClockDragging(true);
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                mScreen.preview.setClockDragging(false);
            }
        };
        screen.clockSize.setOnSeekBarChangeListener(drag);
        screen.clockHeight.setOnSeekBarChangeListener(drag);
    }

    private void setClockDraft(@NonNull LayeredStore.Clock draft) {
        mClockDraft = draft;
        refreshClock();
    }

    /**
     * Shows the draft on the controls and in the preview, the colour from the photo measured again
     * under the clock's box as it moves.
     */
    private void refreshClock() {
        LayeredStore.Clock d = mClockDraft;
        if (d == null || mDestroyed) return;
        Bitmap photo = mPhoto;
        if (photo != null && !photo.isRecycled() && mScreen.preview.clockBoxInPhoto(d, mClockBoxes)) {
            WallpaperClockPolicy.samplePointsInto(mClockBoxes[WallpaperClockPolicy.CLOCK_LEFT],
                mClockBoxes[WallpaperClockPolicy.CLOCK_TOP], mClockBoxes[WallpaperClockPolicy.CLOCK_RIGHT],
                mClockBoxes[WallpaperClockPolicy.CLOCK_BOTTOM], mClockPoints);
            mUnderClock = WallpaperClockScene.sampleAverage(photo, mClockPoints);
            mMeasured = WallpaperClockScene.sample(photo, mClockPoints);
        }
        mScreen.showClock(d, mMeasured);
        int ink = WallpaperClockArt.inkOf(d, mMeasured);
        mScreen.preview.setClock(d, ink, WallpaperClockPolicy.groundFor(mUnderClock, ink),
            android.text.format.DateFormat.is24HourFormat(this), System.currentTimeMillis());
    }

    /** The draft as Apply saves it: with the colour measured from the photo when it is from the photo. */
    @Nullable
    private LayeredStore.Clock clockToSave() {
        LayeredStore.Clock d = mClockDraft;
        if (d == null) return null;
        return d.withMeasured(d.fromPhoto() ? mMeasured : 0);
    }

    /** Cuts the front again at the slider's level from the held depth map, off the main thread. */
    private void recut() {
        byte[] plane = mDepthPlane;
        if (plane == null || mDestroyed) return;
        int w = mDepthWidth;
        int h = mDepthHeight;
        float level = LayeredMaking.levelOf((float) mScreen.slider.getProgress() / LayeredPhotoScreen.SLIDER_MAX);
        int photo = mPhotoGeneration;
        WORKER.execute(() -> {
            Bitmap front = alpha(LayeredRecut.cut(plane, w, h, level), w, h);
            mMain.post(() -> {
                if (mDestroyed || photo != mPhotoGeneration) {
                    recycle(front);
                    return;
                }
                Bitmap old = mFront;
                mFront = front;
                mScreen.preview.setFront(front);
                recycle(old);
                mLoaded = Math.max(mLoaded, 3);
            });
        });
    }

    static final class Gray {
        final byte[] pixels;
        final int width;
        final int height;

        Gray(byte[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    /** A grey picture's levels, no more than {@link #OVERLAY_MAX_SIDE} on its longer side. */
    @WorkerThread
    @Nullable
    static Gray gray(@NonNull File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > OVERLAY_MAX_SIDE) sample *= 2;
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = decode(file, options);
        if (bitmap == null) return null;
        try {
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            int[] row = new int[w];
            byte[] plane = new byte[w * h];
            for (int y = 0; y < h; y++) {
                bitmap.getPixels(row, 0, w, 0, y, w, 1);
                for (int x = 0; x < w; x++) plane[y * w + x] = (byte) ((row[x] >> 16) & 0xFF);
            }
            return new Gray(plane, w, h);
        } finally {
            bitmap.recycle();
        }
    }

    /** An alpha-only picture of a 0..255 plane, drawn in a paint's colour. */
    @WorkerThread
    @Nullable
    private static Bitmap alpha(@NonNull byte[] plane, int w, int h) {
        try {
            int[] argb = new int[w * h];
            for (int i = 0; i < argb.length; i++) argb[i] = (plane[i] & 0xFF) << 24;
            Bitmap full = Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888);
            Bitmap alpha = full.extractAlpha();
            full.recycle();
            return alpha;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    @WorkerThread
    @Nullable
    private static Bitmap decode(@NonNull File file, @NonNull BitmapFactory.Options options) {
        try {
            return BitmapFactory.decodeFile(file.getPath(), options);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    private static void recycle(@Nullable Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
    }
}
