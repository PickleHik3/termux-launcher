package com.termux.app.launcher.widget.builtin;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.service.notification.StatusBarNotification;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.termux.NotificationHistoryFragment;
import com.termux.app.launcher.data.IconPackChoices;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.icon.PackageIcons;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.app.launcher.notifications.LauncherNotificationBadgeStore;
import com.termux.app.launcher.notifications.NotificationCardSurface;
import com.termux.app.touch.OneFinger;
import com.termux.launcherctl.LauncherCtlNotificationEvent;
import com.termux.launcherctl.LauncherCtlNotificationListener;
import com.termux.launcherctl.LauncherCtlNotificationStore;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The notifications in the shade, newest first: a bell with a count at 1×1, the newest message
 * at 2×1 and 4×1, a short list at 2×2 and 4×2.
 *
 * <p>The rows come from the notification listener's view of the shade, cut the way the history
 * cuts them (no ongoing, progress, media or bare group summaries), for every app that has a
 * notification showing; nothing is written anywhere. When the listener is not connected the
 * widget falls back to the history store's rows that are still posted. Without notification
 * access the card asks for it and a tap opens the system screen that grants it. App icons are
 * rasterised at the tile's size, once per package, into a cache bounded in bytes
 * ({@link #ICON_BUDGET_BYTES}).</p>
 */
public class NotificationsWidgetView extends BuiltinWidgetView {
    /** The icon pack of this widget's apps ({@link IconPackChoices#ownEntries}); none stored follows Home's. */
    static final String KEY_ICON_PACK = "icon_pack";
    private static final int LIMIT = 50;
    private static final long DEBOUNCE_MS = 300L;
    /**
     * The icon cache's budget in bytes of pixels: {@link #ICON_ROWS_MAX} icons at xxxhdpi (a
     * 28 dp tile is 112 px square, 50 KB each, 602 KB), and about 27 at 2.6 density (22 KB each).
     */
    private static final int ICON_BUDGET_BYTES = 640 * 1024;
    /**
     * The most rows' icons a read loads: more rows than a Home page's grid gives a card. A read
     * loads the icons of the rows the card's height can show ({@link
     * NotificationsLayoutPlanner#maxRows}), at most this many.
     */
    private static final int ICON_ROWS_MAX = 12;
    /** The Reply and Dismiss glyphs (Font Awesome's reply and times, in the Nerd font). */
    private static final String GLYPH_REPLY = WidgetIcons.REPLY;
    private static final String GLYPH_DISMISS = WidgetIcons.CLOSE;
    /** Ripple ink over a row, as the Tasks widget's rows. */
    private static final int RIPPLE_ALPHA = 0x1F;
    /** How far a swiped row's ground and the dismiss area are lifted from the card toward its ink. */
    private static final float GROUND_LIFT = 0.10f;
    /** How far the dismiss area leans from the card toward the error colour. */
    private static final float DISMISS_TINT = 0.35f;
    /** The times on the rows are redrawn at least this often while the widget is in front. */
    private static final long TIME_REFRESH_MS = 60_000L;
    /** A dismissed row that is still there this long after it left is brought back. */
    private static final long DISMISS_BACKSTOP_MS = 800L;

    /**
     * Where icons of a widget's own pack are drawn, gone when idle: a large pack takes long to read
     * the first time, and the widgets' own thread answers their taps meanwhile.
     */
    private static final ThreadPoolExecutor PACK_ICONS =
        new ThreadPoolExecutor(1, 1, 15L, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
    static { PACK_ICONS.allowCoreThreadTimeOut(true); }

    private final PackageIcons icons = new PackageIcons(ICON_BUDGET_BYTES);
    private final Runnable reload = this::reload;
    private final LauncherNotificationBadgeStore.Listener badgeListener = packages -> {
        services.main().removeCallbacks(reload);
        services.main().postDelayed(reload, DEBOUNCE_MS);
    };

    /** The icons in the rows are the launcher's: another icon pack redraws them. Held here, since the provider holds it weakly. */
    private final LauncherAppDataProvider.IconArtworkListener iconsChanged =
        new LauncherAppDataProvider.IconArtworkListener() {
            @Override public void onIconArtworkInvalidated() { reload(); }

            @Override public void onAppIconsUpdated() { reload(); }
        };

    @Nullable private FrameLayout frame;
    /** The rows the card was last drawn from, for the icons and taps laid over its plan. */
    @NonNull private List<NotificationsWidgetData.Group> shownGroups = new ArrayList<>();
    private boolean access;
    /** Null until the first read lands. */
    @Nullable private NotificationsWidgetData.Snapshot snapshot;
    private int generation;
    /** The reply composer while it is open. */
    @Nullable private PopupWindow replyPopup;
    /** A tile drew the bell for want of an icon; the card asks once for the icons its rows need. */
    private boolean iconMissing, iconsAsked;
    /** Icons were drawn since the card was. */
    private boolean iconsUndrawn;
    /** When the card was last drawn, for the rows' times. */
    private long renderedAtMs;

    public NotificationsWidgetView(@NonNull Context context, @NonNull BuiltinWidgetServices services,
                                   @NonNull BuiltinWidgetStyle style) {
        super(context, BuiltinWidgetKind.NOTIFICATIONS, services, style);
    }

    @NonNull @Override public List<ConfigField> configFields() {
        String follow = getContext().getString(R.string.bw_signals_notifications_icons_home);
        return Collections.singletonList(ConfigField.list(KEY_ICON_PACK,
            getContext().getString(R.string.edit_mode_icon_pack), "", new ConfigField.Listing() {
                @NonNull @Override public List<ConfigField.Option> options(@NonNull Context context) {
                    List<ConfigField.Option> options = new ArrayList<>();
                    for (IconPackChoices.Entry entry : IconPackChoices.ownEntries(context, follow)) {
                        options.add(new ConfigField.Option(entry.value, entry.label));
                    }
                    return options;
                }

                @NonNull @Override public CharSequence nameOf(@NonNull Context context, @NonNull String value) {
                    return IconPackChoices.ownLabel(context, follow, value);
                }
            }).withIcon(R.drawable.ic_rl_apps));
    }

    // ----- lifecycle ------------------------------------------------------------------------

    @Override protected void onBuild(@NonNull FrameLayout frame, @NonNull BuiltinWidgetSpan span,
                                     @NonNull BuiltinWidgetUi ui) {
        this.frame = frame;
        if (isPreview()) {
            access = true;
            snapshot = sample(getContext(), ui.style);
        } else {
            access = LauncherNotificationAccess.isEnabled(getContext());
            // The last read draws now; the reload on start replaces it only if it differs.
            snapshot = access ? NotificationsSnapshotCache.get() : null;
        }
        render();
    }

    @Override protected void onStart() {
        generation++;
        LauncherNotificationBadgeStore.addListener(badgeListener);
        LauncherAppDataProvider.getInstance(getContext()).addIconArtworkListener(iconsChanged);
        PackageIcons.readAgainOnceListed(getContext(), reload);
        reload();
    }

    @Override protected void onStop() {
        generation++;
        LauncherNotificationBadgeStore.removeListener(badgeListener);
        LauncherAppDataProvider apps = LauncherAppDataProvider.peekInstance();
        if (apps != null) apps.removeIconArtworkListener(iconsChanged);
        services.main().removeCallbacks(reload);
        closeReply();
    }

    @Override protected void onTap() {
        if (isPreview()) return;
        Context context = getContext();
        if (!access) {
            if (!SignalsWidgetKit.start(context, LauncherNotificationAccess.detailSettingsIntent(context))) {
                SignalsWidgetKit.start(context, LauncherNotificationAccess.listSettingsIntent());
            }
            return;
        }
        SignalsWidgetKit.start(context, SettingsActivity.createFragmentIntent(context,
            NotificationHistoryFragment.class, R.string.notif_history_title));
    }

    // ----- data -----------------------------------------------------------------------------

    private void reload() {
        services.main().removeCallbacks(reload);
        if (!isStarted() || isPreview()) return;
        if (!LauncherNotificationAccess.isEnabled(getContext())) {
            if (access) {
                access = false;
                snapshot = null;
                NotificationsSnapshotCache.clear();
                render();
            }
            return;
        }
        final int ticket = generation;
        final Context context = services.context();
        final int iconPx = style().dp(NotificationsLayoutPlanner.TILE_DP);
        final int iconRows = getHeight() <= 0 ? ICON_ROWS_MAX : Math.min(ICON_ROWS_MAX,
            NotificationsLayoutPlanner.maxRows(getHeight() / style().density));
        final String iconPack = configString(KEY_ICON_PACK, "");
        try {
            services.io().execute(() -> {
                NotificationsWidgetData.Snapshot next =
                    NotificationsWidgetData.select(readRows(context), System.currentTimeMillis(), LIMIT,
                        LauncherCtlNotificationListener.activeSilentKeys(),
                        LauncherCtlNotificationListener.replyableKeys());
                List<String> packages = next.iconPackages(iconRows);
                PackageIcons.Pack pack = PackageIcons.Pack.of(context, iconPack);
                // Rows with no icon yet show Home's until the pack's are drawn.
                boolean drawnNew = loadIcons(context, pack == null ? packages : iconless(packages), icons, iconPx, null);
                services.main().post(() -> apply(ticket, next, drawnNew));
                if (pack != null) PACK_ICONS.execute(() -> {
                    boolean packDrawn = loadIcons(context, packages, icons, iconPx, pack);
                    services.main().post(() -> packIconsRead(iconPack, packDrawn));
                });
            });
        } catch (RejectedExecutionException ignored) {
            // The page is going away.
        }
    }

    /** The packages with no icon held, of any look. */
    @NonNull private List<String> iconless(@NonNull List<String> packages) {
        List<String> none = new ArrayList<>();
        for (String pkg : packages) if (icons.peek(pkg) == null) none.add(pkg);
        return none;
    }

    /** The icons of {@code iconPack} are in, for a rebuilt card too: they are held by the view. */
    private void packIconsRead(@NonNull String iconPack, boolean drawn) {
        iconsUndrawn |= drawn;
        // Another choice came while the pack was read: its icons may lie under this one's.
        if (!iconPack.equals(configString(KEY_ICON_PACK, ""))) reload();
        else if (iconsUndrawn && isStarted()) render();
    }

    private void apply(int ticket, @NonNull NotificationsWidgetData.Snapshot next,
                       boolean iconsDrawn) {
        iconsUndrawn |= iconsDrawn;
        if (ticket != generation || !isStarted()) return;
        // The times on the rows age, so a quiet shade is still redrawn about once a minute.
        iconsAsked = false;
        boolean changed = !access || iconsUndrawn || !next.sameAs(snapshot)
            || System.currentTimeMillis() - renderedAtMs >= TIME_REFRESH_MS;
        access = true;
        snapshot = next;
        NotificationsSnapshotCache.put(next);
        if (changed) render();
        // Rows carry times ("now", "2m"): read again in a minute so they age while Home is in front.
        if (next.count() > 0) services.main().postDelayed(reload, TIME_REFRESH_MS);
    }

    /**
     * What is in the shade now; the history's still-posted rows when the listener is not bound.
     * The Dock's Notifications item reads the same rows.
     */
    @WorkerThread @NonNull
    public static List<LauncherCtlNotificationEvent> readRows(@NonNull Context context) {
        boolean maskCodes = true;
        try {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
            if (preferences != null) maskCodes = preferences.isNotificationHistoryMaskCodesEnabled();
        } catch (RuntimeException ignored) { }
        List<LauncherCtlNotificationEvent> live = LauncherCtlNotificationListener.captureActive(
            LauncherNotificationBadgeStore.getActivePackages(), maskCodes);
        if (live != null) return live;
        LauncherCtlNotificationStore.Filter filter = new LauncherCtlNotificationStore.Filter();
        filter.sinceMs = System.currentTimeMillis() - NotificationsWidgetData.WINDOW_MS;
        filter.limit = LIMIT;
        return LauncherCtlNotificationStore.getInstance().query(filter);
    }

    /**
     * Reads each package's icon at {@code px} square into {@code cache}, from {@code pack} or the
     * launcher's own; whether any was new.
     */
    @WorkerThread
    private static boolean loadIcons(@NonNull Context context, @NonNull List<String> packages,
                                  @NonNull PackageIcons cache, int px, @Nullable PackageIcons.Pack pack) {
        boolean drawnNew = false;
        for (String pkg : packages) {
            BitmapDrawable before = cache.peek(pkg);
            // The bell stands in for an app we cannot draw.
            BitmapDrawable now = cache.read(context, pkg, px, pack);
            drawnNew |= now != null && now != before;
        }
        return drawnNew;
    }

    private void clearAll() {
        NotificationsWidgetData.Snapshot data = snapshot;
        if (data == null || data.items.isEmpty()) return;
        List<String> keys = new ArrayList<>();
        for (NotificationsWidgetData.Item item : data.items) keys.add(item.key);
        try {
            services.io().execute(() -> {
                for (String key : keys) LauncherCtlNotificationListener.dismissNotification(key);
            });
        } catch (RejectedExecutionException ignored) { }
    }

    /**
     * Opens the thread {@code item} is about, as the shade would: the live notification's own
     * {@code contentIntent}, looked up by key now. The app's launcher entry only when the
     * notification is gone or has no such intent.
     */
    private void openItem(@NonNull NotificationsWidgetData.Item item) {
        if (isPreview()) return;
        try {
            services.io().execute(() -> {
                if (LauncherCtlNotificationListener.openNotification(item.key)) return;
                services.main().post(() -> openApp(item));
            });
        } catch (RejectedExecutionException ignored) {
            openApp(item);
        }
    }

    private void openApp(@NonNull NotificationsWidgetData.Item item) {
        if (isPreview()) return;
        Context context = getContext();
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(item.packageName);
        SignalsWidgetKit.start(context, launch);
    }

    private void dismiss(@NonNull NotificationsWidgetData.Item item) {
        if (isPreview()) return;
        try {
            services.io().execute(() -> LauncherCtlNotificationListener.dismissNotification(item.key));
        } catch (RejectedExecutionException ignored) { }
    }

    // ----- reply ----------------------------------------------------------------------------

    /**
     * A small composer over the card, for {@code item}'s reply: a field and Send, the way a
     * notification card's composer works. The text goes out through the live notification's
     * reply action, looked up by key when it is sent.
     */
    private void openReply(@NonNull NotificationsWidgetData.Item item) {
        if (isPreview() || !isAttachedToWindow()) return;
        closeReply();
        Context context = getContext();
        BuiltinWidgetStyle s = style();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = s.dp(8);
        row.setPadding(s.dp(12), pad, pad, pad);
        row.setBackground(ui().rounded(s.containerHigh, s.cornerRadiusPx));
        row.setElevation(s.dp(6));

        EditText field = new EditText(context);
        field.setHint(getResources().getString(R.string.notification_card_reply_to_hint, item.who));
        field.setTextColor(s.onSurface);
        field.setHintTextColor(s.onSurfaceVariant);
        field.setBackground(null);
        field.setMaxLines(4);
        field.setMinHeight(s.dp(48));
        field.setImeOptions(EditorInfo.IME_ACTION_SEND);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setHorizontallyScrolling(false);
        row.addView(field, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        com.google.android.material.button.MaterialButton send =
            new com.google.android.material.button.MaterialButton(context);
        send.setText(R.string.notification_card_send);
        send.setSingleLine(true);
        send.setTextColor(s.onPrimary);
        send.setBackgroundTintList(ColorStateList.valueOf(s.primary));
        send.setMinHeight(s.dp(48));
        send.setMinimumHeight(s.dp(48));
        send.setEnabled(false);
        send.setAlpha(0.45f);
        row.addView(send, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence t, int a, int b, int c) {
                boolean enabled = t != null && !TextUtils.isEmpty(t.toString().trim());
                send.setEnabled(enabled);
                send.setAlpha(enabled ? 1f : 0.45f);
            }
            @Override public void afterTextChanged(Editable e) { }
        });
        Runnable sendReply = () -> {
            String text = field.getText().toString();
            if (TextUtils.isEmpty(text.trim())) return;
            Context app = services.context();
            try {
                services.io().execute(() -> {
                    StatusBarNotification sbn = LauncherCtlNotificationListener.findActive(item.key);
                    Notification.Action action = sbn == null ? null
                        : NotificationCardSurface.replyAction(sbn.getNotification());
                    if (action != null) NotificationCardSurface.sendReply(app, action, text);
                });
            } catch (RejectedExecutionException ignored) { }
            closeReply();
        };
        send.setOnClickListener(v -> sendReply.run());
        field.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEND) return false;
            sendReply.run();
            return true;
        });

        // The composer is the Look's glass: Live in the launcher's window layer, else the solid
        // Tint card (PopupGlassPolicy); the card's own plate where the Look has no sheet corners.
        boolean layered = com.termux.app.launcher.popup.PopupGlassPolicy.hostedInLayer(
            com.termux.app.window.WindowLayers.layerOf(this));
        com.termux.app.launcher.popup.PopupGlass.Look look =
            com.termux.app.launcher.popup.PopupGlass.trmxLook(context, s.containerHigh);
        View shown = row;
        if (look != null) {
            com.termux.app.launcher.popup.PopupGlass glass =
                new com.termux.app.launcher.popup.PopupGlass(context, this, look,
                    com.termux.app.launcher.popup.PopupGlassPolicy.kind(layered,
                        look.blurDp));
            // The widget's own tones are its theme's inks here.
            glass.alsoInk(s.onSurface);
            glass.alsoInk(s.onSurfaceVariant);
            row.setBackground(null);
            row.setElevation(0f);
            glass.root().setElevation(s.dp(6));
            glass.root().addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            shown = glass.root();
        }
        int popupWidth = Math.max(s.dp(240), getWidth());
        PopupWindow popup;
        if (layered) {
            popup = new com.termux.app.launcher.popup.LayerPopupWindow(this, shown, popupWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            popup.setFocusable(true);
        } else {
            popup = new PopupWindow(shown, popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        }
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        // The composer holds the system keyboard, taken only once it
        // shows and given back when it goes.
        final boolean[] held = new boolean[1];
        popup.setOnDismissListener(() -> {
            if (replyPopup == popup) replyPopup = null;
            if (held[0]) {
                held[0] = false;
                services.host().onSystemImeReleased();
            }
        });
        if (popup instanceof com.termux.app.launcher.popup.LayerPopupWindow) {
            // In the launcher's layer nothing resizes for the system keyboard: the composer stands
            // above it whenever it comes, goes or changes height.
            final View card = shown;
            ((com.termux.app.launcher.popup.LayerPopupWindow) popup).setOnImeMoved(() -> {
                int[] at = new int[2];
                getLocationInWindow(at);
                int top = com.termux.app.launcher.popup.LayerPopups.topAboveIme(at[1],
                    card.getHeight(), com.termux.app.launcher.popup.LayerPopups.imeTopInWindow(this), 0);
                popup.update(at[0], top, -1, -1);
            });
        }
        replyPopup = popup;
        try {
            popup.showAsDropDown(this, 0, -getHeight());
        } catch (RuntimeException e) {
            replyPopup = null;
            return;
        }
        if (popup instanceof com.termux.app.launcher.popup.LayerPopupWindow) {
            if (!popup.isShowing()) {   // no host to stand in: nothing was shown, nothing is held
                replyPopup = null;
                return;
            }
            held[0] = true;
            services.host().onSystemImeRequested();
        }
        field.requestFocus();
        field.post(() -> {
            InputMethodManager imm = (InputMethodManager)
                context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void closeReply() {
        PopupWindow popup = replyPopup;
        replyPopup = null;
        if (popup != null && popup.isShowing()) {
            try {
                popup.dismiss();
            } catch (RuntimeException ignored) { }
        }
    }

    // ----- layouts --------------------------------------------------------------------------

    /** The plan is laid out at the card's own size never zoomed. */
    @Override protected boolean zoomsToFill(@NonNull BuiltinWidgetSpan span) { return false; }

    private void render() {
        FrameLayout target = frame;
        if (target == null) return;
        target.removeAllViews();
        renderedAtMs = System.currentTimeMillis();
        iconsUndrawn = false;
        BuiltinWidgetUi ui = ui();
        NotificationsWidgetData.Snapshot data = snapshot == null
            ? NotificationsWidgetData.Snapshot.EMPTY : snapshot;
        Resources res = getResources();
        NotificationsLayoutPlanner.Notice notice = null;
        List<NotificationsWidgetData.Group> groups = data.groups;
        if (!access) {
            notice = new NotificationsLayoutPlanner.Notice(
                res.getString(R.string.bw_signals_notifications_allow),
                res.getString(R.string.bw_signals_notifications_allow_hint));
            groups = new ArrayList<>();
        } else if (data.count() == 0) {
            notice = new NotificationsLayoutPlanner.Notice(
                res.getString(R.string.bw_signals_notifications_empty), "");
            groups = new ArrayList<>();
        }
        shownGroups = groups;
        BuiltinWidgetSpan span = span();
        float fontScale = WidgetTokens.typeScale(res);
        boolean canClear = isPreview() || LauncherCtlNotificationListener.isListenerConnected();
        NotificationsLayoutPlanner.Words words = words(renderedAtMs);
        List<NotificationsWidgetData.Group> shown = groups;
        NotificationsLayoutPlanner.Notice message = notice;
        Card card = new Card(getContext(), ui);
        card.setPlanView(new WidgetPlanView(getContext(), ui.style, (widthDp, heightDp, measure) ->
            NotificationsLayoutPlanner.plan(span, widthDp, heightDp, fontScale, shown, message,
                canClear, words, measure)));
        target.addView(card, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentDescription(describe(data));
    }

    /** The plan's words, from the app's strings, with the times counted from {@code nowMs}. */
    @NonNull private NotificationsLayoutPlanner.Words words(long nowMs) {
        Resources res = getResources();
        return new NotificationsLayoutPlanner.Words() {
            @NonNull @Override public String headerMessages() {
                return res.getString(R.string.bw_signals_notifications_header_messages);
            }
            @NonNull @Override public String headerNotifications() {
                return res.getString(R.string.bw_signals_notifications_caption);
            }
            @NonNull @Override public String clear() {
                return res.getString(R.string.bw_signals_notifications_clear);
            }
            @NonNull @Override public String count(int count) { return SignalsWidgetFormats.badge(count); }
            @NonNull @Override public String time(@NonNull NotificationsWidgetData.Item item) {
                return SignalsWidgetFormats.shortAgo(item.time, nowMs);
            }
        };
    }

    /**
     * The card: the plan's view, with what a plan cannot draw laid over it from its parts' boxes —
     * the header's pill (under its number), each row as a view of its own (it slides when
     * swiped) and Clear's tap.
     */
    private final class Card extends FrameLayout {
        private final BuiltinWidgetUi ui;
        private final FrameLayout logical;
        private final FrameLayout under;
        private final FrameLayout over;
        @Nullable private WidgetPlanView planView;
        @Nullable private WidgetLayoutPlan synced;

        Card(@NonNull Context context, @NonNull BuiltinWidgetUi ui) {
            super(context);
            this.ui = ui;
            logical = new FrameLayout(context);
            under = new FrameLayout(context);
            over = new FrameLayout(context);
            addView(logical);
            logical.addView(under, matchParent());
        }

        void setPlanView(@NonNull WidgetPlanView view) {
            planView = view;
            logical.addView(view, matchParent());
            logical.addView(over, matchParent());
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l, height = b - t;
            logical.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            logical.layout(0, 0, width, height);
            post(this::sync);
        }

        /** Lays the overlays out for the plan the view last drew, once per plan. */
        private void sync() {
            WidgetPlanView view = planView;
            WidgetLayoutPlan plan = view == null ? null : view.plan();
            if (plan == null || plan == synced) return;
            synced = plan;
            under.removeAllViews();
            over.removeAllViews();
            float density = getResources().getDisplayMetrics().density;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int widthPx = logical.getWidth();
            for (WidgetLayoutPlan.Part part : plan.parts) {
                if (part.id.equals("header.pill")) {
                    View pill = new View(getContext());
                    pill.setBackground(ui.rounded(ColorUtils.setAlphaComponent(ui.style.primary,
                        Math.round(255f * NotificationsLayoutPlanner.PILL_TINT)),
                        part.box.height * density / 2f));
                    under.addView(pill, place(part.box, density, rtl, widthPx));
                } else if (part.id.startsWith(NotificationsLayoutPlanner.ROW)
                    && part.id.endsWith(".box")) {
                    int n = indexOf(part.id);
                    if (n < 0 || n >= shownGroups.size()) continue;
                    over.addView(new RowLayer(getContext(), ui, plan, n, shownGroups.get(n),
                        rtl, density), place(part.box, density, rtl, widthPx));
                }
            }
            // A taller card than the last read counted on needs more icons: ask once.
            if (iconMissing && !iconsAsked && !isPreview() && isStarted()) {
                iconsAsked = true;
                services.main().post(reload);
            }
            iconMissing = false;
            // Clear last, so its tall touch area wins over the first row it reaches into.
            WidgetLayoutPlan.Part clear = plan.part("clear.touch");
            if (clear != null && !isPreview()) {
                View tap = new View(getContext());
                tap.setClickable(true);
                tap.setFocusable(true);
                tap.setContentDescription(getResources().getString(
                    R.string.bw_signals_notifications_clear_all_description));
                tap.setOnClickListener(v -> clearAll());
                over.addView(tap, place(clear.box, density, rtl, widthPx));
            }
        }

        private int indexOf(@NonNull String id) {
            String rest = id.substring(NotificationsLayoutPlanner.ROW.length());
            int dot = rest.indexOf('.');
            try {
                return Integer.parseInt(dot < 0 ? rest : rest.substring(0, dot));
            } catch (NumberFormatException e) {
                return -1;
            }
        }

        @NonNull private FrameLayout.LayoutParams place(@NonNull WidgetLayoutPlan.Box box,
                                                        float density, boolean rtl, int widthPx) {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                Math.round(box.width * density), Math.round(box.height * density),
                Gravity.TOP | Gravity.LEFT);
            params.leftMargin = Math.round(rtl ? widthPx - (box.left + box.width) * density
                : box.left * density);
            params.topMargin = Math.round(box.top * density);
            return params;
        }
    }

    @NonNull private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    // ----- a row ----------------------------------------------------------------------------

    /**
     * One row, drawn from its plan parts: a ground under it holding the swipe's marks, and the
     * row itself on top, which follows a sideways drag on a 14 dp ground of its own. A tap opens
     * the notification. The drag is claimed once it is clearly sideways: the parent is told not
     * to take it from half the touch slop, since Home's pager decides at the slop itself, and is
     * given the gesture back if it turns out to be vertical.
     */
    final class RowLayer extends FrameLayout {
        private final NotificationsWidgetData.Item item;
        private final boolean rtl, replyOffered;
        private final float density;
        private final float touchSlop;
        private final View ground;
        private final TextView replyMark, dismissMark;
        private final FrameLayout content;
        private final GradientDrawable contentGround;
        private final GradientDrawable groundShape;
        private final float radiusPx;
        private final int primary, containerHigh, dismissGround;
        private float downX, downY;
        private final OneFinger finger = new OneFinger();
        private boolean claimed, vertical;

        RowLayer(@NonNull Context context, @NonNull BuiltinWidgetUi ui,
                 @NonNull WidgetLayoutPlan plan, int n, @NonNull NotificationsWidgetData.Group group,
                 boolean rtl, float density) {
            super(context);
            this.item = group.newest;
            this.rtl = rtl;
            this.density = density;
            this.replyOffered = item.canReply;
            this.touchSlop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
            BuiltinWidgetStyle s = ui.style;
            primary = s.primary;
            // The row's own ground: the card lifted toward its ink, opaque, so it reads on any card.
            containerHigh = ColorUtils.blendARGB(ColorUtils.setAlphaComponent(s.card, 0xFF),
                s.onSurface, GROUND_LIFT);
            dismissGround = ColorUtils.blendARGB(ColorUtils.setAlphaComponent(s.card, 0xFF),
                s.error, DISMISS_TINT);
            radiusPx = NotificationsLayoutPlanner.SWIPE_RADIUS_DP * density;
            String id = NotificationsLayoutPlanner.ROW + n + ".";
            WidgetLayoutPlan.Part box = plan.part(id + "box");
            if (box == null) throw new IllegalStateException("no row box for " + id);
            setClipChildren(true);

            groundShape = ui.rounded(primary, radiusPx);
            ground = new View(context);
            ground.setBackground(groundShape);
            ground.setVisibility(INVISIBLE);
            addView(ground, matchParent());
            replyMark = mark(ui, plan.part(id + "reply"), box.box, GLYPH_REPLY,
                NotificationsLayoutPlanner.inkOn(primary, s.onPrimary), density);
            dismissMark = mark(ui, plan.part(id + "dismiss"), box.box, GLYPH_DISMISS,
                NotificationsLayoutPlanner.inkOn(dismissGround, s.onSurface),
                density);

            content = new FrameLayout(context);
            contentGround = ui.rounded(containerHigh, radiusPx);
            // Nothing shows at rest: the ground is clear until the row moves.
            contentGround.setAlpha(0);
            content.setBackground(contentGround);
            addView(content, matchParent());
            fill(ui, plan, id, box.box);

            if (!isPreview()) {
                clickable(this, item);
                setForeground(ripple(s, radiusPx));
                androidx.core.view.ViewCompat.addAccessibilityAction(this,
                    getResources().getString(R.string.notification_card_dismiss),
                    (view, args) -> { dismissNow(); return true; });
                if (replyOffered) {
                    androidx.core.view.ViewCompat.addAccessibilityAction(this,
                        getResources().getString(R.string.notification_card_reply_hint),
                        (view, args) -> { openReply(item); return true; });
                }
            }
        }

        @NonNull private TextView mark(@NonNull BuiltinWidgetUi ui, @Nullable WidgetLayoutPlan.Part part,
                                       @NonNull WidgetLayoutPlan.Box row, @NonNull String glyph,
                                       @ColorInt int color, float density) {
            TextView view = ui.glyph(glyph, NotificationsLayoutPlanner.SWIPE_MARK_DP, color);
            view.setVisibility(INVISIBLE);
            if (part != null) addView(view, at(part.box, row, density));
            return view;
        }

        /** {@code box} in this row's own coordinates, mirrored under a right-to-left layout. */
        @NonNull private FrameLayout.LayoutParams at(@NonNull WidgetLayoutPlan.Box box,
                                                     @NonNull WidgetLayoutPlan.Box row,
                                                     float density) {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                Math.round(box.width * density), Math.round(box.height * density),
                Gravity.TOP | Gravity.LEFT);
            float x = box.left - row.left;
            params.leftMargin = Math.round((rtl ? row.width - x - box.width : x) * density);
            params.topMargin = Math.round((box.top - row.top) * density);
            return params;
        }

        /** The row's icon tile, sender, time and text, at the plan's boxes. */
        private void fill(@NonNull BuiltinWidgetUi ui, @NonNull WidgetLayoutPlan plan,
                          @NonNull String id, @NonNull WidgetLayoutPlan.Box row) {
            BuiltinWidgetStyle s = ui.style;
            WidgetLayoutPlan.Part tile = plan.part(id + "icon");
            if (tile != null) {
                content.addView(tile(ui, item, tile.box.width, density), at(tile.box, row, density));
                WidgetLayoutPlan.Part badge = plan.part(id + "badge");
                WidgetLayoutPlan.Part count = plan.part(id + "count");
                if (badge != null && count != null) {
                    TextView number = new TextView(getContext());
                    number.setText(count.text);
                    number.setTextSize(TypedValue.COMPLEX_UNIT_PX, count.sizeDp * density);
                    number.setTypeface(s.sansBold);
                    number.setTextColor(NotificationsLayoutPlanner.inkOn(s.primary, s.onPrimary));
                    number.setGravity(Gravity.CENTER);
                    number.setSingleLine(true);
                    number.setIncludeFontPadding(false);
                    GradientDrawable pill = ui.rounded(s.primary, badge.box.height * density / 2f);
                    pill.setStroke(Math.round(NotificationsLayoutPlanner.BADGE_RING_DP * density),
                        ColorUtils.setAlphaComponent(s.card, 0xFF));
                    number.setBackground(pill);
                    number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    content.addView(number, at(badge.box, row, density));
                }
            }
            WidgetLayoutPlan.Part sender = plan.part(id + "sender");
            if (sender != null) {
                content.addView(line(sender, s.sansMedium, s.onSurface, 1f),
                    at(sender.box, row, density, true));
            }
            WidgetLayoutPlan.Part time = plan.part(id + "time");
            if (time != null) {
                content.addView(line(time, s.sans, s.onSurface,
                    NotificationsLayoutPlanner.TIME_INK), at(time.box, row, density, true));
            }
            WidgetLayoutPlan.Part body = plan.part(id + "body");
            if (body != null) {
                // A little room under the last line, so a script with tall marks is not cut.
                FrameLayout.LayoutParams at = at(body.box, row, density);
                at.height += Math.round(0.25f * NotificationsLayoutPlanner.BODY_LINE_DP * density);
                content.addView(body(body, s), at);
            }
        }

        /** As {@link #at(WidgetLayoutPlan.Box, WidgetLayoutPlan.Box, float)}, a hair wider for text. */
        @NonNull private FrameLayout.LayoutParams at(@NonNull WidgetLayoutPlan.Box box,
                                                     @NonNull WidgetLayoutPlan.Box row, float density,
                                                     boolean wider) {
            FrameLayout.LayoutParams params = at(box, row, density);
            if (wider && !rtl) params.width += 2;
            else if (wider) { params.width += 2; params.leftMargin -= 2; }
            return params;
        }

        /** One line of the card's direction, cut short with an ellipsis. */
        @NonNull private TextView line(@NonNull WidgetLayoutPlan.Part part, @NonNull Typeface face,
                                       @ColorInt int ink, float share) {
            TextView view = new TextView(getContext());
            view.setText(part.text);
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, part.sizeDp * density);
            view.setTypeface(face);
            view.setTextColor(ColorUtils.setAlphaComponent(ink, Math.round(255f * share)));
            view.setSingleLine(true);
            view.setEllipsize(TextUtils.TruncateAt.END);
            view.setIncludeFontPadding(false);
            view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            view.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            return view;
        }

        /**
         * The text: two lines at most on the plan's line, laid out in the direction of its own
         * first strong character and aligned to its own start.
         */
        @NonNull private TextView body(@NonNull WidgetLayoutPlan.Part part, @NonNull BuiltinWidgetStyle s) {
            TextView view = new TextView(getContext());
            view.setText(part.text);
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, part.sizeDp * density);
            view.setTypeface(s.sans);
            view.setTextColor(ColorUtils.setAlphaComponent(s.onSurface,
                Math.round(255f * NotificationsLayoutPlanner.BODY_INK)));
            int lines = Math.max(1, Math.round(part.box.height
                / (NotificationsLayoutPlanner.BODY_LINE_DP * WidgetTokens.typeScale(getResources()))));
            view.setMaxLines(lines);
            view.setEllipsize(TextUtils.TruncateAt.END);
            view.setIncludeFontPadding(false);
            float linePx = part.box.height * density / lines;
            view.setLineSpacing(Math.max(0f, linePx - view.getPaint().getFontSpacing()), 1f);
            view.setGravity(Gravity.TOP);
            view.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            view.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_START);
            return view;
        }

        // ----- the swipe ------------------------------------------------------------------

        /** Shows the row dragged {@code dragDp} toward the end, as a finger would; for the picture report. */
        void previewDrag(float dragDp) { follow(dragDp); }

        /** How far the row sits from rest now, in px; for tests. */
        float contentTranslation() { return content.getTranslationX(); }

        private void follow(float dragDp) {
            float travel = NotificationsLayoutPlanner.swipeTravel(dragDp, replyOffered);
            boolean toEnd = travel > 0f;
            boolean shows = !toEnd || replyOffered;
            groundShape.setColor(toEnd ? primary : dismissGround);
            ground.setVisibility(shows && travel != 0f ? VISIBLE : INVISIBLE);
            replyMark.setVisibility(toEnd && replyOffered ? VISIBLE : INVISIBLE);
            dismissMark.setVisibility(!toEnd && travel != 0f ? VISIBLE : INVISIBLE);
            contentGround.setAlpha(travel != 0f ? 0xFF : 0);
            content.setTranslationX((rtl ? 1f : -1f) * travel * density);
        }

        private void rest() {
            ground.setVisibility(INVISIBLE);
            replyMark.setVisibility(INVISIBLE);
            dismissMark.setVisibility(INVISIBLE);
            contentGround.setAlpha(0);
            content.setTranslationX(0f);
            content.setAlpha(1f);
        }

        /** Springs the row back to rest, then {@code after}. */
        private void settle(@Nullable Runnable after) {
            content.animate().cancel();
            content.animate().translationX(0f)
                .setDuration(NotificationsLayoutPlanner.SWIPE_SETTLE_MS)
                .withEndAction(() -> { rest(); if (after != null) after.run(); }).start();
        }

        /** Slides the row away and dismisses it; brought back if it is still here a moment later. */
        private void dismissNow() {
            dismiss(item);
            float away = (rtl ? -1f : 1f) * getWidth();
            content.animate().cancel();
            content.animate().translationX(away).alpha(0f)
                .setDuration(NotificationsLayoutPlanner.SWIPE_SETTLE_MS).start();
            postDelayed(() -> { if (isAttachedToWindow()) rest(); }, DISMISS_BACKSTOP_MS);
        }

        @Override public boolean onTouchEvent(@NonNull MotionEvent e) {
            if (isPreview()) return false;
            int action = finger.read(e);
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downX = finger.x(); downY = finger.y();
                    claimed = false; vertical = false;
                    content.animate().cancel();
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dx = finger.x() - downX, dy = finger.y() - downY;
                    if (!claimed && !vertical) {
                        float across = Math.abs(dx), down = Math.abs(dy);
                        if (across > touchSlop / 2f && across > down) allowParent(true);
                        if (across > touchSlop && across > down) {
                            claimed = true;
                            MotionEvent cancel = MotionEvent.obtain(e);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            super.onTouchEvent(cancel);
                            cancel.recycle();
                        } else if (down > touchSlop && down >= across) {
                            vertical = true;
                            allowParent(false);
                        }
                    }
                    if (claimed) {
                        follow(dragDp(dx));
                        return true;
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (claimed) {
                        claimed = false;
                        release(dragDp(finger.x() - downX), action == MotionEvent.ACTION_UP);
                        return true;
                    }
                    break;
                default:
                    break;
            }
            return super.onTouchEvent(e);
        }

        /** The drag toward the layout's end, in dp, counted from where it became a swipe. */
        private float dragDp(float dx) {
            float eased = dx - Math.signum(dx) * touchSlop;
            return (rtl ? eased : -eased) / density;
        }

        private void release(float dragDp, boolean up) {
            allowParent(false);
            NotificationsLayoutPlanner.SwipeAction action = !up ? NotificationsLayoutPlanner.SwipeAction.NONE
                : NotificationsLayoutPlanner.swipeRelease(dragDp, replyOffered);
            switch (action) {
                case DISMISS:
                    dismissNow();
                    break;
                case REPLY:
                    settle(null);
                    openReply(item);
                    break;
                default:
                    settle(null);
                    break;
            }
        }

        private void allowParent(boolean disallow) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(disallow);
        }

        @Override protected void onDetachedFromWindow() {
            content.animate().cancel();
            super.onDetachedFromWindow();
        }

        /** A ripple bounded to the row at {@code radiusPx}, with nothing drawn until pressed. */
        @NonNull private RippleDrawable ripple(@NonNull BuiltinWidgetStyle s, float radiusPx) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            mask.setCornerRadius(radiusPx);
            return new RippleDrawable(ColorStateList.valueOf(
                ColorUtils.setAlphaComponent(s.onSurface, RIPPLE_ALPHA)), null, mask);
        }
    }

    // ----- pieces ---------------------------------------------------------------------------

    /**
     * The app's icon in its tile, {@code sideDp} square with the design's corner: the cached
     * raster clipped to the tile, the sample's glyph on its colour in the picker, or the bell
     * on the high container while an icon is missing.
     */
    @NonNull
    private View tile(@NonNull BuiltinWidgetUi ui, @NonNull NotificationsWidgetData.Item item,
                      float sideDp, float density) {
        FrameLayout tile = new FrameLayout(getContext());
        float radius = NotificationsLayoutPlanner.TILE_RADIUS_DP * density;
        tile.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        tile.setClipToOutline(true);
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        BitmapDrawable cached = item.glyph == null ? icons.peek(item.packageName) : null;
        if (cached != null) {
            ImageView image = new ImageView(getContext());
            Drawable.ConstantState state = cached.getConstantState();
            image.setImageDrawable(state != null ? state.newDrawable(getResources()) : cached);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(image, matchParent());
        } else if (item.glyph != null) {
            tile.setBackground(ui.rounded(item.glyphColor, radius));
            tile.addView(ui.glyph(item.glyph, sideDp * 0.57f, 0xFFFFFFFF), matchParent());
        } else {
            iconMissing = true;
            tile.setBackground(ui.rounded(ui.style.containerHigh, radius));
            tile.addView(ui.glyph(NotificationsLayoutPlanner.GLYPH_BELL, sideDp * 0.57f,
                ui.style.onSurfaceVariant), matchParent());
        }
        return tile;
    }

    /** A row that opens its notification; inert in the picker, whose card takes the tap. */
    private void clickable(@NonNull View view, @NonNull NotificationsWidgetData.Item item) {
        if (isPreview()) return;
        view.setClickable(true);
        view.setFocusable(true);
        view.setContentDescription(getResources().getString(
            R.string.bw_signals_notifications_open_app, item.app) + ", " + item.who + ", " + item.text);
        view.setOnClickListener(v -> openItem(item));
    }

    /** Draws {@code next} as the shade, with access on; for the picture report, which has no listener. */
    void showForReport(@NonNull NotificationsWidgetData.Snapshot next) {
        access = true;
        snapshot = next;
        render();
    }

    @NonNull
    private String appsLabel(int apps) {
        return getResources().getQuantityString(R.plurals.bw_signals_notifications_apps, apps, apps);
    }

    @NonNull
    private CharSequence describe(@NonNull NotificationsWidgetData.Snapshot data) {
        Resources res = getResources();
        if (!access) return res.getString(R.string.bw_signals_notifications_description_denied);
        NotificationsWidgetData.Item newest = data.newest();
        if (newest == null) return res.getString(R.string.bw_signals_notifications_description_empty);
        String count = res.getQuantityString(R.plurals.bw_signals_notifications_count_spoken,
            data.count(), data.count());
        return res.getString(R.string.bw_signals_notifications_description, count,
            appsLabel(data.apps), newest.who, newest.app);
    }

    // ----- picker sample --------------------------------------------------------------------

    /**
     * The design's sample: five messages, three from Mum on WhatsApp and two from Alex on
     * Messages, newest first.
     */
    @NonNull
    private static NotificationsWidgetData.Snapshot sample(@NonNull Context context,
                                                           @NonNull BuiltinWidgetStyle s) {
        LocalDate today = LocalDate.now();
        ZoneId zone = ZoneId.systemDefault();
        List<NotificationsWidgetData.Item> items = new ArrayList<>();
        String mum = context.getString(R.string.bw_signals_sample_mum);
        String messages = context.getString(R.string.bw_signals_notifications_header_messages);
        Object[][] rows = {
            {"WhatsApp", mum, context.getString(R.string.bw_signals_sample_dinner), 14, 10, WidgetIcons.MESSAGE, s.done},
            {messages, "Alex", context.getString(R.string.bw_signals_sample_plans), 13, 40, WidgetIcons.MESSAGE, s.primary},
            {"WhatsApp", mum, context.getString(R.string.bw_signals_sample_eight), 13, 32, WidgetIcons.MESSAGE, s.done},
            {messages, "Alex", context.getString(R.string.bw_signals_sample_late), 12, 10, WidgetIcons.MESSAGE, s.primary},
            {"WhatsApp", mum, context.getString(R.string.bw_signals_sample_call), 9, 15, WidgetIcons.MESSAGE, s.done},
        };
        for (int i = 0; i < rows.length; i++) {
            Object[] row = rows[i];
            long time = today.atTime((Integer) row[3], (Integer) row[4]).atZone(zone).toInstant().toEpochMilli();
            items.add(new NotificationsWidgetData.Item("sample" + i, "sample." + row[0], (String) row[0],
                (String) row[1], (String) row[2], time, (String) row[5], (Integer) row[6], true,
                true));
        }
        return new NotificationsWidgetData.Snapshot(items, 2);
    }
}
