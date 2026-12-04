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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Framing the wallpaper in place (the Wallpaper card's crop glyph): {@link WallpaperFramingView}
 * stands over the live screen in edit mode, the picture moves and zooms under two fingers, and
 * turning the glyph off cuts the framed part as a new picture, which the host takes as a pick (one
 * Undo step, set on Done). Nothing is cut when the picture was left where it was. The picture is
 * read and cut on one worker; the view holds one decoded preview while it is up.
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

        /** Where the cut picture is written; its record goes beside it. Called on the worker. */
        @WorkerThread
        @NonNull File output();

        /** Puts {@code view} over the live screen under edit mode's touch owner; null takes it away. */
        void mount(@Nullable View view);

        /** The cut picture is written ({@code ok}) or could not be. */
        void framed(boolean ok);

        /** The framing ended on its own (no picture to frame): the glyph goes back to off. */
        void ended();
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wallpaper-framer");
        t.setDaemon(true);
        return t;
    });

    @NonNull private final Context mContext;
    @NonNull private final Host mHost;
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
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
        mContext = context.getApplicationContext();
        mHost = host;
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
        WORKER.execute(() -> {
            File photo = mHost.picture();
            WallpaperFramingPictures.Facts facts = photo == null ? null : WallpaperFramingPictures.facts(photo);
            int sample = facts == null ? 1 : WallpaperFramingPictures.previewSample(facts, screen[0], screen[1]);
            Bitmap picture = facts == null ? null : WallpaperFramingPictures.decodePreview(photo, sample);
            final int usedSample = sample;
            mMain.post(() -> onLoaded(token, photo, facts, picture, usedSample, left));
        });
    }

    @MainThread
    private void onLoaded(int token, @Nullable File photo, @Nullable WallpaperFramingPictures.Facts facts,
                          @Nullable Bitmap picture, int sample, boolean pageLeft) {
        if (token != mToken || !mOn) {
            if (picture != null) WORKER.execute(picture::recycle);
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
        view.setTwoFingerOnly(true);
        view.setPicture(picture, sample, facts, mFraming);
        mView = view;
        mHost.mount(view);
    }

    /** Whether the picture was moved or zoomed since the framing came up. */
    boolean moved() {
        return mFraming.homeLeft() != mStart[0] || mFraming.homeTop() != mStart[1]
            || mFraming.unit() != mStart[2];
    }

    /**
     * Puts the framing down. {@code apply} cuts the framed part first when the picture moved, and
     * the host takes it; otherwise (Back, Revert, edit mode closing) nothing is cut.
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
        WORKER.execute(() -> {
            boolean ok = false;
            if (framing != null) {
                try {
                    ok = WallpaperFramingPictures.render(photo, facts, framing, mHost.output());
                } catch (RuntimeException e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "Cutting the framed picture failed", e);
                }
            }
            if (picture != null) picture.recycle();
            if (framing != null) {
                final boolean written = ok;
                mMain.post(() -> mHost.framed(written));
            }
        });
    }
}
