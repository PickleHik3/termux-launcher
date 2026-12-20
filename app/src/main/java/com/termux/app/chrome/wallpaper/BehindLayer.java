package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Picture;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.shared.logger.Logger;

/**
 * Hosts the widget behind the subject and keeps a picture of it (ADR 0064 §2). The widget's view
 * stands in a stage attached to the window and shown, so it gets its updates and its clocks tick,
 * but the stage is fully transparent and keeps its invalidations to itself: the window never
 * draws it for the widget, and it takes no touches. When the widget changes it is recorded again
 * into a {@link Picture}, at most once a second and only while the window is visible; the
 * wallpaper's own view, glass's composer and the front over a linked shader draw that picture
 * between the layers. Each of those asks through its own {@link Client}; one widget stands at a
 * time, the one last asked for among the clients still asking. Main thread.
 *
 * <p>Memory: the widget's views and one recording of its box.</p>
 */
public final class BehindLayer {
    private static final String LOG_TAG = "BehindLayer";

    /** The least time between two recordings of the widget. */
    static final long RECORD_GAP_MS = 1000L;

    /** Where the widget's view comes from: the launcher's own widgets and the depth widget host. */
    public interface Widgets {
        /**
         * {@code widget}'s view, laid out at {@code widthPx} by {@code heightPx}; the same view for
         * the same widget while it stays. Null when it cannot be shown (an app widget no longer
         * bound, a kind this build does not know).
         */
        @Nullable
        View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx);

        /** {@code widget}'s view left the stage: what was made for it may go. */
        void released(@NonNull BehindWidget widget);
    }

    /** Told when a new picture is ready, or the picture went. */
    public interface Listener {
        void onPictureChanged();
    }

    @NonNull private final Widgets mWidgets;
    @NonNull private final java.util.List<Listener> mListeners = new java.util.ArrayList<>();
    @NonNull private final Stage mStage;
    @Nullable private BehindWidget mShown;
    @Nullable private View mView;
    private int mWidth;
    private int mHeight;
    @Nullable private Picture mPicture;
    private long mRecordedAt = -RECORD_GAP_MS;
    private boolean mRecordPosted;
    /** The widget changed while the window was not visible: recorded when it is. */
    private boolean mStale;
    @NonNull private final Runnable mRecord = this::recordNow;
    /** The size a hand last asked for, stood once it rests ({@link #RESIZE_SETTLE_MS}). */
    private int mSettleWidth;
    private int mSettleHeight;
    @NonNull private final Runnable mResize = this::resizeNow;

    public BehindLayer(@NonNull ViewGroup window, @NonNull Widgets widgets) {
        mWidgets = widgets;
        mStage = new Stage(window.getContext(), this);
        window.addView(mStage, 0, new ViewGroup.LayoutParams(1, 1));
    }

    /** One who wants a widget stood behind the subject: the wallpaper, the front over a linked shader. */
    public final class Client {
        @Nullable private BehindWidget mWants;
        private int mWantsWidth;
        private int mWantsHeight;
        /** When this client last asked for something new: the newest ask among clients stands. */
        private long mAskedAt;

        private Client() {}

        /**
         * Asks for {@code widget} at {@code widthPx} by {@code heightPx} (its box in screen pixels),
         * or for nothing with null. Cheap when nothing changed.
         */
        @MainThread
        public void show(@Nullable BehindWidget widget, int widthPx, int heightPx) {
            if (widget == null || widthPx <= 0 || heightPx <= 0) {
                hide();
                return;
            }
            if (widget.equals(mWants) && widthPx == mWantsWidth && heightPx == mWantsHeight) {
                // A widget that found no view (its page not up yet) is asked for again.
                if (mFront == this && mView == null) settle();
                return;
            }
            mWants = widget;
            mWantsWidth = widthPx;
            mWantsHeight = heightPx;
            mAskedAt = ++mAsks;
            settle();
        }

        /** Asks for nothing: another client's widget, if any asks, stands instead. */
        @MainThread
        public void hide() {
            if (mWants == null) return;
            mWants = null;
            settle();
        }

        /** The picture of this client's widget, or null while another's stands or none is drawn. */
        @Nullable
        public Picture picture() {
            return mFront == this ? mPicture : null;
        }
    }

    @NonNull private final java.util.List<Client> mClients = new java.util.ArrayList<>();
    @Nullable private Client mFront;
    private long mAsks;

    /** A new client; {@link #drop} it when its owner goes. */
    @MainThread
    @NonNull
    public Client client() {
        Client client = new Client();
        mClients.add(client);
        return client;
    }

    /** {@code client} asks for nothing more. */
    @MainThread
    public void drop(@NonNull Client client) {
        client.mWants = null;
        mClients.remove(client);
        settle();
    }

    /** Stands the newest ask among the clients, or nothing. */
    private void settle() {
        Client front = null;
        for (Client client : mClients) {
            if (client.mWants != null && (front == null || client.mAskedAt > front.mAskedAt)) front = client;
        }
        mFront = front;
        if (front == null) {
            standNow(null, 0, 0);
        } else {
            standNow(front.mWants, front.mWantsWidth, front.mWantsHeight);
        }
    }

    private void standNow(@Nullable BehindWidget widget, int widthPx, int heightPx) {
        boolean sameWidget = widget != null && widget.sameWidget(mShown);
        boolean sameLook = sameWidget && widget.settings.equals(mShown.settings);
        if (sameLook && widthPx == mWidth && heightPx == mHeight) {
            mStage.removeCallbacks(mResize);
            mShown = widget;
            return;
        }
        if (sameLook && mView != null && mPicture != null && widthPx > 0 && heightPx > 0) {
            // Only the size moved, as under a hand: the picture stretches to the new box, and the
            // widget is laid out and drawn at its size once the hand rests, not on every move.
            mShown = widget;
            mSettleWidth = widthPx;
            mSettleHeight = heightPx;
            mStage.removeCallbacks(mResize);
            mStage.postDelayed(mResize, RESIZE_SETTLE_MS);
            return;
        }
        standAt(widget, sameWidget, widthPx, heightPx);
    }

    /** Stands {@code widget} at the size given, laid out and drawn now; another widget goes first. */
    private void standAt(@Nullable BehindWidget widget, boolean sameWidget, int widthPx, int heightPx) {
        if (!sameWidget) clear();
        if (widget == null || widthPx <= 0 || heightPx <= 0) {
            if (mPicture != null) {
                mPicture = null;
                notifyListeners();
            }
            return;
        }
        mStage.removeCallbacks(mResize);
        View view = mWidgets.viewFor(widget, widthPx, heightPx);
        if (view == null) {
            // Nothing stands: the next ask tries again.
            if (mView != null) mStage.removeView(mView);
            mView = null;
            mShown = null;
            mWidth = 0;
            mHeight = 0;
            if (mPicture != null) {
                mPicture = null;
                notifyListeners();
            }
            return;
        }
        mShown = widget;
        mWidth = widthPx;
        mHeight = heightPx;
        if (view != mView) {
            if (mView != null) mStage.removeView(mView);
            ViewGroup parent = view.getParent() instanceof ViewGroup ? (ViewGroup) view.getParent() : null;
            if (parent != null) parent.removeView(view);
            mView = view;
            mStage.addView(view, new FrameLayout.LayoutParams(widthPx, heightPx));
        } else {
            view.setLayoutParams(new FrameLayout.LayoutParams(widthPx, heightPx));
        }
        // Resized in place: the params are the window's own kind (a FrameLayout reads margins).
        ViewGroup.LayoutParams params = mStage.getLayoutParams();
        if (params != null && (params.width != widthPx || params.height != heightPx)) {
            params.width = widthPx;
            params.height = heightPx;
            mStage.setLayoutParams(params);
        }
        mStage.layoutSelf();
        // A new widget or size is drawn at once; the gap only spaces the widget's own changes.
        recordNow();
    }

    /**
     * Whether {@code canvas} can draw {@code picture}: a hardware canvas any, a software one (a
     * snapshot, a composed frame) only a picture that holds no hardware bitmaps.
     */
    public static boolean drawsOn(@NonNull Canvas canvas, @NonNull Picture picture) {
        return canvas.isHardwareAccelerated() || softwareDrawable(picture);
    }

    /** Whether a software canvas can draw {@code picture}: not one holding hardware bitmaps. */
    public static boolean softwareDrawable(@NonNull Picture picture) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !picture.requiresHardwareAcceleration();
    }

    /** How long a hand's size rests before the widget is laid out and drawn at it. */
    static final long RESIZE_SETTLE_MS = 150L;

    /** The hand rested: the widget takes the size it last asked for. */
    private void resizeNow() {
        BehindWidget shown = mShown;
        if (shown == null || mView == null) return;
        if (mSettleWidth == mWidth && mSettleHeight == mHeight) return;
        standAt(shown, true, mSettleWidth, mSettleHeight);
    }

    /** {@code listener} hears of each new picture from now on. */
    @MainThread
    public void addListener(@NonNull Listener listener) {
        if (!mListeners.contains(listener)) mListeners.add(listener);
    }

    @MainThread
    public void removeListener(@NonNull Listener listener) {
        mListeners.remove(listener);
    }

    private void notifyListeners() {
        for (Listener listener : mListeners.toArray(new Listener[0])) listener.onPictureChanged();
    }

    /** What stands on the stage now, or null. */
    @Nullable
    public BehindWidget shown() {
        return mShown;
    }

    /** Takes the widget off and the stage out of the window: the owner is going away. */
    @MainThread
    public void release() {
        mClients.clear();
        mFront = null;
        clear();
        mPicture = null;
        ViewGroup parent = mStage.getParent() instanceof ViewGroup ? (ViewGroup) mStage.getParent() : null;
        if (parent != null) parent.removeView(mStage);
    }

    private void clear() {
        mStage.removeCallbacks(mRecord);
        mStage.removeCallbacks(mResize);
        mRecordPosted = false;
        if (mView != null) mStage.removeView(mView);
        mView = null;
        BehindWidget was = mShown;
        mShown = null;
        mWidth = 0;
        mHeight = 0;
        if (was != null) mWidgets.released(was);
    }

    /**
     * The widget asked to be drawn again: recorded now, or once the gap since the last has passed;
     * while the window is not visible, once it is again.
     */
    private void changed() {
        if (mView == null) return;
        if (mStage.getWindowVisibility() != View.VISIBLE) {
            mStale = true;
            return;
        }
        if (mRecordPosted) return;
        long wait = mRecordedAt + RECORD_GAP_MS - SystemClock.uptimeMillis();
        mRecordPosted = true;
        mStage.postDelayed(mRecord, Math.max(0L, wait));
    }

    @VisibleForTesting
    void recordNow() {
        mStage.removeCallbacks(mRecord);
        mRecordPosted = false;
        View view = mView;
        if (view == null || mWidth <= 0 || mHeight <= 0) return;
        mStale = false;
        mRecordedAt = SystemClock.uptimeMillis();
        Picture picture = new Picture();
        try {
            Canvas canvas = picture.beginRecording(mWidth, mHeight);
            view.draw(canvas);
        } catch (RuntimeException failed) {
            // A view that cannot draw into a recording keeps the last picture.
            Logger.logStackTraceWithMessage(LOG_TAG, "Recording the widget behind the subject failed", failed);
            return;
        } finally {
            picture.endRecording();
        }
        mPicture = picture;
        notifyListeners();
    }

    /**
     * The unseen stage: laid out by itself at the widget's size, so a widget's own layout never
     * lays out the window, and its invalidations stop here, so they never draw a frame of the
     * window; each is a reason to record again.
     */
    static final class Stage extends FrameLayout {
        @NonNull private final BehindLayer mOwner;
        private boolean mLayingOut;

        Stage(@NonNull Context context, @NonNull BehindLayer owner) {
            super(context);
            mOwner = owner;
            // Shown, so the widget's clocks and animations run (an invisible parent stops a
            // TextClock), but never seen: a node at no alpha is skipped by the renderer.
            setAlpha(0f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            setClipChildren(true);
        }

        @Override
        public void requestLayout() {
            if (getParent() == null || getLayoutParams() == null) {
                super.requestLayout();
                return;
            }
            if (mLayingOut) return;
            forceLayout();
            post(this::layoutSelf);
        }

        void layoutSelf() {
            ViewGroup.LayoutParams params = getLayoutParams();
            if (params == null || params.width <= 0 || params.height <= 0) return;
            mLayingOut = true;
            try {
                measure(MeasureSpec.makeMeasureSpec(params.width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(params.height, MeasureSpec.EXACTLY));
                layout(0, 0, params.width, params.height);
            } finally {
                mLayingOut = false;
            }
            mOwner.changed();
        }

        @Override
        public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
            // Not passed on: the window has nothing of this stage to draw.
            mOwner.changed();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE && mOwner.mStale) mOwner.changed();
        }

        @Override
        public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            return false;
        }
    }
}
