package com.termux.app.launcher.notifications;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.text.BidiFormatter;

import com.termux.R;
import com.termux.app.launcher.popup.AnchoredMenuGeometry;

import java.util.ArrayList;
import java.util.List;

/**
 * The mirrored-notification stack: it turns live {@link StatusBarNotification}s into cards, runs
 * swipe-to-dismiss and the inline reply composer, and sends the actions the user picks.
 *
 * <p>The surface builds and drives content only — the window it lives in belongs to the host, which
 * owns focusability, its own dim and the IME handoff a reply field needs. Everything the surface
 * needs from outside comes through {@link Host} (materials, metrics, scheduling, and the two
 * notification-service operations) and everything it has to report goes out through
 * {@link Listener}, so a test can build and drive a full card stack with no listener service
 * connected.
 */
public final class NotificationCardSurface {

    private static final String LOG_TAG = "NotificationCardSurface";

    /** Smallest interactive height for an action, Send or the reply field. */
    private static final int MIN_TOUCH_DP = 48;
    /** Transparent inset that keeps a 48dp touch box drawing as the compact 36dp pill. */
    private static final int PILL_INSET_DP = 6;

    /** Materials, metrics and services the surface borrows from its host. */
    public interface Host {
        @NonNull
        Context context();

        /** Rounded dp, matching the host's own conversion. */
        int dp(int value);

        int textColor();

        int subtleTextColor();

        int panelColor();

        int outlineColor();

        int sendButtonTextColor();

        int sendButtonBackgroundColor();


        void postDelayed(@NonNull Runnable action, long delayMs);

        /** Cancels the system notification behind a card. */
        void cancelNotification(@NonNull String key);

        /** Whether the badge store still holds notifications for this package. */
        boolean hasActiveNotifications(@NonNull String packageName);
    }

    /** What the host has to react to: bookkeeping, IME and popup lifecycle all live up there. */
    public interface Listener {
        /** A card's message body was tapped and its content intent sent. */
        void onContentIntentSent(@NonNull StatusBarNotification sbn, boolean sent);

        /** A non-reply action button was tapped. */
        void onActionInvoked(@NonNull StatusBarNotification sbn,
                            @NonNull Notification.Action action, boolean sent);

        /** A card was cleared, by its Dismiss button or by a swipe. */
        void onCardDismissed(@NonNull StatusBarNotification sbn);

        /** A composer just replaced a card's action row: it is the live reply editor now. */
        void onReplyComposerOpened(@NonNull EditText editor);

        /** The composer was touched again and wants the IME back. */
        void onReplyImeRequested(@NonNull EditText editor);

        /** A reply went out through its RemoteInput. */
        void onReplySent(@NonNull StatusBarNotification sbn, @NonNull CharSequence text);

        /** The popup has served its purpose and should be taken away. */
        void onPopupDismissRequested();
    }

    @NonNull private final Host host;
    @NonNull private final Listener listener;

    private boolean showTime;

    /** Cards carry the time the notification was posted (the held-icon card's list). */
    public void setShowTime(boolean show) {
        showTime = show;
    }

    public NotificationCardSurface(@NonNull Host host, @NonNull Listener listener) {
        this.host = host;
        this.listener = listener;
    }

    // ------------------------------------------------------------------ content

    /** Appends one card. */
    public void addCard(@NonNull LinearLayout shell, @NonNull StatusBarNotification sbn) {
        Context context = host.context();
        Notification notification = sbn.getNotification();
        if (notification == null) return;
        Bundle extras = notification.extras;
        CharSequence title = firstText(extras,
            Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG);
        CharSequence text = firstText(extras,
            Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(2), dp(7), dp(2), dp(2));

        LinearLayout message = new LinearLayout(context);
        message.setOrientation(LinearLayout.VERTICAL);
        message.setPadding(0, 0, 0, dp(2));
        if (!TextUtils.isEmpty(title)) {
            TextView titleView = new TextView(context);
            titleView.setText(title);
            titleView.setTextColor(host.textColor());
            titleView.setTextSize(14f);
            titleView.setTypeface(Typeface.DEFAULT_BOLD);
            titleView.setMaxLines(2);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            message.addView(titleView);
        }
        if (!TextUtils.isEmpty(text)) {
            TextView textView = new TextView(context);
            textView.setText(text);
            textView.setTextColor(host.subtleTextColor());
            textView.setTextSize(12.5f);
            textView.setMaxLines(4);
            textView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            textLp.topMargin = dp(3);
            message.addView(textView, textLp);
        }
        if (showTime) {
            TextView timeView = new TextView(context);
            timeView.setText(android.text.format.DateUtils.formatDateTime(context, sbn.getPostTime(),
                android.text.format.DateUtils.FORMAT_SHOW_TIME));
            timeView.setTextColor(host.subtleTextColor());
            timeView.setTextSize(11f);
            LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            timeLp.topMargin = dp(2);
            message.addView(timeView, timeLp);
        }
        if (notification.contentIntent != null) {
            message.setClickable(true);
            message.setOnClickListener(v -> {
                boolean sent = sendIntent(notification.contentIntent, null, null);
                if ((notification.flags & Notification.FLAG_AUTO_CANCEL) != 0) {
                    host.cancelNotification(sbn.getKey());
                }
                listener.onContentIntentSent(sbn, sent);
                listener.onPopupDismissRequested();
            });
        }
        card.addView(message, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout actionHost = new FrameLayout(context);
        LinearLayout actionRow = new LinearLayout(context);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        HorizontalScrollView actionScroller = new HorizontalScrollView(context);
        actionScroller.setFillViewport(false);
        actionScroller.setHorizontalScrollBarEnabled(false);
        actionScroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        actionScroller.addView(actionRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        actionHost.addView(actionScroller, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int actionIndex = 0;
        if (notification.actions != null) {
            for (Notification.Action action : notification.actions) {
                if (action == null || action.actionIntent == null) continue;
                String actionTitle = TextUtils.isEmpty(action.title)
                    ? context.getString(R.string.notification_card_action_fallback)
                    : action.title.toString();
                Button actionButton = actionButton(actionTitle);
                RemoteInput[] remoteInputs = action.getRemoteInputs();
                RemoteInput freeform = firstFreeformRemoteInput(remoteInputs);
                if (freeform != null) {
                    actionButton.setOnClickListener(v ->
                        beginReply(actionHost, sbn, action, remoteInputs, freeform, title));
                } else {
                    actionButton.setOnClickListener(v -> {
                        boolean sent = sendIntent(action.actionIntent, null, null);
                        listener.onActionInvoked(sbn, action, sent);
                    });
                }
                actionRow.addView(actionButton, actionLayoutParams(actionIndex++ > 0));
            }
        }

        if (sbn.isClearable()) {
            Button dismiss = actionButton(context.getString(R.string.notification_card_dismiss));
            dismiss.setOnClickListener(v -> dismissCard(card, sbn));
            actionRow.addView(dismiss, actionLayoutParams(actionIndex++ > 0));
        }
        if (actionIndex > 0) {
            LinearLayout.LayoutParams hostLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hostLp.topMargin = dp(3);
            card.addView(actionHost, hostLp);
        }
        // Replying from the system notification shade leaves WhatsApp's own notification (and this
        // card, which mirrors it) sitting there afterwards — clearable cards get a swipe-to-dismiss
        // wrapper so there is a way to clear that stale card without hunting for the small Dismiss
        // button on a touch target this narrow.
        SwipeDismissFrame wrapper = new SwipeDismissFrame(context);
        wrapper.setSwipeEnabled(sbn.isClearable());
        wrapper.setOnDismiss(() -> dismissCard(card, sbn));
        wrapper.addView(card, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        shell.addView(wrapper, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Cancels the underlying system notification and drops its card once the popup is idle. */
    public void dismissCard(@NonNull View card, @NonNull StatusBarNotification sbn) {
        host.cancelNotification(sbn.getKey());
        card.setVisibility(View.GONE);
        listener.onCardDismissed(sbn);
        host.postDelayed(() -> {
            if (!host.hasActiveNotifications(sbn.getPackageName())) {
                listener.onPopupDismissRequested();
            }
        }, 180L);
    }

    // ------------------------------------------------------------------ reply

    private void beginReply(
        @NonNull FrameLayout actionHost,
        @NonNull StatusBarNotification sbn,
        @NonNull Notification.Action action,
        @NonNull RemoteInput[] remoteInputs,
        @NonNull RemoteInput freeform,
        @Nullable CharSequence recipient
    ) {
        Context context = host.context();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(3), dp(4), dp(3));
        GradientDrawable composerBg = new GradientDrawable();
        composerBg.setCornerRadius(dp(12));
        composerBg.setColor(withAlphaComponent(host.panelColor(), 0xF4));
        composerBg.setStroke(Math.max(1, dp(1)),
            withAlphaComponent(host.outlineColor(), 0x70));
        row.setBackground(composerBg);

        EditText reply = new EditText(context);
        reply.setSingleLine(true);
        if (!TextUtils.isEmpty(recipient)) {
            reply.setHint(context.getString(R.string.notification_card_reply_to_hint,
                BidiFormatter.getInstance().unicodeWrap(recipient.toString())));
        } else {
            reply.setHint(TextUtils.isEmpty(freeform.getLabel())
                ? context.getString(R.string.notification_card_reply_hint) : freeform.getLabel());
        }
        reply.setTextColor(host.textColor());
        reply.setHintTextColor(host.subtleTextColor());
        reply.setTextSize(13f);
        reply.setPaddingRelative(dp(10), 0, dp(8), 0);
        reply.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        reply.setMinHeight(dp(MIN_TOUCH_DP));
        reply.setMinimumHeight(dp(MIN_TOUCH_DP));
        reply.setBackgroundColor(Color.TRANSPARENT);
        reply.setImeOptions(EditorInfo.IME_ACTION_SEND);
        reply.setOnTouchListener((view, event) -> {
            if (event != null && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                listener.onReplyImeRequested(reply);
            }
            return false;
        });
        row.addView(reply, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button send = sendButton();
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row.addView(send, sendLp);
        Runnable sendReply = () -> sendReply(sbn, action, remoteInputs, reply.getText().toString());
        send.setOnClickListener(v -> sendReply.run());
        reply.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEND) return false;
            sendReply.run();
            return true;
        });
        send.setEnabled(false);
        send.setAlpha(0.45f);
        reply.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean enabled = !TextUtils.isEmpty(s == null ? null : s.toString().trim());
                send.setEnabled(enabled);
                send.setAlpha(enabled ? 1f : 0.45f);
            }
            @Override public void afterTextChanged(Editable editable) {}
        });
        actionHost.removeAllViews();
        actionHost.addView(row, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        listener.onReplyComposerOpened(reply);
    }

    /**
     * Fills the action's free-form RemoteInputs with {@code text} and fires its intent. Blank text
     * is a no-op — the Send button is disabled for it, and the IME action can still arrive.
     */
    public boolean sendReply(@NonNull StatusBarNotification sbn,
                             @NonNull Notification.Action action,
                             @NonNull RemoteInput[] remoteInputs,
                             @Nullable String text) {
        String value = text == null ? "" : text.trim();
        if (TextUtils.isEmpty(value)) return false;
        if (!sendIntent(action.actionIntent, remoteInputs, value)) return false;
        listener.onReplySent(sbn, value);
        listener.onPopupDismissRequested();
        return true;
    }

    // ------------------------------------------------------------------ rules

    @Nullable
    public static RemoteInput firstFreeformRemoteInput(@Nullable RemoteInput[] inputs) {
        if (inputs == null) return null;
        for (RemoteInput input : inputs) {
            if (input != null && input.getAllowFreeFormInput()) return input;
        }
        return null;
    }

    @Nullable
    public static CharSequence firstText(@Nullable Bundle extras, @NonNull String... keys) {
        if (extras == null) return null;
        for (String key : keys) {
            CharSequence value = extras.getCharSequence(key);
            if (!TextUtils.isEmpty(value)) return value;
        }
        return null;
    }

    // ------------------------------------------------------------------ width

    // ------------------------------------------------------------------ internals

    private boolean sendIntent(
        @NonNull PendingIntent pendingIntent,
        @Nullable RemoteInput[] remoteInputs,
        @Nullable CharSequence reply
    ) {
        return sendPendingIntent(host.context(), pendingIntent, remoteInputs, reply);
    }

    /**
     * The first action of {@code notification} that takes a typed reply, or null: the one a card's
     * composer and the Notifications widget's Reply both answer through.
     */
    @Nullable
    public static Notification.Action replyAction(@Nullable Notification notification) {
        if (notification == null || notification.actions == null) return null;
        for (Notification.Action action : notification.actions) {
            if (action != null && action.actionIntent != null
                && firstFreeformRemoteInput(action.getRemoteInputs()) != null) return action;
        }
        return null;
    }

    /**
     * Sends {@code action}'s intent with {@code text} in its free-form RemoteInputs, as a card's
     * composer does. Blank text sends nothing.
     */
    public static boolean sendReply(@NonNull Context context, @NonNull Notification.Action action,
                                    @Nullable String text) {
        String value = text == null ? "" : text.trim();
        if (TextUtils.isEmpty(value) || action.actionIntent == null) return false;
        return sendPendingIntent(context, action.actionIntent, action.getRemoteInputs(), value);
    }

    /**
     * Sends {@code pendingIntent}, filling {@code reply} into the free-form {@code remoteInputs}
     * when both are given. False when the intent has been cancelled.
     */
    public static boolean sendPendingIntent(
        @NonNull Context context,
        @NonNull PendingIntent pendingIntent,
        @Nullable RemoteInput[] remoteInputs,
        @Nullable CharSequence reply
    ) {
        try {
            Intent fillIn = null;
            if (remoteInputs != null && reply != null) {
                fillIn = new Intent();
                Bundle results = new Bundle();
                for (RemoteInput input : remoteInputs) {
                    if (input != null && input.getAllowFreeFormInput()) {
                        results.putCharSequence(input.getResultKey(), reply);
                    }
                }
                RemoteInput.addResultsToIntent(remoteInputs, fillIn, results);
            }
            pendingIntent.send(context, 0, fillIn);
            return true;
        } catch (PendingIntent.CanceledException exception) {
            Log.d(LOG_TAG, "Notification action is no longer available: " + exception.getMessage());
            return false;
        }
    }

    @NonNull
    private Button actionButton(@NonNull String title) {
        Context context = host.context();
        com.google.android.material.button.MaterialButton button =
            new com.google.android.material.button.MaterialButton(context, null,
                androidx.appcompat.R.attr.borderlessButtonStyle);
        button.setText(title);
        com.termux.app.material.M3.textAppearance(button,
            com.google.android.material.R.attr.textAppearanceLabelMedium);
        button.setTextColor(host.textColor());
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        // 48dp touch box, drawn as the compact pill through the transparent insets.
        button.setMinHeight(dp(MIN_TOUCH_DP));
        button.setMinimumHeight(dp(MIN_TOUCH_DP));
        button.setInsetTop(dp(PILL_INSET_DP));
        button.setInsetBottom(dp(PILL_INSET_DP));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(10), 0, dp(10), 0);
        return button;
    }

    @NonNull
    private Button sendButton() {
        com.google.android.material.button.MaterialButton send =
            new com.google.android.material.button.MaterialButton(host.context());
        send.setText(R.string.notification_card_send);
        send.setSingleLine(true);
        com.termux.app.material.M3.textAppearance(send,
            com.google.android.material.R.attr.textAppearanceLabelMedium);
        send.setTextColor(host.sendButtonTextColor());
        send.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
            host.sendButtonBackgroundColor()));
        send.setMinWidth(dp(MIN_TOUCH_DP));
        send.setMinimumWidth(dp(MIN_TOUCH_DP));
        send.setMinHeight(dp(MIN_TOUCH_DP));
        send.setMinimumHeight(dp(MIN_TOUCH_DP));
        send.setInsetTop(dp(PILL_INSET_DP));
        send.setInsetBottom(dp(PILL_INSET_DP));
        send.setPadding(dp(8), 0, dp(8), 0);
        return send;
    }

    @NonNull
    private LinearLayout.LayoutParams actionLayoutParams(boolean withStartGap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (withStartGap) lp.setMarginStart(dp(4));
        return lp;
    }

    private int dp(int value) {
        return host.dp(value);
    }

    private static int withAlphaComponent(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

}
