package com.termux.app.controlbar;

import android.app.Activity;
import android.app.Notification;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.service.notification.StatusBarNotification;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.notifications.NotificationCardSurface;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.Collections;
import java.util.List;

/**
 * The quick reply: a swipe up from a pinned icon showing a notification dot opens a card for the newest notification that takes a
 * typed reply ({@link QuickReplyPicks}), with its last lines and the reply field open and focused.
 * The launcher's own keyboard rises under it and types into the field (the system keyboard only
 * when the launcher's is turned off); the card stands above it ({@link QuickReplyGeometry}).
 * Swiping sideways on the card moves to the next or previous conversation; Send fires the reply,
 * shows "Sent" for a moment and closes. Back, a tap outside and a swipe down close it with no
 * change. With nothing to reply to it says so quietly and closes; without notification access it
 * says so with a button to the grant.
 */
public final class QuickReply {

    /** The launcher, as the quick reply reads and asks it. */
    public interface Host {
        /** Whether the launcher may read notifications. */
        boolean hasAccess();

        /** The notifications in the shade now; null when they cannot be read. */
        @Nullable StatusBarNotification[] active();

        /** The live notification behind {@code key}; null when it is gone. */
        @Nullable StatusBarNotification find(@NonNull String key);

        @Nullable Drawable appIcon(@NonNull String packageName);

        @Nullable CharSequence appLabel(@NonNull String packageName);

        /** The sheets' glass at {@code radiusPx} for {@code anchor}. */
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        float cornerRadiusPx();

        int ink();

        /** The ink for the card's text where {@code card} stands; {@link #ink} until told. */
        default int inkAt(@NonNull View card) {
            return ink();
        }

        int accent();

        /**
         * Gives {@code field} the keys: the launcher's keyboard rises (or the system's, when the
         * launcher's is off) and what is typed lands in it; Enter runs {@code send}.
         */
        void claimKeys(@NonNull EditText field, @NonNull Runnable send);

        /** The card closed: the keys go back to whoever owned them, and a keyboard it raised goes down. */
        void releaseKeys();

        /** Whether a raw screen point is on the in-app keyboard. */
        boolean onKeyboard(float rawX, float rawY);
    }

    /** How long a quiet line (nothing to reply to, sent) stays before the card closes, in ms. */
    static final long NOTICE_MS = 1200L;
    static final long SENT_MS = 700L;

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    @Nullable private QuickReplyView mView;
    @Nullable private View mBar;
    @NonNull private List<QuickReplyPicks.Conversation> mPicks = Collections.emptyList();
    private int mIndex;
    private boolean mKeysClaimed;
    private boolean mClosing;
    private final int[] mAt = new int[2];
    private final int[] mBarAt = new int[2];
    private final Rect mFrame = new Rect();
    private final Runnable mCloseLater = this::close;
    private final Runnable mShowBody = () -> {
        if (mView != null) mView.showBody();
    };
    private final ViewTreeObserver.OnGlobalLayoutListener mRelayout = this::layout;

    public QuickReply(@NonNull Activity activity, @NonNull Host host) {
        mActivity = activity;
        mHost = host;
    }

    public boolean isOpen() {
        return mView != null;
    }

    /** The key interceptor's target, for the typing claim: the open card's field, else null. */
    @Nullable
    public EditText field() {
        QuickReplyView view = mView;
        return view == null || mPicks.isEmpty() || mClosing ? null : view.field();
    }

    /**
     * The cards a swipe up on the dock would open, from the apps whose icons show a notification
     * ({@code dotted}), {@code start}'s first. Empty (also without notification access) means the
     * swipe is not claimed.
     */
    @NonNull
    public List<QuickReplyPicks.Conversation> dockPicks(@NonNull java.util.Set<String> dotted,
                                                        @Nullable String start) {
        if (dotted.isEmpty() || !mHost.hasAccess()) return Collections.emptyList();
        return QuickReplyPicks.forDock(QuickReplyReader.read(mHost.active()), dotted, start);
    }

    /** A swipe up on {@code bar}: the card opens on {@code picks}. False when it could not. */
    public boolean open(@NonNull View bar, @NonNull List<QuickReplyPicks.Conversation> picks) {
        if (mView != null || picks.isEmpty()) return false;
        ViewGroup layer = WindowLayers.host(mActivity, WindowLayer.SHEETS);
        if (layer == null || layer.getWidth() <= 0 || layer.getHeight() <= 0) return false;
        QuickReplyView view = new QuickReplyView(mActivity, new QuickReplyView.Style() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return mHost.glass(radiusPx, anchor);
            }
            @Override public float cornerRadiusPx() { return mHost.cornerRadiusPx(); }
            @Override public int ink() { return mHost.ink(); }
            @Override public int inkAt(@NonNull View card) { return mHost.inkAt(card); }
            @Override public int accent() { return mHost.accent(); }
            @Override public boolean onKeyboard(float rawX, float rawY) { return mHost.onKeyboard(rawX, rawY); }
        }, new QuickReplyView.Listener() {
            @Override public void onSend(@NonNull String text) { send(text); }
            @Override public void onSwipe(@NonNull QuickReplyGesture.Swipe swipe) { swiped(swipe); }
            @Override public void onDismiss() { close(); }
        });
        if (!WindowLayers.add(mActivity, WindowLayer.SHEETS, view, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))) {
            return false;
        }
        mView = view;
        mBar = bar;
        mClosing = false;
        mIndex = 0;
        mPicks = picks;
        bindCurrent();
        layout();
        view.getViewTreeObserver().addOnGlobalLayoutListener(mRelayout);
        if (!mPicks.isEmpty()) {
            EditText field = view.field();
            field.requestFocus();
            mKeysClaimed = true;
            mHost.claimKeys(field, () -> send(field.getText() == null ? "" : field.getText().toString()));
        }
        return true;
    }

    /** Back or Esc: closes it; false when it was not open. */
    public boolean onBack() {
        if (mView == null) return false;
        close();
        return true;
    }

    /** Takes the card off the screen, with no change. */
    public void close() {
        QuickReplyView view = mView;
        if (view == null) return;
        mView = null;
        mBar = null;
        mPicks = Collections.emptyList();
        view.removeCallbacks(mCloseLater);
        view.removeCallbacks(mShowBody);
        view.getViewTreeObserver().removeOnGlobalLayoutListener(mRelayout);
        if (mKeysClaimed) {
            mKeysClaimed = false;
            view.field().clearFocus();
            mHost.releaseKeys();
        }
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
    }

    /** Lays the card above the floor: the bar's top, or the keyboard's when it is up. */
    private void layout() {
        QuickReplyView view = mView;
        View bar = mBar;
        if (view == null || !(view.getParent() instanceof ViewGroup)) return;
        ViewGroup layer = (ViewGroup) view.getParent();
        if (layer.getWidth() <= 0) return;
        layer.getLocationOnScreen(mAt);
        layer.getRootView().getWindowVisibleDisplayFrame(mFrame);
        int freeTop = Math.max(0, mFrame.top - mAt[1]);
        int floor = Math.min(layer.getHeight(), Switcher.keysTop(layer));
        if (bar != null && bar.isShown()) {
            bar.getLocationOnScreen(mBarAt);
            floor = Math.min(floor, mBarAt[1] - mAt[1]);
        }
        float density = mActivity.getResources().getDisplayMetrics().density;
        float fontScale = mActivity.getResources().getConfiguration().fontScale;
        int want = mPicks.isEmpty() ? 1 : Math.max(1, mPicks.get(mIndex).lines.size());
        view.place(QuickReplyGeometry.place(layer.getWidth(), freeTop, floor, want,
            Math.max(0f, mHost.cornerRadiusPx()), density, fontScale));
    }

    private void bindCurrent() {
        QuickReplyView view = mView;
        if (view == null || mPicks.isEmpty()) return;
        QuickReplyPicks.Conversation c = mPicks.get(mIndex);
        view.bind(c, mHost.appIcon(c.packageName), mHost.appLabel(c.packageName));
    }

    private void swiped(@NonNull QuickReplyGesture.Swipe swipe) {
        if (swipe == QuickReplyGesture.Swipe.CLOSE) {
            close();
            return;
        }
        if (mClosing || mPicks.isEmpty()) return;
        int next = QuickReplyPicks.step(mIndex, swipe == QuickReplyGesture.Swipe.NEXT ? 1 : -1, mPicks.size());
        if (next == mIndex) return;
        mIndex = next;
        Haptics.tick(mView, HapticFeedbackConstants.CLOCK_TICK);
        bindCurrent();
        layout();
    }

    /** Sends {@code text} as the reply to the conversation on the card. */
    private void send(@NonNull String text) {
        QuickReplyView view = mView;
        if (view == null || mClosing || mPicks.isEmpty() || text.trim().isEmpty()) return;
        QuickReplyPicks.Conversation c = mPicks.get(mIndex);
        StatusBarNotification sbn = mHost.find(c.key);
        Notification notification = sbn == null ? null : sbn.getNotification();
        Notification.Action action = NotificationCardSurface.replyAction(notification);
        boolean sent = action != null && NotificationCardSurface.sendReply(mActivity, action, text);
        if (!sent) {
            // The typed text stays: the line shows for a moment, then the conversation again.
            view.notice(R.string.quick_reply_not_sent);
            view.postDelayed(mShowBody, NOTICE_MS);
            return;
        }
        mClosing = true;
        Haptics.tick(view, HapticFeedbackConstants.CLOCK_TICK);
        view.notice(R.string.quick_reply_sent);
        view.postDelayed(mCloseLater, SENT_MS);
    }
}
