package com.termux.app.chrome.wallpaper;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallFraming;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The framing step (ADR 0047), a screen of the launcher's own: the picked photo moves and zooms
 * under the dotted overlay ({@link WallpaperFramingView}), and Apply writes the framed picture and
 * its home view record to the caller's file. Cancel and Back leave with nothing written; Back
 * from the full-size home view returns to framing first.
 *
 * <p>The caller says what to frame ({@link Request}): the screen the home view is shaped for and
 * the standard reach on each side, so Photo, Layered photo (reach plus its margin), Video (no
 * reach: the centre cover) and a Shader's photo open the same step. It opens on the default
 * framing for that reach.</p>
 *
 * <p>The photo is copied into the launcher's files first, so a rotation or a restart mid-framing
 * keeps both the photo and the framing (saved with the instance state).</p>
 */
public final class WallpaperFramingActivity extends AppCompatActivity {

    /** The result when the picture could not be read or written. */
    public static final int RESULT_FAILED = Activity.RESULT_FIRST_USER;

    static final String EXTRA_SCREEN_WIDTH = "com.termux.app.wallpaper.framing.SCREEN_WIDTH";
    static final String EXTRA_SCREEN_HEIGHT = "com.termux.app.wallpaper.framing.SCREEN_HEIGHT";
    static final String EXTRA_REACH_LEFT = "com.termux.app.wallpaper.framing.REACH_LEFT";
    static final String EXTRA_REACH_RIGHT = "com.termux.app.wallpaper.framing.REACH_RIGHT";
    static final String EXTRA_OPEN_ON_COVER = "com.termux.app.wallpaper.framing.OPEN_ON_COVER";
    static final String EXTRA_OUTPUT = "com.termux.app.wallpaper.framing.OUTPUT";
    static final String EXTRA_KEEP_WHOLE = "com.termux.app.wallpaper.framing.KEEP_WHOLE";

    private static final String STATE_HOME_LEFT = "framing_home_left";
    private static final String STATE_HOME_TOP = "framing_home_top";
    private static final String STATE_UNIT = "framing_unit";
    private static final String STATE_PREVIEW = "framing_preview";

    /** What to frame, for whom, and where the result goes. */
    public static final class Request {
        @NonNull public final Uri source;
        /** The screen the home view is shaped for (portrait). */
        public final int screenWidth;
        public final int screenHeight;
        /** The standard reach on each side, in screens. */
        public final float reachLeft;
        public final float reachRight;
        /** Where Apply writes the picture; its record goes beside it. */
        @NonNull public final File output;
        /**
         * A Layered photo: Apply writes the whole photo, upright, with a record whose home view is
         * the framed one in its pixels, so the make runs on the whole photo and framing again later
         * needs no new make. Otherwise only the framed part is stored.
         */
        public final boolean keepWhole;
        /**
         * Opens on the centre cover with no reach until the framing is moved (a Video); a framing
         * left alone writes nothing and ends with RESULT_OK ({@link WallFraming#reachHeld}).
         */
        public final boolean openOnCover;

        public Request(@NonNull Uri source, int screenWidth, int screenHeight, float reachLeft,
                       float reachRight, @NonNull File output) {
            this(source, screenWidth, screenHeight, reachLeft, reachRight, output, false, false);
        }

        public Request(@NonNull Uri source, int screenWidth, int screenHeight, float reachLeft,
                       float reachRight, @NonNull File output, boolean keepWhole,
                       boolean openOnCover) {
            this.keepWhole = keepWhole;
            this.openOnCover = openOnCover;
            this.source = source;
            this.screenWidth = Math.max(1, screenWidth);
            this.screenHeight = Math.max(1, screenHeight);
            this.reachLeft = Math.max(0f, reachLeft);
            this.reachRight = Math.max(0f, reachRight);
            this.output = output;
        }

        /**
         * A Photo: half a screen of reach to the right and, when a page sits left of Home page 1
         * now, a quarter of a screen to the left.
         */
        @NonNull
        public static Request photo(@NonNull Uri source, int screenWidth, int screenHeight,
                                    boolean pageLeftOfHome, @NonNull File output) {
            return new Request(source, screenWidth, screenHeight,
                pageLeftOfHome ? WallCanvas.STANDARD_REACH_LEFT : 0f,
                WallCanvas.STANDARD_REACH_RIGHT, output);
        }

        /**
         * A Layered photo: a Photo's reach with the layers' margin added on each side
         * ({@link LayeredPhotoLayers#marginsInto}), the photo kept whole.
         */
        @NonNull
        public static Request layered(@NonNull Uri source, int screenWidth, int screenHeight,
                                      boolean pageLeftOfHome, @NonNull File output) {
            float left = pageLeftOfHome ? WallCanvas.STANDARD_REACH_LEFT : 0f;
            float right = WallCanvas.STANDARD_REACH_RIGHT;
            float[] margins = new float[4];
            LayeredPhotoLayers.marginsInto(left, right, margins);
            return new Request(source, screenWidth, screenHeight, left + margins[WallCanvas.LEFT],
                right + margins[WallCanvas.RIGHT], output, true, false);
        }

        /**
         * A shader's photo: a Photo's reach, the photo kept whole (the shader samples all of it and
         * is told where the home view is, ADR 0047).
         */
        @NonNull
        public static Request shaderPhoto(@NonNull Uri source, int screenWidth, int screenHeight,
                                          boolean pageLeftOfHome, @NonNull File output) {
            return new Request(source, screenWidth, screenHeight,
                pageLeftOfHome ? WallCanvas.STANDARD_REACH_LEFT : 0f,
                WallCanvas.STANDARD_REACH_RIGHT, output, true, false);
        }

        /**
         * A Video's still frame: the same standard reach as a Photo, opening on the centre cover
         * (the fit a video has always had) with none until the user moves or zooms it.
         */
        @NonNull
        public static Request video(@NonNull Uri frame, int screenWidth, int screenHeight,
                                    boolean pageLeftOfHome, @NonNull File output) {
            return new Request(frame, screenWidth, screenHeight,
                pageLeftOfHome ? WallCanvas.STANDARD_REACH_LEFT : 0f,
                WallCanvas.STANDARD_REACH_RIGHT, output, false, true);
        }

        @NonNull
        Intent toIntent(@NonNull Context context) {
            return new Intent(context, WallpaperFramingActivity.class)
                .setData(source)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(EXTRA_SCREEN_WIDTH, screenWidth)
                .putExtra(EXTRA_SCREEN_HEIGHT, screenHeight)
                .putExtra(EXTRA_REACH_LEFT, reachLeft)
                .putExtra(EXTRA_REACH_RIGHT, reachRight)
                .putExtra(EXTRA_OPEN_ON_COVER, openOnCover)
                .putExtra(EXTRA_OUTPUT, output.getAbsolutePath())
                .putExtra(EXTRA_KEEP_WHOLE, keepWhole);
        }

        @Nullable
        static Request fromIntent(@Nullable Intent intent) {
            if (intent == null || intent.getData() == null) return null;
            String output = intent.getStringExtra(EXTRA_OUTPUT);
            if (output == null) return null;
            return new Request(intent.getData(), intent.getIntExtra(EXTRA_SCREEN_WIDTH, 0),
                intent.getIntExtra(EXTRA_SCREEN_HEIGHT, 0),
                intent.getFloatExtra(EXTRA_REACH_LEFT, 0f),
                intent.getFloatExtra(EXTRA_REACH_RIGHT, 0f), new File(output),
                intent.getBooleanExtra(EXTRA_KEEP_WHOLE, false),
                intent.getBooleanExtra(EXTRA_OPEN_ON_COVER, false));
        }
    }

    /** Whether the Workspaces stand below Home, so the picture is framed with reach below it. */
    private boolean reachBelow() {
        return reachBelow(this);
    }

    /** {@link #reachBelow()} for a caller with no step of its own (framing in edit mode). */
    static boolean reachBelow(@NonNull Context context) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context, false);
        return prefs == null || com.termux.app.chrome.HomeViewPolicy.framesReachBelow(
            com.termux.app.tiling.StackAxis.read(prefs.getTrmxWorkspacesPlace()).wallpaperDriftsDown());
    }

    /** Opens the step; the result is an Activity result code ({@link #RESULT_FAILED} included). */
    public static final class Contract extends ActivityResultContract<Request, Integer> {
        @NonNull @Override
        public Intent createIntent(@NonNull Context context, Request input) {
            return input.toIntent(context);
        }

        @NonNull @Override
        public Integer parseResult(int resultCode, @Nullable Intent intent) {
            return resultCode;
        }
    }

    private final Handler mMain = new Handler(Looper.getMainLooper());
    /**
     * One worker for every instance, so a step rebuilt by a rotation reads the photo copy only
     * after the instance before it finished writing it. Its thread ends when idle.
     */
    private static final ExecutorService WORKER = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>());
    private final WallFraming mFraming = new WallFraming();
    @Nullable private Request mRequest;
    @Nullable private WallpaperFramingScreen mScreen;
    @Nullable private WallpaperFramingPictures.Facts mFacts;
    @Nullable private Bitmap mPicture;
    @Nullable private Bundle mRestore;
    private boolean mApplying;

    @Override protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mRequest = Request.fromIntent(getIntent());
        if (mRequest == null) {
            setResult(RESULT_FAILED);
            finish();
            return;
        }
        mRestore = savedInstanceState;
        WallpaperFramingScreen screen = new WallpaperFramingScreen(this);
        mScreen = screen;
        setContentView(screen.root);
        screen.setReady(false);
        screen.cancel.setOnClickListener(v -> leave());
        screen.preview.setOnClickListener(v -> screen.showPreview(this, !screen.framing.isPreview()));
        screen.apply.setOnClickListener(v -> apply());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (screen.framing.isPreview()) screen.showPreview(WallpaperFramingActivity.this, false);
                else leave();
            }
        });
        load(savedInstanceState != null);
    }

    /** Copies the photo in (unless a restored step already has it), then decodes the preview. */
    private void load(boolean restored) {
        Request request = mRequest;
        if (request == null) return;
        Context app = getApplicationContext();
        WORKER.execute(() -> {
            File copy = WallpaperFramingPictures.sourceCopy(app);
            boolean ready = restored && copy.isFile() && copy.length() > 0
                || WallpaperFramingPictures.copy(app, request.source, copy);
            WallpaperFramingPictures.Facts facts = ready ? WallpaperFramingPictures.facts(copy) : null;
            int sample = facts == null ? 1
                : WallpaperFramingPictures.previewSample(facts, request.screenWidth, request.screenHeight);
            Bitmap picture = facts == null ? null : WallpaperFramingPictures.decodePreview(copy, sample);
            mMain.post(() -> onLoaded(facts, picture, sample));
        });
    }

    private void onLoaded(@Nullable WallpaperFramingPictures.Facts facts, @Nullable Bitmap picture,
                          int sample) {
        Request request = mRequest;
        WallpaperFramingScreen screen = mScreen;
        if (isDestroyed() || request == null || screen == null) {
            if (picture != null) picture.recycle();
            return;
        }
        if (facts == null || picture == null) {
            fail();
            return;
        }
        mFacts = facts;
        mPicture = picture;
        mFraming.setReachBelow(reachBelow());
        mFraming.reset(facts.uprightWidth(), facts.uprightHeight(), request.screenWidth,
            request.screenHeight, request.reachLeft, request.reachRight, request.openOnCover);
        Bundle restore = mRestore;
        if (restore != null && restore.containsKey(STATE_UNIT)) {
            mFraming.set(restore.getFloat(STATE_HOME_LEFT), restore.getFloat(STATE_HOME_TOP),
                restore.getFloat(STATE_UNIT));
        }
        screen.framing.setPicture(picture, sample, facts, mFraming);
        screen.showPreview(this, restore != null && restore.getBoolean(STATE_PREVIEW));
        mRestore = null;
        screen.setReady(true);
    }

    private void apply() {
        Request request = mRequest;
        WallpaperFramingPictures.Facts facts = mFacts;
        WallpaperFramingScreen screen = mScreen;
        if (mApplying || request == null || facts == null || screen == null) return;
        if (mFraming.reachHeld()) {
            // A video left on the fit it opened on: nothing to store, it keeps that fit.
            setResult(RESULT_OK);
            finish();
            return;
        }
        mApplying = true;
        screen.setReady(false);
        Context app = getApplicationContext();
        WallFraming framing = mFraming.snapshot(request.screenWidth, request.screenHeight,
            request.reachLeft, request.reachRight, request.openOnCover);
        WORKER.execute(() -> {
            File copy = WallpaperFramingPictures.sourceCopy(app);
            boolean ok = request.keepWhole
                ? WallpaperFramingPictures.renderWhole(copy, facts, framing, request.output)
                : WallpaperFramingPictures.render(copy, facts, framing, request.output);
            mMain.post(() -> {
                if (isDestroyed()) return;
                setResult(ok ? RESULT_OK : RESULT_FAILED);
                finish();
            });
        });
    }

    private void leave() {
        setResult(RESULT_CANCELED);
        finish();
    }

    private void fail() {
        setResult(RESULT_FAILED);
        finish();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mFacts != null) {
            outState.putFloat(STATE_HOME_LEFT, mFraming.homeLeft());
            outState.putFloat(STATE_HOME_TOP, mFraming.homeTop());
            outState.putFloat(STATE_UNIT, mFraming.unit());
            outState.putBoolean(STATE_PREVIEW, mScreen != null && mScreen.framing.isPreview());
        } else if (mRestore != null) {
            // Not loaded yet: hand the framing on untouched.
            outState.putAll(mRestore);
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (mScreen != null) mScreen.framing.setPicture(null, 1, null, null);
        Bitmap picture = mPicture;
        mPicture = null;
        boolean ending = isFinishing();
        Context app = getApplicationContext();
        WORKER.execute(() -> {
            if (picture != null) picture.recycle();
            // The copy outlives a rotation; it goes when the step ends.
            if (ending) {
                //noinspection ResultOfMethodCallIgnored
                WallpaperFramingPictures.sourceCopy(app).delete();
            }
        });
    }
}
