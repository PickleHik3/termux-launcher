package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallFraming;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Framing the wallpaper in place (the Wallpaper card's crop glyph): {@link WallpaperFramingView}
 * stands over the live screen in edit mode, the picture moves under one or two fingers and zooms
 * under two (the picture the live screen shows now, a tried one included), and
 * turning the glyph off cuts the framed part as a new picture, which the host takes as a pick (one
 * Undo step, set on Done). Nothing is cut when the picture was left where it was. The picture is
 * read on one worker; the cut is handed to the host ({@link Host#cut}), which makes it on the
 * wallpaper's own worker within the visit it was asked in. The view holds one decoded preview
 * while it is up.
 */
public final class WallpaperFramer {

    private static final String LOG_TAG = "WallpaperFramer";

    /** What framing needs from the launcher. */
    public interface Host {
        /** The picture to frame, or null when there is none of ours. Called on the worker. */
        @WorkerThread
        @Nullable File picture();

        /** Whether a page sits left of Home page 1 now (the framing's left reach). */
        boolean pageLeftOfHome();

        /** Puts {@code view} over the live screen under edit mode's touch owner; null takes it away. */
        void mount(@Nullable View view);

        /**
         * The framed part is to be cut: {@code cut} writes it (and its record beside it) when the
         * host runs it, on a worker. The host takes the written picture as a pick.
         */
        void cut(@NonNull EditWallpaper.Cut cut);

        /** The framing ended on its own (no picture to frame): the glyph goes back to off. */
        void ended();
    }

    /** How the picture is read, decoded and cut; {@link WallpaperFramingPictures} in the app. */
    interface Pictures {
        @Nullable WallpaperFramingPictures.Facts facts(@NonNull File photo);

        @Nullable Bitmap decodePreview(@NonNull File photo, int sample);

        boolean render(@NonNull File photo, @NonNull WallpaperFramingPictures.Facts facts,
                       @NonNull WallFraming framing, @NonNull File out);
    }

    private static final Pictures FILES = new Pictures() {
        @Nullable @Override public WallpaperFramingPictures.Facts facts(@NonNull File photo) {
            return WallpaperFramingPictures.facts(photo);
        }

        @Nullable @Override public Bitmap decodePreview(@NonNull File photo, int sample) {
            return WallpaperFramingPictures.decodePreview(photo, sample);
        }

        @Override public boolean render(@NonNull File photo, @NonNull WallpaperFramingPictures.Facts facts,
                                        @NonNull WallFraming framing, @NonNull File out) {
            return WallpaperFramingPictures.render(photo, facts, framing, out);
        }
    };

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wallpaper-framer");
        t.setDaemon(true);
        return t;
    });

    @NonNull private final Context mContext;
    @NonNull private final Host mHost;
    @NonNull private final Executor mWorker;
    @NonNull private final Executor mMain;
    @NonNull private final Pictures mPictures;
    @NonNull private final WallFraming mFraming = new WallFraming();
    @NonNull private final float[] mStart = new float[3];

    @Nullable private WallpaperFramingView mView;
    @Nullable private WallpaperFramingPictures.Facts mFacts;
    @Nullable private File mPhoto;
    @Nullable private Bitmap mPicture;
    @NonNull private int[] mScreen = new int[2];
    private float mReachLeft;
    private float mReachRight;
    private boolean mOn;
    /** Bumped on every start and end, so a late answer of an older one does nothing. */
    private int mToken;

    public WallpaperFramer(@NonNull Context context, @NonNull Host host) {
        this(context, host, null, null, null);
    }

    /** Null parts are the app's: the framer's worker, the main looper, the picture files. */
    WallpaperFramer(@NonNull Context context, @NonNull Host host, @Nullable Executor worker,
                    @Nullable Executor main, @Nullable Pictures pictures) {
        mContext = context.getApplicationContext();
        mHost = host;
        mWorker = worker != null ? worker : WORKER;
        mMain = main != null ? main : new Handler(Looper.getMainLooper())::post;
        mPictures = pictures != null ? pictures : FILES;
    }

    /** Whether the framing is up (or on its way up). */
    public boolean isOn() {
        return mOn;
    }

    /** Raises the framing over the live screen. Up already, nothing. */
    @MainThread
    public void start() {
        if (mOn) return;
        mOn = true;
        final int token = ++mToken;
        final boolean left = mHost.pageLeftOfHome();
        mScreen = ManagedWallpaper.portraitSize(mContext);
        final int[] screen = mScreen;
        mWorker.execute(() -> {
            File photo = mHost.picture();
            WallpaperFramingPictures.Facts facts = photo == null ? null : mPictures.facts(photo);
            int sample = facts == null ? 1 : WallpaperFramingPictures.previewSample(facts, screen[0], screen[1]);
            Bitmap picture = facts == null ? null : mPictures.decodePreview(photo, sample);
            final int usedSample = sample;
            mMain.execute(() -> onLoaded(token, photo, facts, picture, usedSample, left));
        });
    }

    @MainThread
    private void onLoaded(int token, @Nullable File photo, @Nullable WallpaperFramingPictures.Facts facts,
                          @Nullable Bitmap picture, int sample, boolean pageLeft) {
        if (token != mToken || !mOn) {
            if (picture != null) mWorker.execute(picture::recycle);
            return;
        }
        if (photo == null || facts == null || picture == null) {
            mOn = false;
            mHost.ended();
            return;
        }
        mPhoto = photo;
        mFacts = facts;
        mPicture = picture;
        mReachLeft = pageLeft ? WallCanvas.STANDARD_REACH_LEFT : 0f;
        mReachRight = WallCanvas.STANDARD_REACH_RIGHT;
        mFraming.setReachBelow(WallpaperFramingActivity.reachBelow(mContext));
        mFraming.reset(facts.uprightWidth(), facts.uprightHeight(), mScreen[0], mScreen[1],
            mReachLeft, mReachRight, false);
        mStart[0] = mFraming.homeLeft();
        mStart[1] = mFraming.homeTop();
        mStart[2] = mFraming.unit();
        WallpaperFramingView view = new WallpaperFramingView(mContext);
        view.setPicture(picture, sample, facts, mFraming);
        mView = view;
        mHost.mount(view);
    }

    /**
     * The live screen shows another picture (a photo tried or undone while the crop is up): the
     * framing comes up again over that one, uncut. Down, nothing.
     */
    @MainThread
    public void reframe() {
        if (!mOn) return;
        end(false);
        start();
    }

    /** The photo the framing is over now; null while it is down or loading. For tests. */
    @Nullable
    File photo() {
        return mPhoto;
    }

    /** The framing the view moves, for a test standing in for two fingers. */
    @NonNull
    WallFraming framing() {
        return mFraming;
    }

    /** Whether the picture was moved or zoomed since the framing came up. */
    boolean moved() {
        return mFraming.homeLeft() != mStart[0] || mFraming.homeTop() != mStart[1]
            || mFraming.unit() != mStart[2];
    }

    /**
     * Puts the framing down. {@code apply} hands the host the cut of the framed part when the
     * picture moved; otherwise (Back, Revert, edit mode closing without Done) nothing is cut. The
     * cut owns its own copy of the framing, so the next framing cannot change it.
     */
    @MainThread
    public void end(boolean apply) {
        if (!mOn) return;
        mOn = false;
        mToken++;
        final WallpaperFramingPictures.Facts facts = mFacts;
        final File photo = mPhoto;
        final boolean cut = apply && facts != null && photo != null && mView != null && moved();
        final WallFraming framing = cut ? mFraming.snapshot(mScreen[0], mScreen[1], mReachLeft,
            mReachRight, false) : null;
        WallpaperFramingView view = mView;
        mView = null;
        mFacts = null;
        mPhoto = null;
        final Bitmap picture = mPicture;
        mPicture = null;
        mHost.mount(null);
        if (view != null) view.setPicture(null, 1, null, null);
        if (picture != null) mWorker.execute(picture::recycle);
        if (framing == null) return;
        final Pictures pictures = mPictures;
        mHost.cut(out -> {
            try {
                return pictures.render(photo, facts, framing, out);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Cutting the framed picture failed", e);
                return false;
            }
        });
    }
}
