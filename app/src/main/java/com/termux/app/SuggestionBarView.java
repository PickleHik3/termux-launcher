package com.termux.app;

import android.annotation.SuppressLint;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Dialog;
import android.app.Notification;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.DragEvent;
import android.util.AttributeSet;
import android.util.Log;
import android.view.VelocityTracker;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.app.haptics.Haptics;
import com.termux.app.notice.AppNotice;
import com.termux.R;
import com.termux.app.launcher.LauncherAppLauncher;
import com.termux.app.launcher.az.AzFloatingStripPolicy;
import com.termux.app.launcher.PinnedAppsEditor;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.data.LauncherConfigSnapshot;
import com.termux.app.launcher.data.LauncherFolderMutator;
import com.termux.app.launcher.folder.FolderRenameModel;
import com.termux.app.launcher.folder.FolderRenameTitleView;
import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.launcher.folder.LauncherFolderPopupController;
import com.termux.app.launcher.popup.AnchoredMenu;
import com.termux.app.launcher.popup.AnchoredMenuTheme;
import com.termux.app.launcher.popup.AppMenuCard;
import com.termux.app.launcher.popup.AppMenuPlan;
import com.termux.app.launcher.popup.MenuHighlightTracker;
import com.termux.app.launcher.popup.MenuRow;
import com.termux.app.launcher.popup.MenuRowFactory;
import com.termux.app.launcher.popup.MenuRowWidths;
import com.termux.app.launcher.popup.MenuSpec;
import com.termux.app.launcher.icon.ArtworkFootprint;
import com.termux.app.launcher.icon.AsyncIconBinder;
import com.termux.app.launcher.paging.AzWarmPlan;
import com.termux.app.launcher.icon.DockIconCache;
import com.termux.app.launcher.icon.RenderedIconDrawable;
import com.termux.app.launcher.data.IconPack;
import com.termux.app.launcher.data.IconPackDrawableItem;
import com.termux.app.launcher.data.IconPackRepository;
import com.termux.app.launcher.data.LauncherIconResolver;
import com.termux.app.launcher.data.PinnedArtworkMemo;
import com.termux.app.launcher.notifications.LauncherNotificationBadgeStore;
import com.termux.app.launcher.notifications.NotificationBadgeFrame;
import com.termux.app.launcher.notifications.NotificationDots;
import com.termux.app.launcher.notifications.NotificationBadgeStyle;
import com.termux.app.launcher.notifications.NotificationCardSurface;
import com.termux.app.launcher.notifications.NotificationSwipePolicy;
import com.termux.app.launcher.data.LauncherRankingEngine;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerController;
import com.termux.app.launcher.drawer.AppDrawerPickupDelegate;
import com.termux.app.launcher.drawer.AppDrawerGestureArbiter;
import com.termux.app.launcher.drawer.AppDrawerPullGeometry;
import com.termux.app.launcher.drawer.AppDrawerTransitionGeometry;
import com.termux.app.launcher.drawer.DockRailScrollView;
import com.termux.app.launcher.model.IconPackInfo;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedIconOverride;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.paging.DockPagingModel;
import com.termux.app.dock.DockDropPolicy;
import com.termux.app.dock.DockReorderPolicy;
import com.termux.app.launcher.paging.PageTicks;
import com.termux.app.launcher.paging.PageTicksListener;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.theme.ThemeUtils;
import com.termux.view.TerminalView;
import com.termux.launcherctl.LauncherCtlNotificationListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class SuggestionBarView extends GridLayout
    implements AppDrawerController.AppDrawerDockChoreographyTarget,
    DockRailScrollView.ScrollFollower {

    public interface LaunchRippleListener {
        void onLaunchRipple(@NonNull String packageName, @Nullable Drawable icon,
                            @Nullable View sourceView);
    }

    /**
     * The dock's half of the app-drawer pull-down gesture.
     *
     * <p>The row arbitrates the touch stream — it is the only view that sees the whole gesture from
     * {@code ACTION_DOWN} — but it knows nothing about the plane. Everything the claim depends on
     * that lives outside the row (the preference, the surface editor, the palette, the drawer's own state)
     * is asked for through this listener, and the claimed drag is handed straight back to
     * {@code AppDrawerController} through it.
     *
     * <p>The four state queries are read once each, at {@code ACTION_DOWN}, into an
     * {@link AppDrawerGestureArbiter.Eligibility} snapshot: half of them flip <em>because of</em>
     * the gesture in flight, and re-reading them mid-drag would revoke the claim under a finger
     * that is already dragging the plane.
     */
    public interface AppDrawerGestureListener {

        /** The {@code app_launcher_drawer_enabled} preference. */
        boolean isAppDrawerEnabled();

        /** The surface editor owns drags on the dock itself while it is up. */
        boolean isSurfaceEditorActive();

        /** The command palette is a full-screen overlay of its own; it must not stack with one. */
        boolean isCommandPaletteOpen();

        /** True while the plane is open, dragging or still settling. */
        boolean isAppDrawerEngaged();

        /** @param downRawY the gesture's {@code ACTION_DOWN} raw screen Y */
        void onDrawerDragBegin(float downRawY);

        /** @param rawY the current raw screen Y; the plane tracks this 1:1 */
        void onDrawerDrag(float rawY);

        /** @param velocityPxPerSec release velocity, positive downwards */
        void onDrawerDragEnd(float velocityPxPerSec);

        void onDrawerDragCancel();
    }

    private static final String LOG_TAG = "SuggestionBarView";
    /**
     * Its own tag, because this traces one gesture end to end and would otherwise drown the row's
     * ordinary logging. Silent unless the app's log level is Debug, which is where every other
     * debug trace in this codebase sits.
     */
    private static final String PAGING_LOG_TAG = "DockPaging";
    private static final char[] AZ_ORDER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#".toCharArray();
    private static final long APP_LAUNCH_TOUCH_DELAY_MS = 120L;
    private static final float MENU_SELECTION_ARM_SLOP_FACTOR = 0.8f;
    /**
     * The pinned folder's shell — the disc that says these four icons are one thing. Seeds: white
     * over dark glass, restated as shadow by {@link com.termux.app.chrome.ChromeShade} when the
     * dock is standing on a light band, where 15% white is no disc at all.
     */
    private static final int PINNED_FOLDER_FILL_COLOR = 0x26FFFFFF;
    private static final int PINNED_FOLDER_STROKE_COLOR = 0x33FFFFFF;

    /** Nothing owns the stream yet; the claim tests are still live. */
    private static final int GESTURE_CLAIM_PENDING = 0;
    /** The horizontal page swipe owns it. */
    private static final int GESTURE_CLAIM_PAGE_SWIPE = 1;
    /** The app drawer's pull-down owns it; every other branch stands down. */
    private static final int GESTURE_CLAIM_DRAWER_DRAG = 2;
    /** A child took it first — a shown context menu, a notification swipe, a pickup drag. */
    private static final int GESTURE_CLAIM_CHILD_OWNED = 3;

    /** Pinned icons leave in a wave; past this many the stagger stops growing. */
    private static final int DRAWER_ICON_STAGGER_CAP = 8;
    private static final float DRAWER_ICON_STAGGER_STEP = 0.012f;
    private static final float DRAWER_ICON_FADE_START = 0.02f;
    private static final float DRAWER_ICON_FADE_END = 0.30f;
    private static final float DRAWER_ICON_EXIT_SCALE = 0.92f;
    private static final float DRAWER_ICON_EXIT_LIFT_DP = 6f;

    private List<LauncherAppEntry> allApps = new ArrayList<>();
    @Nullable private LaunchRippleListener launchRippleListener;
    private final List<LauncherAppEntry> terminalSearchEntries = new ArrayList<>();
    private final List<View> terminalSearchTargets = new ArrayList<>();
    private int terminalSearchFocusIndex = -1;
    private int maxButtonCount = 7;
    /** The rail form: the icons stand in a column rather than lying in a row. */
    private boolean vertical = false;
    private float textSize = 12f;
    private boolean bandW = false;
    @Nullable private ColorFilter appIconColorFilter;
    /**
     * The rendered-icon subsystem: harmonized artwork shared with the drawer, budgeted in bytes.
     * See {@link DockIconCache}.
     */
    private final DockIconCache iconCache = new DockIconCache(
        getResources(),
        DockIconCache.memoryClassMb(getContext()),
        () -> getContext().getPackageManager().getDefaultActivityIcon(),
        new DockIconCache.ArtworkSource() {
            @Nullable @Override
            public Drawable artwork(@NonNull LauncherAppEntry entry) {
                return artworkDetailed(entry).drawable;
            }

            @NonNull @Override
            public com.termux.app.launcher.icon.LauncherIconStore.Artwork artworkDetailed(
                    @NonNull LauncherAppEntry entry) {
                return LauncherAppDataProvider.getInstance(getContext()).icons().artworkDetailed(entry);
            }
        });
    /**
     * Binds the dock's and the drawer's icons without rendering on the main thread: an icon the
     * cache holds binds at once, a missing one is rendered on the icon thread — into the same
     * budgeted caches — and fades in over a quiet tile. See {@link AsyncIconBinder}. Only this
     * view holds the binder; what it queues reaches it, and through it this view and the cache,
     * weakly.
     */
    private final AsyncIconBinder iconBinder = new AsyncIconBinder(
        new AsyncIconBinder.Renderer() {
            @Override
            public Drawable peek(@NonNull LauncherAppEntry entry, int sizePx) {
                return iconCache.peek(entry, sizePx);
            }

            @Override
            public Drawable render(@NonNull LauncherAppEntry entry, int sizePx) {
                return iconCache.icon(entry, sizePx);
            }
        },
        AsyncIconBinder.sharedWorker(),
        AsyncIconBinder.mainThreadExecutor(),
        this::iconTileColor);
    /** Visible alpha bounds per drawable; avoids rescanning custom/icon-pack artwork on every drag event. */
    private final Map<Drawable, RectF> drawableVisibleBoundsCache = new WeakHashMap<>();
    private final Map<Drawable, FocusOutlineRenderer.Visual> focusOutlineVisualCache = new WeakHashMap<>();
    private final Map<View, ValueAnimator> terminalFocusOutlineAnimators = new WeakHashMap<>();
    private final Map<View, Boolean> terminalFocusOutlineDirections = new WeakHashMap<>();
    private final Map<View, FocusOutlineRenderer.OutlineDrawable> terminalFocusOutlineDrawables = new WeakHashMap<>();
    private int searchTolerance = 70;
    private float iconScale = 1.0f;
    private int appBarOpacity = 80;
    /** Whether the wallpaper blurs here (the host's call); the menus' radius is the Sheets'. */
    private boolean wallpaperBlurs = false;
    /** The host's radius, used only without a store to read the Sheets element from. */
    private int hostBlurRadiusDp = 10;
    private int inheritedTintColor = 0;
    private boolean notificationBadgesEnabled = false;
    /** Whether a swipe up on a badged icon opens its quick reply; off, the icon swipes like any other. */
    private boolean quickReplySwipeEnabled = true;
    @NonNull private NotificationBadgeStyle notificationBadgeLook = NotificationBadgeStyle.DOT;
    private boolean notificationDotsEverywhere;
    @Nullable private Runnable notificationDotsObserver;
    private final Set<View> notificationDotViews = new HashSet<>();
    private boolean rowHapticsEnabled = true;
    @NonNull private Set<String> notificationBadgePackages = Collections.emptySet();
    @Nullable private LauncherNotificationBadgeStore.Listener notificationBadgeListener;
    /** The band the dock gave the row lying down ({@link #restHeightPx}). */
    private int dockRowHeightHintPx = 0;
    /**
     * The icon one slot draws lying down, as the dock resolved it: final, its slot fit and bead
     * fit already applied (DockLayout#slotIconPx); 0 until it has said.
     */
    private int dockIconSizePx = 0;
    /** The rail's icon and the length of one of its slots, as the dock resolved them; 0 until then. */
    private int dockRailIconPx = 0;
    private int dockRailSlotLengthPx = 0;
    private List<String> defaultButtonStrings = new ArrayList<>();
    private final Map<String, WeakReference<View>> launchTargetViews = new HashMap<>();
    private final Map<String, WeakReference<View>> launchTargetViewsByPackage = new HashMap<>();
    private final Map<View, ValueAnimator> launchTouchAnimators = new WeakHashMap<>();
    private final Map<String, LauncherAppEntry> resolvedRefCache = new HashMap<>();
    /**
     * What {@link #resolvePinnedApp} last answered per pinned item, so a dock rebuild does not
     * load each override or pinned-pack drawable from its pack again. Keyed on the item, its
     * override, the packs in force with their versions and the day (calendar icons); cleared with
     * the rendered caches whenever artwork is invalidated.
     */
    private final PinnedArtworkMemo<Drawable, LauncherIconResolver.ResolvedIcon> pinnedArtworkMemo =
        new PinnedArtworkMemo<>(64);
    private final Map<String, List<ShortcutInfo>> shortcutCache = new HashMap<>();
    private final Paint swipePreviewBadgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swipePreviewBadgeStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swipePreviewFolderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swipePreviewFolderStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect swipePreviewIconBounds = new Rect();
    private final int[] azDragRowLocation = new int[2];
    private final int[] azDragViewLocation = new int[2];
    private final RectF azDragIconBoundsScratch = new RectF();
    private final RectF azDragOutlineBoundsScratch = new RectF();

    private LauncherAppDataProvider appDataProvider;
    private LauncherConfigRepository configRepository;
    private LauncherIconResolver iconResolver;
    private IconPackRepository iconPackRepository;
    private List<PinnedItem> pinnedItems = new ArrayList<>();
    private boolean mostUsedPageEnabled = false;
    @Nullable private List<LauncherAppEntry> mostUsedEntriesCache;
    private List<SuggestionBarButton> injectedSuggestionButtons;

    private PopupWindow folderPopupWindow;
    /** The drag of the folder popup opened from Terl's App deck; null for any other popup. */
    @Nullable private DockFolderPopupDrag folderPopupDrag;
    /** Where the finger was when a folder popup's app was picked up. */
    private float folderPickupRawX;
    private float folderPickupRawY;
    private final LauncherFolderPopupController sharedFolderPopup =
        new LauncherFolderPopupController();
    @Nullable private View activePinnedDragSourceView;
    @Nullable private PinnedDragState activePinnedDragState;
    @Nullable private FolderEntryDragState activeFolderEntryDragState;
    /** Identifies a folder-member drag in windows the drag's local state does not reach. */
    static final String FOLDER_ENTRY_CLIP_LABEL = "folder-entry";
    /** The half of the wall whose dock glass the menus wear; the Terminal until the host says. */
    @NonNull private java.util.function.Supplier<Integer> lookPageSupplier = () -> com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.terminalPageId();

    public void setLookPageSupplier(@NonNull java.util.function.Supplier<Integer> supplier) {
        lookPageSupplier = supplier;
    }

    /**
     * The launcher's look-and-feel, read live by the popup module. Menus and folders are sheets:
     * they wear Global's glass with the sheets' opacity floor (ADR 0031); whether
     * blur can run at all (the wallpaper blurs here) stays the host's call ({@link #setBlurConfig}).
     */
    private final AnchoredMenuTheme menuTheme = new AnchoredMenuTheme() {
        @Override public int textColor() { return resolveLauncherTextColor(); }
        @Override public int selectedTextColor() { return resolveLauncherSelectedTextColor(); }
        @Override public int opacityPercent() {
            com.termux.app.chrome.SheetLook.Look sheets = sheetsGlass();
            return sheets == null ? appBarOpacity : sheets.opacityPercent;
        }
        // Blur runs where the wallpaper blurs and Global's Frost stop is above 0 (ADR 0031).
        @Override public boolean blurEnabled() {
            return com.termux.app.chrome.ChromePolicy.dockBlurEnabled(blurRadiusDp());
        }
        @Override public int blurRadiusDp() {
            if (!wallpaperBlurs) return 0;
            com.termux.app.chrome.SheetLook.Look sheets = sheetsGlass();
            return sheets == null ? hostBlurRadiusDp : sheets.blurDp;
        }
        @Override public int grainPercent() {
            com.termux.app.chrome.SheetLook.Look sheets = sheetsGlass();
            return sheets == null ? 0 : sheets.grainPercent;
        }
        // Under Terl the plate's corners are Terl's.
        @Override public float cornerRadiusPx() {
            com.termux.app.chrome.SheetLook.Look sheets = sheetsGlass();
            return sheets == null || sheets.cornersDp == null ? -1f : dp(sheets.cornersDp);
        }
        // Under Terl the menu's plate also carries Terl's Tint colour at its amount.
        @Override public int plateTint(int tintBase) {
            com.termux.app.chrome.SheetLook.Look sheets = sheetsGlass();
            if (sheets == null || sheets.cornersDp == null) return tintBase;
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(getContext(), false);
            return sheets.tinted(getContext(), com.termux.app.chrome.GlassLook.of(preferences), tintBase,
                com.google.android.material.color.MaterialColors.getColor(getContext(),
                    androidx.appcompat.R.attr.colorPrimary, tintBase));
        }
    };

    /** Global's glass at the sheets' opacity floor, which the menus wear; null without a store. */
    @androidx.annotation.Nullable
    private com.termux.app.chrome.SheetLook.Look sheetsGlass() {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(getContext(), false);
        return preferences == null ? null : com.termux.app.chrome.SheetLook.sheets(preferences);
    }
    private final MenuRowFactory menuRows = new MenuRowFactory(getContext(), menuTheme);

    /** The dock's menu look, lent to the popup a folder on Home opens so the two match. */
    @NonNull public AnchoredMenuTheme menuTheme() { return menuTheme; }
    /** The app/folder context menu, and the shortcuts menu that opens beside it. */
    private final AnchoredMenu appContextMenu = new AnchoredMenu(this, menuTheme);
    private final AnchoredMenu shortcutsMenu = new AnchoredMenu(this, menuTheme);
    /** The drawer's categories picker, which Move to category opens; null while no drawer is bound. */
    @Nullable private com.termux.app.launcher.drawer.AppDrawerCategoryChoiceListener categoryChoiceHandler;

    public void setCategoryChoiceHandler(
            @Nullable com.termux.app.launcher.drawer.AppDrawerCategoryChoiceListener handler) {
        categoryChoiceHandler = handler;
    }

    private final AnchoredMenu categoryPickerMenu = new AnchoredMenu(this, menuTheme);
    /**
     * Surface used to build the two popups whose windows are owned elsewhere: the folder grid (the
     * shared folder controller runs its own spring and dim) and the notification stack (focusable
     * from creation, with its own dim and IME handoff).
     */
    private final AnchoredMenu detachedMenuSurface = new AnchoredMenu(this, menuTheme);
    /** How the dock's badge dots read the launcher's live badge state and materials. */
    private final NotificationBadgeFrame.Style notificationBadgeStyle =
        new NotificationBadgeFrame.Style() {
            @Override public boolean badgesEnabled() { return notificationBadgesEnabled; }
            @NonNull @Override public Set<String> activeBadgePackages() {
                return notificationBadgePackages;
            }
            @Override public int badgeFillColor() { return resolveNotificationBadgeColor(); }
            @Override public int badgeStrokeColor() { return resolveNotificationBadgeStrokeColor(); }
            @Override public int iconSizePx() { return SuggestionBarView.this.iconSizePx(); }
            @Override public float density() { return screenDensity(); }
            @NonNull @Override public NotificationBadgeStyle badgeStyle() {
                return notificationBadgeLook;
            }
            @Override public int badgeCount(@NonNull Set<String> packages) {
                return LauncherNotificationBadgeStore.countFor(packages);
            }
        };
    /**
     * Card building, swipe-to-dismiss and the inline reply composer for the mirrored notification
     * stack. The window it lives in stays here (see {@link #showNotificationPopup}); the surface only
     * builds content and reports back through its listener.
     */
    private final NotificationCardSurface.Host notificationCardHost =
        new NotificationCardSurface.Host() {
            @NonNull @Override public Context context() { return getContext(); }
            @Override public int dp(int value) { return SuggestionBarView.this.dp(value); }
            @Override public float density() { return screenDensity(); }
            @Override public int textColor() { return resolveLauncherTextColor(); }
            @Override public int subtleTextColor() { return resolveLauncherSubtleTextColor(); }
            @Override public int panelColor() { return resolveLauncherPanelColor(); }
            @Override public int outlineColor() { return resolveLauncherOutlineColor(); }
            @Override public int highlightAccentColor() {
                return MaterialColors.getColor(SuggestionBarView.this,
                    androidx.appcompat.R.attr.colorPrimary, resolveLauncherOutlineColor());
            }
            @Override public int sendButtonTextColor() {
                return MaterialColors.getColor(SuggestionBarView.this,
                    com.google.android.material.R.attr.colorOnPrimaryContainer,
                    resolveLauncherTextColor());
            }
            @Override public int sendButtonBackgroundColor() {
                return MaterialColors.getColor(SuggestionBarView.this,
                    com.google.android.material.R.attr.colorPrimaryContainer,
                    resolveLauncherPanelColor());
            }
            @Override public void post(@NonNull Runnable action) {
                SuggestionBarView.this.post(action);
            }
            @Override public void postDelayed(@NonNull Runnable action, long delayMs) {
                SuggestionBarView.this.postDelayed(action, delayMs);
            }
            @Override public void cancelNotification(@NonNull String key) {
                LauncherCtlNotificationListener.dismissNotification(key);
            }
            @Override public boolean hasActiveNotifications(@NonNull String packageName) {
                return !LauncherNotificationBadgeStore
                    .getNotificationsForPackage(packageName).isEmpty();
            }
        };
    private final NotificationCardSurface notificationCards = new NotificationCardSurface(
        notificationCardHost,
        new NotificationCardSurface.Listener() {
            @Override public void onContentIntentSent(@NonNull StatusBarNotification sbn,
                                                      boolean sent) {
            }
            @Override public void onActionInvoked(@NonNull StatusBarNotification sbn,
                                                 @NonNull Notification.Action action, boolean sent) {
            }
            @Override public void onCardDismissed(@NonNull StatusBarNotification sbn) {
            }
            @Override public void onReplyComposerOpened(@NonNull EditText editor) {
                notificationReplyEditor = editor;
                enableNotificationReplyInput(editor);
            }
            @Override public void onReplyImeRequested(@NonNull EditText editor) {
                enableNotificationReplyInput(editor);
            }
            @Override public void onReplySent(@NonNull StatusBarNotification sbn,
                                              @NonNull CharSequence text) {
            }
            @Override public void onPopupDismissRequested() {
                dismissNotificationPopup();
            }
        });
    /**
     * The list inside the held-icon card (Terl): the same cards, with the time. A Reply types in the
     * card itself (#458, Terl decisions 2026-11-28): the card's window takes the keyboard and stands
     * above it; the card goes away on a tap, and once the reply is sent.
     */
    private final NotificationCardSurface inlineNotificationCards = new NotificationCardSurface(
        notificationCardHost,
        new NotificationCardSurface.Listener() {
            @Override public void onContentIntentSent(@NonNull StatusBarNotification sbn, boolean sent) { }
            @Override public void onActionInvoked(@NonNull StatusBarNotification sbn,
                                                 @NonNull Notification.Action action, boolean sent) { }
            @Override public void onCardDismissed(@NonNull StatusBarNotification sbn) { }
            @Override public void onReplyComposerOpened(@NonNull EditText editor) {
                enableHeldCardReplyInput(editor);
            }
            @Override public void onReplyImeRequested(@NonNull EditText editor) {
                enableHeldCardReplyInput(editor);
            }
            @Override public void onReplySent(@NonNull StatusBarNotification sbn,
                                              @NonNull CharSequence text) { }
            @Override public void onPopupDismissRequested() {
                dismissAppContextPopup();
            }
        });
    private final MenuHighlightTracker menuHighlight =
        new MenuHighlightTracker(this, menuRows, appContextMenu, shortcutsMenu);
    private PopupWindow notificationPopupWindow;
    @Nullable private PopupWindow notificationInteractionPopup;
    @Nullable private FolderRenameHost folderRenameHost;
    @Nullable private NotificationPopupInteractionListener notificationPopupInteractionListener;
    @Nullable private String notificationPopupPackage;
    @NonNull private Set<String> notificationPopupKeys = Collections.emptySet();
    /** The reply field currently on screen, so an incoming notification cannot discard a draft. */
    @Nullable private EditText notificationReplyEditor;
    @Nullable private Dialog iconPickerDialog;

    private String lastInput = "";
    private TerminalView lastTerminalView;

    private Character activeAzLetter;
    private int activeAzSelection = 0;
    private int activeAzPageIndex = 0;
    private List<LauncherAppEntry> activeAzCandidates = new ArrayList<>();
    private int pinnedPageIndex = 0;
    private int pinnedItemsPerPage = 1;
    private float swipeDownX = 0f;
    private float swipeDownY = 0f;
    /**
     * The gesture's down point in screen coordinates. The drawer runs on raw values rather than the
     * local ones the page swipe uses because the row's own parent is translated while the plane is
     * dragging: local Y would then be measured against a moving origin.
     */
    private float swipeDownRawX = 0f;
    private float swipeDownRawY = 0f;
    private final AppDrawerGestureArbiter gestureArbiter = new AppDrawerGestureArbiter();
    /**
     * Which way the drawer is pulled off this row, from the edge it stands on. Null until a host
     * says — the row then keeps the orientation rule it has always had, which is what leaves every
     * caller that is not the launcher on the shipped behaviour.
     */
    @Nullable private AppDrawerGestureArbiter.Pull drawerPull;
    /** The edge the pinned apps stand on; the quick reply and the drawer pull both turn with it. */
    @NonNull private com.termux.app.place.PlaceLayout.Edge appsEdge =
        com.termux.app.place.PlaceLayout.Edge.BOTTOM;
    /** Press target to the package whose badge makes it a quick-reply target, for the DOWN probe. */
    @NonNull private final Map<View, String> notificationSwipeTargets = new WeakHashMap<>();
    private final int[] badgedIconLocation = new int[2];
    /** Set once a badged icon's quick reply has given its stream up to the drawer. */
    private boolean quickReplyHandedOff;
    /** Whoever draws this row's page ticks; told them on every publish. */
    @Nullable private PageTicksListener pageTicksListener;
    /**
     * How many most-used apps the column on screen holds after its last pin: what the last
     * committed render put there, so the rail's ticks follow the column as drawn rather than a
     * fresh resolve of the list, which a catalogue in flight can answer empty for.
     */
    private int railMostUsedSlots;
    /**
     * The latched owner of the current stream, mirrored from {@link #gestureArbiter} at the two
     * points it is consulted. Replaces the {@code horizontalIntent} boolean the move handler used to
     * recompute from scratch on every event — recomputation is what let one drag hand ownership
     * back and forth, and fire both the page swipe and the drawer.
     */
    private int gestureClaim = GESTURE_CLAIM_PENDING;
    @Nullable private AppDrawerGestureListener appDrawerGestureListener;
    /** Last progress handed down by {@code AppDrawerController}; 0 means no transition on screen. */
    private float drawerTransitionProgress = 0f;
    private float swipePagePosition = 0f;
    private boolean swipePageDragging = false;
    private float swipeVisualOffsetPx = 0f;
    /** One-way latch for {@link #standChildrenDownForPageSwipe}, cleared at each {@code DOWN}. */
    private boolean pageSwipeChildrenStoodDown;
    private float swipeDragProgress = 0f;
    private int swipePreviewDirection = 0;
    private int swipePreviewPageIndex = -1;
    @NonNull private List<LauncherAppEntry> swipePreviewEntries = Collections.emptyList();
    @NonNull private List<PinnedItem> swipePreviewPinnedItems = Collections.emptyList();
    /** Each column the last pinned render drew, as its index in the stored pin list. */
    @Nullable private int[] drawnPinnedIndices;
    @NonNull private List<List<LauncherAppEntry>> swipePreviewFolderEntries = Collections.emptyList();
    /**
     * The two swipe-preview animations are kept apart on purpose. The settle commits a page; the
     * rebound explicitly does not. They shared one field once, so any path that reassigned it
     * while a settle was running defeated that settle's end-guard — the row played the whole
     * slide and landed back on the page it came from.
     */
    @Nullable private ValueAnimator swipePreviewSettleAnimator;
    @Nullable private ValueAnimator swipePreviewReboundAnimator;
    private VelocityTracker swipeVelocityTracker;
    private boolean pageSwitchAnimating = false;
    private int lastSurfaceRenderSignature = 0;
    private boolean pendingPinnedMutationFeedback = false;
    private boolean suppressContextLongPressForSwipe = false;
    private int folderDragHoverIndex = -1;
    @Nullable private LongPressPickupState activeLongPressPickupState;
    @Nullable private AppMenuContext activeAppMenuContext;
    @Nullable private List<ShortcutInfo> activeAppMenuShortcuts;
    /** Rows being composed for the menu currently under construction, before it is shown. */
    private final List<MenuRow> pendingMenuRows = new ArrayList<>();
    @Nullable private TextView shortcutsMainRowView;
    private final Runnable azResetRunnable = this::clearAzPreviewWithFade;
    private static final long AZ_LAUNCH_CLEAR_DELAY_MS = 1000L;
    private final Runnable azPostLaunchClearRunnable = this::clearAzPreview;
    private final Map<Integer, LauncherAppEntry> azRenderedSlotEntries = new HashMap<>();
    private final Map<String, WeakReference<View>> azRenderedEntryTargets = new HashMap<>();
    private int azRenderedSlotCount = 0;
    private boolean azPreviewRendered = false;
    @Nullable private Character azCachedRankLetter;
    @NonNull private List<LauncherAppEntry> azCachedRankedCandidates = new ArrayList<>();
    @Nullable private Character azLastRenderLetter;
    private int azLastRenderPageIndex = -1;
    private int azLastRenderSlots = -1;
    private int azLastRenderSignature = 0;
    private int lastAzResolvedSlot = -1;
    @Nullable private LauncherUsageStatsStore usageStatsStore;
    @Nullable private Runnable appCatalogChangedListener;
    @Nullable private Runnable drawerConfigChangedListener;
    /** Tells the drawer the hidden set moved, which the catalogue listener does not carry. */
    @Nullable private Runnable hiddenAppsChangedListener;
    /** A config change that landed while the folder popup was up; replayed when it closes. */
    private boolean pendingDrawerConfigRefresh;
    /** A catalogue swap that landed while the host was hidden; rows re-render on return. */
    private boolean pendingCatalogRefreshRender;
    /**
     * The icon pack changed somewhere this row cannot see — the settings screen. Drop what is
     * held and repaint; the rendered caches live here, not in the provider.
     */
    private final LauncherAppDataProvider.IconArtworkListener iconArtworkListener = () -> {
        invalidateIconArtwork();
        scheduleCatalogRefreshRender();
    };
    private final LauncherConfigRepository.Listener configListener = snapshot -> post(() -> {
        pinnedItems = new ArrayList<>(snapshot.dockItems);
        invalidateRenderedIconCaches();
        reloadWithInput("", lastTerminalView);
        if (appCatalogChangedListener != null) appCatalogChangedListener.run();
        // Recomposing the drawer dismisses its popups, so a change made from inside the folder
        // popup (a rename, a removal) must not tear the popup down under the finger.
        if (sharedFolderPopup.isShowing()) pendingDrawerConfigRefresh = true;
        else notifyDrawerConfigChanged();
    });
    @Nullable private OverflowInteractionListener overflowInteractionListener;
    /** Told when the pin editor opens and closes; the tour's, and null everywhere else. */
    @Nullable private PinnedAppsEditor.Listener pinEditorListener;
    private final ExecutorService searchExecutor = newIdleFriendlyExecutor();
    private int searchGeneration = 0;
    private boolean hostVisible = true;
    private boolean rowInteractionActive = false;
    @Nullable private String azFocusedEntryKey;
    @Nullable private View azFocusedView;
    @Nullable private AzFocusSink azFocusSink;
    private long lastAzFocusBounceUptimeMs = 0L;
    private long azFocusLastSeenUptimeMs = 0L;
    private static final long AZ_FOCUS_BOUNCE_COOLDOWN_MS = 320L;
    private static final long AZ_FOCUS_LOSS_GRACE_MS = 180L;

    /** Who writes the A-Z focus onto the focused launch view; the row decides which one. */
    public interface AzFocusSink {
        /** {@code target} is focused now; {@code bounce} asks for the dip on arrival. */
        void focus(@NonNull View target, boolean bounce);
        /** The focus is gone; the view it was on is put back. */
        void clear();
    }

    /** The A-Z gesture's owner; with none the row writes nothing onto a launch view. */
    public void setAzFocusSink(@Nullable AzFocusSink sink) {
        azFocusSink = sink;
    }

    public static final int AZ_EDGE_NONE = 0;
    public static final int AZ_EDGE_LEFT = -1;
    public static final int AZ_EDGE_RIGHT = 1;

    public static final class AzDragFocusResult {
        @Nullable public final LauncherAppEntry entry;
        @Nullable public final RectF iconBounds;
        @Nullable public final FocusOutlineRenderer.Visual iconOutlineVisual;
        @Nullable public final RectF iconOutlineBounds;
        @Nullable public final View launchView;
        public final int edge;
        public final boolean canPageLeft;
        public final boolean canPageRight;

        AzDragFocusResult(
            @Nullable LauncherAppEntry entry,
            @Nullable RectF iconBounds,
            @Nullable FocusOutlineRenderer.Visual iconOutlineVisual,
            @Nullable RectF iconOutlineBounds,
            @Nullable View launchView,
            int edge,
            boolean canPageLeft,
            boolean canPageRight
        ) {
            this.entry = entry;
            this.iconBounds = iconBounds;
            this.iconOutlineVisual = iconOutlineVisual;
            this.iconOutlineBounds = iconOutlineBounds;
            this.launchView = launchView;
            this.edge = edge;
            this.canPageLeft = canPageLeft;
            this.canPageRight = canPageRight;
        }

        public boolean hasFocusEntry() {
            return entry != null;
        }
    }

    public interface OverflowInteractionListener {
        void onOverflowInteractionChanged(boolean interacting);
        default void onOverflowPagePositionChanged(float pagePosition) {}
    }

    /**
     * The activity-side folder rename flow. The folder popup's title is the rename field's anchor,
     * so the popup has to reach the controller that owns the rename — through this, rather than by
     * casting its own context to the activity.
     */
    public interface FolderRenameHost {
        void beginFolderRename(long revision, @NonNull String folderId, @NonNull String title,
                               @NonNull FolderRenameTitleView titleView);
        void cancelFolderRename();
        /** Whether a touch at this screen point types into a rename in progress (a key). */
        default boolean isFolderRenameTypingTouch(float rawX, float rawY) { return false; }
    }

    public interface NotificationPopupInteractionListener {
        void onNotificationPopupShown();
        void onNotificationPopupDismissed();

        /**
         * A reply typed in the held-icon card is about to show the system keyboard: the launcher
         * takes the system keyboard's hold first ({@code TermuxActivity.onSystemImeRequested}).
         */
        default void onSystemImeRequested() { }
    }

    private interface IconOverrideApplier {
        void apply(@NonNull PinnedIconOverride override);
    }

    public SuggestionBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initFocusSurface();
        inheritedTintColor = resolveLauncherPanelColor();
        menuHighlight.setTintBase(inheritedTintColor & 0x00FFFFFF);
        // Deciding what the shortcuts menu holds is this view's business, not the tracker's.
        menuHighlight.setSubmenuOpener(this::openShortcutsForFocusedRow);
        menuHighlight.setSubmenuDismisser(this::dismissShortcutsPopup);
    }

    @NonNull
    private static ExecutorService newIdleFriendlyExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            0, 1, 15L, TimeUnit.SECONDS, new LinkedBlockingQueue<>()
        );
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    private void initFocusSurface() {
        setClipChildren(false);
        setClipToPadding(false);
        setRowCount(1);
        setUseDefaultMargins(false);
        setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        swipePreviewBadgePaint.setStyle(Paint.Style.FILL);
        swipePreviewBadgeStrokePaint.setStyle(Paint.Style.STROKE);
        swipePreviewFolderPaint.setStyle(Paint.Style.FILL);
        swipePreviewFolderStrokePaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        setClipChildren(false);
        setClipToPadding(false);
        resetTransientVisualState();
        attachNotificationBadgeListener();
        // Renders parked while the window was away, for cells still waiting on them.
        iconBinder.resumeAll();
        if (configRepository != null) {
            configRepository.addListener(configListener);
            // The listener was off while the row was away: catch up on any pin written meanwhile.
            syncPinnedItemsWithStore();
        }
        LauncherAppDataProvider.getInstance(getContext()).addIconArtworkListener(iconArtworkListener);
        // A catalogue swap can land on a detached row; re-render on the way back in, since the
        // views still hold whatever drawables they were last bound with.
        if (pendingCatalogRefreshRender && hostVisible) {
            pendingCatalogRefreshRender = false;
            post(() -> reloadWithInput(lastInput, lastTerminalView));
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            resetTransientVisualState();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        LauncherNotificationBadgeStore.removeListener(notificationBadgeListener);
        notificationBadgeListener = null;
        if (configRepository != null) configRepository.removeListener(configListener);
        LauncherAppDataProvider existing = LauncherAppDataProvider.peekInstance();
        if (existing != null) existing.removeIconArtworkListener(iconArtworkListener);
        // An icon in the air, and the row's page turns under it, end with the window.
        abortDockLift();
        carryLeave();
        // Nothing is rendered, or kept queued, for a window that has gone.
        iconBinder.cancelAll();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (swipePageDragging && Math.abs(swipeVisualOffsetPx) > 0.5f) {
            int currentAlpha = clamp(Math.round(255f * (1f - (0.10f * swipeDragProgress))), 0, 255);
            // Clipped along the paging axis only: the page-swap is contained to the bar's own
            // length so the capsule dock's inset interior is respected (incoming and outgoing pages
            // do not slide over the rounded border). The other axis stays generous, because the
            // badges and the A-Z labels overflow that way and clipChildren is deliberately false
            // for them. On the edge-to-edge default dock the row spans the screen and the clip is a
            // no-op; standing up the two axes simply swap.
            int clipSave = canvas.save();
            if (vertical) {
                canvas.clipRect((float) -getWidth(), 0f,
                    (float) (getWidth() * 2), (float) getHeight());
            } else {
                canvas.clipRect(0f, (float) -getHeight(),
                    (float) getWidth(), (float) (getHeight() * 2));
            }
            canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), currentAlpha);
            canvas.translate(vertical ? 0f : swipeVisualOffsetPx,
                vertical ? swipeVisualOffsetPx : 0f);
            super.dispatchDraw(canvas);
            canvas.restore();
            drawSwipePreviewPage(canvas);
            drawStillTilesUnshifted(canvas);
            canvas.restoreToCount(clipSave);
            return;
        }
        super.dispatchDraw(canvas);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // A render ends in a layout pass, so this is where the ticks learn what the row now holds.
        publishPageTicks();
    }

    /**
     * A row that changed width holds its icons to a different slot ({@link #iconSizePx}), so the
     * built slots take the new size on the next frame; never from inside this pass.
     */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw) scheduleSlotIconResize();
    }

    public void setMaxButtonCount(int maxButtonCount) {
        this.maxButtonCount = maxButtonCount;
    }

    // ------------------------------------------------------------------ the Drawer tile
    //
    // Where the page's layout turns the Drawer tile on (#97), with any Dock design, the row holds
    // a tile among the apps: a tile like theirs that opens the drawer, in one of the row's slots
    // (DrawerTilePolicy), so a page
    // holds one app fewer and the apps keep their own order around it. It is no pin: it has no
    // menu, it cannot be unpinned, and a long press picks it up to be dragged to any column of the
    // row, as the palette tile is; the apps make way around the column it is over. It stands
    // still on every page, while a finger swipes the row's pages.

    /** Who hears the Drawer tile. */
    public interface DrawerTileListener {
        /** A tap: the drawer, as Home's own drawer entry opens it. */
        void onDrawerTileTapped();

        /**
         * A still tile (Drawer, palette, New float terminal) was dragged and let go on a column
         * that is not where it was: the three tiles' columns now, each -1 for a tile the row
         * does not hold (a drop on another tile's column swapped the two).
         */
        void onTileColumnsMoved(int drawerColumn, int paletteColumn, int floatColumn);
    }

    /** Where the Drawer tile stands, or null for a row with none (the toggle off). */
    @Nullable private com.termux.app.dock.DrawerTilePolicy.Place drawerTilePlace;
    @Nullable private DrawerTileListener drawerTileListener;
    /** The Drawer tile's slot as the last render built it, or null when it built none. */
    @Nullable private View drawerTileSlot;
    /**
     * Its column in that render, and the app slots a page of the row had where it held either
     * tile; -1 and 0 with none.
     */
    private int drawerTileColumn = -1;
    private int drawerTileAppSlots;
    /** The palette tile's column in that render; -1 with none. */
    private int paletteTileColumn = -1;
    /** The Float tile's column in that render; -1 with none. */
    private int floatTileColumn = -1;
    /** The page's app slots in that render where it held a tile, by app index; else empty. */
    @NonNull private final List<View> tileRowAppViews = new ArrayList<>();
    /** The page's drawn pins' views by drawn position in that render, tile row or not. */
    @NonNull private final List<View> pageAppViews = new ArrayList<>();
    /** Whether a long press has picked a still tile (Drawer or palette) up and a drag moves it. */
    private boolean drawerTileDragging;
    /**
     * Whether {@link #drawChild} is drawing the still tiles (the Drawer tile, the palette tile)
     * outside a swipe's offset just now.
     */
    private boolean drawingStillTilesUnshifted;

    /** {@link #setDrawerTileAt} for one of the three anchors, or none for null. */
    public void setDrawerTile(@Nullable com.termux.app.dock.DrawerTilePolicy.Position position,
                            @Nullable DrawerTileListener listener) {
        setDrawerTileAt(position == null ? null
            : com.termux.app.dock.DrawerTilePolicy.Place.of(position), listener);
    }

    /**
     * The Drawer tile at {@code place} (an anchor or a column), or none for null; {@code
     * listener} hears its taps and either tile's drops. A change re-lays the row's slots: on a
     * row at rest (no A-Z, no typed line) it renders now, otherwise with the next render.
     */
    public void setDrawerTileAt(@Nullable com.termux.app.dock.DrawerTilePolicy.Place place,
                                @Nullable DrawerTileListener listener) {
        drawerTileListener = listener;
        if (java.util.Objects.equals(drawerTilePlace, place)) return;
        drawerTilePlace = place;
        // A page holds a different number of apps now.
        invalidateMostUsedCache();
        pinnedPageIndex = DockPagingModel.clampPage(pinnedPageIndex, getPinnedPagesCount());
        lastSurfaceRenderSignature = 0;
        if (configRepository != null && activeAzLetter == null
            && TextUtils.isEmpty(lastInput.trim()) && !drawerTileDragging) {
            reload();
            publishPageTicks();
        }
    }

    /** Whether the row lays the Drawer tile out: one stands, and the row is lying down. */
    private boolean drawerTileActive() {
        return drawerTilePlace != null && !vertical;
    }

    // The Command palette tile (editor-redesign wave 6): a still tile in a column of its own,
    // the row's last until it is dragged (PaletteTilePolicy), a tap opening the palette with the
    // keyboard.
    private boolean paletteTileOn;
    /** Its stored column; {@link com.termux.app.dock.PaletteTilePolicy#DEFAULT_COLUMN} the last. */
    private int paletteTileStoredColumn = com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN;
    @Nullable private Runnable paletteTileListener;
    @Nullable private View paletteTileSlot;

    /**
     * The Command palette tile on or off, {@code onTap} what a tap does. A change re-lays the
     * row's slots as {@link #setDrawerTile} does.
     */
    public void setPaletteTile(boolean on, @Nullable Runnable onTap) {
        setPaletteTile(on, com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN, onTap);
    }

    /**
     * {@link #setPaletteTile(boolean, Runnable)} standing in the stored {@code column} (below 0,
     * the row's last).
     */
    public void setPaletteTile(boolean on, int column, @Nullable Runnable onTap) {
        paletteTileListener = onTap;
        int stored = Math.max(com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN, column);
        if (paletteTileOn == on && paletteTileStoredColumn == stored) return;
        paletteTileOn = on;
        paletteTileStoredColumn = stored;
        invalidateMostUsedCache();
        pinnedPageIndex = DockPagingModel.clampPage(pinnedPageIndex, getPinnedPagesCount());
        lastSurfaceRenderSignature = 0;
        if (configRepository != null && activeAzLetter == null
            && TextUtils.isEmpty(lastInput.trim()) && !drawerTileDragging) {
            reload();
            publishPageTicks();
        }
    }

    // The New float terminal tile: a third still tile in a column of its own, the row's last
    // until it is dragged (PaletteTilePolicy); a tap runs the host's float launch.
    private boolean floatTileOn;
    /** Its stored column; {@link com.termux.app.dock.PaletteTilePolicy#DEFAULT_COLUMN} the last. */
    private int floatTileStoredColumn = com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN;
    @Nullable private Runnable floatTileListener;
    @Nullable private View floatTileSlot;
    @Nullable private Drawable floatTileGlyph;

    /** The New float terminal tile on or off, {@code onTap} what a tap does; re-lays the row. */
    public void setFloatTile(boolean on, @Nullable Runnable onTap) {
        setFloatTile(on, com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN, onTap);
    }

    /** {@link #setFloatTile(boolean, Runnable)} standing in the stored {@code column}. */
    public void setFloatTile(boolean on, int column, @Nullable Runnable onTap) {
        floatTileListener = onTap;
        int stored = Math.max(com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN, column);
        if (floatTileOn == on && floatTileStoredColumn == stored) return;
        floatTileOn = on;
        floatTileStoredColumn = stored;
        invalidateMostUsedCache();
        pinnedPageIndex = DockPagingModel.clampPage(pinnedPageIndex, getPinnedPagesCount());
        lastSurfaceRenderSignature = 0;
        if (configRepository != null && activeAzLetter == null
            && TextUtils.isEmpty(lastInput.trim()) && !drawerTileDragging) {
            reload();
            publishPageTicks();
        }
    }

    private boolean floatTileActive() {
        return floatTileOn && !vertical;
    }

    private boolean floatTileShown() {
        return floatTileSlot != null && floatTileSlot.getParent() == this && floatTileOn;
    }

    /** The Float tile's slot: a round shell like the palette tile's, without a drag. */
    @NonNull
    private View createFloatTileButton() {
        FrameLayout shell = new FrameLayout(getContext());
        shell.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        shell.setClipChildren(false);
        shell.setClipToPadding(false);
        ImageButton tile = new ImageButton(getContext());
        int size = iconSizePx();
        tile.setLayoutParams(new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        tile.setMinimumWidth(size);
        tile.setMinimumHeight(size);
        tile.setPadding(0, 0, 0, 0);
        tile.setBackground(createPinnedFolderShellBackground());
        tile.setScaleType(ImageButton.ScaleType.FIT_CENTER);
        Drawable glyph = ContextCompat.getDrawable(getContext(), R.drawable.ic_rl_window_add);
        floatTileGlyph = null;
        if (glyph != null) {
            glyph = DrawableCompat.wrap(glyph.mutate());
            DrawableCompat.setTint(glyph, tileGlyphInk());
            floatTileGlyph = glyph;
            tile.setImageDrawable(new android.graphics.drawable.InsetDrawable(glyph, 0.27f));
        }
        tile.setContentDescription(getContext().getString(R.string.dock_float_terminal_tile));
        tile.setOnClickListener(v -> {
            if (floatTileListener != null) floatTileListener.run();
        });
        tile.setOnTouchListener(new DrawerTileTouch(shell, TILE_FLOAT));
        // A hold on a still tile is the tile's own (it lifts), so the dock's popup leaves it be.
        tile.setLongClickable(true);
        shell.addView(tile);
        slotIcons.add(new SlotIcon(shell, tile, null, null, null, null, null));
        return shell;
    }

    /** Whether the row lays the palette tile out: it is on, and the row is lying down. */
    private boolean paletteTileActive() {
        return paletteTileOn && !vertical;
    }

    /** Whether the row on screen holds the palette tile. */
    private boolean paletteTileShown() {
        return paletteTileSlot != null && paletteTileSlot.getParent() == this && paletteTileOn;
    }

    /** The palette tile's slot: a round shell like the Drawer tile's, holding the prompt glyph. */
    @NonNull
    private View createPaletteTileButton() {
        FrameLayout shell = new FrameLayout(getContext());
        shell.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        shell.setClipChildren(false);
        shell.setClipToPadding(false);
        ImageButton tile = new ImageButton(getContext());
        int size = iconSizePx();
        tile.setLayoutParams(new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        tile.setMinimumWidth(size);
        tile.setMinimumHeight(size);
        tile.setPadding(0, 0, 0, 0);
        tile.setBackground(createPinnedFolderShellBackground());
        tile.setScaleType(ImageButton.ScaleType.FIT_CENTER);
        Drawable glyph = ContextCompat.getDrawable(getContext(), R.drawable.ic_rl_terminal);
        paletteTileGlyph = null;
        if (glyph != null) {
            glyph = DrawableCompat.wrap(glyph.mutate());
            DrawableCompat.setTint(glyph, tileGlyphInk());
            paletteTileGlyph = glyph;
            tile.setImageDrawable(new android.graphics.drawable.InsetDrawable(glyph, 0.27f));
        }
        tile.setContentDescription(getContext().getString(R.string.dock_command_palette_tile));
        tile.setOnClickListener(v -> {
            if (paletteTileListener != null) paletteTileListener.run();
        });
        tile.setOnTouchListener(new DrawerTileTouch(shell, TILE_PALETTE));
        tile.setLongClickable(true);
        shell.addView(tile);
        slotIcons.add(new SlotIcon(shell, tile, null, null, null, null, null));
        return shell;
    }

    /** The Drawer tile's and the palette tile's glyphs as last built, retinted in place. */
    @Nullable private Drawable drawerTileGlyph;
    @Nullable private Drawable paletteTileGlyph;
    /** The dock's face measured under the row, transparent before a sample; and its tier. */
    private int tileFace = android.graphics.Color.TRANSPARENT;
    private double tileInkTarget = com.termux.app.chrome.OnGlass.TARGET_LARGE_TEXT;

    /**
     * The face the dock's own glass and the wallpaper make under the row, as the chrome measured
     * it: the Drawer tile's and the palette tile's glyphs take their ink on it
     * ({@link com.termux.app.chrome.WallpaperInk#tileInk}), so a dark theme over a light wallpaper
     * does not leave a pale glyph on a pale shell. Retints only when the ink moved.
     */
    public void setTileFace(int face, double target) {
        if (tileFace == face && tileInkTarget == target) return;
        tileFace = face;
        tileInkTarget = target;
        // A crossing is drifting the glyphs between two inks; the landing's face comes after it.
        if (tileInkBlending) return;
        tintTileGlyphs(tileGlyphInk());
    }

    private void tintTileGlyphs(int ink) {
        tintTileGlyph(drawerTileGlyph, ink);
        tintTileGlyph(paletteTileGlyph, ink);
        tintTileGlyph(floatTileGlyph, ink);
    }

    private static void tintTileGlyph(@Nullable Drawable glyph, int ink) {
        if (glyph == null) return;
        DrawableCompat.setTint(glyph, ink);
        glyph.invalidateSelf();
    }

    /** The tiles' glyph ink: the theme's, held legible on the shell over the dock's face. */
    private int tileGlyphInk() {
        return tileGlyphInkOn(tileFace, tileInkTarget);
    }

    private int tileGlyphInkOn(int face, double target) {
        return com.termux.app.chrome.WallpaperInk.tileInk(face,
            com.termux.app.chrome.ChromeShade.fill(PINNED_FOLDER_FILL_COLOR),
            getLauncherTextColor(), target);
    }

    private boolean tileInkBlending;
    private int tileInkFrom;
    private int tileInkTo;

    /**
     * A look-only crossing begins: the glyphs' ink at each end is chosen on the face rest kept for
     * that page ({@link #tileGlyphInkOn}) and {@link #setTileInkBlend} drifts between the two, so
     * the glyphs never flip. Nothing is measured.
     */
    public void beginTileInkBlend(int faceFrom, int faceTo, double target) {
        tileInkFrom = tileGlyphInkOn(faceFrom, target);
        tileInkTo = tileGlyphInkOn(faceTo, target);
        tileInkBlending = true;
    }

    /** The glyphs' ink {@code share} of the way from the leaving page's to the arriving page's. */
    public void setTileInkBlend(float share) {
        if (!tileInkBlending) return;
        tintTileGlyphs(com.termux.app.glass.LegibilityBlend.color(tileInkFrom, tileInkTo, share));
    }

    /** The blend is over; the landing's face inks the glyphs for the page it lands on. */
    public void endTileInkBlend() {
        tileInkBlending = false;
    }

    /**
     * The still tiles' columns, {@code {drawer, palette, float}}, on a pinned page of {@code apps}
     * apps lying down, -1 for a tile the row lays none: each where it is kept (the Drawer tile
     * per layout, the palette and Float tiles globally), never one column for two.
     */
    @NonNull
    private int[] tileColumns(int apps) {
        boolean drawer = drawerTileActive();
        boolean palette = paletteTileActive();
        boolean floatTile = floatTileActive();
        int columns = com.termux.app.dock.PaletteTilePolicy.columnCount(apps, drawer, palette,
            floatTile);
        return com.termux.app.dock.PaletteTilePolicy.tileColumns(
            drawer ? drawerTilePlace.columnIn(apps, columns) : -1,
            palette, paletteTileStoredColumn, floatTile, floatTileStoredColumn, columns);
    }

    /** How many apps a page of the row lying down holds: its slots, less the Drawer tile's. */
    private int pinnedRowAppSlots() {
        int slots = Math.max(1, maxButtonCount);
        return com.termux.app.dock.PaletteTilePolicy.appSlots(slots, drawerTileActive(),
            paletteTileActive(), floatTileActive());
    }

    /**
     * The Drawer tile's icon centre along the row as laid out, where it stands while a swipe
     * carries the pages, or NaN where the row holds none: Lens beads keep its bead there.
     */
    public float drawerTileCenterX() {
        return drawerTileShown() ? tileCenterX(drawerTileSlot) : Float.NaN;
    }

    /**
     * The palette tile's icon centre along the row as laid out, where it stands while a swipe
     * carries the pages, or NaN where the row holds none: Lens beads keep its bead there.
     */
    public float paletteTileCenterX() {
        return paletteTileShown() ? tileCenterX(paletteTileSlot) : Float.NaN;
    }

    /**
     * The icon centres of the row's still tiles, the ones no page holds (the Drawer tile and the
     * palette tile, {@link com.termux.app.dock.PaletteTilePolicy#stillColumns}), as laid out,
     * into {@code out}; how many. A swipe or a page switch draws them where they stand, and Lens
     * beads keep a bead under each. 0 on a rail and where the row holds neither.
     */
    public int stillTileCentersX(@NonNull float[] out) {
        if (vertical) return 0;
        int count = 0;
        float drawer = drawerTileCenterX();
        if (!Float.isNaN(drawer) && count < out.length) out[count++] = drawer;
        float palette = paletteTileCenterX();
        if (!Float.isNaN(palette) && count < out.length) out[count++] = palette;
        float floatTile = floatTileShown() ? tileCenterX(floatTileSlot) : Float.NaN;
        if (!Float.isNaN(floatTile) && count < out.length) out[count++] = floatTile;
        return count;
    }

    /** A tile's icon centre along the row as laid out, or NaN where it is not on screen. */
    private float tileCenterX(@Nullable View shell) {
        if (shell == null || shell.getVisibility() != VISIBLE
            || !(shell instanceof ViewGroup) || ((ViewGroup) shell).getChildCount() == 0)
            return Float.NaN;
        View box = ((ViewGroup) shell).getChildAt(0);
        return shell.getLeft() + box.getLeft() + box.getWidth() * 0.5f;
    }

    /** Whether {@code child} is one of the row's still tiles on screen: no page's, so held still. */
    private boolean isStillTile(@NonNull View child) {
        return (child == drawerTileSlot && drawerTileShown())
            || (child == paletteTileSlot && paletteTileShown())
            || (child == floatTileSlot && floatTileShown());
    }

    /** Whether the row on screen holds the Drawer tile (a pinned page lying down). */
    private boolean drawerTileShown() {
        return drawerTileColumn >= 0 && drawerTileSlot != null && drawerTileSlot.getParent() == this
            && drawerTilePlace != null;
    }

    /** The shown Drawer tile's column, -1 where the row on screen holds none. */
    private int shownDrawerColumn() {
        return drawerTileShown() ? drawerTileColumn : -1;
    }

    /** The shown palette tile's column, -1 where the row on screen holds none. */
    private int shownPaletteColumn() {
        return paletteTileShown() ? paletteTileColumn : -1;
    }

    /** The shown Float tile's column, -1 where the row on screen holds none. */
    private int shownFloatColumn() {
        return floatTileShown() ? floatTileColumn : -1;
    }

    /**
     * The column app {@code app} of a pinned page of {@code appSlots} apps stands in, and how many
     * columns the page has, around the still tiles where the row shows them.
     */
    private int pinnedColumnOf(int app, int appSlots) {
        int drawer = shownDrawerColumn();
        int palette = shownPaletteColumn();
        int floatTile = shownFloatColumn();
        if (drawer < 0 && palette < 0 && floatTile < 0) return app;
        return com.termux.app.dock.PaletteTilePolicy.slotOf(app, drawer, palette, floatTile,
            appSlots);
    }

    private int pinnedColumnCount(int appSlots) {
        return com.termux.app.dock.PaletteTilePolicy.columnCount(appSlots, drawerTileShown(),
            paletteTileShown(), floatTileShown());
    }

    /** The Drawer tile's slot: a round shell like a folder's, holding the drawer's glyph. */
    @NonNull
    private View createDrawerTileButton() {
        FrameLayout shell = new FrameLayout(getContext());
        shell.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        shell.setClipChildren(false);
        shell.setClipToPadding(false);
        ImageButton tile = new ImageButton(getContext());
        int size = iconSizePx();
        tile.setLayoutParams(new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        tile.setMinimumWidth(size);
        tile.setMinimumHeight(size);
        tile.setPadding(0, 0, 0, 0);
        tile.setBackground(createPinnedFolderShellBackground());
        tile.setScaleType(ImageButton.ScaleType.FIT_CENTER);
        Drawable glyph = ContextCompat.getDrawable(getContext(), R.drawable.ic_rl_apps);
        drawerTileGlyph = null;
        if (glyph != null) {
            glyph = DrawableCompat.wrap(glyph.mutate());
            DrawableCompat.setTint(glyph, tileGlyphInk());
            drawerTileGlyph = glyph;
            // A share of the box rather than pixels, so a new icon size keeps the glyph's air.
            tile.setImageDrawable(new android.graphics.drawable.InsetDrawable(glyph, 0.27f));
        }
        tile.setContentDescription(getContext().getString(R.string.dock_drawer_tile));
        tile.setOnClickListener(v -> {
            if (drawerTileListener != null) drawerTileListener.onDrawerTileTapped();
        });
        tile.setOnTouchListener(new DrawerTileTouch(shell, TILE_DRAWER));
        tile.setLongClickable(true);
        shell.addView(tile);
        slotIcons.add(new SlotIcon(shell, tile, null, null, null, null, null));
        return shell;
    }
    /**
     * A still tile's touch (the Drawer tile's, the palette tile's): a tap is the button's own
     * click; a long press without travel picks the tile up, and from then the drag is the tile's
     * (the row reads the gesture as a child's) until it lets go, on the column nearest its centre
     * ({@link com.termux.app.dock.DrawerTilePolicy#dropColumn}). While it is carried the page's
     * apps make way around that column, re-laid only when the column changes
     * ({@link #reflowAroundCarriedTile}); a drop on the other tile's column swaps the two.
     */
    private final class DrawerTileTouch implements View.OnTouchListener {
        @NonNull private final View shell;
        /** Which tile this is: {@link #TILE_DRAWER}, {@link #TILE_PALETTE} or {@link #TILE_FLOAT}. */
        private final int kind;
        private float downRawX;
        private float downRawY;
        private boolean pickedUp;
        /** The column the tile is over while carried; its own at pick-up. */
        private int target = -1;
        @Nullable private View pressed;
        private final Runnable pickUp = this::pickUp;

        DrawerTileTouch(@NonNull View shell, int kind) {
            this.shell = shell;
            this.kind = kind;
        }

        private int ownColumn() {
            return shownTileColumn(kind);
        }

        private void pickUp() {
            if (pressed == null || drawerTileListener == null || ownColumn() < 0) return;
            pickedUp = true;
            drawerTileDragging = true;
            target = ownColumn();
            pressed.setPressed(false);
            pressed.cancelLongPress();
            ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
            Haptics.tick(SuggestionBarView.this, android.view.HapticFeedbackConstants.LONG_PRESS);
            shell.animate().cancel();
            // Over the apps it passes, which make way under it.
            shell.setTranslationZ(dp(4));
            shell.animate().scaleX(1.12f).scaleY(1.12f).setDuration(120L)
                .setInterpolator(new DecelerateInterpolator()).start();
        }

        /** The column the tile's centre is over now. */
        private int columnUnder() {
            float centre = shell.getLeft() + shell.getWidth() / 2f + shell.getTranslationX();
            float fraction = getWidth() <= 0 ? 0.5f : centre / getWidth();
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) fraction = 1f - fraction;
            return com.termux.app.dock.DrawerTilePolicy.dropColumn(fraction,
                Math.max(1, getColumnCount()));
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View v, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = v;
                    pickedUp = false;
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    v.removeCallbacks(pickUp);
                    v.postDelayed(pickUp, ViewConfiguration.getLongPressTimeout());
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    if (!pickedUp) {
                        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        if (Math.hypot(event.getRawX() - downRawX, event.getRawY() - downRawY) > slop)
                            v.removeCallbacks(pickUp);
                        return false;
                    }
                    // Along the row only, its centre held inside the row.
                    float dx = event.getRawX() - downRawX;
                    float centre = shell.getLeft() + shell.getWidth() / 2f;
                    dx = Math.max(-centre, Math.min(getWidth() - centre, dx));
                    shell.setTranslationX(dx);
                    int over = columnUnder();
                    if (over != target) {
                        target = over;
                        reflowAroundCarriedTile(kind, over);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    v.removeCallbacks(pickUp);
                    pressed = null;
                    if (!pickedUp) return false;
                    pickedUp = false;
                    drawerTileDragging = false;
                    boolean up = event.getActionMasked() == MotionEvent.ACTION_UP;
                    int from = ownColumn();
                    int drop = up ? columnUnder() : from;
                    target = -1;
                    shell.animate().cancel();
                    shell.setTranslationZ(0f);
                    shell.animate().scaleX(1f).scaleY(1f).translationX(0f).setDuration(140L)
                        .setInterpolator(new DecelerateInterpolator()).start();
                    if (drop == from || from < 0 || drawerTileListener == null) {
                        // Back where it was: the apps return to their own columns.
                        reflowAroundCarriedTile(kind, from);
                        return true;
                    }
                    int[] to = droppedColumns(kind, drop);
                    drawerTileListener.onTileColumnsMoved(to[TILE_DRAWER], to[TILE_PALETTE],
                        to[TILE_FLOAT]);
                    return true;
                }
                default:
                    return pickedUp;
            }
        }
    }

    private static final int TILE_DRAWER = 0;
    private static final int TILE_PALETTE = 1;
    private static final int TILE_FLOAT = 2;

    /** The shown column of still tile {@code kind}, -1 where the row on screen holds none. */
    private int shownTileColumn(int kind) {
        switch (kind) {
            case TILE_DRAWER: return shownDrawerColumn();
            case TILE_PALETTE: return shownPaletteColumn();
            default: return shownFloatColumn();
        }
    }

    /**
     * The three tiles' columns, indexed by {@code TILE_*}, once the tile {@code kind} is dropped
     * on {@code column}: a drop on another tile's column swaps the two.
     */
    @NonNull
    private int[] droppedColumns(int kind, int column) {
        int next = (kind + 1) % 3;
        int after = (kind + 2) % 3;
        int[] moved = com.termux.app.dock.PaletteTilePolicy.dropped(column,
            shownTileColumn(kind), shownTileColumn(next), shownTileColumn(after));
        int[] to = new int[3];
        to[kind] = moved[0];
        to[next] = moved[1];
        to[after] = moved[2];
        return to;
    }

    /**
     * The page's apps and the other still tiles eased to where they stand with the carried tile
     * ({@code kind}) on {@code column}: the apps keep their order around the column it is over,
     * which stands open for it, and the tile it is over takes the carried one's column where the
     * drop would swap them. Called only when the column under the tile changes; {@code column}
     * the tile's own puts everything back. Translations only: the row's layout is the stored one
     * until a drop re-lays it.
     */
    private void reflowAroundCarriedTile(int kind, int column) {
        if (shownTileColumn(kind) < 0) return;
        int ownDrawer = shownDrawerColumn();
        int ownPalette = shownPaletteColumn();
        int ownFloat = shownFloatColumn();
        int[] to = droppedColumns(kind, column);
        int columns = Math.max(1, getColumnCount());
        float step = getWidth() / (float) columns
            * (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1f : 1f);
        int apps = drawerTileAppSlots;
        for (int i = 0; i < tileRowAppViews.size(); i++) {
            View app = tileRowAppViews.get(i);
            int was = com.termux.app.dock.PaletteTilePolicy.slotOf(i, ownDrawer, ownPalette,
                ownFloat, apps);
            int now = com.termux.app.dock.PaletteTilePolicy.slotOf(i, to[TILE_DRAWER],
                to[TILE_PALETTE], to[TILE_FLOAT], apps);
            if (app == null || was < 0 || now < 0) continue;
            app.animate().translationX((now - was) * step).setDuration(120L)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
        for (int other = 0; other < 3; other++) {
            if (other == kind) continue;
            View tile = other == TILE_DRAWER ? drawerTileSlot
                : other == TILE_PALETTE ? paletteTileSlot : floatTileSlot;
            int was = shownTileColumn(other);
            if (tile != null && was >= 0 && to[other] >= 0) {
                tile.animate().translationX((to[other] - was) * step).setDuration(120L)
                    .setInterpolator(new DecelerateInterpolator()).start();
            }
        }
    }

    /**
     * A finger's page swipe draws the row's icons off their places, and the Drawer tile and the
     * palette tile are no page's: they are drawn where they stand, after the pages
     * ({@link #dispatchDraw}).
     */
    @Override
    protected boolean drawChild(@NonNull Canvas canvas, @NonNull View child, long drawingTime) {
        if (!drawingStillTilesUnshifted && swipeOffsetDrawn() && isStillTile(child)) return false;
        return super.drawChild(canvas, child, drawingTime);
    }

    /** The still tiles (Drawer, palette), drawn where they stand while a swipe offsets the pages. */
    private void drawStillTilesUnshifted(@NonNull Canvas canvas) {
        drawingStillTilesUnshifted = true;
        try {
            View drawer = drawerTileSlot;
            if (drawer != null && drawer.getVisibility() == VISIBLE && isStillTile(drawer))
                drawChild(canvas, drawer, getDrawingTime());
            View palette = paletteTileSlot;
            if (palette != null && palette.getVisibility() == VISIBLE && isStillTile(palette))
                drawChild(canvas, palette, getDrawingTime());
            View floatTile = floatTileSlot;
            if (floatTile != null && floatTile.getVisibility() == VISIBLE && isStillTile(floatTile))
                drawChild(canvas, floatTile, getDrawingTime());
        } finally {
            drawingStillTilesUnshifted = false;
        }
    }

    /**
     * Stands the row on its side: one column of icons instead of one row, which is the rail. The
     * same view, the same pinned items, the same long-press and folder surfaces — only the axis
     * changes, and with it the icon size (a rail icon is a fixed size, not a share of a row's
     * height) and the paging (a column holds every pinned item and its host scrolls).
     *
     * @return whether the axis moved, which the caller has to rebuild the slots for
     */
    public boolean setVerticalForm(boolean vertical) {
        if (this.vertical == vertical) return false;
        this.vertical = vertical;
        invalidateRenderedIconCaches();
        // A page lying down holds one app fewer beside the Drawer tile, which a rail does not lay.
        invalidateMostUsedCache();
        // The slots on screen were laid along the old axis; the next render says what stands now.
        railMostUsedSlots = 0;
        lastSurfaceRenderSignature = 0;
        requestLayout();
        return true;
    }

    public boolean isVerticalForm() {
        return vertical;
    }

    /**
     * Which way a drag has to travel on this row for the drawer to claim it —
     * {@link AppDrawerPullGeometry#pullFor} from the edge the pinned apps stand on. A rail passes
     * {@link AppDrawerGestureArbiter.Pull#NONE}: there the pull runs sideways and is the scrolling
     * host's to arbitrate, because the rail's own vertical axis is its scroll.
     */
    public void setDrawerPull(@NonNull AppDrawerGestureArbiter.Pull pull) {
        drawerPull = pull;
    }

    /**
     * The edge the pinned apps stand on. The quick reply on a badged icon runs towards the middle
     * of the screen from it ({@link NotificationSwipePolicy}), which on three of the four edges is
     * the way the drawer is pulled too — so the row needs the edge itself, not only the pull, to
     * tell a bottom dock's unambiguous flick up from a shared axis.
     */
    public void setAppsEdge(@NonNull com.termux.app.place.PlaceLayout.Edge edge) {
        appsEdge = edge;
    }

    @NonNull
    public com.termux.app.place.PlaceLayout.Edge appsEdge() {
        return appsEdge;
    }

    /**
     * Whether this point, in screen coordinates, lands on a pinned icon that is wearing a
     * notification badge. The hosts that arbitrate the drawer ask at {@code ACTION_DOWN}, because
     * that is when the quick reply is decided and the icon's own listener has not run yet.
     */
    public boolean isBadgedIconAt(float rawX, float rawY) {
        if (!quickReplySwipeEnabled) return false;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
            String packageName = notificationSwipeTargets.get(resolvePrimaryPressTarget(child));
            if (packageName == null || !LauncherNotificationBadgeStore.hasBadge(packageName)) {
                continue;
            }
            child.getLocationOnScreen(badgedIconLocation);
            if (rawX >= badgedIconLocation[0] && rawX <= badgedIconLocation[0] + child.getWidth()
                && rawY >= badgedIconLocation[1]
                && rawY <= badgedIconLocation[1] + child.getHeight()) return true;
        }
        return false;
    }

    /**
     * Whether this point, in screen coordinates, lands on one of the row's icons: an app's button
     * or a folder's shell, not a filler slot or the empty row's hint. The dock's touch light asks
     * at {@code ACTION_DOWN}; the icon's own listeners are untouched.
     */
    public boolean isIconAt(float rawX, float rawY) {
        for (SlotIcon icon : slotIcons) {
            if (icon.slot.getParent() != this || icon.slot.getVisibility() != View.VISIBLE
                || !icon.box.isShown()) continue;
            icon.box.getLocationOnScreen(iconHitLocation);
            if (rawX >= iconHitLocation[0] && rawX <= iconHitLocation[0] + icon.box.getWidth()
                && rawY >= iconHitLocation[1]
                && rawY <= iconHitLocation[1] + icon.box.getHeight()) return true;
        }
        return false;
    }

    private final int[] iconHitLocation = new int[2];

    /**
     * The row's icons' boxes as laid out, in this view's own coordinates: left, top, right and
     * bottom per icon into {@code out}, at most {@code out.length / 4} of them, and how many
     * there are (one more than {@code out} holds when there are more). An app's button or a folder's shell counts; a filler slot, the empty row's hint
     * and a slot faded out do not. Read off layout values only, so an icon in flight (a drag, a
     * page swipe) answers where it was laid out.
     */
    public int layoutIconBoxes(@NonNull float[] out) {
        return iconBoxes(out);
    }

    /**
     * The same boxes where the row draws them: as laid out, a swipe's offset still not in them.
     * The dock's Lens beads stand on these, so a bead and its icon never part.
     */
    public int drawnIconBoxes(@NonNull float[] out) {
        return iconBoxes(out);
    }

    private int iconBoxes(@NonNull float[] out) {
        if (vertical) return 0;
        int max = out.length / 4;
        int count = 0;
        for (SlotIcon icon : slotIcons) {
            View slot = icon.slot;
            View box = icon.box;
            if (slot.getParent() != this || slot.getVisibility() != View.VISIBLE
                || slot.getAlpha() <= 0f || box.getVisibility() != View.VISIBLE
                || box.getWidth() <= 0 || box.getHeight() <= 0) continue;
            // More icons than the caller holds: it is told so, and draws none of them.
            if (count >= max) return max + 1;
            float left = 0f;
            float top = 0f;
            View v = box;
            while (v != this) {
                left += v.getLeft();
                top += v.getTop();
                ViewParent parent = v.getParent();
                if (!(parent instanceof View)) return 0;
                View p = (View) parent;
                if (p != this) {
                    left -= p.getScrollX();
                    top -= p.getScrollY();
                }
                v = p;
            }
            float halfW = box.getWidth() * 0.5f;
            float halfH = box.getHeight() * 0.5f;
            float cx = left + halfW;
            float cy = top + halfH;
            out[count * 4] = cx - halfW;
            out[count * 4 + 1] = cy - halfH;
            out[count * 4 + 2] = cx + halfW;
            out[count * 4 + 3] = cy + halfH;
            count++;
        }
        return count;
    }

    /**
     * Told on every frame a page swipe or a page switch moves where the row draws its icons, and
     * once more when they are back where they were laid out. Run from the touch or the
     * animation callback that moved them, before the frame is drawn, so whatever follows the
     * icons (the dock's Lens beads) is right on the same frame. Never at rest.
     */
    @Nullable private Runnable iconMotionListener;

    /** Who hears that the row's icons moved off or back onto their laid-out places, or null. */
    public void setIconMotionListener(@Nullable Runnable listener) {
        iconMotionListener = listener;
    }

    /**
     * Told when one of the row's icons asked to be drawn again (an icon arrived, a notification
     * dot or a press changed): the Peek glass reflection of the row hears it. Null for nobody.
     */
    @Nullable private Runnable contentInvalidatedListener;

    /** Who hears that an icon on the row asked to be drawn again, or null for nobody. */
    public void setContentInvalidatedListener(@Nullable Runnable listener) {
        contentInvalidatedListener = listener;
    }

    @Override
    public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
        super.onDescendantInvalidated(child, target);
        Runnable listener = contentInvalidatedListener;
        if (listener != null) listener.run();
    }

    private void notifyIconsMoved() {
        // A page switch slides the whole row; the Drawer tile and the palette tile are no page's,
        // so they hold their places.
        float hold = pageSwitchAnimating ? -getTranslationX() : 0f;
        View tile = drawerTileSlot;
        if (tile != null && drawerTileShown() && !drawerTileDragging
            && tile.getTranslationX() != hold) tile.setTranslationX(hold);
        View palette = paletteTileSlot;
        if (palette != null && paletteTileShown() && !drawerTileDragging
            && palette.getTranslationX() != hold)
            palette.setTranslationX(hold);
        View floatTile = floatTileSlot;
        if (floatTile != null && floatTileShown() && !drawerTileDragging
            && floatTile.getTranslationX() != hold)
            floatTile.setTranslationX(hold);
        Runnable listener = iconMotionListener;
        if (listener != null) listener.run();
    }

    /** Re-reads the row as drawn on every frame of the unified page switch. */
    private final ValueAnimator.AnimatorUpdateListener unifiedSwitchMotion =
        animation -> notifyIconsMoved();

    /** Whether a page swipe stages the neighbouring page: the row draws its icons off their places. */
    private boolean swipeOffsetDrawn() {
        return swipePageDragging && Math.abs(swipeVisualOffsetPx) > 0.5f;
    }

    /**
     * Whether the row draws its laid-out icons somewhere other than where they were laid out
     * right now: a page swipe's offset, or a page switch's slide and fade.
     */
    public boolean iconsOffTheirPlaces() {
        if (vertical) return false;
        return swipeOffsetDrawn()
            || (pageSwitchAnimating && (getTranslationX() != 0f || getAlpha() != 1f));
    }

    /**
     * How far sideways the row draws its laid-out icons from where they were laid out: the
     * swipe's offset while it stages a page, plus a page switch's slide. 0 at rest and on a rail.
     */
    public float drawnPageOffsetPx() {
        if (vertical) return 0f;
        float offset = swipeOffsetDrawn() ? swipeVisualOffsetPx : 0f;
        if (pageSwitchAnimating) offset += getTranslationX();
        return offset;
    }

    /** How much of the row a page switch's fade leaves: 1 but while it fades the page out and in. */
    public float drawnPageFade() {
        return pageSwitchAnimating ? Math.max(0f, Math.min(1f, getAlpha())) : 1f;
    }

    /**
     * The centres x of the neighbouring page's icons a page swipe stages, as drawn now, in this
     * view's coordinates, into {@code out}; how many. 0 while no swipe stages a page, and on a
     * rail. The same places {@link #drawSwipePreviewPage} draws them at.
     */
    public int drawnNeighbourIconCentersX(@NonNull float[] out) {
        if (vertical || !swipeOffsetDrawn() || swipePreviewEntries.isEmpty()
            || swipePreviewDirection == 0 || getWidth() <= 0 || getHeight() <= 0) return 0;
        int slotCount = swipePreviewSlotCount();
        int[] azColumns = swipePreviewColumns(slotCount);
        float pageOffset = swipeVisualOffsetPx + (swipePreviewDirection * pageAxisLengthPx());
        // The staged page's apps stand around the Drawer tile's slot, as they will once it lands.
        int columns = azColumns != null ? slotCount : pinnedColumnCount(slotCount);
        int count = 0;
        for (int i = 0; i < swipePreviewEntries.size() && i < slotCount && count < out.length; i++) {
            int col = azColumns != null ? azColumns[i] : pinnedColumnOf(i, slotCount);
            float left = pageOffset + ((getWidth() * col) / (float) columns);
            float right = pageOffset + ((getWidth() * (col + 1)) / (float) columns);
            out[count++] = (left + right) * 0.5f;
        }
        return count;
    }

    /** How many slots the staged page lays its icons in. */
    private int swipePreviewSlotCount() {
        return activeAzLetter != null ? Math.max(1, maxButtonCount)
            : Math.max(1, computePinnedItemsPerPage());
    }

    /** The A–Z page's columns about its letter's anchor, or null for the pinned row's own order. */
    @Nullable
    private int[] swipePreviewColumns(int slotCount) {
        if (activeAzLetter == null) return null;
        int center = clamp(Math.round(computeAzAnchorPosition(activeAzLetter, slotCount)), 0,
            slotCount - 1);
        return buildAzPriorityColumnsAround(center, slotCount);
    }

    public void setTextSize(float textSize) {
        this.textSize = textSize;
    }

    public void setShowIcons(boolean showIcons) {
        // Retained for test/backward compatibility; icons are always shown.
    }

    public void setBandW(boolean bandW) {
        if (this.bandW == bandW) return;
        this.bandW = bandW;
        updateAppIconColorFilter();
        lastSurfaceRenderSignature = 0;
    }

    private void updateAppIconColorFilter() {
        if (bandW) {
            float[] grayscale = {
                0.33f, 0.33f, 0.33f, 0, 0,
                0.33f, 0.33f, 0.33f, 0, 0,
                0.33f, 0.33f, 0.33f, 0, 0,
                0, 0, 0, 1, 0
            };
            appIconColorFilter = new ColorMatrixColorFilter(grayscale);
        } else {
            appIconColorFilter = null;
        }
    }

    private void applyAppIconColorFilter(@NonNull ImageView imageView) {
        if (appIconColorFilter != null) {
            imageView.setColorFilter(appIconColorFilter);
            return;
        }
        imageView.clearColorFilter();
        Drawable iconDrawable = imageView.getDrawable();
        if (iconDrawable != null) iconDrawable.clearColorFilter();
        imageView.invalidate();
    }

    /**
     * Applies the dock's current icon tint treatment (monochrome mode included) to a view the dock
     * does not own, so drawer cells never drift from the row above them.
     */
    public void applyIconColorFilter(@NonNull ImageView imageView) {
        applyAppIconColorFilter(imageView);
    }

    /**
     * Drop the raw artwork as well as the rendering of it. The store holds icon-pack-treated
     * artwork, so it is exactly as stale as the rendered cache once the treatment changes, and
     * re-rendering from it would resurrect the previous pack. Kept separate from
     * {@link #invalidateRenderedIconCaches()} because that also runs for pure geometry — an icon
     * scale drag, a dock height hint — where throwing artwork away would reload every visible icon
     * under the finger for no change in what it looks like.
     */
    private void invalidateIconArtwork() {
        LauncherAppDataProvider existing = LauncherAppDataProvider.peekInstance();
        if (existing != null) existing.icons().invalidateAll();
        invalidateRenderedIconCaches();
        syncIconPackIdentity();
    }

    /**
     * Keeps the rendered-icon cache keyed to the icon packs now in force, so a render made under
     * the previous pack is unreachable rather than merely unwanted. See
     * {@link DockIconCache#setIconPackIdentity}.
     */
    private void syncIconPackIdentity() {
        LauncherAppDataProvider provider = appDataProvider != null
            ? appDataProvider : LauncherAppDataProvider.peekInstance();
        if (provider != null) iconCache.setIconPackIdentity(provider.iconPackIdentity());
    }

    /**
     * Re-renders the rows once there is somewhere to render them, and never drops the request.
     *
     * <p>Every path that changes what the rows should draw ends here. The views keep the drawables
     * they were last bound with, so a data change with no re-render leaves the dock showing the
     * old artwork until an unrelated gesture happens to rebind it — which is exactly what made an
     * icon-pack change look like it only took effect on a swipe.
     */
    private void scheduleCatalogRefreshRender() {
        if (hostVisible && isAttachedToWindow()) {
            pendingCatalogRefreshRender = false;
            post(() -> reloadWithInput(lastInput, lastTerminalView));
        } else {
            pendingCatalogRefreshRender = true;
        }
    }

    private void invalidateRenderedIconCaches() {
        launcherTextColorCache = null;
        iconCache.invalidateAll();
        pinnedArtworkMemo.clear();
        drawableVisibleBoundsCache.clear();
        focusOutlineVisualCache.clear();
        for (ValueAnimator animator : new ArrayList<>(terminalFocusOutlineAnimators.values())) {
            if (animator != null) animator.cancel();
        }
        terminalFocusOutlineAnimators.clear();
        terminalFocusOutlineDirections.clear();
        for (Map.Entry<View, FocusOutlineRenderer.OutlineDrawable> entry
                : new ArrayList<>(terminalFocusOutlineDrawables.entrySet())) {
            View target = entry.getKey();
            if (target != null && target.getForeground() == entry.getValue()) target.setForeground(null);
        }
        terminalFocusOutlineDrawables.clear();
        lastSurfaceRenderSignature = 0;
    }

    public void setIconScale(float iconScale) {
        if (Math.abs(this.iconScale - iconScale) < 0.0001f) return;
        this.iconScale = iconScale;
        invalidateRenderedIconCaches();
        requestLayout();
        scheduleSlotIconResize();
    }

    /**
     * The icon one slot draws lying down, final ({@code DockLayout#slotIconPx}); the row draws
     * exactly this. Zero is no size, and the row then draws no icons. The activity hands it over
     * with the rest of the dock's answer ({@link #setDockLayout}); a row with no dock behind it,
     * as the tests build one, is handed it here.
     */
    public void setDockIconSizePx(int dockIconSizePx) {
        int clamped = Math.max(0, dockIconSizePx);
        if (this.dockIconSizePx == clamped) {
            return;
        }
        this.dockIconSizePx = clamped;
        if (vertical) {
            return;
        }
        invalidateRenderedIconCaches();
        requestLayout();
        invalidate();
        // The slots already built keep the size they were built at until something resizes
        // them; nothing else re-renders the row when only the dock's size moved.
        scheduleSlotIconResize();
    }

    /**
     * The dock's answer for this pass, and the one place the row is told its sizes: the band it
     * lies in (its hint), the icon one of its slots draws lying down, and the rail's icon and slot
     * standing up. The row draws exactly these and works none of them out of its own.
     *
     */
    public void setDockLayout(@NonNull com.termux.app.dock.DockLayout layout) {
        int hint = Math.max(0, layout.appsRowBandHintPx);
        int icon = Math.max(0, layout.slotIconPx);
        int railIcon = Math.max(0, layout.railIconSizePx);
        int railSlot = Math.max(0, layout.railSlotLengthPx);
        boolean scaleChanged = Math.abs(iconScale - layout.iconScale) >= 0.0001f;
        boolean hintChanged = hint != dockRowHeightHintPx;
        boolean iconChanged = icon != dockIconSizePx;
        boolean railChanged = railIcon != dockRailIconPx || railSlot != dockRailSlotLengthPx;
        if (!scaleChanged && !hintChanged && !iconChanged && !railChanged) return;
        iconScale = layout.iconScale;
        dockRowHeightHintPx = hint;
        dockIconSizePx = icon;
        dockRailIconPx = railIcon;
        dockRailSlotLengthPx = railSlot;
        if (vertical && !railChanged) return;
        invalidateRenderedIconCaches();
        requestLayout();
        invalidate();
        if (vertical) {
            // A rail's slots are its pitch long, so they are built again at the new one.
            post(this::reload);
            return;
        }
        // The slots already built keep the size they were built at until something resizes
        // them; nothing else re-renders the row when only the dock's size moved.
        scheduleSlotIconResize();
    }

    /**
     * Where slot {@code index}'s icon is drawn on this frame, in the row's coordinates: its
     * centre's x and its size across. Package-visible for the tests.
     */
    @NonNull
    float[] drawnSlotIcon(int index) {
        View child = getChildAt(index);
        View box = null;
        for (SlotIcon icon : slotIcons) if (icon.slot == child) box = icon.box;
        if (child == null || box == null) return new float[] {Float.NaN, Float.NaN};
        float cx = box.getWidth() * 0.5f;
        for (View at = box; at != child; at = (View) at.getParent()) cx += at.getLeft();
        return new float[] {cx + child.getLeft(), box.getWidth()};
    }

    public void setAppBarOpacity(int appBarOpacity) {
        this.appBarOpacity = appBarOpacity;
    }

    public void setBlurConfig(boolean wallpaperBlurs, int blurRadiusDp) {
        this.wallpaperBlurs = wallpaperBlurs;
        this.hostBlurRadiusDp = Math.max(0, blurRadiusDp);
    }

    /** Settings › Notifications › Badge style: a dot, or the number of notifications. */
    public void setNotificationBadgeStyle(@NonNull NotificationBadgeStyle style) {
        if (notificationBadgeLook == style) return;
        notificationBadgeLook = style;
        invalidateNotificationBadgeViews();
    }

    public void setQuickReplySwipeEnabled(boolean enabled) {
        quickReplySwipeEnabled = enabled;
    }

    public void setNotificationBadgesEnabled(boolean enabled) {
        if (notificationBadgesEnabled == enabled) {
            return;
        }
        notificationBadgesEnabled = enabled;
        notificationBadgePackages = enabled ? LauncherNotificationBadgeStore.getActivePackages() : Collections.emptySet();
        invalidateNotificationBadgeViews();
    }

    public void setInheritedTintColor(int inheritedTintColor) {
        this.inheritedTintColor = inheritedTintColor;
        menuHighlight.setTintBase(inheritedTintColor & 0x00FFFFFF);
        invalidateNotificationBadgeViews();
    }

    private int resolveLauncherTextColor() {
        return MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface,
            ContextCompat.getColor(getContext(), R.color.termux_on_surface));
    }

    /**
     * Cached theme resolve: the drawer asks for this on every cell bind, and each resolve walks
     * the theme's attribute table. Invalidated with the rendered-icon caches, which the styling
     * reload paths already evict whenever the theme can have changed.
     */
    @Nullable private Integer launcherTextColorCache;

    /** The launcher's on-surface text colour, for surfaces rendered outside this view. */
    public int getLauncherTextColor() {
        Integer cached = launcherTextColorCache;
        if (cached != null) return cached;
        int resolved = resolveLauncherTextColor();
        launcherTextColorCache = resolved;
        return resolved;
    }

    private static int resolveLauncherTextColor(@NonNull View view) {
        return MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface,
            ContextCompat.getColor(view.getContext(), R.color.termux_on_surface));
    }

    private int resolveLauncherSubtleTextColor() {
        return MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant,
            ContextCompat.getColor(getContext(), R.color.termux_on_surface_variant));
    }

    private int resolveLauncherSelectedTextColor() {
        return MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSecondaryContainer,
            ContextCompat.getColor(getContext(), R.color.termux_on_accent_container));
    }

    private int resolveLauncherPanelColor() {
        return MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh,
            ContextCompat.getColor(getContext(), R.color.termux_surface_panel_high));
    }

    private int resolveLauncherOutlineColor() {
        return ThemeUtils.getSystemAttrColor(getContext(), com.termux.shared.R.attr.termuxColorOutlineVariant,
            ContextCompat.getColor(getContext(), R.color.termux_outline_variant));
    }

    private int resolveNotificationBadgeColor() {
        int tertiary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary,
            ContextCompat.getColor(getContext(), R.color.termux_accent_container));
        return blendColors(tertiary, resolveLauncherTextColor(), 0.10f);
    }

    private int resolveNotificationBadgeStrokeColor() {
        return MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh,
            ContextCompat.getColor(getContext(), R.color.termux_surface_panel_high));
    }

    private void attachNotificationBadgeListener() {
        if (notificationBadgeListener != null) {
            return;
        }
        notificationBadgeListener = packages -> post(() -> {
            notificationBadgePackages = notificationBadgesEnabled ? packages : Collections.emptySet();
            if (notificationPopupPackage != null) {
                Set<String> currentKeys = new HashSet<>();
                for (StatusBarNotification sbn :
                    LauncherNotificationBadgeStore.getNotificationsForPackage(notificationPopupPackage)) {
                    currentKeys.add(sbn.getKey() + "@" + sbn.getPostTime());
                }
                boolean keysChanged = !currentKeys.equals(notificationPopupKeys);
                if (shouldDismissNotificationPopupOnKeyChange(keysChanged, isComposingReply())) {
                    dismissNotificationPopup();
                } else if (keysChanged) {
                    // Re-snapshot even when the popup stays: otherwise the very next notification
                    // change compares against stale keys and dismisses immediately.
                    notificationPopupKeys = Collections.unmodifiableSet(currentKeys);
                }
            }
            invalidateNotificationBadgeViews();
        });
        LauncherNotificationBadgeStore.addListener(notificationBadgeListener);
    }

    private void invalidateNotificationBadgeViews() {
        for (int i = 0; i < getChildCount(); i++) {
            invalidateBadgeViewTree(getChildAt(i));
        }
        for (View dotView : notificationDotViews) dotView.invalidate();
        Runnable observer = notificationDotsObserver;
        if (observer != null) observer.run();
    }

    /** Terl: icons outside the dock (drawer, search, the control bar) carry dots too. */
    public void setNotificationDotsEverywhere(boolean everywhere) {
        if (notificationDotsEverywhere == everywhere) return;
        notificationDotsEverywhere = everywhere;
        invalidateNotificationBadgeViews();
    }

    /** Told after every change to the dots (the store, the setting), for views drawn elsewhere. */
    public void setNotificationDotsObserver(@Nullable Runnable observer) {
        notificationDotsObserver = observer;
    }

    /** Whether the Terl dot shows for {@code packageName}: dots on, and the app has a notification. */
    public boolean showsNotificationDot(@Nullable String packageName) {
        return notificationDotsEverywhere
            && NotificationDots.shows(notificationBadgesEnabled, packageName, notificationBadgePackages);
    }

    /** Whether any of {@code packages} (a folder's apps) carries the Terl dot. */
    public boolean showsAnyNotificationDot(@NonNull Set<String> packages) {
        for (String packageName : packages) if (showsNotificationDot(packageName)) return true;
        return false;
    }

    /** The packages whose icons carry a dot right now; empty while dots are off. */
    @NonNull
    public Set<String> notificationDotPackages() {
        return notificationDotsEverywhere && notificationBadgesEnabled
            ? notificationBadgePackages : Collections.emptySet();
    }

    public int notificationDotFill() { return resolveNotificationBadgeColor(); }

    public int notificationDotRim() { return resolveNotificationBadgeStrokeColor(); }

    /** A drawer or search cell that draws a dot is repainted when the dots change. */
    public void registerNotificationDotView(@NonNull View view) { notificationDotViews.add(view); }

    public void unregisterNotificationDotView(@NonNull View view) { notificationDotViews.remove(view); }

    /** Opens the held-icon menu (its Notifications row lists them, with Reply) for a control-bar app. */
    /** Whether the App menu (or its shortcuts) is up: a menu held from a pinned app. */
    public boolean isAppMenuShowing() {
        return shortcutsMenu.isShowing();
    }

    /** The App menu for an app held on the Terl bar: the bar's own rows, not the drawer's. */
    /**
     * Terl's App deck: dock folder {@code folderId}'s apps in the dock's folder popup over
     * {@code anchor} (tap to open, hold for the App menu, the title renames). An app held and
     * moved is dragged within it, and out of it onto {@code deck} ({@link DockFolderPopupDrag}).
     * False when the store no longer holds it.
     */
    public boolean showDockFolderFor(@NonNull View anchor, @NonNull String folderId,
                                     @NonNull DockFolderDeck deck) {
        refreshPinnedItemsFromRepository();
        PinnedFolderItem folder = resolveLatestFolder(folderId);
        if (folder == null) return false;
        showFolderPopup(folder, anchor, false, deck);
        return true;
    }

    /**
     * Terl's App deck: dock folder {@code folderId}'s menu (Rename, Choose apps, Delete) over
     * {@code anchor}; Delete goes through {@code deck}, which offers it back.
     */
    public void showDockFolderMenuFor(@NonNull View anchor, @NonNull String folderId,
                                      @NonNull DockFolderDeck deck) {
        dismissShortcutsPopup();
        refreshPinnedItemsFromRepository();
        PinnedFolderItem folder = resolveLatestFolder(folderId);
        if (folder != null) showFolderContextPopup(folder, -1, anchor, deck);
    }

    public void showAppMenuFor(@NonNull View anchor, @NonNull LauncherAppEntry entry) {
        showAppMenuFor(anchor, entry, true);
    }

    /**
     * As {@link #showAppMenuFor(View, LauncherAppEntry)}; {@code pinned} false is an app the bar
     * shows without a pin (its Most-used page), whose card offers Pin, not Remove from dock.
     */
    public void showAppMenuFor(@NonNull View anchor, @NonNull LauncherAppEntry entry, boolean pinned) {
        dismissShortcutsPopup();
        AppMenuContext menu = new AppMenuContext(entry, anchor, -1, null, null);
        menu.fromBar = pinned;
        showAppContextPopup(menu);
    }

    private void invalidateBadgeViewTree(@Nullable View view) {
        if (view == null) {
            return;
        }
        if (view instanceof NotificationBadgeFrame) {
            view.invalidate();
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                invalidateBadgeViewTree(group.getChildAt(i));
            }
        }
    }

    private static int withAlphaComponent(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    public void setConfigRepository(@Nullable LauncherConfigRepository configRepository) {
        if (this.configRepository != null) this.configRepository.removeListener(configListener);
        this.configRepository = configRepository;
        if (this.configRepository != null) {
            this.configRepository.addListener(configListener);
            syncPinnedItemsWithStore();
        }
    }

    /**
     * Re-reads the pins from the store and asks for a render when they differ from what the row
     * holds. The store is the row's only source of truth, but the row hears about writes through
     * a listener it drops while detached, and the first render can come before the store is
     * handed over; either way a render of the old list (an empty one shows the "pin your apps"
     * hint) would otherwise stand until something unrelated re-rendered the row.
     */
    private void syncPinnedItemsWithStore() {
        if (configRepository == null) return;
        List<PinnedItem> stored = configRepository.loadPinnedItems();
        boolean changed = !pinsFingerprint(stored).equals(pinsFingerprint(pinnedItems));
        pinnedItems = stored;
        if (changed) scheduleCatalogRefreshRender();
    }

    /** What the row draws from a pin list: its refs and folders in order. */
    @NonNull
    static String pinsFingerprint(@Nullable List<PinnedItem> items) {
        if (items == null) return "";
        StringBuilder out = new StringBuilder();
        for (PinnedItem item : items) {
            if (item instanceof PinnedAppItem) {
                out.append(((PinnedAppItem) item).appRef.stableId());
            } else if (item instanceof PinnedFolderItem) {
                out.append(buildFolderRenderKey((PinnedFolderItem) item));
            }
            out.append('\n');
        }
        return out.toString();
    }

    @NonNull
    public LauncherConfigSnapshot getLauncherConfigSnapshot() {
        if (configRepository != null) return configRepository.loadSnapshot();
        // Tests may construct the row without persistence; use an empty in-memory store.
        return new LauncherConfigRepository(new LauncherConfigRepository.PreferencesStore() {
            private String value = "{\"schemaVersion\":5,\"items\":[],\"folders\":[]}";
            @Override public String getPinnedItemsV2() { return value; }
            @Override public int getPinnedItemsSchemaVersion() { return 5; }
            @Override public boolean commitPinnedItems(String next, int version) {
                value = next;
                return true;
            }
            @Override public String getLegacyDefaultButtons() { return ""; }
        }).loadSnapshot();
    }

    public void openFolderFromDrawer(@NonNull String folderId, @Nullable View anchor) {
        if (configRepository == null) return;
        PinnedFolderItem folder = configRepository.loadSnapshot().folder(folderId);
        if (folder != null) showFolderPopup(folder, anchor);
    }

    @Nullable
    public LauncherAppEntry resolveFolderMemberForDrawer(@NonNull PinnedAppItem member) {
        return resolvePinnedApp(member);
    }

    @NonNull
    public LauncherConfigRepository.MutationResult createDrawerFolder(long revision,
        @Nullable LauncherAppEntry target, @NonNull String sourceStableId) {
        if (configRepository == null || target == null)
            return LauncherConfigRepository.MutationResult.MISSING;
        LauncherAppEntry source = findDrawerEntry(sourceStableId);
        if (source == null) return LauncherConfigRepository.MutationResult.MISSING;
        return configRepository.createFolder(revision, UUID.randomUUID().toString(),
            new PinnedAppItem(target.appRef), new PinnedAppItem(source.appRef));
    }

    @NonNull
    public LauncherConfigRepository.MutationResult addDrawerAppToFolder(long revision,
        @NonNull String folderId, @NonNull String sourceStableId) {
        if (configRepository == null) return LauncherConfigRepository.MutationResult.MISSING;
        LauncherAppEntry source = findDrawerEntry(sourceStableId);
        if (source == null) return LauncherConfigRepository.MutationResult.MISSING;
        return configRepository.addAppToFolder(revision, folderId,
            new PinnedAppItem(source.appRef));
    }

    /**
     * Parks a drawer folder in front of a given app (or at the end of the list), which is what a
     * folder tile dragged around the drawer persists.
     */
    @NonNull
    public LauncherConfigRepository.MutationResult moveDrawerFolder(long revision,
        @NonNull String folderId, @Nullable String anchorStableId) {
        if (configRepository == null) return LauncherConfigRepository.MutationResult.MISSING;
        return configRepository.setFolderDrawerAnchor(revision, folderId, anchorStableId);
    }

    @Nullable
    private LauncherAppEntry findDrawerEntry(@NonNull String stableId) {
        if (allApps == null) return null;
        for (LauncherAppEntry entry : allApps)
            if (stableId.equals(entry.appRef.stableId())) return entry;
        return null;
    }

    public void setAppDataProvider(@Nullable LauncherAppDataProvider appDataProvider) {
        this.appDataProvider = appDataProvider;
    }

    public void setAppCatalogChangedListener(@Nullable Runnable appCatalogChangedListener) {
        this.appCatalogChangedListener = appCatalogChangedListener;
    }

    /** The drawer's recompose hook for pin/folder mutations, which never touch the app catalog. */
    public void setDrawerConfigChangedListener(@Nullable Runnable drawerConfigChangedListener) {
        this.drawerConfigChangedListener = drawerConfigChangedListener;
    }

    private void notifyDrawerConfigChanged() {
        pendingDrawerConfigRefresh = false;
        if (drawerConfigChangedListener != null) drawerConfigChangedListener.run();
    }

    public void setOverflowInteractionListener(@Nullable OverflowInteractionListener listener) {
        overflowInteractionListener = listener;
    }

    public void setFolderRenameHost(@Nullable FolderRenameHost host) {
        this.folderRenameHost = host;
        // A key of the keyboard the rename is typed with must not close the popup under it.
        sharedFolderPopup.setOutsideTouchGuard(host == null ? null : host::isFolderRenameTypingTouch);
    }

    /** No-op when nothing hosts the rename flow (the popup is then just a folder grid). */
    private void cancelFolderRename() {
        if (folderRenameHost != null) folderRenameHost.cancelFolderRename();
    }

    public void setNotificationPopupInteractionListener(
        @Nullable NotificationPopupInteractionListener listener) {
        notificationPopupInteractionListener = listener;
    }

    public void setHostVisible(boolean visible) {
        hostVisible = visible;
        if (visible) {
            if (pendingCatalogRefreshRender) {
                pendingCatalogRefreshRender = false;
                post(() -> reloadWithInput(lastInput, lastTerminalView));
            }
            return;
        }
        searchGeneration++;
        removeCallbacks(azResetRunnable);
        removeCallbacks(azPostLaunchClearRunnable);
        clearAzFocusedEntry();
        dismissShortcutsPopup();
        dismissAppContextPopup();
        dismissFolderPopup();
        dismissNotificationPopup();
        dismissIconPickerPopup();
    }

    private LauncherUsageStatsStore getUsageStatsStore() {
        if (usageStatsStore == null) {
            usageStatsStore = LauncherUsageStatsStore.getInstance(getContext());
        }
        return usageStatsStore;
    }

    public void clearLauncherUsageRanking() {
        getUsageStatsStore().clear();
        invalidateAzRankCache();
        if (activeAzLetter != null) {
            previewAzLetter(activeAzLetter, activeAzSelection, false);
        }
    }

    public boolean isSearchSurfaceActive() {
        return !TextUtils.isEmpty(lastInput.trim());
    }

    public void setDefaultButtons(List<String> defaultButtons) {
        if (defaultButtons == null) {
            this.defaultButtonStrings = new ArrayList<>();
        } else {
            this.defaultButtonStrings = new ArrayList<>(defaultButtons);
        }
    }

    public void clearAppCache() {
        allApps = new ArrayList<>();
        invalidateIconArtwork();
        activeAzLetter = null;
        activeAzCandidates = new ArrayList<>();
        activeAzPageIndex = 0;
        injectedSuggestionButtons = null;
        invalidateAzRankCache();
        invalidateAzRenderState();
        launchTargetViews.clear();
        launchTargetViewsByPackage.clear();
        resolvedRefCache.clear();
        shortcutCache.clear();
        cancelAzResetTimeout();
        if (appDataProvider != null) {
            appDataProvider.invalidate();
        }
        if (iconResolver != null) iconResolver.clearCache();
        if (iconPackRepository != null) iconPackRepository.clearCache();
    }

    /** Reconciles persisted choices after an icon pack is removed or replaces its resources. */
    public void pruneInvalidIconOverrides() {
        if (configRepository == null) return;
        boolean changed = configRepository.pruneInvalidIconOverrides(
            override -> getIconResolver().loadOverride(override) != null);
        if (changed) {
            pinnedItems = configRepository.loadPinnedItems();
            invalidateIconArtwork();
        }
    }

    public void setSuggestionButtons(@Nullable List<? extends SuggestionBarButton> suggestionButtons) {
        if (suggestionButtons == null) {
            this.injectedSuggestionButtons = null;
        } else {
            this.injectedSuggestionButtons = new ArrayList<>(suggestionButtons);
        }
        this.allApps = injectedToEntries(this.injectedSuggestionButtons);
    }

    void reloadAllApps() {
        if (injectedSuggestionButtons != null) {
            allApps = injectedToEntries(injectedSuggestionButtons);
            resolvedRefCache.clear();
            shortcutCache.clear();
            pruneUnavailablePinnedItems();
            if (appCatalogChangedListener != null) {
                appCatalogChangedListener.run();
            }
            return;
        }
        if (appDataProvider == null) {
            appDataProvider = LauncherAppDataProvider.getInstance(getContext());
        }
        if (iconResolver == null) {
            iconResolver = new LauncherIconResolver(getContext());
        }
        if (iconPackRepository == null) {
            iconPackRepository = IconPackRepository.getInstance(getContext());
        }
        syncIconPackIdentity();
        if (!appDataProvider.hasLoadedApps()) {
            appDataProvider.warmAsync(() -> {
                if (!hostVisible || !isAttachedToWindow()) {
                    // The catalogue arrived while the host was away. Ask for the render on the
                    // way back in rather than dropping it: this is the branch an icon-pack
                    // change lands in, because invalidating the provider cleared `loaded`.
                    pendingCatalogRefreshRender = true;
                    return;
                }
                allApps = appDataProvider.getAllApps();
                resolvedRefCache.clear();
                shortcutCache.clear();
                pruneUnavailablePinnedItems();
                invalidateAzRankCache();
                if (appCatalogChangedListener != null) {
                    appCatalogChangedListener.run();
                }
                reloadWithInput(lastInput, lastTerminalView);
            });
            return;
        }
        allApps = appDataProvider.getAllApps();
        resolvedRefCache.clear();
        shortcutCache.clear();
        pruneUnavailablePinnedItems();
        if (appCatalogChangedListener != null) {
            appCatalogChangedListener.run();
        }
        invalidateAzRankCache();
    }

    /**
     * Refreshes the catalogue in place after a package change: the current apps keep rendering
     * while the provider rebuilds in the background, then everything swaps at once. This replaces
     * the old clearAppCache()+reloadAllApps() flow on this path, whose synchronous wipe blanked
     * the dock and drawer for the whole rebuild (seconds, every icon re-resolved).
     *
     * <p>{@code changedPackages} scopes the rebuild — entries of untouched packages are reused
     * wholesale. Null forces a full rebuild. An update to the active icon pack itself widens to a
     * full rebuild here, because reused entries would keep the pack's stale artwork.
     */
    /**
     * Whether this dock has loaded the catalogue, on whatever page it last stood. A package change
     * heard while it is off the page still refreshes through it: {@link #refreshAllApps} keeps
     * its list current and renders on the way back.
     */
    boolean holdsCatalogue() {
        return injectedSuggestionButtons == null
            && appDataProvider != null && appDataProvider.hasLoadedApps();
    }

    void refreshAllApps(@Nullable Set<String> changedPackages) {
        if (injectedSuggestionButtons != null
            || appDataProvider == null || !appDataProvider.hasLoadedApps()) {
            if (changedPackages == null) {
                // The branch an icon-pack change actually takes on the way back from settings:
                // the provider was invalidated there, so `loaded` is already false and the
                // refreshAsync path below — the only one that drops artwork — is skipped. Do the
                // full-rebuild invalidation here too, or the reload re-renders the previous pack.
                invalidateIconArtwork();
                if (iconResolver != null) iconResolver.clearCache();
                if (iconPackRepository != null) iconPackRepository.clearCache();
            }
            reloadAllApps();
            scheduleCatalogRefreshRender();
            return;
        }
        if (changedPackages != null && !changedPackages.isEmpty()) {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(getContext(), false);
            if (preferences != null
                && com.termux.app.launcher.data.CatalogueRefreshPlan.touchesIconPack(changedPackages,
                    preferences.getAppLauncherIconPackPackage(),
                    preferences.getAppLauncherPinnedIconPackPackage())) {
                changedPackages = null;
            }
        }
        if (changedPackages == null) {
            // Full rebuild resolves every icon again — drop the parsed pack caches so it picks up
            // the new pack resources instead of the 10s-TTL stale ones.
            if (iconResolver != null) iconResolver.clearCache();
            if (iconPackRepository != null) iconPackRepository.clearCache();
        }
        appDataProvider.refreshAsync(changedPackages, () -> {
            allApps = appDataProvider.getAllApps();
            resolvedRefCache.clear();
            shortcutCache.clear();
            invalidateIconArtwork();
            pruneUnavailablePinnedItems();
            invalidateAzRankCache();
            invalidateAzRenderState();
            if (appCatalogChangedListener != null) {
                appCatalogChangedListener.run();
            }
            // Renders now when the host can show it, and on return when it cannot; either way the
            // dock never keeps drawing the pre-change catalogue with no later signal to fix it.
            scheduleCatalogRefreshRender();
        });
    }

    /**
     * Removes pinned references that no longer resolve to installed launchable apps.
     * This prevents stale "ghost" pinned slots after apps are uninstalled.
     */
    private void pruneUnavailablePinnedItems() {
        if (configRepository == null || allApps == null || allApps.isEmpty()) return;
        // Prune what the store holds, not the row's copy: the cleaned list is written back whole,
        // so a copy that missed a write would take those pins off the dock with the unresolved.
        pinnedItems = configRepository.loadPinnedItems();
        if (pinnedItems.isEmpty()) return;

        List<PinnedItem> cleaned = new ArrayList<>();
        boolean changed = false;

        for (PinnedItem item : pinnedItems) {
            if (item instanceof PinnedAppItem) {
                PinnedAppItem appItem = (PinnedAppItem) item;
                // The launcher's own entries (Terminal, Display) are not installed apps: a catalogue
                // reload that has not resolved them yet must not take them off the dock.
                if (com.termux.app.launcher.LauncherEntries.isEntry(appItem.appRef)) {
                    cleaned.add(appItem);
                    continue;
                }
                AppRef normalizedRef = resolveNormalizedPinnedRef(appItem.appRef);
                if (normalizedRef == null) {
                    changed = true;
                    continue;
                }
                if (!normalizedRef.stableId().equals(appItem.appRef.stableId())) {
                    changed = true;
                }
                cleaned.add(new PinnedAppItem(normalizedRef, appItem.iconOverride));
                continue;
            }

            if (item instanceof PinnedFolderItem) {
                PinnedFolderItem folder = (PinnedFolderItem) clonePinnedItem(item);
                int before = folder.apps.size();
                LinkedHashSet<String> seenStableIds = new LinkedHashSet<>();
                List<AppRef> normalizedApps = new ArrayList<>();
                List<PinnedAppItem> normalizedFolderApps = new ArrayList<>();
                for (int i = folder.apps.size() - 1; i >= 0; i--) {
                    PinnedAppItem folderApp = folder.apps.get(i);
                    AppRef normalizedRef = com.termux.app.launcher.LauncherEntries.isEntry(folderApp.appRef)
                        ? folderApp.appRef : resolveNormalizedPinnedRef(folderApp.appRef);
                    if (normalizedRef == null) {
                        changed = true;
                        continue;
                    }
                    if (!seenStableIds.add(normalizedRef.stableId())) {
                        changed = true;
                        continue;
                    }
                    normalizedApps.add(0, normalizedRef);
                    normalizedFolderApps.add(0, new PinnedAppItem(normalizedRef, folderApp.iconOverride));
                }
                if (normalizedApps.isEmpty()) {
                    changed = true;
                    continue;
                }
                if (normalizedApps.size() == 1) {
                    changed = true;
                    cleaned.add(normalizedFolderApps.get(0));
                    continue;
                }
                if (normalizedApps.size() != before) {
                    changed = true;
                }
                for (int i = 0; i < normalizedApps.size(); i++) {
                    AppRef oldRef = i < folder.apps.size() ? folder.apps.get(i).appRef : null;
                    AppRef newRef = normalizedApps.get(i);
                    if (oldRef == null || !oldRef.stableId().equals(newRef.stableId())) {
                        changed = true;
                        break;
                    }
                }
                folder.apps.clear();
                folder.apps.addAll(normalizedFolderApps);
                cleaned.add(folder);
                continue;
            }

            cleaned.add(item);
        }

        if (!changed) {
            return;
        }

        configRepository.savePinnedItems(cleaned);
        // Read back rather than keep `cleaned`: a write that did not land leaves the store as it
        // was, and the row must not draw a dock the store does not hold.
        pinnedItems = configRepository.loadPinnedItems();
        pinnedPageIndex = DockPagingModel.clampPage(pinnedPageIndex, getPinnedPagesCount());
    }

    @Nullable
    private AppRef resolveNormalizedPinnedRef(@NonNull AppRef ref) {
        LauncherAppEntry resolved = resolveRef(ref);
        if (resolved == null) {
            return null;
        }
        return resolveForSelectionRef(resolved.appRef);
    }

    public void previewAzLetter(char letter, int selectionIndex, boolean commit) {
        cancelAzPostLaunchClear();
        if (appDataProvider == null) {
            appDataProvider = LauncherAppDataProvider.getInstance(getContext());
        }
        if (!appDataProvider.hasLoadedApps()) {
            appDataProvider.warmAsync(() -> {
                if (!hostVisible || !isAttachedToWindow()) {
                    return;
                }
                previewAzLetter(letter, selectionIndex, commit);
            });
            return;
        }
        char normalized = Character.toUpperCase(letter);
        if (activeAzLetter == null || activeAzLetter != normalized) {
            activeAzPageIndex = 0;
        }
        activeAzLetter = normalized;
        activeAzSelection = Math.max(0, selectionIndex);
        cancelAzResetTimeout();
        refreshActiveAzCandidates(activeAzLetter);
        if (activeAzCandidates.isEmpty()) {
            if (commit) {
                clearAzPreview();
            }
            return;
        }

        if (commit) {
            int pageOffset = getAzPageStart(activeAzCandidates, activeAzPageIndex, Math.max(1, maxButtonCount));
            int index = pageOffset + Math.min(activeAzSelection, Math.max(0, maxButtonCount - 1));
            index = Math.min(index, activeAzCandidates.size() - 1);
            launchEntry(activeAzCandidates.get(index), lastTerminalView);
            clearAzPreview();
            return;
        }

        if (shouldSkipAzPreviewRender(activeAzLetter, activeAzPageIndex, Math.max(1, maxButtonCount), activeAzCandidates)) {
            return;
        }
        // Only a render that happened is remembered. Recording a page the row was turned away from
        // is what made the second scrub of the same letter do nothing at all: the fingerprint said
        // those matches were already up while the row still held whatever it had before.
        if (renderButtons(activeAzCandidates, true)) {
            captureAzRenderState(activeAzLetter, activeAzPageIndex, Math.max(1, maxButtonCount), activeAzCandidates);
        }
        // The matches are the row's content now, so they are what the ticks count.
        publishPageTicks();
    }

    /** The letter whose first page this touch last warmed; null between touches. */
    @Nullable private Character azWarmedLetter;

    /**
     * Renders the first page of {@code letter}'s matches on the icon thread, so the row binds from
     * the cache when the finger lets go. One letter at a time: a newer warm supersedes what the
     * older one has not reached ({@link AsyncIconBinder#prefetch}), and a finger resting on one
     * letter ranks it once. Goes through the budgeted {@link DockIconCache}; nothing extra is kept.
     */
    public void warmAzLetter(char letter, boolean standalone) {
        char normalized = Character.toUpperCase(letter);
        if (letter == AzScrubRowView.PINNED_APPS_SYMBOL) return;
        if (azWarmedLetter != null && !AzWarmPlan.shouldWarm(normalized, azWarmedLetter)) return;
        azWarmedLetter = normalized;
        if (appDataProvider == null) {
            appDataProvider = LauncherAppDataProvider.getInstance(getContext());
        }
        if (!appDataProvider.hasLoadedApps()) return;
        int slots = standalone && azStripSlots > 1 ? azStripSlots : Math.max(1, maxButtonCount);
        List<LauncherAppEntry> page = AzWarmPlan.firstPage(rankedAzCandidates(normalized), slots);
        if (!page.isEmpty()) prefetchRenderedIcons(page, iconSizePx());
    }

    /** The touch is over; the next one may warm the same letter again. */
    public void endAzWarm() {
        azWarmedLetter = null;
    }

    public void persistAzPreview(char letter, int selectionIndex) {
        previewAzLetter(letter, selectionIndex, false);
        scheduleAzResetTimeout();
    }

    // ---------------------------------------------------------- the standalone index's strip
    //
    // A place that puts its pinned apps on a rail, or hides them, still has the letters — and then
    // the scrub's matches have no row to land in and ride a floating strip above the letters
    // instead. The catalogue filter, the ranking and the launch are the row's; only where the
    // matches are drawn and hit-tested differs, so the state below is kept apart from the row's
    // preview rather than pretending the row is showing something it is not.

    @Nullable private Character azStripLetter;
    @NonNull private List<LauncherAppEntry> azStripCandidates = new ArrayList<>();
    private int azStripPageIndex = 0;
    private int azStripSlots = 1;
    private int azStripLastSlot = -1;
    @Nullable private AzFloatingStripPolicy.Strip azStripGeometry;

    /**
     * Filters the catalogue for a letter without rendering into the row.
     *
     * @param slots how many icons the strip can hold, from {@code AzFloatingStripPolicy}
     * @return true when the letter has matches for the strip to show
     */
    public boolean previewAzStripLetter(char letter, int slots) {
        if (appDataProvider == null) {
            appDataProvider = LauncherAppDataProvider.getInstance(getContext());
        }
        if (!appDataProvider.hasLoadedApps()) {
            // Cold start: warm the catalogue and let the next touch sample pick the matches up.
            appDataProvider.warmAsync(null);
            return false;
        }
        char normalized = Character.toUpperCase(letter);
        int safeSlots = Math.max(1, slots);
        if (azStripLetter == null || azStripLetter != normalized || azStripSlots != safeSlots) {
            azStripPageIndex = 0;
            azStripLastSlot = -1;
        }
        azStripLetter = normalized;
        azStripSlots = safeSlots;
        azStripCandidates = rankedAzCandidates(normalized);
        azStripPageIndex = DockPagingModel.clampPage(azStripPageIndex, azStripPageCount());
        return !azStripCandidates.isEmpty();
    }

    /** The page of matches the strip is showing, in slot order. */
    @NonNull
    public List<LauncherAppEntry> azStripVisibleEntries() {
        int slots = Math.max(1, azStripSlots);
        int start = AzFloatingStripPolicy.pageStart(azStripCandidates.size(), azStripPageIndex, slots);
        List<LauncherAppEntry> visible = new ArrayList<>(slots);
        for (int i = start; i < azStripCandidates.size() && visible.size() < slots; i++) {
            visible.add(azStripCandidates.get(i));
        }
        return visible;
    }

    public int azStripPageCount() {
        return AzFloatingStripPolicy.pageCount(azStripCandidates.size(), Math.max(1, azStripSlots));
    }

    /** Which page the strip is on, so a caller can tell whether its contents moved. */
    public int azStripPageIndex() {
        return azStripPageIndex;
    }

    public boolean hasAzStripMatches() {
        return azStripLetter != null && !azStripCandidates.isEmpty();
    }

    /** Which slot the last resolve landed on, so the strip can draw the focus there. */
    public int azStripFocusedSlot() {
        return azStripLastSlot;
    }

    /** The strip as it was laid out, on the screen focus is resolved on. */
    public void setAzStripGeometry(@Nullable AzFloatingStripPolicy.Strip strip) {
        azStripGeometry = strip;
    }

    /** Flips the strip's page. The finger stays put, so only the contents change. */
    public boolean requestAzStripPageDelta(int pageDelta) {
        int pages = azStripPageCount();
        if (pageDelta == 0 || pages <= 1) {
            return false;
        }
        azStripPageIndex = DockPagingModel.wrap(azStripPageIndex + pageDelta, pages);
        azStripLastSlot = -1;
        return true;
    }

    /**
     * Focus over the floating strip, reported in the row's own vocabulary so the FX layers and the
     * gesture need no second case for it.
     *
     * <p>The point and the answer are both on the screen, which is where the band was laid out:
     * it is one row of icons reading left to right on every edge, so its slots and its paging ends
     * are the same arithmetic wherever the index stands.
     */
    @NonNull
    public AzDragFocusResult resolveAzStripFocus(float screenXPx, float screenYPx) {
        boolean paged = azStripPageCount() > 1;
        AzFloatingStripPolicy.Strip strip = azStripGeometry;
        float density = getResources().getDisplayMetrics().density;
        int edge = toAzEdge(AzFloatingStripPolicy.edgeAt(strip, screenXPx, paged, density));
        List<LauncherAppEntry> visible = azStripVisibleEntries();
        int slot = hasAzStripMatches()
            ? AzFloatingStripPolicy.slotAt(strip, screenXPx, screenYPx, azStripLastSlot, density) : -1;
        if (strip == null || slot < 0 || slot >= visible.size()) {
            azStripLastSlot = -1;
            return new AzDragFocusResult(null, null, null, null, null, edge, paged, paged);
        }
        azStripLastSlot = slot;
        float half = strip.iconSizePx * 0.5f;
        float centerX = strip.slotCenterX(slot);
        RectF iconBounds = new RectF(centerX - half, strip.top, centerX + half, strip.bottom);
        return new AzDragFocusResult(visible.get(slot), iconBounds, null, null, null, edge,
            paged, paged);
    }

    private static int toAzEdge(int stripEdge) {
        if (stripEdge == AzFloatingStripPolicy.EDGE_LEFT) return AZ_EDGE_LEFT;
        if (stripEdge == AzFloatingStripPolicy.EDGE_RIGHT) return AZ_EDGE_RIGHT;
        return AZ_EDGE_NONE;
    }

    /** Launches a match picked off the floating strip; there is no row view to launch from. */
    public boolean launchAzStripEntry(@Nullable LauncherAppEntry entry) {
        if (entry == null) {
            return false;
        }
        launchEntry(entry, lastTerminalView);
        return true;
    }

    /** Drops everything the strip was holding, artwork references included. */
    public void clearAzStrip() {
        azStripLetter = null;
        azStripCandidates = new ArrayList<>();
        azStripPageIndex = 0;
        azStripSlots = 1;
        azStripLastSlot = -1;
        azStripGeometry = null;
    }

    @NonNull
    public Set<Character> getAvailableAzLetters() {
        if (allApps == null || allApps.isEmpty()) {
            reloadAllApps();
        }
        LinkedHashSet<Character> letters = new LinkedHashSet<>();
        if (allApps != null) {
            for (LauncherAppEntry app : allApps) {
                char letter = LauncherAppDataProvider.normalizeLetter(app.label == null ? "" : app.label);
                letters.add(letter);
            }
        }
        if (letters.isEmpty()) {
            letters.add('#');
        }
        return letters;
    }

    public boolean isAzPreviewActive() {
        return activeAzLetter != null && activeAzCandidates != null && !activeAzCandidates.isEmpty();
    }

    public boolean hasAzOverflowPages() {
        return isAzPreviewActive() && DockPagingModel.hasOverflowPages(getAzPagesCount());
    }

    public boolean canAzPageLeft() {
        return hasAzOverflowPages();
    }

    public boolean canAzPageRight() {
        return hasAzOverflowPages();
    }

    public int getAzCurrentPageIndex() {
        return Math.max(0, activeAzPageIndex);
    }

    public float getAzVisualPagePosition() {
        return DockPagingModel.visualPagePosition(hasAzOverflowPages(), swipePageDragging,
            pageSwitchAnimating, swipePagePosition, activeAzPageIndex);
    }

    public int getAzVisiblePageCount() {
        return getAzPagesCount();
    }

    public boolean hasPinnedOverflowPages() {
        return activeAzLetter == null
            && TextUtils.isEmpty(lastInput.trim())
            && pinnedItems != null
            && !pinnedItems.isEmpty()
            && DockPagingModel.hasOverflowPages(getPinnedPagesCount());
    }

    public boolean canPinnedPageLeft() {
        return hasPinnedOverflowPages();
    }

    public boolean canPinnedPageRight() {
        return hasPinnedOverflowPages();
    }

    public int getPinnedCurrentPageIndex() {
        return Math.max(0, pinnedPageIndex);
    }

    public float getPinnedVisualPagePosition() {
        return DockPagingModel.visualPagePosition(hasPinnedOverflowPages(), swipePageDragging,
            pageSwitchAnimating, swipePagePosition, pinnedPageIndex);
    }

    public int getPinnedVisiblePageCount() {
        return Math.max(1, getPinnedPagesCount());
    }

    public boolean requestAzPageDelta(int pageDelta, float velocityPxPerSec) {
        if (!isAzPreviewActive() || pageDelta == 0 || pageSwitchAnimating) {
            return false;
        }
        int totalPages = getAzPagesCount();
        if (totalPages <= 1) {
            return false;
        }
        swipePagePosition = getAzCurrentPageIndex();
        animateAzPageSwitch(pageDelta, velocityPxPerSec);
        return true;
    }

    public AzDragFocusResult resolveAzDragFocus(float rawX, float rawY) {
        boolean pageLeft = canAzPageLeft();
        boolean pageRight = canAzPageRight();
        if (!isAzPreviewActive() || !azPreviewRendered || azRenderedSlotCount <= 0) {
            lastAzResolvedSlot = -1;
            return new AzDragFocusResult(null, null, null, null, null, AZ_EDGE_NONE, pageLeft, pageRight);
        }

        getLocationOnScreen(azDragRowLocation);
        float localX = rawX - azDragRowLocation[0];
        float localY = rawY - azDragRowLocation[1];
        float width = Math.max(1f, getWidth());
        float height = Math.max(1f, getHeight());

        int edge = AZ_EDGE_NONE;
        float edgeZone = Math.max(dp(18), width * 0.055f);
        if (localX <= edgeZone && pageLeft) {
            edge = AZ_EDGE_LEFT;
        } else if (localX >= (width - edgeZone) && pageRight) {
            edge = AZ_EDGE_RIGHT;
        }

        if (localY < -dp(24) || localY > height + dp(24)) {
            lastAzResolvedSlot = -1;
            return new AzDragFocusResult(null, null, null, null, null, edge, pageLeft, pageRight);
        }

        float clampedX = Math.max(0f, Math.min(width - 1f, localX));
        float slotWidth = width / Math.max(1f, azRenderedSlotCount);
        int candidateSlot = clamp((int) ((clampedX / width) * azRenderedSlotCount), 0, azRenderedSlotCount - 1);
        int slot = candidateSlot;
        if (lastAzResolvedSlot >= 0 && lastAzResolvedSlot < azRenderedSlotCount && candidateSlot != lastAzResolvedSlot) {
            float hysteresis = slotWidth * AzScrubRowView.LETTER_SLOT_HYSTERESIS_RATIO;
            if (candidateSlot > lastAzResolvedSlot) {
                float boundary = (lastAzResolvedSlot + 1) * slotWidth;
                if (clampedX < boundary + hysteresis) {
                    slot = lastAzResolvedSlot;
                }
            } else {
                float boundary = lastAzResolvedSlot * slotWidth;
                if (clampedX > boundary - hysteresis) {
                    slot = lastAzResolvedSlot;
                }
            }
        }
        LauncherAppEntry entry = azRenderedSlotEntries.get(slot);
        if (entry == null) {
            lastAzResolvedSlot = -1;
            return new AzDragFocusResult(null, null, null, null, null, edge, pageLeft, pageRight);
        }
        lastAzResolvedSlot = slot;

        String key = stableEntryKey(entry);
        WeakReference<View> viewRef = azRenderedEntryTargets.get(key);
        View launchView = viewRef == null ? null : viewRef.get();
        boolean hasBounds = false;
        FocusOutlineRenderer.Visual outlineVisual = null;
        boolean hasOutlineBounds = false;
        if (launchView != null && launchView.isAttachedToWindow()) {
            resolveVisibleIconBoundsOnScreen(launchView, azDragIconBoundsScratch);
            hasBounds = !azDragIconBoundsScratch.isEmpty();
            if (launchView instanceof ImageView) {
                FocusOutlineRenderer.Visual visual = resolveFocusOutlineVisual((ImageView) launchView);
                if (visual != null) {
                    launchView.getLocationOnScreen(azDragViewLocation);
                    outlineVisual = visual;
                    azDragOutlineBoundsScratch.set(
                        azDragViewLocation[0] - visual.outerPadding,
                        azDragViewLocation[1] - visual.outerPadding,
                        azDragViewLocation[0] + visual.sourceWidth + visual.outerPadding,
                        azDragViewLocation[1] + visual.sourceHeight + visual.outerPadding
                    );
                    hasOutlineBounds = true;
                }
            }
        }
        if (!hasBounds) {
            approximateAzSlotIconBounds(
                slot, azRenderedSlotCount, azDragRowLocation, width, height, azDragIconBoundsScratch);
        }
        return new AzDragFocusResult(
            entry,
            new RectF(azDragIconBoundsScratch),
            outlineVisual,
            hasOutlineBounds ? new RectF(azDragOutlineBoundsScratch) : null,
            launchView,
            edge,
            pageLeft,
            pageRight
        );
    }

    @Nullable
    private FocusOutlineRenderer.Visual resolveFocusOutlineVisual(@NonNull ImageView imageView) {
        Drawable drawable = imageView.getDrawable();
        int width = imageView.getWidth();
        int height = imageView.getHeight();
        if (drawable == null || width <= 0 || height <= 0 || drawable.getBounds().isEmpty()) {
            return null;
        }
        FocusOutlineRenderer.Visual cached = focusOutlineVisualCache.get(drawable);
        if (cached != null && cached.sourceWidth == width && cached.sourceHeight == height) {
            return cached;
        }

        // Focus geometry must come from clean artwork. The display bitmap deliberately contains a
        // downward contact shadow, which would otherwise skew the alpha contour on every icon.
        Bitmap source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas sourceCanvas = new Canvas(source);
        sourceCanvas.translate(imageView.getPaddingLeft(), imageView.getPaddingTop());
        sourceCanvas.concat(imageView.getImageMatrix());
        drawCleanArtwork(drawable, drawable.getBounds(), sourceCanvas);
        return buildAndCacheFocusOutlineVisual(drawable, source);
    }

    /**
     * Same contour visual as {@link #resolveFocusOutlineVisual(ImageView)}, for callers that hold
     * only a {@link Drawable} and a target size — the floating strip's slots, which have no
     * {@code ImageView} to measure or matrix-transform against. Shares
     * {@link #focusOutlineVisualCache}, so a drawable already outlined by the apps row costs nothing
     * extra here, and the rasterised bitmap is exactly {@code sizePx} square (the strip's icon size,
     * not the screen) — the cache is what bounds how many of these accumulate.
     */
    @Nullable
    FocusOutlineRenderer.Visual resolveFocusOutlineVisual(@Nullable Drawable drawable, int sizePx) {
        if (drawable == null || sizePx <= 0) {
            return null;
        }
        FocusOutlineRenderer.Visual cached = focusOutlineVisualCache.get(drawable);
        if (cached != null && cached.sourceWidth == sizePx && cached.sourceHeight == sizePx) {
            return cached;
        }
        Bitmap source = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas sourceCanvas = new Canvas(source);
        drawCleanArtwork(drawable, new Rect(0, 0, sizePx, sizePx), sourceCanvas);
        return buildAndCacheFocusOutlineVisual(drawable, source);
    }

    /**
     * Draws clean artwork (no drop shadow) into {@code bounds}. A plain drawable's own bounds are
     * restored afterwards since a caller (the strip) may still be using it to draw the icon itself.
     */
    private static void drawCleanArtwork(@NonNull Drawable drawable, @NonNull Rect bounds,
                                         @NonNull Canvas canvas) {
        if (drawable instanceof RenderedIconDrawable) {
            RenderedIconDrawable rendered = (RenderedIconDrawable) drawable;
            Paint artworkPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(rendered.cleanArtwork, null, bounds, artworkPaint);
        } else {
            Rect savedBounds = drawable.copyBounds();
            drawable.setBounds(bounds);
            drawable.draw(canvas);
            drawable.setBounds(savedBounds);
        }
    }

    private FocusOutlineRenderer.Visual buildAndCacheFocusOutlineVisual(@NonNull Drawable drawable,
                                                                        @NonNull Bitmap source) {
        FocusOutlineRenderer.Visual built = FocusOutlineRenderer.buildVisual(
            source, getResources().getDisplayMetrics().density);
        source.recycle();
        focusOutlineVisualCache.put(drawable, built);
        return built;
    }

    /** Builds a crisp external contour from the icon alpha, including irregular icon-pack shapes. */
    @NonNull
    static Bitmap buildFocusOutlineMask(@NonNull Bitmap source, int gap, int stroke) {
        return FocusOutlineRenderer.buildFocusOutlineMask(source, gap, stroke);
    }

    /**
     * Returns the visible artwork bounds instead of the ImageButton's touch rectangle. Icon packs
     * and legacy/custom Android icons commonly include asymmetric transparent padding; using the
     * whole view makes the focus ring oversized and visibly off-center.
     */
    private void resolveVisibleIconBoundsOnScreen(@NonNull View launchView, @NonNull RectF out) {
        launchView.getLocationOnScreen(azDragViewLocation);
        out.set(
            azDragViewLocation[0],
            azDragViewLocation[1],
            azDragViewLocation[0] + launchView.getWidth(),
            azDragViewLocation[1] + launchView.getHeight()
        );
        if (!(launchView instanceof ImageView)) {
            return;
        }

        ImageView imageView = (ImageView) launchView;
        Drawable drawable = imageView.getDrawable();
        if (drawable == null) {
            return;
        }
        Rect drawableBounds = drawable.getBounds();
        if (drawableBounds.isEmpty()) {
            return;
        }

        RectF normalizedVisibleBounds = drawableVisibleBoundsCache.get(drawable);
        if (normalizedVisibleBounds == null) {
            normalizedVisibleBounds = measureDrawableVisibleBounds(drawable);
            drawableVisibleBoundsCache.put(drawable, normalizedVisibleBounds);
        }
        azDragOutlineBoundsScratch.set(
            drawableBounds.left + (normalizedVisibleBounds.left * drawableBounds.width()),
            drawableBounds.top + (normalizedVisibleBounds.top * drawableBounds.height()),
            drawableBounds.left + (normalizedVisibleBounds.right * drawableBounds.width()),
            drawableBounds.top + (normalizedVisibleBounds.bottom * drawableBounds.height())
        );
        imageView.getImageMatrix().mapRect(azDragOutlineBoundsScratch);
        azDragOutlineBoundsScratch.offset(
            azDragViewLocation[0] + imageView.getPaddingLeft(),
            azDragViewLocation[1] + imageView.getPaddingTop()
        );
        if (azDragOutlineBoundsScratch.width() > 0f && azDragOutlineBoundsScratch.height() > 0f) {
            out.set(azDragOutlineBoundsScratch);
        }
    }

    @NonNull
    private RectF measureDrawableVisibleBounds(@NonNull Drawable drawable) {
        final int scanSize = 128;
        int intrinsicWidth = drawable.getIntrinsicWidth();
        int intrinsicHeight = drawable.getIntrinsicHeight();
        float aspect = intrinsicWidth > 0 && intrinsicHeight > 0
            ? intrinsicWidth / (float) intrinsicHeight
            : 1f;
        int width = aspect >= 1f ? scanSize : Math.max(1, Math.round(scanSize * aspect));
        int height = aspect >= 1f ? Math.max(1, Math.round(scanSize / aspect)) : scanSize;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        if (drawable instanceof RenderedIconDrawable) {
            canvas.drawBitmap(((RenderedIconDrawable) drawable).cleanArtwork, null,
                new Rect(0, 0, width, height),
                new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        } else {
            Drawable scanDrawable = drawable;
            Drawable.ConstantState state = drawable.getConstantState();
            if (state != null) {
                scanDrawable = state.newDrawable(getResources()).mutate();
            }
            Rect oldBounds = new Rect(scanDrawable.getBounds());
            scanDrawable.setBounds(0, 0, width, height);
            scanDrawable.draw(canvas);
            scanDrawable.setBounds(oldBounds);
        }

        Rect visible = findVisibleAlphaBounds(bitmap);
        bitmap.recycle();
        if (visible.isEmpty()) {
            return new RectF(0f, 0f, 1f, 1f);
        }
        return new RectF(
            visible.left / (float) width,
            visible.top / (float) height,
            visible.right / (float) width,
            visible.bottom / (float) height
        );
    }

    /** Alpha threshold excludes the dock's soft icon shadow while retaining antialiased artwork. */
    @NonNull
    static Rect findVisibleAlphaBounds(@NonNull Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] visible = ArtworkFootprint.visibleBounds(pixels, width, height);
        return visible == null
            ? new Rect()
            : new Rect(visible[0], visible[1], visible[2], visible[3]);
    }

    private void approximateAzSlotIconBounds(int slot, int slotCount, @NonNull int[] rowLocation,
                                             float width, float height, @NonNull RectF out) {
        float safeSlotCount = Math.max(1, slotCount);
        float slotWidth = width / safeSlotCount;
        float cx = (slotWidth * slot) + (slotWidth * 0.5f);
        float cy = height * 0.5f;
        float size = iconSizePx();
        out.set(
            rowLocation[0] + cx - (size * 0.5f),
            rowLocation[1] + cy - (size * 0.5f),
            rowLocation[0] + cx + (size * 0.5f),
            rowLocation[1] + cy + (size * 0.5f)
        );
    }

    public boolean launchAzFocusedEntry(@Nullable AzDragFocusResult focusResult) {
        if (focusResult == null || focusResult.entry == null) {
            return false;
        }
        launchEntry(focusResult.entry, lastTerminalView, focusResult.launchView);
        removeCallbacks(azResetRunnable);
        removeCallbacks(azPostLaunchClearRunnable);
        postDelayed(azPostLaunchClearRunnable, AZ_LAUNCH_CLEAR_DELAY_MS);
        return true;
    }

    public void updateAzFocusedEntry(@Nullable AzDragFocusResult focusResult) {
        long now = SystemClock.uptimeMillis();
        if (focusResult == null || focusResult.entry == null) {
            if (azFocusedView != null && (now - azFocusLastSeenUptimeMs) <= AZ_FOCUS_LOSS_GRACE_MS) {
                return;
            }
            clearAzFocusedEntry();
            return;
        }
        String key = stableEntryKey(focusResult.entry);
        View target = focusResult.launchView;
        if (target != null) {
            target = resolvePrimaryPressTarget(target);
        }
        if (target == null || !target.isAttachedToWindow()) {
            WeakReference<View> ref = azRenderedEntryTargets.get(key);
            target = ref == null ? null : ref.get();
            if (target != null) {
                target = resolvePrimaryPressTarget(target);
            }
        }
        if (target == null || !target.isAttachedToWindow()) {
            if (azFocusedView != null && (now - azFocusLastSeenUptimeMs) <= AZ_FOCUS_LOSS_GRACE_MS) {
                return;
            }
            clearAzFocusedEntry();
            return;
        }
        azFocusLastSeenUptimeMs = now;
        if (key.equals(azFocusedEntryKey) && target == azFocusedView) {
            return;
        }
        boolean movedBetweenApps = azFocusedEntryKey != null
            && !azFocusedEntryKey.equals(key);
        clearAzFocusedEntry();
        azFocusedEntryKey = key;
        azFocusedView = target;
        if (rowHapticsEnabled && movedBetweenApps) {
            Haptics.tick(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
        }
        boolean bounce = (now - lastAzFocusBounceUptimeMs) >= AZ_FOCUS_BOUNCE_COOLDOWN_MS;
        if (bounce) lastAzFocusBounceUptimeMs = now;
        if (azFocusSink != null) azFocusSink.focus(target, bounce);
    }

    public void clearAzFocusedEntry() {
        if (azFocusedView != null && azFocusSink != null) azFocusSink.clear();
        azFocusedView = null;
        azFocusedEntryKey = null;
        azFocusLastSeenUptimeMs = 0L;
    }

    public void clearAzPreview() {
        cancelAzResetTimeout();
        cancelAzPostLaunchClear();
        clearAzFocusedEntry();
        activeAzLetter = null;
        activeAzSelection = 0;
        activeAzPageIndex = 0;
        activeAzCandidates = new ArrayList<>();
        invalidateAzRenderState();
        reloadWithInput(lastInput, lastTerminalView);
        publishPageTicks();
    }

    /**
     * Ends the A-Z preview only if one is showing. The chrome's apply calls this on every pass; a
     * row with no preview has nothing to give back, and reloading it would rebuild icons that are
     * already laid out.
     */
    public void clearAzPreviewIfShowing() {
        if (activeAzLetter == null && activeAzCandidates.isEmpty()) {
            cancelAzResetTimeout();
            cancelAzPostLaunchClear();
            clearAzFocusedEntry();
            return;
        }
        clearAzPreview();
    }

    /** How many renders the row has been asked for; a test reads it to see a call do nothing. */
    int renderRequestCountForTest() {
        return searchGeneration;
    }

    public void clearAzPreviewWithFade() {
        if (activeAzLetter == null) return;
        cancelAzResetTimeout();
        animate()
            .alpha(0.35f)
            .setDuration(120)
            .setInterpolator(new DecelerateInterpolator())
            .setListener(new AnimatorListenerAdapter() {
                private boolean cancelled;

                @Override
                public void onAnimationCancel(Animator animation) {
                    cancelled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    setListenerSafe(null);
                    // A cancel is a new touch, scrub or render reaching the row mid-fade, and it
                    // ends the fade synchronously: clearing here would pull the letter out from
                    // under a preview that is rendering it. The preview stays and times out anew.
                    if (cancelled) {
                        setAlpha(1f);
                        if (activeAzLetter != null) scheduleAzResetTimeout();
                        return;
                    }
                    activeAzLetter = null;
                    activeAzSelection = 0;
                    activeAzPageIndex = 0;
                    activeAzCandidates = new ArrayList<>();
                    invalidateAzRenderState();
                    reloadWithInput(lastInput, lastTerminalView);
                    setAlpha(0.35f);
                    animate()
                        .alpha(1f)
                        .setDuration(160)
                        .setInterpolator(new DecelerateInterpolator())
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                setListenerSafe(null);
                                setAlpha(1f);
                            }
                        })
                        .start();
                }
            })
            .start();
    }

    public void onTerminalInteraction() {
        if (activeAzLetter != null) {
            clearAzPreviewWithFade();
        }
    }

    private void scheduleAzResetTimeout() {
        cancelAzResetTimeout();
        postDelayed(azResetRunnable, 5000);
    }

    private void cancelAzResetTimeout() {
        removeCallbacks(azResetRunnable);
    }

    private void cancelAzPostLaunchClear() {
        removeCallbacks(azPostLaunchClearRunnable);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event == null) return super.dispatchTouchEvent(event);
        DockLift lift = dockLift;
        if (lift != null) {
            // The finger carrying an icon out of the row: its stream is the carry's to the end.
            routeDockLift(lift, event);
            return true;
        }
        if (swallowDockLiftStream) {
            // The carrying finger lifted while another stayed down: what is left of that stream
            // is nobody's, so the remaining finger starts nothing. A new DOWN is a new stream.
            int swallowed = event.getActionMasked();
            if (swallowed != MotionEvent.ACTION_DOWN) {
                if (swallowed == MotionEvent.ACTION_UP || swallowed == MotionEvent.ACTION_CANCEL) {
                    swallowDockLiftStream = false;
                }
                return true;
            }
            swallowDockLiftStream = false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (activeAzLetter != null) {
                scheduleAzResetTimeout();
            }
            // Always normalize row transform at new gesture start to avoid stale offsets.
            animate().cancel();
            cancelSwipePreviewAnimations();
            setListenerSafe(null);
            pageSwitchAnimating = false;
            setTranslationX(0f);
            setAlpha(1f);
            suppressContextLongPressForSwipe = false;
            swipePageDragging = false;
            // A Drawer tile drag that never heard its end (its row rebuilt under it) is over.
            drawerTileDragging = false;
            swipePagePosition = resolveCurrentSwipePagePosition();
            clearSwipePagePreview();
            setRowInteractionActive(true);
            if (swipeVelocityTracker != null) swipeVelocityTracker.recycle();
            swipeVelocityTracker = VelocityTracker.obtain();
            swipeVelocityTracker.addMovement(event);
            // A rail's host scrolls it along the axis a row pages on, so the rail leaves its host
            // free to take an up-and-down drag; a long press takes the stream back once it fires.
            ViewParent parent = getParent();
            if (parent != null && !vertical) parent.requestDisallowInterceptTouchEvent(true);
            swipeDownX = event.getX();
            swipeDownY = event.getY();
            swipeDownRawX = event.getRawX();
            swipeDownRawY = event.getRawY();
            gestureClaim = GESTURE_CLAIM_PENDING;
            quickReplyHandedOff = false;
            pageSwipeChildrenStoodDown = false;
            gestureArbiter.begin(swipeDownRawX, swipeDownRawY, captureDrawerEligibility());
        } else if (action == MotionEvent.ACTION_MOVE) {
            setRowInteractionActive(true);
            if (swipeVelocityTracker != null) swipeVelocityTracker.addMovement(event);
            if (activeAzLetter != null) {
                scheduleAzResetTimeout();
            }
            if (gestureClaim == GESTURE_CLAIM_DRAWER_DRAG) {
                if (appDrawerGestureListener != null)
                    appDrawerGestureListener.onDrawerDrag(event.getRawY());
                return true;
            }
            // A badged icon's quick reply and the drawer's pull run the same way on every edge but
            // the bottom. The DOWN decides between them: with a badge under the finger the reply
            // holds the toward-centre axis, and gives it up — from wherever the finger has got to —
            // only once the drag is long enough to be a drawer pull and nothing else.
            if (quickReplyHoldsAxis(event)) return super.dispatchTouchEvent(event);
            // A rail claims no drawer pull of its own — that runs sideways and belongs to the
            // scrolling host above it — but its pages run up and down, which is the axis its slots
            // are laid along, so the page test is told which way to look.
            if (isGestureOwnedByChild()) {
                gestureClaim = toGestureClaim(gestureArbiter.claimChild());
            } else {
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                gestureClaim = toGestureClaim(
                    gestureArbiter.evaluate(event.getRawX(), event.getRawY(), slop, vertical));
            }
            if (gestureClaim == GESTURE_CLAIM_DRAWER_DRAG) {
                beginDrawerDrag(event);
                return true;
            }
            float along = vertical
                ? event.getY() - swipeDownY : event.getX() - swipeDownX;
            if (gestureClaim == GESTURE_CLAIM_PAGE_SWIPE && TextUtils.isEmpty(lastInput.trim())) {
                suppressContextLongPressForSwipe = true;
                cancelPendingContextLongPresses();
                standChildrenDownForPageSwipe(event);
                applySwipePageDragFeedback(along);
            }
        } else if (action == MotionEvent.ACTION_UP) {
            int claim = gestureClaim;
            resetGestureClaim();
            if (claim == GESTURE_CLAIM_DRAWER_DRAG) {
                finishDrawerDrag(event, false);
                return true;
            }
            if (activeAzLetter != null) {
                scheduleAzResetTimeout();
            }
            if (swipeVelocityTracker != null) {
                swipeVelocityTracker.addMovement(event);
                swipeVelocityTracker.computeCurrentVelocity(1000);
            }
            // Along the paging axis and across it: the same two numbers whichever way the bar
            // stands, so the commit test — which wants the travel dominated by the paging axis —
            // is the one piece of arithmetic for a row and a rail alike.
            float dx = vertical
                ? event.getY() - swipeDownY : event.getX() - swipeDownX;
            float dy = vertical
                ? event.getX() - swipeDownX : event.getY() - swipeDownY;
            float vx = swipeVelocityTracker == null ? 0f
                : (vertical ? swipeVelocityTracker.getYVelocity()
                    : swipeVelocityTracker.getXVelocity());
            int committedPageDelta = DockPagingModel.commitPageDelta(dx, dy, vx,
                resolvePageSwipeCommitDistancePx(), density());
            if (pagingLogEnabled()) {
                logPaging("up along=" + dx + " across=" + dy + " v=" + vx
                    + " commit=" + committedPageDelta + " claim=" + claim
                    + " pinnedPage=" + pinnedPageIndex + " previewPage=" + swipePreviewPageIndex
                    + " animating=" + pageSwitchAnimating + " dragging=" + swipePageDragging
                    + " commitDistancePx=" + resolvePageSwipeCommitDistancePx()
                    + " axisLength=" + pageAxisLengthPx());
            }
            if (claim == GESTURE_CLAIM_PAGE_SWIPE && committedPageDelta != 0
                && TextUtils.isEmpty(lastInput.trim())) {
                int pageDelta = committedPageDelta;
                if (activeAzLetter != null) {
                    int totalPages = getAzPagesCount();
                    if (totalPages > 1) {
                        int next = DockPagingModel.wrap(activeAzPageIndex + pageDelta, totalPages);
                        if (next != activeAzPageIndex) {
                            animateAzPageSwitch(pageDelta, DockPagingModel.settleVelocityHint(dx, vx));
                            if (swipeVelocityTracker != null) {
                                swipeVelocityTracker.recycle();
                                swipeVelocityTracker = null;
                            }
                            suppressContextLongPressForSwipe = false;
                            return true;
                        }
                    }
                } else if (pinnedItemsPerPage > 0) {
                    int totalPages = getPinnedPagesCount();
                    if (totalPages > 1) {
                        int next = DockPagingModel.wrap(pinnedPageIndex + pageDelta, totalPages);
                        // Consume the gesture only when the switch was actually taken: a drop
                        // falls through to the drag-back below instead of looking committed.
                        if (next != pinnedPageIndex
                            && animatePageSwitch(pageDelta, DockPagingModel.settleVelocityHint(dx, vx))) {
                            if (swipeVelocityTracker != null) {
                                swipeVelocityTracker.recycle();
                                swipeVelocityTracker = null;
                            }
                            suppressContextLongPressForSwipe = false;
                            return true;
                        }
                    }
                }
            }
            ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
            if (swipeVelocityTracker != null) {
                swipeVelocityTracker.recycle();
                swipeVelocityTracker = null;
            }
            suppressContextLongPressForSwipe = false;
            if (!pageSwitchAnimating) {
                animateSwipePageDragBack();
            }
            setRowInteractionActive(false);
        } else if (action == MotionEvent.ACTION_CANCEL) {
            int claim = gestureClaim;
            resetGestureClaim();
            if (claim == GESTURE_CLAIM_DRAWER_DRAG) {
                finishDrawerDrag(event, true);
                return true;
            }
            ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
            if (swipeVelocityTracker != null) {
                swipeVelocityTracker.recycle();
                swipeVelocityTracker = null;
            }
            suppressContextLongPressForSwipe = false;
            if (!pageSwitchAnimating) {
                animateSwipePageDragBack();
            }
            setRowInteractionActive(false);
        } else if (gestureClaim == GESTURE_CLAIM_DRAWER_DRAG) {
            // Extra pointers during a claimed drag: swallowed rather than forwarded, so a second
            // finger cannot start a second interaction on children this stream has already
            // cancelled.
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    public void setAppDrawerGestureListener(@Nullable AppDrawerGestureListener listener) {
        appDrawerGestureListener = listener;
    }

    /**
     * The dock row's bounds in screen coordinates — the rectangle the drawer's pull-down starts
     * from, and the one the plane's seed rect has to agree with.
     */
    public void getAppsRowScreenRect(@NonNull Rect out) {
        int[] location = new int[2];
        getLocationOnScreen(location);
        out.set(location[0], location[1], location[0] + getWidth(), location[1] + getHeight());
    }

    /**
     * The eight vetoes, read once at {@code ACTION_DOWN}. Four are the row's own state and four come
     * from the host through {@link AppDrawerGestureListener}; with no listener wired the drawer can
     * never claim, which is what keeps every test and every non-launcher host on the old behaviour.
     */
    @NonNull
    private AppDrawerGestureArbiter.Eligibility captureDrawerEligibility() {
        AppDrawerGestureListener listener = appDrawerGestureListener;
        AppDrawerGestureArbiter.Pull pull = drawerPull;
        if (pull == null) {
            boolean portrait = getResources().getConfiguration().orientation
                != Configuration.ORIENTATION_LANDSCAPE;
            pull = portrait
                ? AppDrawerGestureArbiter.Pull.DOWN : AppDrawerGestureArbiter.Pull.NONE;
        }
        // A pickup state or a folder-drag hover left over from the previous gesture means the row is
        // still mid-interaction; the drawer stays out of it.
        boolean noActivePickup = activeLongPressPickupState == null && folderDragHoverIndex < 0
            && !reorderActive;
        return new AppDrawerGestureArbiter.Eligibility(
            listener != null && listener.isAppDrawerEnabled(),
            // The filtered apps row and a lingering A–Z preview used to veto the pull-down, forcing
            // the row back to pinned apps before the drawer could open. A vertical pull is
            // unambiguous over either — their page swipes stay horizontal, and the A–Z scrub itself
            // runs in its own view's touch stream — so both veto slots are permanently clear.
            true,
            true,
            pull,
            listener != null && !listener.isSurfaceEditorActive(),
            listener != null && !listener.isCommandPaletteOpen(),
            noActivePickup,
            listener != null && !listener.isAppDrawerEngaged());
    }

    /**
     * Whether a badged icon's quick reply still owns this drag, and hands the stream to the drawer
     * when it does not any more.
     *
     * <p>Only a contested edge ever gets here: on the bottom dock the two gestures point opposite
     * ways and the drawer's own test already refuses a drag running back into the dock. A drag that
     * leans along the bar falls straight through to the page swipe, so paging off a badged icon is
     * untouched.
     */
    private boolean quickReplyHoldsAxis(@NonNull MotionEvent event) {
        LongPressPickupState state = activeLongPressPickupState;
        // A rail claims no pull of its own, so it has no axis to lend and no hand-off to make:
        // both belong to the scrolling host above it, which runs this same gate.
        if (quickReplyHandedOff || drawerPull == AppDrawerGestureArbiter.Pull.NONE
            || state == null || !state.notificationBadged
            || state.menuShown || state.dragStarted
            || !NotificationSwipePolicy.contested(appsEdge)) return false;
        float dx = event.getRawX() - swipeDownRawX;
        float dy = event.getRawY() - swipeDownRawY;
        if (!NotificationSwipePolicy.holdsAxis(appsEdge, dx, dy)) return false;
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        AppDrawerGestureArbiter.Pull pull = drawerPull == null
            ? AppDrawerGestureArbiter.Pull.DOWN : drawerPull;
        if (!NotificationSwipePolicy.handsOff(appsEdge, dx, dy,
            AppDrawerPullGeometry.travelSpanPx(pull, metrics.widthPixels, metrics.heightPixels))) {
            return true;
        }
        // Past the reply's window: the peek stands down and the plane grows from here, so a badged
        // icon is never the one place on the row the drawer refuses to open from. The latch is all
        // this does — the claim below is the one path that begins a drawer drag.
        quickReplyHandedOff = true;
        state.notificationArmed = false;
        swipeDownX = event.getX();
        swipeDownY = event.getY();
        swipeDownRawX = event.getRawX();
        swipeDownRawY = event.getRawY();
        gestureArbiter.claimDrawer();
        return false;
    }

    /** The child-owned cases, read live: all three begin <em>during</em> the stream, not before it. */
    private boolean isGestureOwnedByChild() {
        // The Drawer tile picked up: its drag is the tile's, not a page swipe or a pull.
        if (drawerTileDragging) return true;
        LongPressPickupState state = activeLongPressPickupState;
        return state != null
            && (state.menuShown || state.notificationSwipeStarted || state.dragStarted);
    }

    private static int toGestureClaim(@NonNull AppDrawerGestureArbiter.Claim claim) {
        switch (claim) {
            case PAGE_SWIPE: return GESTURE_CLAIM_PAGE_SWIPE;
            case DRAWER_DRAG: return GESTURE_CLAIM_DRAWER_DRAG;
            case CHILD_OWNED: return GESTURE_CLAIM_CHILD_OWNED;
            case PENDING:
            default: return GESTURE_CLAIM_PENDING;
        }
    }

    /**
     * The children's stand-down when the row claims the stream for a page swipe: <b>exactly one</b>
     * synthetic {@code ACTION_CANCEL}, at the moment of the claim, for the same reason
     * {@link #beginDrawerDrag} sends one. The icon the finger came down on has already played its
     * press-down lift, and a committed swipe consumes the release itself — so without this the icon
     * never sees an UP, {@code animateLaunchReleaseBounce} never runs, and it is left standing
     * above the row it belongs to, scaled up, looking permanently pressed. The commit's own
     * re-render used to tidy it away, which is the only reason this was ever invisible; a render
     * that defers — the dock's first frames, and every frame of the state the row-mute fix was
     * about — leaves the ghost on screen.
     *
     * <p>The latch is what guarantees "exactly one": a drag can only enter the claim once, and a
     * second cancel would land on children that have no interaction left to cancel.
     */
    private void standChildrenDownForPageSwipe(@NonNull MotionEvent event) {
        if (pageSwipeChildrenStoodDown) return;
        pageSwipeChildrenStoodDown = true;
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        try {
            super.dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
    }

    private void resetGestureClaim() {
        gestureClaim = GESTURE_CLAIM_PENDING;
        gestureArbiter.reset();
    }

    /**
     * Hands the stream to the drawer. The order here is not cosmetic:
     *
     * <ol>
     *   <li>the long-press suppression flag goes up and the pending long-presses are cancelled, so
     *       the context menu cannot open under the plane;
     *   <li>any popup already on screen is dismissed — it is a window of its own and would outlive
     *       the row it was anchored to;
     *   <li><b>exactly one</b> synthetic {@code ACTION_CANCEL} goes down to the children. Every
     *       later event of this stream is consumed here without reaching {@code super}, so without
     *       it the pressed icon never sees an UP: {@code animateLaunchReleaseBounce} never runs and
     *       {@code activeLongPressPickupState} is left pointing at a permanently pressed view. The
     *       one-way latch is what guarantees "exactly one" — this method runs on the transition into
     *       {@link #GESTURE_CLAIM_DRAWER_DRAG}, and the claim can never re-enter it;
     *   <li>only then does the drag begin, from the <em>down</em> point rather than the current one,
     *       so the plane's progress starts at zero.
     * </ol>
     */
    private void beginDrawerDrag(@NonNull MotionEvent event) {
        suppressContextLongPressForSwipe = true;
        cancelPendingContextLongPresses();
        dismissAppContextPopup();
        dismissFolderPopup();
        dismissShortcutsPopup();
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        try {
            super.dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
        if (appDrawerGestureListener != null) {
            appDrawerGestureListener.onDrawerDragBegin(swipeDownRawY);
            // The move that crossed the claim threshold is already drawer travel. This matters on
            // the cold path: building the selected drawer content can occupy the rest of the input
            // frame, leaving UP as the next delivered event. Dropping this move then releases at
            // progress zero and makes that first otherwise-valid pull look swallowed.
            appDrawerGestureListener.onDrawerDrag(event.getRawY());
        }
    }

    /**
     * Ends a drawer drag and — the part that is easy to lose — clears
     * {@code suppressContextLongPressForSwipe}. The two places that used to clear it live further
     * down the UP and CANCEL branches, which this path returns before reaching, and a flag left up
     * makes every later long-press on the dock silently do nothing.
     */
    private void finishDrawerDrag(@NonNull MotionEvent event, boolean cancelled) {
        float velocityPxPerSec = 0f;
        if (swipeVelocityTracker != null) {
            if (!cancelled) {
                swipeVelocityTracker.addMovement(event);
                swipeVelocityTracker.computeCurrentVelocity(1000);
                velocityPxPerSec = swipeVelocityTracker.getYVelocity();
            }
            swipeVelocityTracker.recycle();
            swipeVelocityTracker = null;
        }
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
        suppressContextLongPressForSwipe = false;
        setRowInteractionActive(false);
        AppDrawerGestureListener listener = appDrawerGestureListener;
        if (listener == null) return;
        if (cancelled) {
            listener.onDrawerDragCancel();
        } else {
            // The lift is the last place the finger was. On a busy frame the moves before it arrive
            // as one late batch, or not at all before the release, and a plane settled from the
            // last move it was shown springs shut on a pull that went well past halfway.
            listener.onDrawerDrag(event.getRawY());
            listener.onDrawerDragEnd(velocityPxPerSec);
        }
    }

    /**
     * The pinned icons' exit, staggered by slot so the row empties as a wave rather than a block.
     * Each icon's ramp is offset by its index, capped at {@link #DRAWER_ICON_STAGGER_CAP} so a long
     * dock does not push the last icon's fade past the end of the transition.
     *
     * <p>This is the only thing the drawer's controller asks of the row, and the row is the only
     * writer of these properties while a transition is on screen — see
     * {@link #resetTransientVisualState()}.
     */
    @Override
    public void setDrawerTransitionProgress(float progress) {
        float p = clamp01(progress);
        drawerTransitionProgress = p;
        float lift = dp(DRAWER_ICON_EXIT_LIFT_DP);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child == null) continue;
            float stagger = DRAWER_ICON_STAGGER_STEP * Math.min(i, DRAWER_ICON_STAGGER_CAP);
            float r = AppDrawerTransitionGeometry.ramp(p,
                DRAWER_ICON_FADE_START + stagger, DRAWER_ICON_FADE_END + stagger);
            float scale = 1f + ((DRAWER_ICON_EXIT_SCALE - 1f) * r);
            child.setAlpha(1f - r);
            child.setScaleX(scale);
            child.setScaleY(scale);
            child.setTranslationY(lift * r);
        }
    }

    void reloadWithInput(String input, final TerminalView terminalView) {
        if (allApps == null || allApps.isEmpty()) {
            reloadAllApps();
        }
        if (injectedSuggestionButtons == null && appDataProvider != null && appDataProvider.hasLoadedApps()) {
            allApps = appDataProvider.getAllApps();
        }

        this.lastTerminalView = terminalView;
        String nextInput = input == null ? "" : input;
        if (!nextInput.trim().equals(lastInput.trim())) clearTerminalSearchFocus();
        this.lastInput = nextInput;
        final int requestGeneration = ++searchGeneration;
        if (activeAzLetter != null && !this.lastInput.trim().isEmpty()) {
            activeAzLetter = null;
            activeAzSelection = 0;
            activeAzPageIndex = 0;
            activeAzCandidates = new ArrayList<>();
            invalidateAzRenderState();
            cancelAzResetTimeout();
        }

        if (activeAzLetter != null) {
            List<LauncherAppEntry> candidates = appDataProvider.getAppsForLetter(activeAzLetter);
            activeAzCandidates = getUsageStatsStore().rankForAz(candidates);
            azCachedRankLetter = activeAzLetter;
            azCachedRankedCandidates = activeAzCandidates;
            renderButtons(activeAzCandidates, true);
            captureAzRenderState(activeAzLetter, activeAzPageIndex, Math.max(1, maxButtonCount), activeAzCandidates);
            return;
        }

        String trimmed = lastInput.trim();
        if (!trimmed.isEmpty()) {
            final List<LauncherAppEntry> snapshot = new ArrayList<>(allApps);
            searchExecutor.execute(() -> {
                List<LauncherAppEntry> suggestionEntries = LauncherRankingEngine.filterAndRank(snapshot, trimmed, searchTolerance);
                post(() -> {
                    if (!hostVisible || !isAttachedToWindow()) {
                        return;
                    }
                    if (requestGeneration != searchGeneration) {
                        return;
                    }
                    if (!trimmed.equals(lastInput.trim()) || activeAzLetter != null) {
                        return;
                    }
                    renderButtons(suggestionEntries, false);
                });
            });
            return;
        }

        List<LauncherAppEntry> suggestionEntries = buildPinnedOrDefaultSurface();
        renderButtons(suggestionEntries, false);
    }

    @SuppressLint("ClickableViewAccessibility")
    public void reload() {
        reloadWithInput("", null);
    }

    private List<LauncherAppEntry> buildPinnedOrDefaultSurface() {
        if (configRepository != null) {
            if (pinnedItems == null || pinnedItems.isEmpty()) {
                pinnedItems = configRepository.loadPinnedItems();
            }
            if (pinnedItems != null && !pinnedItems.isEmpty()) {
                return entriesForPinnedItems(pinnedItems);
            }
        }
        return new ArrayList<>();
    }

    /**
     * Builds the row's slots. Returns whether it actually rendered: a caller that remembers what it
     * put on screen — the A–Z preview's page fingerprint — must not remember a page that was only
     * deferred, or the repeat scrub is skipped as already shown while the row still holds the old
     * one.
     */
    private boolean renderButtons(@NonNull List<LauncherAppEntry> entries, boolean azPreview) {
        int buttonCount = Math.max(1, maxButtonCount);
        int renderStartCol = 0;
        List<PinnedItem> pinnedForSlots = new ArrayList<>();
        // Where in pinnedForSlots each drawn entry came from: a pin that does not resolve is not
        // drawn, so the drawn column and the pin's position part ways after it.
        List<Integer> drawnSlotPositions = new ArrayList<>();
        int pinnedPageOffset = 0;
        Set<String> azFreshPageEntryKeys = Collections.emptySet();

        if (azPreview) {
            int perPage = Math.max(1, maxButtonCount);
            int totalPages = getAzPagesCount();
            activeAzPageIndex = DockPagingModel.clampPage(activeAzPageIndex, totalPages);
            int offset = getAzPageStart(entries, activeAzPageIndex, perPage);
            int previousPageEnd = -1;
            if (activeAzPageIndex > 0) {
                int previousOffset = getAzPageStart(entries, activeAzPageIndex - 1, perPage);
                previousPageEnd = Math.min(entries.size(), previousOffset + perPage);
                azFreshPageEntryKeys = new HashSet<>();
            }
            List<LauncherAppEntry> pageEntries = new ArrayList<>();
            for (int i = offset; i < entries.size() && pageEntries.size() < perPage; i++) {
                LauncherAppEntry pageEntry = entries.get(i);
                pageEntries.add(pageEntry);
                if (activeAzPageIndex > 0 && i >= previousPageEnd) {
                    azFreshPageEntryKeys.add(stableEntryKey(pageEntry));
                }
            }
            entries = pageEntries;
            buttonCount = perPage;
            renderStartCol = 0;
        }

        if (!azPreview && TextUtils.isEmpty(lastInput.trim())
            && (pinnedItems == null || pinnedItems.isEmpty()) && configRepository != null) {
            // An empty list here draws the "pin your apps" hint, so it must be the store's answer,
            // not a copy the row failed to refresh.
            pinnedItems = configRepository.loadPinnedItems();
        }
        boolean pinnedSurface = !azPreview && TextUtils.isEmpty(lastInput.trim()) && pinnedItems != null && !pinnedItems.isEmpty();
        int mostUsedSlots = 0;
        if (pinnedSurface) {
            pinnedItemsPerPage = computePinnedItemsPerPage();
            int totalPages = getPinnedPagesCount();
            pinnedPageIndex = DockPagingModel.clampPage(pinnedPageIndex, totalPages);
            pinnedPageOffset = pinnedPageIndex * pinnedItemsPerPage;
            buttonCount = Math.max(1, pinnedItemsPerPage);
            // The Drawer tile takes a slot of its own beside the page's apps.
            buttonCount = com.termux.app.dock.PaletteTilePolicy.columnCount(
                Math.max(1, pinnedItemsPerPage), drawerTileActive(), paletteTileActive(),
                floatTileActive());
            if (isMostUsedDynamicPage(pinnedPageIndex)) {
                // Dynamic most-used page: render ranked apps as launch-only buttons. pinnedForSlots
                // stays empty so the render loop binds them with pinnedIndex -1 (no drag/reorder),
                // and they are never written back to pinnedItems / persisted.
                entries = new ArrayList<>(resolveMostUsedPageEntries());
            } else {
                for (int i = pinnedPageOffset; i < pinnedItems.size() && pinnedForSlots.size() < pinnedItemsPerPage; i++) {
                    PinnedItem item = pinnedItems.get(i);
                    if (item != null) pinnedForSlots.add(item);
                }
                entries = entriesForPinnedItems(pinnedForSlots, drawnSlotPositions);
                // A rail is one page, so the most-used page stands after its last pin, bound the
                // way that page is lying down: launch-only, past the pins' drawn slots.
                List<LauncherAppEntry> mostUsed = railMostUsedEntries();
                if (!mostUsed.isEmpty()) {
                    entries = new ArrayList<>(entries);
                    entries.addAll(mostUsed);
                    buttonCount += mostUsed.size();
                    mostUsedSlots = mostUsed.size();
                }
            }
        }
        if (!azPreview) {
            int[] drawn = new int[drawnSlotPositions.size()];
            for (int i = 0; i < drawn.length; i++) drawn[i] = pinnedPageOffset + drawnSlotPositions.get(i);
            drawnPinnedIndices = drawn;
        }
        // Nothing else writes the pinned row's paging. The A-Z matches, a typed line's suggestions
        // and an empty row all borrow the same slots, and each of them used to reset
        // pinnedItemsPerPage and pinnedPageIndex on its way past — so the page the icons were on
        // was lost to whatever happened to render next, and the row came back on its first page
        // with no gesture having asked for it. A surface that is not the pinned one renders its
        // own entries into its own buttonCount and leaves the row's page where the finger left it;
        // the pinned branch above is the only writer, and it clamps rather than zeroes.

        int surfaceRenderSignature = computeSurfaceRenderSignature(entries, azPreview, pinnedSurface, buttonCount);
        if (surfaceRenderSignature != 0 && surfaceRenderSignature == lastSurfaceRenderSignature && getChildCount() > 0) {
            invalidate();
            // No layout pass follows a render that changed nothing, and the ticks may have been
            // told something else since the column was last laid out: they hear what stands.
            publishPageTicks();
            // The page asked for is the page already on screen, so as far as any caller keeping
            // track of what it rendered is concerned, this rendered it.
            return true;
        }
        railMostUsedSlots = mostUsedSlots;

        resetTransientVisualState();
        folderDragHoverIndex = -1;
        reorderDiscard();
        setTranslationX(0f);
        setAlpha(1f);
        removeAllViews();
        slotIcons.clear();
        drawerTileSlot = null;
        drawerTileColumn = -1;
        drawerTileAppSlots = 0;
        paletteTileSlot = null;
        paletteTileColumn = -1;
        floatTileSlot = null;
        floatTileColumn = -1;
        tileRowAppViews.clear();
        pageAppViews.clear();
        // The still tiles, on every pinned page lying down: each in its own column, the page's
        // app slots keeping their order around them.
        boolean drawerTileRow = pinnedSurface && drawerTileActive() && drawerTilePlace != null;
        boolean tileRow = drawerTileRow
            || (pinnedSurface && (paletteTileActive() || floatTileActive()));
        int homeAppSlots = tileRow ? Math.max(1, pinnedItemsPerPage) : 0;
        int[] stillColumns = tileRow ? tileColumns(homeAppSlots) : new int[] {-1, -1, -1};
        int homeColumn = drawerTileRow ? stillColumns[0] : -1;
        int paletteHomeColumn = tileRow ? stillColumns[1] : -1;
        int floatHomeColumn = tileRow ? stillColumns[2] : -1;
        clearAzFocusedEntry();
        clearTerminalSearchFocus();
        lastAzResolvedSlot = -1;
        launchTargetViews.clear();
        launchTargetViewsByPackage.clear();
        azRenderedSlotEntries.clear();
        azRenderedEntryTargets.clear();
        azRenderedSlotCount = 0;
        azPreviewRendered = azPreview;
        if (!azPreview) {
            invalidateAzRenderState();
        }

        setColumnCount(vertical ? 1 : buttonCount);
        setRowCount(vertical ? Math.max(1, buttonCount) : 1);
        if (azPreview) {
            azRenderedSlotCount = buttonCount;
        }

        boolean[] usedColumns = new boolean[Math.max(1, buttonCount)];
        int[] azPriorityColumns = null;
        if (azPreview) {
            int preferredCenter = buttonCount / 2;
            if (activeAzLetter != null) {
                preferredCenter = clamp(Math.round(computeAzAnchorPosition(activeAzLetter, buttonCount)), 0, buttonCount - 1);
            }
            azPriorityColumns = buildAzPriorityColumnsAround(preferredCenter, buttonCount);
        }
        for (int col = 0; col < entries.size() && col < buttonCount; col++) {
            LauncherAppEntry entry = entries.get(col);
            View view = createEntryButton(entry);
            int renderCol = azPreview && azPriorityColumns != null
                ? azPriorityColumns[col]
                : tileRow
                    ? com.termux.app.dock.PaletteTilePolicy.slotOf(col, homeColumn,
                        paletteHomeColumn, floatHomeColumn, homeAppSlots)
                    : (renderStartCol + col);
            LayoutParams param = createSlotParams(renderCol);
            view.setLayoutParams(param);
            if (azPreview && activeAzPageIndex > 0 && !azFreshPageEntryKeys.isEmpty()
                && !azFreshPageEntryKeys.contains(stableEntryKey(entry))) {
                view.setAlpha(0.38f);
            }

            if (!azPreview && col < drawnSlotPositions.size()) {
                // The column's own pin, never the one at the same column of the stored list: with
                // an unresolved pin before it, that is the neighbour, and Unpin, a drag or a new
                // icon would land on the neighbour (the Terminal entry, when it sat first).
                int slotPosition = drawnSlotPositions.get(col);
                final int pinnedIndex = pinnedPageOffset + slotPosition;
                final PinnedItem pinnedItem = pinnedForSlots.get(slotPosition);
                if (pinnedItem instanceof PinnedFolderItem) {
                    view = createFolderPreviewButton((PinnedFolderItem) pinnedItem);
                    view.setLayoutParams(param);
                    View.OnClickListener openFolder = v -> showFolderPopup((PinnedFolderItem) pinnedItem, v);
                    view.setOnClickListener(openFolder);
                    View pressTarget = resolvePrimaryPressTarget(view);
                    pressTarget.setOnClickListener(openFolder);
                    bindFolderContextLongPress(pressTarget, (PinnedFolderItem) pinnedItem, pinnedIndex, true);
                } else {
                    View pressTarget = resolvePrimaryPressTarget(view);
                    bindAppContextLongPress(pressTarget, entry, pinnedIndex, null, null, true);
                    // The lifted pin's slot stays hidden in every drawing during its lift, and
                    // the lift keeps hold of this one, so its end shows the slot on screen.
                    DockLift lift = dockLift;
                    if (lift != null && pinnedItem == lift.pin) lift.source.hide(view);
                }
            } else {
                View pressTarget = resolvePrimaryPressTarget(view);
                bindAppContextLongPress(pressTarget, entry, -1, null, null, false);
            }

            View dragTarget = resolvePrimaryPressTarget(view);
            if (!azPreview && !TextUtils.isEmpty(lastInput.trim())) {
                terminalSearchEntries.add(entry);
                terminalSearchTargets.add(dragTarget);
            }
            if (azPreview && renderCol >= 0 && renderCol < buttonCount) {
                azRenderedSlotEntries.put(renderCol, entry);
                azRenderedEntryTargets.put(stableEntryKey(entry), new WeakReference<>(dragTarget));
            }

            addView(view);
            if (tileRow && !azPreview) tileRowAppViews.add(view);
            if (!azPreview && col < drawnSlotPositions.size()) pageAppViews.add(view);
            if (renderCol >= 0 && renderCol < usedColumns.length) {
                usedColumns[renderCol] = true;
            }
        }
        if (tileRow) drawerTileAppSlots = homeAppSlots;

        if (drawerTileRow && homeColumn >= 0 && homeColumn < buttonCount) {
            View tile = createDrawerTileButton();
            tile.setLayoutParams(createSlotParams(homeColumn));
            addView(tile);
            usedColumns[homeColumn] = true;
            drawerTileSlot = tile;
            drawerTileColumn = homeColumn;
        }

        if (pinnedSurface && paletteTileActive()) {
            int paletteColumn = paletteHomeColumn;
            if (paletteColumn >= 0 && paletteColumn < buttonCount) {
                View tile = createPaletteTileButton();
                tile.setLayoutParams(createSlotParams(paletteColumn));
                addView(tile);
                usedColumns[paletteColumn] = true;
                paletteTileSlot = tile;
                paletteTileColumn = paletteColumn;
            }
        }

        if (pinnedSurface && floatTileActive() && floatHomeColumn >= 0
            && floatHomeColumn < buttonCount) {
            View tile = createFloatTileButton();
            tile.setLayoutParams(createSlotParams(floatHomeColumn));
            addView(tile);
            usedColumns[floatHomeColumn] = true;
            floatTileSlot = tile;
            floatTileColumn = floatHomeColumn;
        }

        if (pendingPinnedMutationFeedback && !azPreview) {
            pendingPinnedMutationFeedback = false;
            post(this::animatePinnedMutationFeedback);
        }

        // A rail with nothing pinned is simply not there: its host is taken down, so there is no
        // band to write an invitation across the way the bottom row has.
        boolean showEmptyPinnedHint = !vertical
            && !azPreview
            && TextUtils.isEmpty(lastInput.trim())
            && (pinnedItems == null || pinnedItems.isEmpty())
            && entries.isEmpty();

        if (showEmptyPinnedHint) {
            TextView hint = new TextView(getContext()) {
                @Override public void onVisibilityAggregated(boolean isVisible) {
                    super.onVisibilityAggregated(isVisible);
                    setPinnedHintShimmerRunning(isVisible);
                }
            };
            hint.setText(R.string.termux_app_launcher_empty_pinned_hint);
            hint.setTextColor(resolvePinnedHintBaseColor());
            hint.setTextSize(11f);
            hint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            hint.setLetterSpacing(0.03f);
            hint.setGravity(Gravity.CENTER);
            hint.setSingleLine(true);
            hint.setPadding(dp(6), 0, dp(6), 0);
            hint.setAlpha(PINNED_HINT_ALPHA);
            GridLayout.LayoutParams hintParams = createSlotParams(0);
            hintParams.columnSpec = GridLayout.spec(0, Math.max(1, buttonCount), 1f);
            hintParams.width = 0;
            hint.setLayoutParams(hintParams);
            hint.setOnLongClickListener(v -> {
                openPinEditor();
                return true;
            });
            applyPinnedHintShimmer(hint);
            addView(hint);
            for (int i = 1; i < buttonCount; i++) {
                ImageButton filler = new ImageButton(getContext(), null, android.R.attr.buttonBarButtonStyle);
                filler.setVisibility(INVISIBLE);
                filler.setLayoutParams(createSlotParams(i));
                addView(filler);
            }
        } else if (!vertical) {
            // Only a row needs fillers: its slots are a share of a fixed width, so an empty one
            // still has to be claimed or the icons stop being space-between. A column's slots are
            // a fixed length each and simply stop where the icons do.
            for (int i = 0; i < buttonCount; i++) {
                if (usedColumns[i]) continue;
                ImageButton filler = new ImageButton(getContext(), null, android.R.attr.buttonBarButtonStyle);
                filler.setVisibility(VISIBLE);
                filler.setAlpha(0f);
                filler.setLayoutParams(createSlotParams(i));
                // An empty slot is the dock's frame: a hold there opens the dock's popup
                // (editor-redesign §3), which a long-click of its own here would shut out.
                filler.setLongClickable(false);
                addView(filler);
            }
        }

        // Between items the bar is the dock's frame, whose hold opens the dock's popup
        // (editor-redesign §3); the bar keeps no long-press of its own.
        setOnLongClickListener(null);
        setLongClickable(false);
        setOnDragListener(azPreview ? null : this::handlePinnedBarDragEvent);
        if (!terminalSearchEntries.isEmpty()) {
            terminalSearchFocusIndex = 0;
            applyTerminalSearchFocusOutline();
        }
        if (overflowInteractionListener != null) {
            overflowInteractionListener.onOverflowInteractionChanged(rowInteractionActive);
        }
        lastSurfaceRenderSignature = surfaceRenderSignature;
        requestLayout();
        invalidate();
        return true;
    }

    public int getTerminalSearchResultCount() {
        return terminalSearchEntries.size();
    }

    public boolean moveTerminalSearchFocus(int delta) {
        int count = terminalSearchEntries.size();
        if (count == 0) return false;
        int previousFocusIndex = terminalSearchFocusIndex;
        terminalSearchFocusIndex = Math.floorMod(terminalSearchFocusIndex + delta, count);
        if (rowHapticsEnabled && RowHapticTickHelper.isBoundaryCrossing(
            previousFocusIndex, terminalSearchFocusIndex)) {
            Haptics.tick(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
        }
        applyTerminalSearchFocusOutline();
        return true;
    }

    public void setRowHapticsEnabled(boolean enabled) {
        rowHapticsEnabled = enabled;
    }

    /**
     * Whether row haptics are on, so a letter tick raised by a surface the dock does not own — the
     * drawer's A-Z column — honours the same preference as the dock's own A-Z row instead of keeping
     * a second copy of it.
     */
    public boolean isRowHapticsEnabled() {
        return rowHapticsEnabled;
    }

    public boolean launchFocusedTerminalSearchEntry() {
        int index = terminalSearchFocusIndex;
        if (index < 0 || index >= terminalSearchEntries.size()) return false;
        LauncherAppEntry entry = terminalSearchEntries.get(index);
        View source = index < terminalSearchTargets.size() ? terminalSearchTargets.get(index) : null;
        clearTerminalSearchFocus();
        launchEntry(entry, lastTerminalView, source);
        return true;
    }

    public void clearTerminalSearchFocus() {
        for (ValueAnimator animator : new ArrayList<>(terminalFocusOutlineAnimators.values())) {
            if (animator != null) animator.cancel();
        }
        terminalFocusOutlineAnimators.clear();
        terminalFocusOutlineDirections.clear();
        terminalFocusOutlineDrawables.clear();
        for (View target : terminalSearchTargets) {
            if (target != null) target.setForeground(null);
        }
        terminalSearchEntries.clear();
        terminalSearchTargets.clear();
        terminalSearchFocusIndex = -1;
    }

    private void applyTerminalSearchFocusOutline() {
        int accent = FocusOutlineRenderer.resolveAccent(this);
        for (int i = 0; i < terminalSearchTargets.size(); i++) {
            View target = terminalSearchTargets.get(i);
            if (target == null) continue;
            if (i != terminalSearchFocusIndex) {
                animateTerminalFocusOutline(target, false, null);
                continue;
            }
            if (!(target instanceof ImageView)) continue;
            if (target.getWidth() <= 0 || target.getHeight() <= 0) {
                // Focus is applied while the row is still being built; wait for real image-matrix
                // bounds instead of flashing a geometrically different fallback outline.
                final int focusAtPost = terminalSearchFocusIndex;
                target.post(() -> {
                    if (terminalSearchFocusIndex == focusAtPost) applyTerminalSearchFocusOutline();
                });
                continue;
            }
            FocusOutlineRenderer.Visual visual = resolveFocusOutlineVisual((ImageView) target);
            if (visual == null) continue;
            FocusOutlineRenderer.OutlineDrawable outline = terminalFocusOutlineDrawables.get(target);
            if (outline == null) {
                outline = new FocusOutlineRenderer.OutlineDrawable(visual, accent);
                terminalFocusOutlineDrawables.put(target, outline);
            }
            animateTerminalFocusOutline(target, true, outline);
        }
    }

    private void animateTerminalFocusOutline(@NonNull View target, boolean incoming,
                                             @Nullable FocusOutlineRenderer.OutlineDrawable requested) {
        FocusOutlineRenderer.OutlineDrawable outline = requested != null
            ? requested : terminalFocusOutlineDrawables.get(target);
        if (outline == null) return;

        ValueAnimator running = terminalFocusOutlineAnimators.get(target);
        if (running != null) {
            // Posted layout retries keep the existing transition; a real direction reversal starts
            // from the drawable's current alpha/scale instead of guessing direction from geometry.
            Boolean runningIncoming = terminalFocusOutlineDirections.get(target);
            if (runningIncoming != null && runningIncoming == incoming) return;
            terminalFocusOutlineAnimators.remove(target);
            terminalFocusOutlineDirections.remove(target);
            running.cancel();
        }

        if (incoming && target.getForeground() != outline) {
            outline.setFocusAlpha(0f);
            outline.setFocusScale(1.04f);
            target.setForeground(outline);
            target.setForegroundGravity(Gravity.FILL);
        } else if (!incoming && target.getForeground() != outline) {
            return;
        }

        if (!FocusOutlineRenderer.animationsEnabled(getContext())) {
            terminalFocusOutlineDirections.remove(target);
            outline.setFocusAlpha(incoming ? 1f : 0f);
            outline.setFocusScale(incoming ? 1f : 0.96f);
            if (!incoming && target.getForeground() == outline) target.setForeground(null);
            return;
        }

        final float startAlpha = outline.getFocusAlpha();
        final float startScale = outline.getFocusScale();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        terminalFocusOutlineAnimators.put(target, animator);
        terminalFocusOutlineDirections.put(target, incoming);
        animator.setDuration(160L);
        animator.setInterpolator(new DecelerateInterpolator(1.45f));
        animator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            outline.setFocusAlpha(lerp(startAlpha, incoming ? 1f : 0f, progress));
            outline.setFocusScale(incoming
                ? FocusOutlineRenderer.incomingScale(startScale, progress)
                : lerp(startScale, 0.96f, progress));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (terminalFocusOutlineAnimators.get(target) != animation) return;
                terminalFocusOutlineAnimators.remove(target);
                terminalFocusOutlineDirections.remove(target);
                outline.setFocusAlpha(incoming ? 1f : 0f);
                outline.setFocusScale(incoming ? 1f : 0.96f);
                if (!incoming && target.getForeground() == outline) target.setForeground(null);
            }
        });
        animator.start();
    }

    private void animatePinnedMutationFeedback() {
        animate().cancel();
        setPivotX(getWidth() * 0.5f);
        setPivotY(getHeight() * 0.5f);
        setScaleX(0.986f);
        setScaleY(0.986f);
        setAlpha(0.9f);
        animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(new DecelerateInterpolator())
            .start();
    }

    private int computeSurfaceRenderSignature(
        @NonNull List<LauncherAppEntry> entries,
        boolean azPreview,
        boolean pinnedSurface,
        int buttonCount
    ) {
        int signature = 17;
        signature = (31 * signature) + (azPreview ? 1 : 0);
        signature = (31 * signature) + (pinnedSurface ? 1 : 0);
        signature = (31 * signature) + (bandW ? 1 : 0);
        signature = (31 * signature) + DockIconCache.RENDER_PIPELINE_VERSION;
        signature = (31 * signature) + Float.floatToIntBits(iconScale);
        // The axis, and the row height only while there is a row: the dock keeps pushing its own
        // row height at a bar standing on a side, and that must not read as a new surface.
        signature = (31 * signature) + (vertical ? 1 : 0);
        signature = (31 * signature) + restHeightPx();
        // The icon the dock handed over, which outranks the hint whenever it is set.
        signature = (31 * signature) + (vertical ? 0 : dockIconSizePx);
        signature = (31 * signature) + Math.max(1, buttonCount);
        // Where the still tiles stand moves every slot after them.
        signature = (31 * signature) + (drawerTileActive() ? drawerTilePlace.hashCode() + 1 : 0);
        signature = (31 * signature) + (paletteTileActive() ? paletteTileStoredColumn + 2 : 0);
        signature = (31 * signature) + (floatTileActive() ? 1 : 0);
        signature = (31 * signature) + pinnedPageIndex;
        signature = (31 * signature) + activeAzPageIndex;
        signature = (31 * signature) + lastInput.trim().hashCode();
        int limit = Math.min(entries.size(), Math.max(1, buttonCount));
        for (int i = 0; i < limit; i++) {
            signature = (31 * signature) + stableEntryKey(entries.get(i)).hashCode();
        }
        signature = (31 * signature) + entries.size();
        return signature;
    }

    @NonNull
    private static int[] buildAzPriorityColumnsAround(int center, int count) {
        int safeCount = Math.max(1, count);
        int[] order = new int[safeCount];
        int cursor = 0;
        int anchoredCenter = Math.max(0, Math.min(safeCount - 1, center));
        order[cursor++] = anchoredCenter;
        for (int offset = 1; cursor < safeCount; offset++) {
            int right = anchoredCenter + offset;
            if (right < safeCount) {
                order[cursor++] = right;
                if (cursor >= safeCount) break;
            }
            int left = anchoredCenter - offset;
            if (left >= 0) {
                order[cursor++] = left;
            }
        }
        return order;
    }

    /**
     * The empty-dock hint's slow colour breath. It runs only while the hint is actually on screen —
     * the dock is rebuilt often and the hint is a child of every rebuild, so an animator started
     * on creation and left to loop repainted a hidden row forever — and not at all when the user
     * has asked for a still launcher (lazy mode, or a zero animator scale).
     */
    private void applyPinnedHintShimmer(@NonNull TextView hintView) {
        if (mPinnedHintShimmer != null) {
            mPinnedHintShimmer.cancel();
            mPinnedHintShimmer = null;
        }
        if (!shouldAnimatePinnedHint()) return;
        // The pulse is the view's alpha on a hardware layer, never the text colour. A text colour
        // that changes every frame gives the renderer's glyph cache a new blob key per frame for
        // the same text, and after a few minutes of an empty dock every text draw in the window
        // walks that pile: the frame rate collapses and a drawer pull or a keyboard swipe freezes
        // mid-transition. A plain TextView applies alpha to its paint, which is the same new key;
        // the layer composites the alpha and leaves the cached glyphs alone.
        hintView.setTextColor(resolvePinnedHintBaseColor());
        hintView.setLayerType(LAYER_TYPE_HARDWARE, null);
        ValueAnimator shimmer = ValueAnimator.ofFloat(PINNED_HINT_ALPHA, PINNED_HINT_PULSE_ALPHA,
            PINNED_HINT_ALPHA);
        shimmer.setDuration(3200L);
        shimmer.setRepeatCount(ValueAnimator.INFINITE);
        shimmer.setRepeatMode(ValueAnimator.RESTART);
        shimmer.addUpdateListener(animation -> hintView.setAlpha((Float) animation.getAnimatedValue()));
        hintView.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                // onVisibilityAggregated starts it once the row is actually shown.
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                shimmer.cancel();
                v.setLayerType(LAYER_TYPE_NONE, null);
                if (mPinnedHintShimmer == shimmer) mPinnedHintShimmer = null;
            }
        });
        mPinnedHintShimmer = shimmer;
    }

    private void setPinnedHintShimmerRunning(boolean running) {
        ValueAnimator shimmer = mPinnedHintShimmer;
        if (shimmer == null) return;
        if (running) {
            if (!shimmer.isStarted()) shimmer.start();
            else if (shimmer.isPaused()) shimmer.resume();
        } else if (shimmer.isStarted() && !shimmer.isPaused()) {
            shimmer.pause();
        }
    }

    private boolean shouldAnimatePinnedHint() {
        if (!ValueAnimator.areAnimatorsEnabled()) return false;
        try {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(getContext(), false);
            return preferences == null || !preferences.isLazyModeEnabled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** The one live empty-dock hint animator; a rebuilt dock replaces it. */
    @Nullable private ValueAnimator mPinnedHintShimmer;
    /** The empty-dock hint's resting alpha, and the brighter one its pulse passes through. */
    private static final float PINNED_HINT_ALPHA = 0.6f;
    private static final float PINNED_HINT_PULSE_ALPHA = 1f;

    private int resolvePinnedHintBaseColor() {
        return blendColors(inheritedTintColor, resolveLauncherTextColor(), 0.58f);
    }

    private static int blendColors(int from, int to, float ratio) {
        float clamped = Math.max(0f, Math.min(1f, ratio));
        int fromA = (from >> 24) & 0xFF;
        int fromR = (from >> 16) & 0xFF;
        int fromG = (from >> 8) & 0xFF;
        int fromB = from & 0xFF;
        int toA = (to >> 24) & 0xFF;
        int toR = (to >> 16) & 0xFF;
        int toG = (to >> 8) & 0xFF;
        int toB = to & 0xFF;
        int outA = Math.round(fromA + ((toA - fromA) * clamped));
        int outR = Math.round(fromR + ((toR - fromR) * clamped));
        int outG = Math.round(fromG + ((toG - fromG) * clamped));
        int outB = Math.round(fromB + ((toB - fromB) * clamped));
        return (outA << 24) | (outR << 16) | (outG << 8) | outB;
    }

    /** Always-on glass-dock icon treatment, cached across resting and swipe-preview rendering. */
    @Nullable
    private Drawable iconForDisplay(@NonNull LauncherAppEntry entry, int sizePx) {
        return iconCache.icon(entry, sizePx);
    }

    /**
     * The same rendered, cached icon the dock draws, at an arbitrary size. Sharing the cache is the
     * point: keys already carry the pixel size, so a drawer cell and a dock icon of the same size
     * are literally the same drawable instance.
     */
    @Nullable
    public Drawable getRenderedIcon(@NonNull LauncherAppEntry entry, int sizePx) {
        return iconForDisplay(entry, sizePx);
    }

    /**
     * Shows {@code entry}'s rendered icon in {@code view} without rendering on the main thread: at
     * once when the cache holds it, otherwise as a quiet tile the icon fades in over once the
     * worker has rendered it. The drawer's cells and the dock's buttons bind through here;
     * {@link #getRenderedIcon} stays for callers that need the drawable in hand, such as a drag.
     *
     * @return true when the icon was bound now
     */
    public boolean bindRenderedIcon(@NonNull ImageView view, @NonNull LauncherAppEntry entry,
                                    int sizePx) {
        if (sizePx <= 0) {
            AsyncIconBinder.cancel(view);
            view.setImageDrawable(iconForDisplay(entry, sizePx));
            return true;
        }
        return iconBinder.bind(view, entry, sizePx, entry.icon);
    }

    /**
     * {@link #bindRenderedIcon} for a view that is already showing this entry at another size:
     * what it shows stays up until the icon at {@code sizePx} is rendered, instead of giving way
     * to a tile on every frame of a size drag.
     */
    private void rebindRenderedIcon(@NonNull ImageView view, @NonNull LauncherAppEntry entry,
                                    int sizePx) {
        if (sizePx <= 0) {
            bindRenderedIcon(view, entry, sizePx);
            return;
        }
        iconBinder.rebind(view, entry, sizePx, entry.icon);
    }

    /**
     * Renders {@code entries} at {@code sizePx} on the worker ahead of their cells, so a page
     * about to be shown binds from the cache. Capped at {@link AsyncIconBinder#MAX_PREFETCH}.
     */
    public void prefetchRenderedIcons(@NonNull List<LauncherAppEntry> entries, int sizePx) {
        iconBinder.prefetch(entries, sizePx);
    }

    /**
     * The tile an icon shows while it is rendered: the launcher's own on-surface tone, which the
     * scheme chrome already drives, at a low alpha so it reads as a quiet stand-in on any glass.
     */
    private int iconTileColor() {
        return withAlphaComponent(getLauncherTextColor(), 0x1F);
    }

    /** Read-only budget shared by dock and drawer rendered icons. */
    public int getRenderedIconCacheBudgetBytes() {
        return iconCache.budgetBytes();
    }

    private View createEntryButton(@NonNull LauncherAppEntry entry) {
        NotificationBadgeFrame shell = new NotificationBadgeFrame(getContext(), notificationBadgeStyle);
        shell.setBadgePackages(Collections.singleton(entry.appRef.packageName));
        shell.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shell.setClipChildren(false);
        shell.setClipToPadding(false);

        ImageButton imageButton = new ImageButton(getContext());
        int size = iconSizePx();
        bindRenderedIcon(imageButton, entry, size);
        // Fit rather than centre-inside: while a resize waits for the icon at its new size, the
        // one it has is stretched to the new box instead of standing at its old size inside it.
        imageButton.setScaleType(ImageButton.ScaleType.FIT_CENTER);
        imageButton.setAdjustViewBounds(true);
        imageButton.setPadding(0, 0, 0, 0);
        imageButton.setBackgroundColor(0x00000000);
        imageButton.setLayoutParams(new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        imageButton.setMinimumHeight(size);
        imageButton.setMinimumWidth(size);
        applyAppIconColorFilter(imageButton);
        imageButton.setOnClickListener(v -> launchEntryFromTouch(v, entry, lastTerminalView));
        imageButton.setContentDescription(entry.label);
        registerLaunchTarget(entry.appRef, imageButton);
        shell.addView(imageButton);
        slotIcons.add(new SlotIcon(shell, imageButton, imageButton, entry, null, null, null));
        return shell;
    }

    /**
     * One built slot's icon, so a new icon size resizes the slot in place instead of rebuilding
     * the row. Holds the views it sizes and the entries their artwork is rendered from; dropped
     * with the slots by the next render.
     */
    private final class SlotIcon {
        /** The slot the row holds; one a folder replaced before it was added is never resized. */
        @NonNull final View slot;
        /** The box the icon is: the app's button, or a folder's round shell. */
        @NonNull final View box;
        /** A single app's button and its entry; null for a folder. */
        @Nullable final ImageView image;
        @Nullable final LauncherAppEntry entry;
        /** A folder's minis and their entries, index for index, and its overflow count. */
        @Nullable final List<ImageView> minis;
        @Nullable final List<LauncherAppEntry> miniEntries;
        @Nullable final View overflow;

        SlotIcon(@NonNull View slot, @NonNull View box, @Nullable ImageView image,
                 @Nullable LauncherAppEntry entry, @Nullable List<ImageView> minis,
                 @Nullable List<LauncherAppEntry> miniEntries, @Nullable View overflow) {
            this.slot = slot;
            this.box = box;
            this.image = image;
            this.entry = entry;
            this.minis = minis;
            this.miniEntries = miniEntries;
            this.overflow = overflow;
        }

        /** The slot at {@code sizePx}; nothing at all when it already is that size. */
        void resize(int sizePx) {
            if (!setSquareSize(box, sizePx))
                return;
            if (image != null && entry != null) {
                image.setMinimumWidth(sizePx);
                image.setMinimumHeight(sizePx);
                rebindRenderedIcon(image, entry, sizePx);
            }
            if (minis != null && miniEntries != null) {
                int miniSize = folderMiniIconSizePx(sizePx);
                for (int i = 0; i < minis.size() && i < miniEntries.size(); i++) {
                    if (setSquareSize(minis.get(i), miniSize))
                        rebindRenderedIcon(minis.get(i), miniEntries.get(i), miniSize);
                }
                if (overflow != null)
                    setSquareSize(overflow, miniSize);
            }
        }
    }

    /** Sizes a view's box square, comparing first; true when it changed. */
    private static boolean setSquareSize(@NonNull View view, int sizePx) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params == null || (params.width == sizePx && params.height == sizePx))
            return false;
        params.width = sizePx;
        params.height = sizePx;
        view.setLayoutParams(params);
        return true;
    }

    /** The slots the last render built, for {@link #resizeSlotIcons}. */
    private final List<SlotIcon> slotIcons = new ArrayList<>();
    /** One resize per frame however many of the dock's figures changed in it. */
    private boolean slotIconResizePosted;
    private final Runnable slotIconResizeRunnable = () -> {
        slotIconResizePosted = false;
        resizeSlotIcons();
    };

    /**
     * Asks for the built slots to take the current icon size on the next frame. Posted rather
     * than done here because the dock's setters can be reached from inside a layout pass, which
     * must not change layout params, and because a drag frame changes the icon, the hint and the
     * scale together: one pass serves them all.
     */
    private void scheduleSlotIconResize() {
        if (vertical || slotIconResizePosted || slotIcons.isEmpty())
            return;
        slotIconResizePosted = true;
        postOnAnimation(slotIconResizeRunnable);
    }

    /**
     * The built slots at the size the row's icons are now: each box resized and its artwork
     * rebound at that size, the old artwork standing in until the new one is rendered. A slot
     * already that size is left alone, so the pass costs nothing when only the band moved.
     */
    private void resizeSlotIcons() {
        if (vertical)
            return;
        int sizePx = iconSizePx();
        if (sizePx <= 0)
            return;
        for (SlotIcon icon : slotIcons) {
            if (icon.slot.getParent() == this)
                icon.resize(sizePx);
        }
    }

    /** A folder's mini icons, two to a side of its round shell. */
    private int folderMiniIconSizePx(int shellSizePx) {
        return Math.max(dp(9), Math.round(shellSizePx * 0.42f));
    }

    /**
     * One slot's box. Lying down the slots share the row's width evenly and take its whole height,
     * which is what makes the icons space-between; standing up they share the column's width and
     * take a fixed slice of its length each ({@code DockLayoutPolicy.railSlotLengthPx}), so a rail
     * with more icons than the screen is tall scrolls instead of squeezing them.
     */
    private LayoutParams createSlotParams(int index) {
        LayoutParams param = new GridLayout.LayoutParams();
        param.setMargins(0, 0, 0, 0);
        if (vertical) {
            param.width = ViewGroup.LayoutParams.MATCH_PARENT;
            param.height = railSlotLengthPx();
            param.columnSpec = GridLayout.spec(0, GridLayout.FILL, 1f);
            // TOP rather than FILL: a column's slots are a fixed pitch, and FILL hands the slack
            // between the last icon and the bottom of the rail to the last slot, which then
            // stretched to the whole remaining height.
            param.rowSpec = GridLayout.spec(index, GridLayout.TOP);
            return param;
        }
        param.width = 0;
        param.height = ViewGroup.LayoutParams.MATCH_PARENT;
        param.columnSpec = GridLayout.spec(index, GridLayout.FILL, 1f);
        param.rowSpec = GridLayout.spec(0, GridLayout.FILL, 1f);
        return param;
    }

    /**
     * How much of the rail's axis one icon takes, as the dock handed it: the icon, and its air
     * above and below. Zero while it has handed none.
     */
    private int railSlotLengthPx() {
        return dockRailSlotLengthPx;
    }

    /**
     * One rail icon, across the rail, as the dock handed it. Zero while it has handed none, and a
     * rail with no size draws no icons.
     */
    private int railIconSizePx() {
        return dockRailIconPx;
    }

    /**
     * The rail's icon and slot length, standing up. The activity hands them over with the rest of
     * the dock's answer ({@link #setDockLayout}); a rail with no dock behind it, as the tests build
     * one, is handed them here.
     */
    void setDockRailSizePx(int iconPx, int slotLengthPx) {
        int icon = Math.max(0, iconPx);
        int slot = Math.max(0, slotLengthPx);
        if (icon == dockRailIconPx && slot == dockRailSlotLengthPx) return;
        dockRailIconPx = icon;
        dockRailSlotLengthPx = slot;
        if (!vertical) return;
        invalidateRenderedIconCaches();
        requestLayout();
        invalidate();
    }

    /**
     * The row's rest height: the band the dock's last answer ({@link #setDockLayout}) gave the row
     * lying down, in pixels. Zero standing up, or before any answer. The stack's writer reads it
     * to place the Home side's row host; the row reads no other view's geometry to place itself.
     */
    public int restHeightPx() {
        return vertical ? 0 : dockRowHeightHintPx;
    }

    private void launchEntry(@NonNull LauncherAppEntry entry, @Nullable TerminalView terminalView) {
        launchEntry(entry, terminalView, null);
    }

    private void launchEntry(@NonNull LauncherAppEntry entry, @Nullable TerminalView terminalView, @Nullable View launchSourceView) {
        launchEntry(entry, terminalView, launchSourceView, true);
    }

    private void launchEntry(@NonNull LauncherAppEntry entry, @Nullable TerminalView terminalView,
                             @Nullable View launchSourceView, boolean playRipple) {
        if (entry.appRef.packageName.startsWith("injected.test")) {
            return;
        }
        if (playRipple) dispatchLaunchRipple(entry, launchSourceView);
        Context context = getContext();
        if (com.termux.app.x11.X11Apps.isLinuxApp(entry.appRef)
                || com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef)) {
            // A Linux app, or the launcher's own Terminal or Display entry: the launcher's runner
            // takes it, with the same bookkeeping a launch gets.
            if (!LauncherAppLauncher.launchEntry(context, entry)) return;
            if (activeAzLetter != null) clearAzPreview();
            getUsageStatsStore().recordLaunch(entry.appRef.stableId());
            invalidateMostUsedCache();
            if (terminalView != null) terminalView.clearInputLine();
            dismissFolderPopup();
            dismissAppContextPopup();
            dismissShortcutsPopup();
            return;
        }
        if (entry.appRef.clonedProfile) {
            LaunchAnimationContext launchAnimationContext = shouldUseTouchLaunchAnimation(launchSourceView)
                ? buildLaunchAnimationContext(launchSourceView)
                : null;
            Bundle options = launchAnimationContext != null ? launchAnimationContext.options : null;
            // LauncherApps answers at once; only its am fallback answers later, off main.
            LauncherAppLauncher.startProfileMainActivity(context, entry, options, (launched, later) -> {
                if (!launched) {
                    Log.w(LOG_TAG, "Failed to launch cloned/profile package " + entry.appRef.packageName
                        + " activity=" + entry.appRef.activityName + " user=" + entry.appRef.userId);
                    return;
                }
                // A late answer finds the bar as it is now; one that has left the window has
                // nothing left to tidy.
                if (later && !isAttachedToWindow()) return;
                if (activeAzLetter != null) {
                    clearAzPreview();
                }
                getUsageStatsStore().recordLaunch(entry.appRef.stableId());
                invalidateMostUsedCache();
                if (terminalView != null) {
                    terminalView.clearInputLine();
                }
                dismissFolderPopup();
                dismissAppContextPopup();
                dismissShortcutsPopup();
            });
            return;
        }
        PackageManager packageManager = context.getPackageManager();
        String activityName = entry.appRef.activityName;
        if (!TextUtils.isEmpty(activityName) && activityName.startsWith(".")) {
            activityName = entry.appRef.packageName + activityName;
        }

        Intent explicit = null;
        Intent explicitNoCategory = null;
        if (!TextUtils.isEmpty(activityName)) {
            explicit = new Intent(Intent.ACTION_MAIN);
            explicit.addCategory(Intent.CATEGORY_LAUNCHER);
            explicit.setComponent(new ComponentName(entry.appRef.packageName, activityName));

            explicitNoCategory = new Intent(Intent.ACTION_MAIN);
            explicitNoCategory.setComponent(new ComponentName(entry.appRef.packageName, activityName));
        }

        LaunchAnimationContext launchAnimationContext = shouldUseTouchLaunchAnimation(launchSourceView)
            ? buildLaunchAnimationContext(launchSourceView)
            : null;

        // The catalogue already names the component: start it as it is and ask the package
        // manager for the package's own launch intent only when that fails, rather than resolving
        // it on every tap. A Launcher3-style launch intent is exactly this explicit one.
        boolean launched = tryStartActivity(context, explicit, launchAnimationContext);
        Intent pkgDefault = null;
        if (!launched) {
            pkgDefault = packageManager.getLaunchIntentForPackage(entry.appRef.packageName);
            launched = tryStartActivity(context, pkgDefault, launchAnimationContext);
        }

        Intent resolveFallback = null;
        ComponentName resolved = null;
        if (!launched) {
            resolveFallback = new Intent(Intent.ACTION_MAIN);
            resolveFallback.addCategory(Intent.CATEGORY_LAUNCHER);
            resolveFallback.setPackage(entry.appRef.packageName);
            resolved = resolveFallback.resolveActivity(packageManager);
            if (resolved != null) {
                resolveFallback.setComponent(resolved);
            }
        }
        if (!launched && tryStartActivity(context, explicitNoCategory, launchAnimationContext)) {
            launched = true;
        } else if (!launched && resolved != null && tryStartActivity(context, resolveFallback, launchAnimationContext)) {
            launched = true;
        } else if (!launched && tryStartMainActivity(context, explicit != null ? explicit.getComponent() : null, launchAnimationContext)) {
            launched = true;
        } else if (!launched && tryStartMainActivity(context, pkgDefault != null ? pkgDefault.getComponent() : null, launchAnimationContext)) {
            launched = true;
        } else if (!launched && tryStartMainActivity(context, resolved, launchAnimationContext)) {
            launched = true;
        }
        if (!launched) {
            Intent packageMain = new Intent(Intent.ACTION_MAIN);
            packageMain.addCategory(Intent.CATEGORY_LAUNCHER);
            packageMain.setPackage(entry.appRef.packageName);
            List<android.content.pm.ResolveInfo> matches = packageManager.queryIntentActivities(packageMain, 0);
            for (android.content.pm.ResolveInfo match : matches) {
                if (match == null || match.activityInfo == null) continue;
                String pkg = match.activityInfo.packageName;
                String cls = match.activityInfo.name;
                if (TextUtils.isEmpty(pkg) || TextUtils.isEmpty(cls)) continue;
                Intent fallbackExplicit = new Intent(Intent.ACTION_MAIN);
                fallbackExplicit.addCategory(Intent.CATEGORY_LAUNCHER);
                fallbackExplicit.setComponent(new ComponentName(pkg, cls));
                if (tryStartActivity(context, fallbackExplicit, launchAnimationContext)
                    || tryStartMainActivity(context, fallbackExplicit.getComponent(), launchAnimationContext)) {
                    launched = true;
                    break;
                }
            }
        }

        if (!launched) {
            Log.w(LOG_TAG, "Failed to launch package " + entry.appRef.packageName
                + " activity=" + entry.appRef.activityName);
            return;
        }
        if (activeAzLetter != null) {
            clearAzPreview();
        }
        getUsageStatsStore().recordLaunch(entry.appRef.stableId());
        invalidateMostUsedCache();

        if (terminalView != null) {
            terminalView.clearInputLine();
        }
        dismissFolderPopup();
        dismissAppContextPopup();
        dismissShortcutsPopup();
    }

    private void launchEntryFromTouch(@NonNull View sourceView, @NonNull LauncherAppEntry entry, @Nullable TerminalView terminalView) {
        boolean touchAnimation = shouldUseTouchLaunchAnimation(sourceView);
        long launchDelay = touchAnimation ? APP_LAUNCH_TOUCH_DELAY_MS : 0L;
        dispatchLaunchRipple(entry, sourceView);
        Runnable launch = () -> launchEntry(entry, terminalView,
            touchAnimation ? sourceView : null, false);
        if (launchDelay == 0L) {
            launch.run();
        } else {
            postDelayed(launch, launchDelay);
        }
    }

    /**
     * Launches an entry on behalf of a surface the dock does not own (the app drawer grid).
     *
     * <p>Deliberately routed through {@link #launchEntryFromTouch} so the drawer inherits the whole
     * ladder — clone/work-profile branch, activity fallbacks, launch transition, ripple, usage
     * recording, popup dismissal — rather than a second, drifting copy of it.
     *
     * <p>It must <em>not</em> call {@code registerLaunchTarget}: those entries index the dock's
     * launch-animation targets by component, and a drawer cell registering itself would redirect the
     * dock's own return animation to a view that no longer exists once the drawer closes.
     *
     * @return true when the request was dispatched (the launch itself may still be deferred by the
     *     touch-launch animation delay).
     */
    public boolean launchEntryFromDrawer(@Nullable View sourceView, @Nullable LauncherAppEntry entry) {
        if (entry == null) return false;
        launchEntryFromTouch(sourceView != null ? sourceView : this, entry, lastTerminalView);
        return true;
    }

    public void setLaunchRippleListener(@Nullable LaunchRippleListener listener) {
        launchRippleListener = listener;
    }

    private void dispatchLaunchRipple(@NonNull LauncherAppEntry entry, @Nullable View sourceView) {
        if (launchRippleListener == null) return;
        Drawable icon = sourceView instanceof ImageView
            ? ((ImageView) sourceView).getDrawable() : null;
        launchRippleListener.onLaunchRipple(entry.appRef.packageName, icon, sourceView);
    }

    /**
     * Whether anything is pinned at all. The rail asks: a column with no icons claims no screen
     * edge, where the bottom row keeps its band and its invitation to pin something.
     */
    public boolean hasPinnedItems() {
        List<PinnedItem> source = configRepository != null
            ? configRepository.loadPinnedItems() : pinnedItems;
        return source != null && !source.isEmpty();
    }

    private List<LauncherAppEntry> entriesForPinnedItems(@NonNull List<PinnedItem> source) {
        return entriesForPinnedItems(source, null);
    }

    /**
     * The entries a pin list draws, in order, skipping pins that do not resolve.
     *
     * @param positions when given, receives each drawn entry's position in {@code source}
     */
    private List<LauncherAppEntry> entriesForPinnedItems(@NonNull List<PinnedItem> source,
                                                         @Nullable List<Integer> positions) {
        List<LauncherAppEntry> out = new ArrayList<>();
        if (positions != null) positions.clear();
        for (int i = 0; i < source.size(); i++) {
            PinnedItem item = source.get(i);
            LauncherAppEntry entry = null;
            if (item instanceof PinnedAppItem) {
                entry = resolvePinnedApp((PinnedAppItem) item);
            } else if (item instanceof PinnedFolderItem) {
                entry = folderSyntheticEntry((PinnedFolderItem) item);
            }
            if (entry == null) continue;
            out.add(entry);
            if (positions != null) positions.add(i);
        }
        return out;
    }

    @Nullable
    private LauncherAppEntry resolvePinnedApp(@NonNull PinnedAppItem item) {
        LauncherAppEntry entry = resolveRef(item.appRef);
        if (entry == null) {
            return entry;
        }
        com.termux.app.launcher.icon.LauncherIconStore.Artwork global = entry.icon != null
            ? com.termux.app.launcher.icon.LauncherIconStore.Artwork.kept(entry.icon)
            : LauncherAppDataProvider.getInstance(getContext()).icons().artworkDetailed(entry);
        Drawable globalArtwork = global.drawable;
        String memoKey = pinnedArtworkKey(entry, item);
        LauncherIconResolver.ResolvedIcon resolvedIcon = pinnedArtworkMemo.get(memoKey, globalArtwork);
        if (resolvedIcon == null) {
            resolvedIcon = getIconResolver().resolvePinnedDetailed(
                entry.appRef, item.iconOverride, globalArtwork, entry.iconPackArtwork);
            // A stand-in drawn while a pack is read is not remembered: its landing redraws.
            if (!resolvedIcon.provisional && !global.provisional)
                pinnedArtworkMemo.put(memoKey, globalArtwork, resolvedIcon);
        }
        Drawable pinnedIcon = resolvedIcon.drawable;
        // While the pinned treatment waits on a pack, the row shows the app's own entry: an entry
        // carrying the stand-in as its icon would have its render kept.
        if (resolvedIcon.provisional) return entry;
        if ((pinnedIcon == null || pinnedIcon == globalArtwork)
            && resolvedIcon.iconPackArtwork == entry.iconPackArtwork) {
            return entry;
        }
        return new LauncherAppEntry(entry.appRef, entry.label, pinnedIcon, resolvedIcon.iconPackArtwork);
    }

    /**
     * Everything a pinned item's artwork depends on besides the global icon it falls back to:
     * the item, its override, the icon packs in force (with their versions, through the
     * provider's identity), whether the global icon is pack artwork, and the day of the month,
     * which picks a calendar icon.
     */
    @NonNull
    private String pinnedArtworkKey(@NonNull LauncherAppEntry entry, @NonNull PinnedAppItem item) {
        LauncherAppDataProvider provider = appDataProvider != null
            ? appDataProvider : LauncherAppDataProvider.peekInstance();
        StringBuilder key = new StringBuilder(entry.appRef.stableId()).append('\n');
        if (item.iconOverride != null && item.iconOverride.isValid()) {
            key.append(item.iconOverride.iconPackPackage).append('/')
                .append(item.iconOverride.drawableName);
        }
        key.append('\n').append(provider == null ? "" : provider.iconPackIdentity())
            .append('\n').append(entry.iconPackArtwork)
            .append('\n').append(java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH));
        return key.toString();
    }

    private LauncherAppEntry folderSyntheticEntry(@NonNull PinnedFolderItem folder) {
        Drawable icon = null;
        for (PinnedAppItem folderApp : folder.apps) {
            LauncherAppEntry entry = resolvePinnedApp(folderApp);
            Drawable folderAppIcon = artworkOrNull(entry);
            if (folderAppIcon != null) {
                icon = folderAppIcon;
                break;
            }
        }
        String title = TextUtils.isEmpty(folder.title) ? "Folder" : folder.title;
        return new LauncherAppEntry(new AppRef("folder", buildFolderRenderKey(folder)), title, icon);
    }

    @NonNull
    private static String buildFolderRenderKey(@NonNull PinnedFolderItem folder) {
        StringBuilder builder = new StringBuilder(folder.id);
        builder.append('|').append(TextUtils.isEmpty(folder.title) ? "Folder" : folder.title);
        builder.append('|').append(folder.apps.size());
        for (PinnedAppItem folderApp : folder.apps) {
            builder.append('|').append(folderApp.appRef.stableId());
            if (folderApp.iconOverride != null && folderApp.iconOverride.isValid()) {
                builder.append(':').append(folderApp.iconOverride.iconPackPackage)
                    .append('/').append(folderApp.iconOverride.drawableName);
            }
        }
        return builder.toString();
    }

    @Nullable
    private LauncherAppEntry resolveRef(@NonNull AppRef ref) {
        String cacheKey = ref.stableId();
        LauncherAppEntry cached = resolvedRefCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        if (appDataProvider == null) {
            appDataProvider = LauncherAppDataProvider.getInstance(getContext());
        }
        if (!TextUtils.isEmpty(ref.activityName)) {
            LauncherAppEntry exact = appDataProvider.findByRef(ref);
            if (exact != null) {
                resolvedRefCache.put(cacheKey, exact);
                return exact;
            }
        }
        // The launcher's entries share one made-up package: the by-package fallbacks below would
        // answer a Display pin the catalogue does not list with the Terminal entry.
        if (com.termux.app.launcher.LauncherEntries.isEntry(ref)) return null;
        if (injectedSuggestionButtons == null) {
            LauncherAppEntry resolved = appDataProvider.findDefaultByPackage(ref.packageName);
            if (resolved != null) {
                resolvedRefCache.put(cacheKey, resolved);
                return resolved;
            }
        }
        ComponentName defaultComponent = null;
        Intent pkgDefault = getContext().getPackageManager().getLaunchIntentForPackage(ref.packageName);
        if (pkgDefault != null) {
            defaultComponent = pkgDefault.getComponent();
        }
        if (defaultComponent != null) {
            String defaultClassName = defaultComponent.getClassName();
            for (LauncherAppEntry entry : allApps) {
                if (entry.appRef.packageName.equals(ref.packageName)
                    && defaultClassName.equals(entry.appRef.activityName)) {
                    resolvedRefCache.put(cacheKey, entry);
                    return entry;
                }
            }
        }
        for (LauncherAppEntry entry : allApps) {
            if (entry.appRef.packageName.equals(ref.packageName)) {
                resolvedRefCache.put(cacheKey, entry);
                return entry;
            }
        }
        LauncherAppEntry built = buildEntryFromPackageManager(ref, defaultComponent);
        // An entry built with no artwork of its own (its icon was a stand-in while a pack is
        // read) is drawn through the icon store and built again next time, after the pack lands.
        if (built != null && built.icon != null) {
            resolvedRefCache.put(cacheKey, built);
        }
        return built;
    }

    @Nullable
    private LauncherAppEntry buildEntryFromPackageManager(@NonNull AppRef originalRef, @Nullable ComponentName defaultComponent) {
        PackageManager packageManager = getContext().getPackageManager();
        ComponentName component = defaultComponent;
        if (component == null && !TextUtils.isEmpty(originalRef.activityName)) {
            component = new ComponentName(originalRef.packageName, originalRef.activityName);
        }

        AppRef resolvedRef = originalRef;
        String label = originalRef.packageName;
        Drawable icon = null;
        boolean iconPackArtwork = false;
        boolean provisional = false;

        try {
            if (component != null) {
                resolvedRef = new AppRef(component.getPackageName(), component.getClassName());
                label = String.valueOf(packageManager.getActivityInfo(component, 0).loadLabel(packageManager));
                LauncherIconResolver.ResolvedIcon resolvedIcon = getIconResolver().resolveDetailed(resolvedRef, null, null);
                icon = resolvedIcon.drawable;
                iconPackArtwork = resolvedIcon.iconPackArtwork;
                provisional = resolvedIcon.provisional;
            }
        } catch (Exception ignored) {
        }

        if (icon == null) {
            try {
                label = String.valueOf(packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(originalRef.packageName, 0)
                ));
                LauncherIconResolver.ResolvedIcon resolvedIcon = getIconResolver().resolveDetailed(originalRef, null, null);
                icon = resolvedIcon.drawable;
                iconPackArtwork = resolvedIcon.iconPackArtwork;
                provisional = resolvedIcon.provisional;
            } catch (Exception ignored) {
                return null;
            }
        }

        // A stand-in is not carried on the entry, where its render would be kept: the store
        // draws it instead and keeps nothing until the pack lands.
        return new LauncherAppEntry(resolvedRef, label, provisional ? null : icon, iconPackArtwork);
    }

    @NonNull
    private LauncherIconResolver getIconResolver() {
        if (iconResolver == null) {
            iconResolver = new LauncherIconResolver(getContext());
        }
        return iconResolver;
    }

    @NonNull
    private IconPackRepository getIconPackRepository() {
        if (iconPackRepository == null) {
            iconPackRepository = IconPackRepository.getInstance(getContext());
        }
        return iconPackRepository;
    }

    private boolean tryStartMainActivity(@NonNull Context context, @Nullable ComponentName componentName, @Nullable LaunchAnimationContext animationContext) {
        if (componentName == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return false;
        }
        try {
            LauncherApps launcherApps = (LauncherApps) context.getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (launcherApps == null) {
                return false;
            }
            launcherApps.startMainActivity(
                componentName,
                Process.myUserHandle(),
                animationContext != null ? animationContext.sourceBounds : null,
                animationContext != null ? animationContext.options : null
            );
            return true;
        } catch (Throwable throwable) {
            Log.d(LOG_TAG, "startMainActivity failed for " + componentName + ": " + throwable.getMessage());
            return false;
        }
    }

    private boolean tryStartActivity(@NonNull Context context, @Nullable Intent intent, @Nullable LaunchAnimationContext animationContext) {
        if (intent == null) return false;
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            if (animationContext != null && animationContext.sourceBounds != null) {
                intent.setSourceBounds(animationContext.sourceBounds);
            }
            if (context instanceof Activity) {
                Activity activity = (Activity) context;
                if (animationContext != null && animationContext.options != null) {
                    try {
                        activity.startActivity(intent, animationContext.options);
                        return true;
                    } catch (RuntimeException optionError) {
                        Log.d(LOG_TAG, "launch options fallback for " + intent + ": " + optionError.getMessage());
                    }
                }
                activity.startActivity(intent);
            } else {
                context.startActivity(intent);
            }
            return true;
        } catch (Exception e) {
            Log.d(LOG_TAG, "launch failed for intent " + intent + ": " + e.getMessage());
            return false;
        }
    }

    @Nullable
    private LaunchAnimationContext buildLaunchAnimationContext(@Nullable View sourceView) {
        if (sourceView == null || !(getContext() instanceof Activity)) {
            return null;
        }
        Rect sourceBounds = getSourceBoundsOnScreen(sourceView);
        if (sourceBounds == null) {
            return null;
        }
        int width = Math.max(1, sourceView.getWidth());
        int height = Math.max(1, sourceView.getHeight());
        ActivityOptions options;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            options = ActivityOptions.makeClipRevealAnimation(sourceView, 0, 0, width, height);
        } else {
            options = ActivityOptions.makeScaleUpAnimation(sourceView, 0, 0, width, height);
        }
        return new LaunchAnimationContext(sourceBounds, options.toBundle());
    }

    @Nullable
    public RectF getLaunchIconBounds(@NonNull ComponentName componentName) {
        WeakReference<View> ref = launchTargetViews.get(componentName.flattenToShortString());
        if (ref == null) {
            ref = launchTargetViews.get(componentName.flattenToString());
        }
        if (ref == null) {
            ref = launchTargetViewsByPackage.get(componentName.getPackageName());
        }
        View target = ref != null ? ref.get() : null;
        if (target == null || !target.isAttachedToWindow()) {
            target = findFirstAttachedLaunchTargetForPackage(componentName.getPackageName());
        }
        if (target == null || !target.isAttachedToWindow()) {
            return null;
        }
        int[] location = new int[2];
        target.getLocationOnScreen(location);
        return new RectF(
            location[0],
            location[1],
            location[0] + target.getWidth(),
            location[1] + target.getHeight()
        );
    }

    /** Who is told that the pin editor came up and what it left behind: the first-run tour. */
    public void setPinEditorListener(@Nullable PinnedAppsEditor.Listener listener) {
        pinEditorListener = listener;
    }

    /** Puts an app on a Home page: the App menu's Add to home, and its Widgets. */
    public interface AddToHomeListener {
        /** Whether there are Home pages to take an icon right now; no row while there are not. */
        boolean canAddToHome();
        void onAddToHome(@NonNull LauncherAppEntry entry);
        /** Whether the widget picker can open; the Widgets row shows only while it can. */
        default boolean canOpenWidgets() { return false; }
        /** Opens the widget picker for the App menu's Widgets row. */
        default void onOpenWidgets(@NonNull LauncherAppEntry entry) { }
    }

    @Nullable private AddToHomeListener addToHomeListener;

    /** Who opens the Dock card for the App menu's Edit dock (editor-redesign §3). */
    public interface EditDockListener {
        void onEditDock();
    }

    @Nullable private EditDockListener editDockListener;

    /** Who opens the Dock card; null takes Edit dock out of the App menu. */
    public void setEditDockListener(@Nullable EditDockListener listener) {
        editDockListener = listener;
    }

    /** Who puts an app on Home; null takes the Add to Home row out of the app menu. */
    public void setAddToHomeListener(@Nullable AddToHomeListener listener) {
        addToHomeListener = listener;
    }

    /**
     * Opens the modern, reusable pin editor (also used from Settings → Default apps). On save it
     * re-reads pinned items from the repository and re-renders the dock.
     */
    public void openPinEditor() {
        PinnedAppsEditor.show(getContext(), () -> {
            if (configRepository != null) {
                pinnedItems = configRepository.loadPinnedItems();
            }
            invalidateMostUsedCache();
            reloadWithInput("", lastTerminalView);
        }, pinEditorListener);
    }

    private void showFolderContentsEditor(final int folderIndex, @NonNull final PinnedFolderItem folder) {
        if (allApps == null || allApps.isEmpty()) reloadAllApps();

        BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), 0, dp(16), dp(12));
        root.addView(new com.google.android.material.bottomsheet.BottomSheetDragHandleView(getContext()),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(getContext());
        title.setText(TextUtils.isEmpty(folder.title) ? "Folder Apps" : folder.title);
        com.termux.app.material.M3.textAppearance(title, com.google.android.material.R.attr.textAppearanceTitleMedium);
        title.setTextColor(com.termux.app.material.M3.onSurface(getContext()));

        final Set<String> selectedIds = new LinkedHashSet<>();
        for (PinnedAppItem folderApp : folder.apps) {
            selectedIds.add(resolveForSelectionId(folderApp.appRef));
        }

        final List<LauncherAppEntry> source = new ArrayList<>(allApps);
        Collections.sort(source, (a, b) -> {
            boolean aSelected = selectedIds.contains(a.appRef.stableId());
            boolean bSelected = selectedIds.contains(b.appRef.stableId());
            if (aSelected != bSelected) return aSelected ? -1 : 1;
            return String.CASE_INSENSITIVE_ORDER.compare(
                a.label == null ? "" : a.label,
                b.label == null ? "" : b.label
            );
        });
        final List<String> labels = buildDisplayLabels(source);

        com.google.android.material.textfield.TextInputLayout folderSearchLayout = new com.google.android.material.textfield.TextInputLayout(getContext());
        folderSearchLayout.setHint("Search apps");
        EditText searchInput = new com.google.android.material.textfield.TextInputEditText(folderSearchLayout.getContext());
        searchInput.setSingleLine(true);
        folderSearchLayout.addView(searchInput, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final List<LauncherAppEntry> filteredApps = new ArrayList<>(source);
        final List<String> filteredLabels = new ArrayList<>(labels);

        ListView listView = new ListView(getContext());
        listView.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_list_item_multiple_choice, filteredLabels);
        listView.setAdapter(adapter);
        listView.setOnTouchListener((v, event) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });

        syncFolderChecks(listView, filteredApps, selectedIds);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String query = stringValue(s).trim();
                filteredApps.clear();
                filteredLabels.clear();
                for (int i = 0; i < source.size(); i++) {
                    LauncherAppEntry app = source.get(i);
                    if (matchesLookupQuery(query, buildSearchableAppText(app))) {
                        filteredApps.add(app);
                        filteredLabels.add(labels.get(i));
                    }
                }
                adapter.notifyDataSetChanged();
                syncFolderChecks(listView, filteredApps, selectedIds);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= filteredApps.size()) return;
            String stable = filteredApps.get(position).appRef.stableId();
            if (listView.isItemChecked(position)) {
                selectedIds.add(stable);
            } else {
                selectedIds.remove(stable);
            }
        });

        LinearLayout topActions = new LinearLayout(getContext());
        topActions.setOrientation(LinearLayout.HORIZONTAL);
        topActions.setGravity(Gravity.END);

        com.google.android.material.button.MaterialButton delete = new com.google.android.material.button.MaterialButton(getContext(), null,
            com.google.android.material.R.attr.materialIconButtonStyle);
        delete.setIconResource(R.drawable.ic_delete_sweep_24);
        delete.setContentDescription("Delete folder");
        delete.setOnClickListener(v -> {
            if (folderIndex >= 0) {
                removePinnedAt(folderIndex);
            } else {
                dissolveDrawerFolder(folder.id);
            }
            dialog.dismiss();
        });
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topActions.addView(delete, deleteParams);

        LinearLayout buttons = new LinearLayout(getContext());
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);

        com.google.android.material.button.MaterialButton cancel = new com.google.android.material.button.MaterialButton(getContext(), null,
            androidx.appcompat.R.attr.borderlessButtonStyle);
        cancel.setText("Cancel");
        cancel.setOnClickListener(v -> dialog.dismiss());

        com.google.android.material.button.MaterialButton save = new com.google.android.material.button.MaterialButton(getContext());
        save.setText("Save");
        save.setOnClickListener(v -> {
            List<PinnedAppItem> selectedApps = collectSelectedFolderApps(folder, source, selectedIds);
            dialog.dismiss();
            applyNormalizedFolderSelection(folderIndex, folder, selectedApps);
        });

        buttons.addView(cancel);
        buttons.addView(save);

        root.addView(topActions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(folderSearchLayout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));
        root.addView(buttons, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(root);
        dialog.show();
    }

    private View createFolderPreviewButton(@NonNull PinnedFolderItem folder) {
        NotificationBadgeFrame root = new NotificationBadgeFrame(getContext(), notificationBadgeStyle);
        Set<String> folderPackages = new HashSet<>();
        for (PinnedAppItem folderApp : folder.apps) {
            if (folderApp != null && folderApp.appRef != null && !TextUtils.isEmpty(folderApp.appRef.packageName)) {
                folderPackages.add(folderApp.appRef.packageName);
            }
        }
        root.setBadgePackages(folderPackages);
        root.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout iconShell = new FrameLayout(getContext());
        int shellSize = iconSizePx();
        iconShell.setBackground(createPinnedFolderShellBackground());
        iconShell.setLayoutParams(new LinearLayout.LayoutParams(shellSize, shellSize));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            iconShell.setClipToOutline(true);
        }
        iconShell.setPadding(0, 0, 0, 0);

        GridLayout miniGrid = new GridLayout(getContext());
        miniGrid.setColumnCount(2);
        miniGrid.setRowCount(2);
        miniGrid.setUseDefaultMargins(false);
        miniGrid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);

        int miniSize = folderMiniIconSizePx(shellSize);
        int placed = 0;
        List<ImageView> minis = new ArrayList<>();
        List<LauncherAppEntry> miniEntries = new ArrayList<>();
        View overflowBadge = null;
        for (PinnedAppItem folderApp : folder.apps) {
            if (placed >= 4) break;
            LauncherAppEntry e = resolvePinnedApp(folderApp);
            if (artworkOrNull(e) == null) continue;
            ImageView mini = new ImageView(getContext());
            bindRenderedIcon(mini, e, miniSize);
            mini.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = miniSize;
            params.height = miniSize;
            int miniMargin = pinnedFolderMiniIconMarginPx();
            params.setMargins(miniMargin, miniMargin, miniMargin, miniMargin);
            mini.setLayoutParams(params);
            miniGrid.addView(mini);
            minis.add(mini);
            miniEntries.add(e);
            placed++;
        }
        if (folder.apps.size() > 4) {
            TextView overflow = new TextView(getContext());
            overflow.setText("+" + (folder.apps.size() - 3));
            overflow.setTextSize(8f);
            overflow.setGravity(Gravity.CENTER);
            // A plate, not a wash: a near-black disc is a hole punched through a light dock, so it
            // flips whole and its text is read off the plate it ends up on.
            int badgePlate = com.termux.app.chrome.ChromeShade.plate(0xB8000000, 0xB8FFFFFF);
            overflow.setBackgroundColor(badgePlate);
            overflow.setTextColor(com.termux.app.chrome.ChromeShade.onPlate(badgePlate,
                com.termux.app.chrome.ChromeShade.nominalGlass(),
                com.termux.app.chrome.OnGlass.TARGET_LARGE_TEXT));
            FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(miniSize, miniSize,
                Gravity.END | Gravity.BOTTOM);
            badge.bottomMargin = pinnedFolderMiniIconMarginPx();
            badge.setMarginEnd(pinnedFolderMiniIconMarginPx());
            iconShell.addView(overflow, badge);
            overflowBadge = overflow;
        }
        iconShell.addView(miniGrid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(iconShell, new FrameLayout.LayoutParams(shellSize, shellSize, Gravity.CENTER));
        slotIcons.add(new SlotIcon(root, iconShell, null, null, minis, miniEntries, overflowBadge));
        return root;
    }

    @NonNull
    private GradientDrawable createPinnedFolderShellBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(com.termux.app.chrome.ChromeShade.fill(PINNED_FOLDER_FILL_COLOR));
        bg.setStroke(1, com.termux.app.chrome.ChromeShade.rim(PINNED_FOLDER_STROKE_COLOR));
        return bg;
    }

    private int pinnedFolderMiniIconMarginPx() {
        return dp(1);
    }

    private void resetPinnedIcon(int index, @NonNull PinnedAppItem item) {
        if (index >= 0 && index < pinnedItems.size()) {
            pinnedItems.set(index, new PinnedAppItem(item.appRef));
            persistPinsAndReload();
        }
    }

    private void changeFolderAppIcon(@NonNull AppMenuContext context) {
        refreshPinnedItemsFromRepository();
        if (context.sourceFolderId == null || context.folderEntryRef == null) return;
        PinnedFolderItem folder = resolveLatestFolder(context.sourceFolderId);
        if (folder == null) return;
        PinnedAppItem folderApp = findFolderApp(folder, context.folderEntryRef);
        if (folderApp == null) return;
        showIconPackPicker(folderApp, override -> {
            refreshPinnedItemsFromRepository();
            PinnedFolderItem latest = resolveLatestFolder(context.sourceFolderId);
            if (latest == null) return;
            updateFolderAppIconOverride(latest, folderApp.appRef, override);
            persistPinsAndReload();
        });
    }

    private void resetFolderAppIcon(@NonNull AppMenuContext context) {
        refreshPinnedItemsFromRepository();
        if (context.sourceFolderId == null || context.folderEntryRef == null) return;
        PinnedFolderItem folder = resolveLatestFolder(context.sourceFolderId);
        if (folder != null && updateFolderAppIconOverride(folder, context.folderEntryRef, null)) {
            persistPinsAndReload();
        }
    }

    private boolean updateFolderAppIconOverride(
        @NonNull PinnedFolderItem folder,
        @NonNull AppRef ref,
        @Nullable PinnedIconOverride override
    ) {
        AppRef resolved = resolveForSelectionRef(ref);
        String targetStable = resolved.stableId();
        for (int i = 0; i < folder.apps.size(); i++) {
            PinnedAppItem folderApp = folder.apps.get(i);
            if (targetStable.equals(resolveForSelectionRef(folderApp.appRef).stableId())) {
                folder.apps.set(i, new PinnedAppItem(resolveForSelectionRef(folderApp.appRef), override));
                return true;
            }
        }
        return false;
    }

    private void showPinnedIconPackPicker(int index, @NonNull PinnedAppItem item) {
        showIconPackPicker(item, override -> {
            if (index >= 0 && index < pinnedItems.size()) {
                pinnedItems.set(index, new PinnedAppItem(item.appRef, override));
                persistPinsAndReload();
            }
        });
    }

    private void showIconPackPicker(@NonNull PinnedAppItem item, @NonNull IconOverrideApplier applier) {
        dismissIconPickerPopup();
        List<IconPackInfo> packs = getIconPackRepository().discoverIconPacks();
        if (packs.isEmpty()) {
            showIconPickerMessagePopup("Change icon", "No compatible icon packs are installed.");
            return;
        }

        CharSequence[] labels = new CharSequence[packs.size()];
        for (int i = 0; i < packs.size(); i++) {
            labels[i] = packs.get(i).label;
        }
        iconPickerDialog = new MaterialAlertDialogBuilder(getContext())
            .setTitle("Icon pack")
            .setItems(labels, (dialog, which) -> {
                if (which < 0 || which >= packs.size()) return;
                dialog.dismiss();
                iconPickerDialog = null;
                showIconDrawablePicker(item, packs.get(which), applier);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        iconPickerDialog.setOnDismissListener(dismissedDialog -> {
            if (iconPickerDialog != null && !iconPickerDialog.isShowing()) {
                iconPickerDialog = null;
            }
        });
        iconPickerDialog.show();
    }

    private void showIconDrawablePicker(
        @NonNull PinnedAppItem item,
        @NonNull IconPackInfo packInfo,
        @NonNull IconOverrideApplier applier
    ) {
        dismissIconPickerPopup();
        IconPackRepository.Lookup lookup = getIconPackRepository().lookupIconPack(packInfo.packageName);
        if (lookup.pending) {
            // The main thread never parses a pack: read it on the worker, then open the picker.
            searchExecutor.execute(() -> {
                getIconPackRepository().loadIconPack(packInfo.packageName);
                post(() -> {
                    if (isAttachedToWindow()) showIconDrawablePicker(item, packInfo, applier);
                });
            });
            return;
        }
        IconPack pack = lookup.pack;
        if (pack == null || pack.drawableItems().isEmpty()) {
            showIconPickerMessagePopup(packInfo.label, "This icon pack does not expose selectable icons.");
            return;
        }

        List<IconPackDrawableItem> source = pack.drawableItems();
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), 0, dp(18), dp(12));
        root.addView(new com.google.android.material.bottomsheet.BottomSheetDragHandleView(getContext()),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(getContext());
        title.setText(packInfo.label);
        com.termux.app.material.M3.textAppearance(title, com.google.android.material.R.attr.textAppearanceTitleLarge);
        title.setTextColor(com.termux.app.material.M3.onSurface(getContext()));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, 0, 0, dp(12));
        root.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        com.google.android.material.textfield.TextInputLayout searchLayout = new com.google.android.material.textfield.TextInputLayout(getContext());
        searchLayout.setHint("Search icons");
        EditText search = new com.google.android.material.textfield.TextInputEditText(searchLayout.getContext());
        search.setSingleLine(true);
        searchLayout.addView(search, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        GridView iconGrid = new GridView(getContext());
        iconGrid.setNumColumns(GridView.AUTO_FIT);
        iconGrid.setColumnWidth(dp(74));
        iconGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        iconGrid.setVerticalSpacing(dp(8));
        iconGrid.setHorizontalSpacing(dp(8));
        iconGrid.setClipToPadding(false);
        iconGrid.setPadding(0, dp(2), 0, dp(2));
        iconGrid.setBackgroundColor(0x00000000);
        iconGrid.setSelector(new ColorDrawable(0x00000000));
        root.addView(searchLayout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        gridParams.setMargins(0, dp(10), 0, 0);
        root.addView(iconGrid, gridParams);

        List<IconPackDrawableItem> filtered = new ArrayList<>(source);
        IconDrawableGridAdapter adapter = new IconDrawableGridAdapter(packInfo.packageName, filtered);
        iconGrid.setAdapter(adapter);

        iconGrid.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= filtered.size()) return;
            IconPackDrawableItem selected = filtered.get(position);
            applier.apply(new PinnedIconOverride(
                PinnedIconOverride.SOURCE_ICON_PACK,
                packInfo.packageName,
                selected.drawableName,
                selected.label
            ));
            dismissIconPickerPopup();
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String query = s == null ? "" : s.toString().trim().toLowerCase(Locale.US);
                filtered.clear();
                for (IconPackDrawableItem candidate : source) {
                    if (query.isEmpty()
                        || candidate.label.toLowerCase(Locale.US).contains(query)
                        || candidate.drawableName.toLowerCase(Locale.US).contains(query)) {
                        filtered.add(candidate);
                    }
                }
                adapter.notifyDataSetChanged();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        dialog.setContentView(root);
        // The grid takes the sheet's height, so the sheet opens full rather than as a stub.
        View sheetView = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheetView != null) {
            ViewGroup.LayoutParams sheetParams = sheetView.getLayoutParams();
            if (sheetParams != null) {
                sheetParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
                sheetView.setLayoutParams(sheetParams);
            }
        }
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        iconPickerDialog = dialog;
        iconPickerDialog.setOnDismissListener(dismissedDialog -> {
            if (iconPickerDialog != null && !iconPickerDialog.isShowing()) {
                iconPickerDialog = null;
            }
        });
        iconPickerDialog.show();
    }

    private void showIconPickerMessagePopup(@NonNull String title, @NonNull String message) {
        dismissIconPickerPopup();
        iconPickerDialog = new MaterialAlertDialogBuilder(getContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .create();
        iconPickerDialog.setOnDismissListener(dialog -> {
            if (iconPickerDialog != null && !iconPickerDialog.isShowing()) {
                iconPickerDialog = null;
            }
        });
        iconPickerDialog.show();
    }

    private final class IconDrawableGridAdapter extends BaseAdapter {
        @NonNull private final String iconPackPackage;
        @NonNull private final List<IconPackDrawableItem> items;

        IconDrawableGridAdapter(@NonNull String iconPackPackage, @NonNull List<IconPackDrawableItem> items) {
            this.iconPackPackage = iconPackPackage;
            this.items = items;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public IconPackDrawableItem getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout cell;
            ImageView iconView;
            TextView labelView;
            if (convertView instanceof LinearLayout && ((LinearLayout) convertView).getChildCount() >= 2) {
                cell = (LinearLayout) convertView;
                iconView = (ImageView) cell.getChildAt(0);
                labelView = (TextView) cell.getChildAt(1);
            } else {
                cell = new LinearLayout(getContext());
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding(dp(6), dp(6), dp(6), dp(6));
                iconView = new ImageView(getContext());
                iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(iconView, new LinearLayout.LayoutParams(dp(48), dp(48)));
                labelView = new TextView(getContext());
                labelView.setGravity(Gravity.CENTER);
                labelView.setSingleLine(true);
                labelView.setEllipsize(TextUtils.TruncateAt.END);
                labelView.setTextSize(10f);
                labelView.setTextColor(resolveLauncherTextColor());
                LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                labelParams.setMargins(0, dp(4), 0, 0);
                cell.addView(labelView, labelParams);
            }

            GradientDrawable cellBg = new GradientDrawable();
            cellBg.setCornerRadius(dp(8));
            cellBg.setColor(blendColors(withAlphaComponent(resolveLauncherPanelColor(), 0x22), withAlphaComponent(inheritedTintColor, 0x22), 0.35f));
            cellBg.setStroke(dp(1), withAlphaComponent(resolveLauncherOutlineColor(), 0x22));
            cell.setBackground(cellBg);
            labelView.setTextColor(resolveLauncherTextColor());

            IconPackDrawableItem item = getItem(position);
            Drawable icon = getIconResolver().loadDrawableFromPack(iconPackPackage, item.drawableName);
            iconView.setImageDrawable(icon != null ? icon : getContext().getPackageManager().getDefaultActivityIcon());
            labelView.setText(item.label);
            return cell;
        }
    }

    private void showFolderPopup(PinnedFolderItem folder, @Nullable View anchor) {
        showFolderPopup(folder, anchor, false);
    }

    private void showFolderPopup(PinnedFolderItem folder, @Nullable View anchor,
                                 boolean beginRename) {
        showFolderPopup(folder, anchor, beginRename, null);
    }

    /** The folder popup; one opened from Terl's App deck ({@code deck}) drags its apps. */
    private void showFolderPopup(PinnedFolderItem folder, @Nullable View anchor,
                                 boolean beginRename, @Nullable DockFolderDeck deck) {
        dismissFolderPopup();
        dismissAppContextPopup();
        dismissShortcutsPopup();

        LauncherConfigSnapshot snapshot = configRepository == null ? null
            : configRepository.loadSnapshot();
        PinnedFolderItem resolvedFolder = snapshot == null ? folder : snapshot.folder(folder.id);
        if (resolvedFolder == null) return;
        folder = resolvedFolder;
        List<LauncherAppEntry> folderEntries = new ArrayList<>();
        for (PinnedAppItem folderApp : folder.apps) {
            LauncherAppEntry entry = resolvePinnedApp(folderApp);
            if (entry != null) folderEntries.add(entry);
        }
        if (folderEntries.isEmpty()) {
            return;
        }

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        // Terl's deck lays its folder out as Home does (DockFolderPopupGrid); v1's row keeps the
        // folder's own grid, sized from the row's icons, which the deck does not have.
        float density = getResources().getDisplayMetrics().density;
        com.termux.app.launcher.folder.DockFolderPopupGrid deckGrid = deck == null ? null
            : com.termux.app.launcher.folder.DockFolderPopupGrid.of(
                com.termux.app.launcher.home.HomeSettings.folderDensity(getContext()),
                folderEntries.size(), screenW / density, screenH / density);
        int rows = deckGrid != null ? deckGrid.rows : clamp(folder.rows, 1, PinnedFolderItem.MAX_GRID);
        int cols = deckGrid != null ? deckGrid.columns
            : clamp(folder.cols, 1, PinnedFolderItem.MAX_GRID);
        int popupIconSize = deckGrid != null ? dp(deckGrid.iconDp)
            : computeFolderPopupIconSize(rows, cols, screenW, screenH);
        int cellSize = deckGrid != null ? dp(deckGrid.cellDp) : popupIconSize + dp(8);

        RecyclerView grid = new RecyclerView(getContext());
        grid.setLayoutManager(new GridLayoutManager(getContext(), cols));
        grid.setOverScrollMode(OVER_SCROLL_NEVER);
        grid.setItemAnimator(null);
        final String popupFolderId = folder.id;
        grid.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(
                @NonNull ViewGroup parent, int viewType) {
                FrameLayout holder = new FrameLayout(parent.getContext());
                holder.setLayoutParams(new RecyclerView.LayoutParams(cellSize, cellSize));
                return new RecyclerView.ViewHolder(holder) {};
            }

            @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder,
                                                   int position) {
                ViewGroup root = (ViewGroup) holder.itemView;
                root.removeAllViews();
                View button = createPopupEntryButton(folderEntries.get(position), popupIconSize,
                    popupFolderId);
                root.addView(button, new FrameLayout.LayoutParams(popupIconSize, popupIconSize,
                    Gravity.CENTER));
            }

            @Override public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
                ((ViewGroup) holder.itemView).removeAllViews();
            }

            @Override public int getItemCount() { return folderEntries.size(); }
        });

        LinearLayout shell = menuRows.newShell();

        LinearLayout header = new LinearLayout(getContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), dp(2), dp(4), dp(4));

        int overlayBase = folder.tintOverrideEnabled ? (folder.tintColor & 0x00FFFFFF) : (inheritedTintColor & 0x00FFFFFF);
        FolderRenameTitleView title = new FolderRenameTitleView(getContext());
        // The panel's ink, as Home's folder popup takes it: legible on this glass in every look.
        title.setTextColor(com.termux.app.launcher.folder.FolderPanelInk.resolve(getContext(),
            menuTheme, overlayBase));
        title.bind(new FolderRenameModel(TextUtils.isEmpty(folder.title) ? "Folder" : folder.title),
            false);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setClickable(true);
        title.setOnClickListener(v -> {
            LauncherConfigSnapshot latest = configRepository == null ? null
                : configRepository.loadSnapshot();
            PinnedFolderItem latestFolder = latest == null ? null : latest.folder(popupFolderId);
            if (folderRenameHost != null && latestFolder != null)
                folderRenameHost.beginFolderRename(latest.revision, popupFolderId,
                    latestFolder.title, title);
        });

        ImageButton gear = new ImageButton(getContext());
        gear.setImageResource(R.drawable.ic_settings);
        // An 18dp glyph centred in the 48dp touch minimum, named for screen readers.
        styleIconButton(gear, dp(15));
        gear.setContentDescription(getContext().getString(R.string.folder_popup_settings_description));
        int gearSize = dp(48);
        gear.setOnClickListener(v -> {
            dismissFolderPopup();
            refreshPinnedItemsFromRepository();
            PinnedFolderItem latestFolder = resolveLatestFolder(popupFolderId);
            if (latestFolder == null) return;
            // Drawer-only folders have no dock index (-1); the editor persists those through the
            // shared folder entity instead of a dock slot, so the cog must not require a pin.
            showFolderContentsEditor(findPinnedFolderIndex(latestFolder), latestFolder);
        });

        header.addView(title);
        header.addView(gear, new LinearLayout.LayoutParams(gearSize, gearSize));
        shell.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int visibleRows = deckGrid != null ? deckGrid.visibleRows : Math.max(1, Math.min(rows,
            (int) Math.ceil(folderEntries.size() / (float) cols)));
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
            Math.min(screenW, cols * cellSize), visibleRows * cellSize);
        gridParams.gravity = Gravity.CENTER_HORIZONTAL;
        shell.addView(grid, gridParams);

        // The shared controller owns this window's lifecycle (grow-from-icon transition, dismissal),
        // so the module builds it detached and only lends its placement policy. On the deck it is
        // as wide as Home's, so the title keeps its line beside the gear.
        MenuSpec.Builder spec = MenuSpec.of(shell, overlayBase);
        if (deckGrid != null) spec.width(dp(deckGrid.popupWidthDp));
        folderPopupWindow = detachedMenuSurface.buildDetached(spec.build());
        final PopupWindow shownPopup = folderPopupWindow;
        View panel = shownPopup.getContentView() != null ? shownPopup.getContentView() : shell;
        final DockFolderPopupDrag drag = deck == null ? null : new DockFolderPopupDrag(deck,
            folder.id, grid, folderEntries, cols, panel, sharedFolderPopup,
            ReducedMotion.isEnabled(getContext()));
        sharedFolderPopup.show(shownPopup, folder.id, anchor,
            () -> detachedMenuSurface.placeAtAnchor(shownPopup, anchor, false), () -> {
            if (drag != null) {
                // Gone mid-drag: a carry on the deck ends there, and the app stays in the folder.
                drag.abandon();
                if (folderPopupDrag == drag) folderPopupDrag = null;
            }
            cancelFolderRename();
            if (folderPopupWindow != null && !folderPopupWindow.isShowing()) {
                folderPopupWindow = null;
            }
            if (pendingDrawerConfigRefresh) notifyDrawerConfigChanged();
        });
        folderPopupDrag = drag;
        if (beginRename) title.post(title::performClick);
    }

    private void removePinnedAt(int index) {
        if (index < 0 || index >= pinnedItems.size()) return;
        PinnedItem target = pinnedItems.get(index);
        if (configRepository != null) {
            // The index is into the row as drawn; the write starts from what the store holds now.
            // Saving the row's own copy with one item gone also wrote every pin that copy had
            // missed as gone: a copy holding only the Terminal entry emptied the dock.
            List<PinnedItem> stored = configRepository.loadPinnedItems();
            int storedIndex = indexOfSamePin(stored, target);
            pinnedItems = stored;
            if (storedIndex < 0) {
                reloadWithInput("", lastTerminalView);
                return;
            }
            stored.remove(storedIndex);
        } else {
            pinnedItems.remove(index);
        }
        persistPinsAndReload();
    }

    /** Where {@code target} sits in {@code items}: the same app ref, or the same folder id. */
    static int indexOfSamePin(@NonNull List<PinnedItem> items, @NonNull PinnedItem target) {
        for (int i = 0; i < items.size(); i++) {
            PinnedItem item = items.get(i);
            if (target instanceof PinnedAppItem && item instanceof PinnedAppItem) {
                if (((PinnedAppItem) target).appRef.stableId()
                    .equals(((PinnedAppItem) item).appRef.stableId())) return i;
            } else if (target instanceof PinnedFolderItem && item instanceof PinnedFolderItem) {
                if (((PinnedFolderItem) target).id.equals(((PinnedFolderItem) item).id)) return i;
            }
        }
        return -1;
    }

    private void persistPinsAndReload() {
        dismissAppContextPopup();
        dismissShortcutsPopup();
        if (configRepository != null) {
            configRepository.savePinnedItems(pinnedItems);
            pinnedItems = configRepository.loadPinnedItems();
        }
        pendingPinnedMutationFeedback = true;
        invalidateRenderedIconCaches();
        reloadWithInput("", lastTerminalView);
    }

    /** Whether a folder popup is up: {@code folderId}'s, or any with null. */
    public boolean isFolderPopupShowing(@Nullable String folderId) {
        return folderPopupWindow != null && sharedFolderPopup.isShowing()
            && (folderId == null || folderId.equals(sharedFolderPopup.folderId()));
    }

    /** Back on an open folder popup: it closes, and a rename in it ends. False when none is up. */
    public boolean closeFolderPopup() {
        if (!isFolderPopupShowing(null)) return false;
        dismissFolderPopup();
        return true;
    }

    /**
     * The open folder popup's tile moved to {@code anchor} (Terl's bar riding the keyboard): the
     * popup is placed over it again. Left alone while an app is dragged out of it.
     */
    public void moveFolderPopup(@NonNull View anchor) {
        PopupWindow popup = folderPopupWindow;
        if (popup == null || !sharedFolderPopup.isShowing() || sharedFolderPopup.isHiddenForDrag())
            return;
        detachedMenuSurface.moveToAnchor(popup, anchor);
    }

    private void dismissFolderPopup() {
        cancelFolderRename();
        if (folderPopupWindow != null) {
            sharedFolderPopup.dismiss();
        }
    }

    @NonNull
    private static View resolvePrimaryPressTarget(@NonNull View view) {
        if (view instanceof FrameLayout) {
            FrameLayout frame = (FrameLayout) view;
            if (frame.getChildCount() > 0 && frame.getChildAt(0) != null) {
                return frame.getChildAt(0);
            }
        }
        return view;
    }

    private void bindAppContextLongPress(
        @NonNull View pressTarget,
        @NonNull LauncherAppEntry entry,
        int pinnedIndex,
        @Nullable PinnedFolderItem sourceFolder,
        @Nullable AppRef folderEntryRef,
        boolean allowDragPickup
    ) {
        Runnable notificationSwipeAction = pinnedIndex >= 0
            ? () -> showNotificationPopup(entry, pressTarget)
            : null;
        // A folder member has no dock slot to drag, so its pickup starts a folder-entry drag that
        // carries the member out of the folder instead of reordering a pinned index.
        Runnable folderEntryPickup = sourceFolder != null && folderEntryRef != null
            ? () -> {
                // Terl's popup drags the app within it and out onto the deck; v1's starts the
                // system drag its dock row takes.
                DockFolderPopupDrag drag = folderPopupDrag;
                if (drag != null) drag.begin(pressTarget, entry, folderPickupRawX, folderPickupRawY);
                else startFolderEntryDrag(pressTarget, entry, sourceFolder.id);
            }
            : null;
        bindContextLongPressGesture(pressTarget, pinnedIndex, allowDragPickup, () -> {
            dismissShortcutsPopup();
            AppMenuContext menu = new AppMenuContext(entry, pressTarget, pinnedIndex,
                sourceFolder == null ? null : sourceFolder.id,
                folderEntryRef);
            // A folder's member is in the folder's popup, not on the dock's row.
            menu.onDock = sourceFolder == null;
            showAppContextPopup(menu);
        }, notificationSwipeAction, entry.appRef.packageName, null, null, folderEntryPickup);
    }

    /**
     * Binds the dock's app context menu onto a view the dock does not own (an app drawer cell).
     *
     * <p>This delegates to the one gesture implementation rather than reproducing any part of it:
     * press-down animation, pickup state, slide-to-select, drag-back-to-cancel and the release
     * bounce all come from {@link #bindContextLongPressGesture}, which is already parameterised for
     * an unpinned, non-draggable target ({@code pinnedIndex = -1}, {@code allowDragPickup = false},
     * no notification-swipe action) — exactly the configuration the A-Z preview and folder-popup
     * icons use. {@code showAppContextPopup} recomputes the pinned index itself, so a drawer cell
     * for an already-pinned app still gets the Unpin shape.
     */
    public void bindDrawerAppContextLongPress(@NonNull View pressTarget, @NonNull LauncherAppEntry entry) {
        bindDrawerAppContextLongPress(pressTarget, entry, null);
    }

    public void bindDrawerAppContextLongPress(@NonNull View pressTarget,
                                              @NonNull LauncherAppEntry entry,
                                              @Nullable AppDrawerPickupDelegate pickupDelegate) {
        bindDrawerAppContextLongPress(pressTarget, entry, pickupDelegate, null);
    }

    /**
     * Same as the two-arg overload. {@code categoryAction} is no longer shown: the App menu has no
     * category row (decided 2026-10-23, #151), so the categories grid's callers pass it for nothing.
     */
    public void bindDrawerAppContextLongPress(@NonNull View pressTarget,
                                              @NonNull LauncherAppEntry entry,
                                              @Nullable AppDrawerPickupDelegate pickupDelegate,
                                              @Nullable Runnable categoryAction) {
        bindContextLongPressGesture(pressTarget, -1, false,
            () -> showDrawerAppContextPopup(pressTarget, entry, categoryAction),
            null, null, pickupDelegate, entry, null);
    }

    /**
     * Shows the App menu anchored to a drawer view, outside the long-press gesture.
     * {@code categoryAction} is ignored, as above.
     */
    public void showDrawerAppContextPopup(@NonNull View anchor, @NonNull LauncherAppEntry entry,
                                          @Nullable Runnable categoryAction) {
        dismissShortcutsPopup();
        AppMenuContext menu = new AppMenuContext(entry, anchor, -1, null, null);
        menu.fromDrawer = true;
        showAppContextPopup(menu);
    }

    /**
     * Shows the App menu for an icon on Home, anchored to it: the drawer's card without Add to home,
     * and with Remove from Home, which runs {@code removeFromHome}.
     */
    public void showHomeAppContextPopup(@NonNull View anchor, @NonNull LauncherAppEntry entry,
                                        @NonNull Runnable removeFromHome) {
        dismissShortcutsPopup();
        showAppContextPopup(new AppMenuContext(entry, anchor, -1, null, null, removeFromHome));
    }

    private void bindFolderContextLongPress(
        @NonNull View pressTarget,
        @NonNull PinnedFolderItem folder,
        int pinnedIndex,
        boolean allowDragPickup
    ) {
        bindContextLongPressGesture(pressTarget, pinnedIndex, allowDragPickup, () -> {
            dismissFolderPopup();
            showFolderContextPopup(folder, pinnedIndex, pressTarget);
        }, null, null);
    }

    private void bindContextLongPressGesture(
        @NonNull View pressTarget,
        int pinnedIndex,
        boolean allowDragPickup,
        @NonNull Runnable showContextPopup,
        @Nullable Runnable notificationSwipeAction,
        @Nullable String notificationPackage
    ) {
        bindContextLongPressGesture(pressTarget, pinnedIndex, allowDragPickup, showContextPopup,
            notificationSwipeAction, notificationPackage, null, null, null);
    }

    private void bindContextLongPressGesture(
        @NonNull View pressTarget,
        int pinnedIndex,
        boolean allowDragPickup,
        @NonNull Runnable showContextPopup,
        @Nullable Runnable notificationSwipeAction,
        @Nullable String notificationPackage,
        @Nullable AppDrawerPickupDelegate drawerPickup,
        @Nullable LauncherAppEntry drawerPickupEntry,
        @Nullable Runnable folderEntryPickup
    ) {
        pressTarget.setLongClickable(true);
        // The DOWN probe the drawer's hosts run needs the badge answer before the icon's own
        // listener has seen anything, so the binding records which press target carries which
        // package rather than making the probe walk view types it cannot see into.
        if (notificationSwipeAction != null && notificationPackage != null) {
            notificationSwipeTargets.put(pressTarget, notificationPackage);
        } else {
            notificationSwipeTargets.remove(pressTarget);
        }
        // The menu's LONG_PRESS goes through the app's haptics switch when it opens, not the
        // view's own long-click buzz, so the open is felt exactly once and a refused press not at all.
        pressTarget.setHapticFeedbackEnabled(false);
        pressTarget.setOnLongClickListener(v -> {
            if (suppressContextLongPressForSwipe) {
                return true;
            }
            if (drawerPickup != null && drawerPickupEntry != null
                && !drawerPickup.claimContext(pressTarget, drawerPickupEntry)) return true;
            showContextPopup.run();
            Haptics.tick(SuggestionBarView.this, android.view.HapticFeedbackConstants.LONG_PRESS);
            // The finger now slides onto the menu or picks the icon up; no parent of the icon
            // (a rail's scrolling host, the drawer's list and its pull-to-close) may take that
            // slide for its own. Asked from the icon's own parent, so the whole chain hears it.
            ViewParent host = pressTarget.getParent();
            if (host != null) host.requestDisallowInterceptTouchEvent(true);
            LongPressPickupState state = activeLongPressPickupState;
            if (state == null || state.sourceView != pressTarget) {
                state = new LongPressPickupState(pressTarget, pinnedIndex, 0f, 0f);
                state.downKnown = false;
                activeLongPressPickupState = state;
            }
            state.menuShown = true;
            state.selectionArmed = false;
            return true;
        });
        pressTarget.setOnTouchListener((v, event) -> {
            if (event == null) return false;
            DockFolderPopupDrag popupDrag = folderPopupDrag;
            if (popupDrag != null && popupDrag.holds(pressTarget)) {
                // A folder popup's app being dragged: the finger is the drag's until it lifts.
                int popupAction = event.getActionMasked();
                if (popupAction == MotionEvent.ACTION_UP || popupAction == MotionEvent.ACTION_CANCEL) {
                    animateLaunchReleaseBounce(pressTarget);
                }
                popupDrag.onTouch(event);
                return true;
            }
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                animateLaunchPressDown(pressTarget);
                LongPressPickupState down = new LongPressPickupState(
                    pressTarget,
                    pinnedIndex,
                    event.getRawX(),
                    event.getRawY()
                );
                down.downAtMs = SystemClock.uptimeMillis();
                down.notificationBadged = quickReplySwipeEnabled && notificationSwipeAction != null
                    && LauncherNotificationBadgeStore.hasBadge(notificationPackage);
                activeLongPressPickupState = down;
            } else if (action == MotionEvent.ACTION_MOVE) {
                LongPressPickupState state = activeLongPressPickupState;
                if (state != null && state.sourceView == pressTarget && state.notificationSwipeStarted) {
                    return true;
                }
                if (state != null && state.sourceView == pressTarget && !state.menuShown
                    && state.notificationBadged && notificationSwipeAction != null) {
                    float dx = event.getRawX() - state.downRawX;
                    float dy = event.getRawY() - state.downRawY;
                    int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    boolean armed = NotificationSwipePolicy.armed(appsEdge, dx, dy, slop);
                    if (armed && NotificationSwipePolicy.commitsOnMove(appsEdge)) {
                        // The bottom dock: the drawer is pulled the other way, so nothing else can
                        // want this drag and the card opens the moment the swipe reads as one.
                        state.notificationSwipeStarted = true;
                        suppressContextLongPressForSwipe = true;
                        pressTarget.cancelLongPress();
                        animateLaunchReleaseBounce(pressTarget);
                        notificationSwipeAction.run();
                        return true;
                    }
                    if (armed && !state.notificationArmed) {
                        // A contested edge: the drawer runs this way too, so the reply only takes
                        // the icon out of its menu here and waits for the release to decide.
                        state.notificationArmed = true;
                        suppressContextLongPressForSwipe = true;
                        pressTarget.cancelLongPress();
                    }
                    if (state.notificationArmed) return true;
                }
                if (state != null && state.sourceView == pressTarget && state.menuShown && !state.dragStarted) {
                    float rawX = event.getRawX();
                    float rawY = event.getRawY();
                    if (!state.downKnown) {
                        state.downRawX = rawX;
                        state.downRawY = rawY;
                        state.downKnown = true;
                    }
                    float dx = rawX - state.downRawX;
                    float dy = rawY - state.downRawY;
                    float absDx = Math.abs(dx);
                    float absDy = Math.abs(dy);
                    int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    state.maxTravelPx = Math.max(state.maxTravelPx, Math.max(absDx, absDy));
                    if (!state.selectionArmed && Math.max(absDx, absDy) >= (slop * MENU_SELECTION_ARM_SLOP_FACTOR)) {
                        state.selectionArmed = true;
                    }

                    // Home's rule (Launcher3's): once the hold has opened the menu, a finger that
                    // travels past the lift distance, in any direction and however long it held,
                    // closes the menu and carries the icon.
                    boolean liftable = drawerPickup != null || (allowDragPickup
                        && (pinnedIndex >= 0 || folderEntryPickup != null));
                    boolean shouldStartPickup = liftable
                        && com.termux.app.launcher.widget.HomeIconLift.pastLiftDistance(dx, dy,
                            com.termux.app.launcher.widget.HomeIconLift.liftDistancePx(slop));

                    if (shouldStartPickup) {
                        state.dragStarted = true;
                        menuHighlight.clear();
                        dismissAppContextPopup();
                        if (drawerPickup != null && drawerPickupEntry != null) {
                            dismissFolderPopup();
                            drawerPickup.startPickup(pressTarget, drawerPickupEntry);
                        } else if (folderEntryPickup != null) {
                            // The folder popup owns this drag's source window: start the drag
                            // first, then hide (not dismiss) the popup so the window survives
                            // until the drag ends (see startFolderEntryDrag).
                            folderPickupRawX = rawX;
                            folderPickupRawY = rawY;
                            folderEntryPickup.run();
                        } else {
                            dismissFolderPopup();
                            if (!beginDockLift(pressTarget, pinnedIndex, rawX, rawY,
                                event.getPointerId(0))) {
                                startPinnedDrag(pressTarget, pinnedIndex);
                            }
                        }
                        activeLongPressPickupState = null;
                        return true;
                    }

                    // Drag-back-to-cancel: once the finger has slid up off the icon onto the menu,
                    // sliding back down onto the originating icon closes the menu without acting.
                    boolean overAnchor = AnchoredMenu.isRawInsideView(pressTarget, rawX, rawY);
                    if (!overAnchor) {
                        state.leftAnchor = true;
                    } else if (state.leftAnchor) {
                        menuHighlight.clear();
                        dismissAppContextPopup();
                        activeLongPressPickupState = null;
                        return true;
                    }

                    boolean highlighted = menuHighlight.updateForRaw(rawX, rawY, true, state.selectionArmed);
                    if (highlighted) {
                        state.selectionArmed = true;
                    }
                    return true;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                animateLaunchReleaseBounce(pressTarget);
                LongPressPickupState state = activeLongPressPickupState;
                if (state != null && state.sourceView == pressTarget) {
                    if (state.notificationSwipeStarted) {
                        activeLongPressPickupState = null;
                        suppressContextLongPressForSwipe = false;
                        return true;
                    }
                    if (state.notificationArmed) {
                        // The short flick's own release: a cancel is the drawer taking the stream
                        // over, and the reply simply stands down without opening anything.
                        activeLongPressPickupState = null;
                        suppressContextLongPressForSwipe = false;
                        if (action == MotionEvent.ACTION_UP && notificationSwipeAction != null
                            && NotificationSwipePolicy.commitsOnRelease(appsEdge,
                                event.getRawX() - state.downRawX,
                                event.getRawY() - state.downRawY,
                                NotificationSwipePolicy.flickPx(density()),
                                SystemClock.uptimeMillis() - state.downAtMs,
                                ViewConfiguration.getLongPressTimeout())) {
                            notificationSwipeAction.run();
                        }
                        return true;
                    }
                    if (action == MotionEvent.ACTION_UP && state.menuShown && !state.dragStarted) {
                        if (menuReleaseCommits(state.selectionArmed, state.maxTravelPx,
                                ViewConfiguration.get(getContext()).getScaledTouchSlop())) {
                            menuHighlight.updateForRaw(event.getRawX(), event.getRawY(), true, true);
                            menuHighlight.commitHighlighted();
                        }
                        activeLongPressPickupState = null;
                        return true;
                    }
                    if (action == MotionEvent.ACTION_CANCEL) {
                        menuHighlight.clear();
                    }
                    activeLongPressPickupState = null;
                }
            }
            return false;
        });
    }

    /**
     * Whether lifting the finger off a long press runs the menu row it is on: only once the
     * finger has slid toward the menu. A press held still never runs a row, whatever lies under
     * it, so it can never unpin, delete or uninstall on its own.
     */
    static boolean menuReleaseCommits(boolean selectionArmed, float maxTravelPx, int touchSlopPx) {
        return selectionArmed && maxTravelPx >= touchSlopPx * MENU_SELECTION_ARM_SLOP_FACTOR;
    }

    private void cancelPendingContextLongPresses() {
        cancelLongPress();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child == null) continue;
            child.cancelLongPress();
            View pressTarget = resolvePrimaryPressTarget(child);
            if (pressTarget != child) {
                pressTarget.cancelLongPress();
            }
        }
    }

    /**
     * Opens the App menu for {@code context}: the same card on the dock, in a dock folder and in
     * the drawer, its rows decided by {@link AppMenuPlan} and only their actions by where the icon
     * lives.
     */
    private void showAppContextPopup(@NonNull AppMenuContext context) {
        dismissAppContextPopup();
        LauncherAppEntry entry = context.entry;
        // A Linux app and the launcher's own entries have no Android package behind them.
        boolean linuxApp = com.termux.app.x11.X11Apps.isLinuxApp(entry.appRef)
            || com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef);
        List<ShortcutInfo> shortcuts = linuxApp ? java.util.Collections.<ShortcutInfo>emptyList()
            : queryEntryShortcuts(entry);
        PinnedFolderItem sourceFolder = resolveLatestFolder(context.sourceFolderId);
        boolean folderSource = sourceFolder != null && context.folderEntryRef != null;
        int topPinnedIndex = context.pinnedIndex >= 0 ? context.pinnedIndex : findPinnedAppIndex(entry.appRef);
        boolean topPinned = topPinnedIndex >= 0;
        String packageName = entry.appRef.packageName;

        pendingMenuRows.clear();
        menuHighlight.clear();
        shortcutsMainRowView = null;
        activeAppMenuContext = context;
        activeAppMenuShortcuts = null;

        int tintBase = sourceFolder != null && sourceFolder.tintOverrideEnabled
            ? (sourceFolder.tintColor & 0x00FFFFFF)
            : (inheritedTintColor & 0x00FFFFFF);
        menuHighlight.setTintBase(tintBase);

        // The app's shortcuts: the Terminal entry's own two first (a Home float on the page in
        // view, a new window), then what the app publishes.
        List<AppMenuCard.Item> shortcutItems = new ArrayList<>();
        if (com.termux.app.launcher.LauncherEntries.hasHomeFloat(entry.appRef)) {
            shortcutItems.add(new AppMenuCard.Item(
                getResources().getString(R.string.launcher_entry_new_float),
                R.drawable.ic_app_menu_shortcut, () -> {
                    dismissAppContextPopup();
                    LauncherAppLauncher.launchEntryHomeFloat(entry);
                }));
        }
        if (com.termux.app.launcher.LauncherEntries.hasAlternate(entry.appRef)) {
            shortcutItems.add(new AppMenuCard.Item(
                getResources().getString(R.string.launcher_entry_new_window),
                R.drawable.ic_app_menu_shortcut, () -> {
                    dismissAppContextPopup();
                    LauncherAppLauncher.launchEntryAlternate(entry);
                }));
        }
        int entryShortcuts = shortcutItems.size();
        int shortcutCount = entryShortcuts + shortcuts.size();
        int visibleShortcuts = AppMenuPlan.visibleShortcutCount(shortcutCount);
        // A launched shortcut animates out of its own row, which exists only once the card is built.
        List<View[]> shortcutSources = new ArrayList<>();
        for (int i = 0; i < shortcuts.size() && entryShortcuts + i < visibleShortcuts; i++) {
            ShortcutInfo info = shortcuts.get(i);
            View[] source = new View[1];
            shortcutSources.add(source);
            String label = info.getShortLabel() != null ? info.getShortLabel().toString() : info.getId();
            shortcutItems.add(AppMenuCard.Item.withIcon(label, shortcutIcon(info),
                R.drawable.ic_app_menu_shortcut, () -> {
                    launchShortcut(info, source[0]);
                    dismissAppContextPopup();
                }));
        }
        List<ShortcutInfo> overflow = shortcutCount > visibleShortcuts
            ? new ArrayList<>(shortcuts.subList(Math.max(0, visibleShortcuts - entryShortcuts),
                shortcuts.size()))
            : java.util.Collections.<ShortcutInfo>emptyList();
        activeAppMenuShortcuts = overflow.isEmpty() ? null : overflow;

        PinnedAppItem topPinnedApp = topPinned ? pinnedAppAt(topPinnedIndex) : null;
        PinnedAppItem folderApp = folderSource ? findFolderApp(sourceFolder, context.folderEntryRef) : null;
        AppMenuPlan.Inputs inputs = new AppMenuPlan.Inputs();
        inputs.source = context.fromBar ? AppMenuPlan.Source.BAR
            : folderSource ? AppMenuPlan.Source.FOLDER_MEMBER
            : context.removeFromHome != null ? AppMenuPlan.Source.HOME
            : topPinned ? AppMenuPlan.Source.PINNED : AppMenuPlan.Source.UNPINNED;
        inputs.pinnedToDock = topPinned || context.fromBar;
        inputs.onDock = (context.onDock || context.fromBar) && editDockListener != null;
        inputs.badged = !linuxApp && LauncherNotificationBadgeStore.hasBadge(packageName);
        inputs.shortcutCount = shortcutCount;
        inputs.androidPackage = !linuxApp;
        inputs.hasWidgets = !linuxApp && addToHomeListener != null
            && addToHomeListener.canOpenWidgets() && hasWidgetProviders(packageName);
        inputs.canAddToHome = addToHomeListener != null && addToHomeListener.canAddToHome();
        inputs.canMoveToCategory = categoryChoiceHandler != null;
        inputs.rootActions = !linuxApp && canRunRootAppAction(packageName);
        inputs.appDisabled = inputs.rootActions && isAppDisabled(packageName);
        inputs.canHide = context.fromDrawer
            && !com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef);
        inputs.canAddToFolder = categoryChoiceHandler != null && !linuxApp
            && configRepository != null
            && com.termux.app.launcher.folder.DrawerFolderChoices.showsAddToFolder(
                allApps, configRepository.loadSnapshot().drawerFolders(), entry.appRef);
        if (folderSource) {
            inputs.customIcon = folderApp != null
                && getIconResolver().loadOverride(folderApp.iconOverride) != null;
        } else if (topPinned) {
            inputs.customIcon = topPinnedApp != null
                && getIconResolver().loadOverride(topPinnedApp.iconOverride) != null;
        } else {
            inputs.customIcon = configRepository != null
                && configRepository.loadAppIconOverride(resolveForSelectionRef(entry.appRef)) != null;
        }

        List<List<AppMenuCard.Item>> groups = new ArrayList<>();
        int moreRowIndex = -1;
        int flatIndex = 0;
        int nextShortcut = 0;
        int nextSource = 0;
        int[] shortcutRowIndex = new int[shortcutSources.size()];
        for (List<AppMenuPlan.Row> planGroup : AppMenuPlan.groups(inputs)) {
            List<AppMenuCard.Item> items = new ArrayList<>(planGroup.size());
            for (AppMenuPlan.Row row : planGroup) {
                if (row == AppMenuPlan.Row.SHORTCUT) {
                    if (nextShortcut >= entryShortcuts) shortcutRowIndex[nextSource++] = flatIndex;
                    items.add(shortcutItems.get(nextShortcut++));
                } else if (row == AppMenuPlan.Row.MORE_SHORTCUTS) {
                    moreRowIndex = flatIndex;
                    items.add(new AppMenuCard.Item(
                        getResources().getString(R.string.app_menu_more_shortcuts),
                        R.drawable.ic_app_menu_more, () -> {
                            if (!shortcutsMenu.isShowing()) openShortcutsForFocusedRow();
                        }, true));
                } else if (row == AppMenuPlan.Row.NOTIFICATIONS && notificationDotsEverywhere) {
                    // Terl: the notifications themselves, in the card. A slab with no action of
                    // its own, so it is not one of the card's rows.
                    items.add(inlineNotificationsItem(entry, context.anchor));
                    continue;
                } else {
                    items.add(appMenuAction(row, context, topPinnedIndex));
                }
                flatIndex++;
            }
            groups.add(items);
        }

        AppMenuCard card = AppMenuCard.build(getContext(), menuRows, groups);
        for (int i = 0; i < shortcutSources.size(); i++) {
            View row = card.rows.get(shortcutRowIndex[i]).rowView;
            shortcutSources.get(i)[0] = row;
            bindShortcutDrag(row, shortcuts.get(i), entry);
        }
        if (moreRowIndex >= 0) shortcutsMainRowView = card.rows.get(moreRowIndex).rowView;
        pendingMenuRows.addAll(card.rows);
        appContextMenu.showAppMenu(card, context.anchor, null);
    }

    /**
     * An app shortcut's row in the App menu, from the dock, the drawer or Home: held, then dragged
     * on past a short distance, it lifts the shortcut out (Launcher3's deep shortcut drag). The
     * card goes from sight, Home comes to the front and outlines the cell under the finger, and
     * letting go there pins the shortcut on Home in that cell; let go anywhere else, nothing
     * happens. A hold that does not travel leaves the menu as it is, and a tap still runs the
     * shortcut. Without a Home to take it the row has no hold.
     */
    private void bindShortcutDrag(@NonNull View row, @NonNull ShortcutInfo info,
                                  @NonNull LauncherAppEntry entry) {
        float[] down = new float[2];
        boolean[] held = new boolean[1];
        com.termux.app.launcher.widget.IconCarry[] carrying =
            new com.termux.app.launcher.widget.IconCarry[1];
        PopupWindow[] released = new PopupWindow[1];
        row.setOnLongClickListener(v -> {
            LiftHost lifts = liftHost;
            if (lifts == null || lifts.homeAppDropTarget() == null) return false;
            held[0] = true;
            Haptics.tick(SuggestionBarView.this, android.view.HapticFeedbackConstants.LONG_PRESS);
            ViewParent parent = row.getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
            return true;
        });
        row.setOnTouchListener((v, event) -> {
            float rawX = event.getRawX();
            float rawY = event.getRawY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = rawX;
                    down[1] = rawY;
                    held[0] = false;
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    com.termux.app.launcher.widget.IconCarry carry = carrying[0];
                    if (carry != null) {
                        carry.move(rawX, rawY);
                        return true;
                    }
                    if (!held[0]) return false;
                    int lift = com.termux.app.launcher.widget.HomeIconLift.liftDistancePx(
                        ViewConfiguration.get(getContext()).getScaledTouchSlop());
                    if (!com.termux.app.launcher.widget.HomeIconLift.pastLiftDistance(
                            rawX - down[0], rawY - down[1], lift)) return true;
                    held[0] = false;
                    // The card's window holds this finger's stream: it leaves sight now and goes
                    // once the finger lifts, so nothing that closes menus meanwhile cuts the drag.
                    PopupWindow popup = appContextMenu.releaseForDrag();
                    carry = beginShortcutCarry(info, entry, rawX, rawY);
                    if (carry == null) {
                        dismissReleasedMenu(popup);
                        return true;
                    }
                    released[0] = popup;
                    carrying[0] = carry;
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    held[0] = false;
                    com.termux.app.launcher.widget.IconCarry carry = carrying[0];
                    carrying[0] = null;
                    if (carry == null) return false;
                    carry.end(rawX, rawY, event.getActionMasked() == MotionEvent.ACTION_CANCEL);
                    PopupWindow popup = released[0];
                    released[0] = null;
                    dismissReleasedMenu(popup);
                    return true;
                }
                default:
                    return carrying[0] != null;
            }
        });
    }

    /**
     * Lifts the shortcut {@code info} of {@code entry} under the finger, on its way to Home as a
     * pinned shortcut; null when there is no Home or nothing to draw.
     */
    @Nullable
    private com.termux.app.launcher.widget.IconCarry beginShortcutCarry(
            @NonNull ShortcutInfo info, @NonNull LauncherAppEntry entry, float rawX, float rawY) {
        LiftHost lifts = liftHost;
        if (lifts == null) return null;
        int size = Math.max(1, iconSizePx());
        Drawable icon = shortcutIcon(info);
        if (icon == null) icon = getRenderedIcon(entry, size);
        if (icon == null) return null;
        CharSequence shortLabel = info.getShortLabel();
        String label = shortLabel == null || shortLabel.length() == 0 ? info.getId()
            : shortLabel.toString();
        long serial = 0L;
        try {
            android.os.UserManager users = getContext().getSystemService(
                android.os.UserManager.class);
            if (users != null) serial = users.getSerialNumberForUser(info.getUserHandle());
        } catch (RuntimeException ignored) {
            serial = 0L;
        }
        com.termux.app.launcher.widget.HomeAppDrop drop =
            new com.termux.app.launcher.widget.HomeAppDrop(entry.appRef, label, icon, size)
                .asShortcut(new com.termux.app.launcher.widget.HomeAppDrop.Shortcut(
                    info.getPackage(), info.getId(), serial));
        com.termux.app.launcher.widget.IconCarry carry = new com.termux.app.launcher.widget.IconCarry(
            this, com.termux.app.launcher.widget.LiftDropPolicy.Item.SHORTCUT, drop,
            com.termux.app.launcher.widget.LiftDropPolicy.targetsFor(
                com.termux.app.launcher.widget.LiftDropPolicy.Item.SHORTCUT, false),
            new com.termux.app.launcher.widget.IconCarry.Host() {
                @Override @Nullable
                public com.termux.app.launcher.widget.HomeAppDrop.Target home() {
                    return lifts.homeAppDropTarget();
                }
                @Override public boolean reducedMotion() { return lifts.reducedMotion(); }
            });
        return carry.begin(icon, size, -size / 2f, -size / 2f, rawX, rawY) ? carry : null;
    }

    /** The shortcut's own artwork, as the platform draws it; null when it has none to give. */
    @Nullable
    private Drawable shortcutIcon(@NonNull ShortcutInfo info) {
        try {
            LauncherApps apps = (LauncherApps) getContext().getSystemService(
                Context.LAUNCHER_APPS_SERVICE);
            return apps == null ? null : apps.getShortcutIconDrawable(info,
                getResources().getDisplayMetrics().densityDpi);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The App menu whose window a shortcut drag held on to goes, and the menu's state with it. */
    private void dismissReleasedMenu(@Nullable PopupWindow popup) {
        dismissAppContextPopup();
        if (popup == null) return;
        try {
            popup.dismiss();
        } catch (RuntimeException ignored) {
            // Already gone with its window.
        }
    }

    /** Every notification of the app as cards in one slab (title, text, time; Reply where offered). */
    @NonNull
    private AppMenuCard.Item inlineNotificationsItem(@NonNull LauncherAppEntry entry,
                                                    @NonNull View anchor) {
        inlineNotificationCards.setShowTime(true);
        // A Reply opens its composer in the card (#458), no hop to the notification stack.
        inlineNotificationCards.setReplyRedirect(null);
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        List<StatusBarNotification> notifications =
            LauncherNotificationBadgeStore.getNotificationsForPackage(entry.appRef.packageName);
        for (int i = 0; i < notifications.size(); i++) {
            if (i > 0) {
                View divider = new View(getContext());
                divider.setBackgroundColor(withAlphaComponent(resolveLauncherOutlineColor(), 0x66));
                list.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
            }
            inlineNotificationCards.addCard(list, notifications.get(i));
        }
        return AppMenuCard.Item.block(list);
    }

    /** One App menu action row: its label, glyph and what it runs for the icon in {@code context}. */
    @NonNull
    private AppMenuCard.Item appMenuAction(@NonNull AppMenuPlan.Row row,
                                          @NonNull AppMenuContext context, int pinnedIndex) {
        LauncherAppEntry entry = context.entry;
        boolean folderSource = context.folderEntryRef != null
            && resolveLatestFolder(context.sourceFolderId) != null;
        boolean pinned = pinnedIndex >= 0;
        switch (row) {
            case NOTIFICATIONS: {
                int count = Math.max(1, LauncherNotificationBadgeStore
                    .getNotificationsForPackage(entry.appRef.packageName).size());
                return new AppMenuCard.Item(getResources().getQuantityString(
                    R.plurals.app_menu_notifications, count, count),
                    R.drawable.ic_app_menu_notifications, () -> {
                        dismissAppContextPopup();
                        showNotificationPopup(entry, context.anchor);
                    });
            }
            case MOVE_TO_CATEGORY:
                return appMenuItem(R.string.app_menu_move_to_category,
                    R.drawable.ic_app_menu_move_to_dock, () -> {
                        dismissAppContextPopup();
                        if (categoryChoiceHandler != null)
                            categoryChoiceHandler.onCategoryChoiceRequested(entry, context.anchor);
                    });
            case WIDGETS:
                return appMenuItem(R.string.app_menu_widgets, R.drawable.ic_app_menu_widgets, () -> {
                    AddToHomeListener listener = addToHomeListener;
                    if (listener != null) listener.onOpenWidgets(entry);
                });
            case APP_INFO:
                return appMenuItem(R.string.app_menu_app_info, R.drawable.ic_app_menu_info,
                    () -> openAppInfo(entry));
            case ADD_TO_HOME:
                return appMenuItem(R.string.home_add_to_home, R.drawable.ic_app_menu_home, () -> {
                    AddToHomeListener listener = addToHomeListener;
                    if (listener != null) listener.onAddToHome(entry);
                });
            case PIN:
                return appMenuItem(R.string.app_menu_pin, R.drawable.ic_app_menu_pin,
                    () -> pinEntryToTopLevel(entry));
            case UNPIN:
                return appMenuItem(R.string.app_menu_unpin, R.drawable.ic_app_menu_pin,
                    () -> removePinnedAt(pinnedIndex));
            case REMOVE_FROM_DOCK:
                return appMenuItem(R.string.app_menu_remove_from_dock, R.drawable.ic_app_menu_pin,
                    () -> removeFromDockWithUndo(entry, pinnedIndex));
            case MOVE_TO_DOCK:
                return appMenuItem(R.string.app_menu_move_to_dock, R.drawable.ic_app_menu_move_to_dock,
                    () -> moveContextEntryToDock(context));
            case REMOVE_FROM_HOME: {
                Runnable remove = context.removeFromHome;
                return appMenuItem(R.string.home_remove_from_home,
                    R.drawable.ic_app_menu_remove_from_folder, () -> {
                        if (remove != null) remove.run();
                    });
            }
            case REMOVE_FROM_FOLDER:
                return appMenuItem(R.string.app_menu_remove_from_folder,
                    R.drawable.ic_app_menu_remove_from_folder, () -> removeFromContextSource(context));
            case ADD_TO_FOLDER:
                return appMenuItem(R.string.app_menu_add_to_folder,
                    R.drawable.ic_app_menu_add_to_folder,
                    () -> showAddToFolderPopup(entry, context.anchor));
            case CHANGE_ICON:
                return appMenuItem(R.string.app_menu_change_icon, R.drawable.ic_app_menu_change_icon, () -> {
                    if (folderSource) {
                        changeFolderAppIcon(context);
                    } else if (pinned) {
                        PinnedAppItem pinnedApp = pinnedAppAt(pinnedIndex);
                        if (pinnedApp != null) showPinnedIconPackPicker(pinnedIndex, pinnedApp);
                    } else {
                        changeAppIconForEntry(entry);
                    }
                });
            case RESET_ICON:
                return appMenuItem(R.string.app_menu_reset_icon, R.drawable.ic_app_menu_reset_icon, () -> {
                    if (folderSource) {
                        resetFolderAppIcon(context);
                    } else if (pinned) {
                        PinnedAppItem pinnedApp = pinnedAppAt(pinnedIndex);
                        if (pinnedApp != null) resetPinnedIcon(pinnedIndex, pinnedApp);
                    } else {
                        resetAppIcon(entry);
                    }
                });
            case EDIT_DOCK:
                return appMenuItem(R.string.app_menu_edit_dock, R.drawable.ic_rl_edit, () -> {
                    EditDockListener listener = editDockListener;
                    if (listener != null) listener.onEditDock();
                });
            case HIDE:
                return appMenuItem(R.string.settings_x11_app_drawer_hide, R.drawable.ic_rl_eye_off,
                    () -> hideAppWithUndo(entry));
            case FORCE_STOP:
                return appMenuItem(R.string.app_menu_force_stop, R.drawable.ic_ms_stop_circle,
                    () -> runRootAppAction(entry, RootAction.FORCE_STOP));
            case CLEAR_CACHE:
                return appMenuItem(R.string.app_menu_clear_cache, R.drawable.ic_ms_cleaning_services,
                    () -> confirmRootAppAction(entry, RootAction.CLEAR_CACHE));
            case FREEZE:
                return appMenuItem(R.string.app_menu_freeze, R.drawable.ic_ms_pause,
                    () -> confirmRootAppAction(entry, RootAction.FREEZE));
            case UNFREEZE:
                return appMenuItem(R.string.app_menu_unfreeze, R.drawable.ic_ms_play_arrow,
                    () -> runRootAppAction(entry, RootAction.UNFREEZE));
            case UNINSTALL:
            default:
                return appMenuItem(R.string.app_menu_uninstall, R.drawable.ic_app_menu_uninstall,
                    () -> requestUninstall(entry));
        }
    }

    private enum RootAction { FORCE_STOP, CLEAR_CACHE, FREEZE, UNFREEZE }

    /** Root is active and {@code packageName} is a plain package other than the launcher itself. */
    private boolean canRunRootAppAction(@Nullable String packageName) {
        return com.termux.privileged.RootAppCommands.isValidPackage(packageName)
            && !packageName.equals(getContext().getPackageName())
            && com.termux.privileged.PrivilegedBackendManager.getInstance().isRootActive();
    }

    private boolean isAppDisabled(@NonNull String packageName) {
        try {
            android.content.pm.ApplicationInfo info =
                getContext().getPackageManager().getApplicationInfo(packageName,
                    android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS);
            return info != null && !info.enabled;
        } catch (Exception e) {
            return false;
        }
    }

    /** Freeze and Clear cache ask first; the plain copy says what the user keeps or loses. */
    private void confirmRootAppAction(@NonNull LauncherAppEntry entry, @NonNull RootAction action) {
        String label = String.valueOf(entry.label);
        boolean freeze = action == RootAction.FREEZE;
        try {
            new MaterialAlertDialogBuilder(getContext())
                .setTitle(getResources().getString(freeze
                    ? R.string.app_menu_freeze_title : R.string.app_menu_clear_cache_title, label))
                .setMessage(freeze ? R.string.app_menu_freeze_message
                    : R.string.app_menu_clear_cache_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(freeze ? R.string.app_menu_freeze : R.string.app_menu_clear_cache,
                    (d, w) -> runRootAppAction(entry, action))
                .show();
        } catch (RuntimeException e) {
            Log.d(LOG_TAG, "root action dialog failed: " + e.getMessage());
        }
    }

    /** Runs the action through the root shell off the main thread; one notice line says how it went. */
    private void runRootAppAction(@NonNull LauncherAppEntry entry, @NonNull RootAction action) {
        String packageName = entry.appRef.packageName;
        // Re-checked at run time: root may have gone, and the launcher never stops or freezes itself.
        if (!canRunRootAppAction(packageName)) return;
        String command;
        switch (action) {
            case FORCE_STOP: command = com.termux.privileged.RootAppCommands.forceStop(packageName); break;
            case CLEAR_CACHE: command = com.termux.privileged.RootAppCommands.clearCache(packageName); break;
            case FREEZE: command = com.termux.privileged.RootAppCommands.freeze(packageName); break;
            default: command = com.termux.privileged.RootAppCommands.unfreeze(packageName); break;
        }
        if (command == null) return;
        String label = String.valueOf(entry.label);
        Context noticeContext = getContext();
        com.termux.privileged.PrivilegedBackendManager.getInstance().executeCommand(command)
            .whenComplete((output, error) -> post(() -> {
                boolean ok = error == null && output != null
                    && !output.startsWith("Error") && !output.startsWith("Failure");
                showRootAppResult(noticeContext, entry, label, action, ok);
            }));
    }

    private void showRootAppResult(@NonNull Context context, @NonNull LauncherAppEntry entry,
                                   @NonNull String label, @NonNull RootAction action, boolean ok) {
        int res;
        switch (action) {
            case FORCE_STOP: res = ok ? R.string.app_menu_force_stop_done : R.string.app_menu_force_stop_failed; break;
            case CLEAR_CACHE: res = ok ? R.string.app_menu_clear_cache_done : R.string.app_menu_clear_cache_failed; break;
            case FREEZE: res = ok ? R.string.app_menu_freeze_done : R.string.app_menu_freeze_failed; break;
            default: res = ok ? R.string.app_menu_unfreeze_done : R.string.app_menu_unfreeze_failed; break;
        }
        String message = context.getString(res, label);
        if (!ok) {
            AppNotice.error(context, message);
        } else if (action == RootAction.FREEZE) {
            // A frozen app leaves the drawer, so the notice itself is the way back.
            AppNotice.undoable(context, message, context.getString(R.string.app_menu_freeze_undo_hint),
                () -> runRootAppAction(entry, RootAction.UNFREEZE));
        } else {
            AppNotice.success(context, message);
        }
    }

    /** An App menu row that closes the card and then runs {@code action}. */
    @NonNull
    private AppMenuCard.Item appMenuItem(int labelRes, int glyphRes, @NonNull Runnable action) {
        return new AppMenuCard.Item(getResources().getString(labelRes), glyphRes, () -> {
            dismissAppContextPopup();
            action.run();
        });
    }

    /** Whether {@code packageName} offers any app widget, which is when the Widgets row shows. */
    private boolean hasWidgetProviders(@Nullable String packageName) {
        if (TextUtils.isEmpty(packageName)) return false;
        try {
            android.appwidget.AppWidgetManager manager =
                android.appwidget.AppWidgetManager.getInstance(getContext());
            if (manager == null) return false;
            List<android.appwidget.AppWidgetProviderInfo> providers =
                manager.getInstalledProvidersForPackage(packageName, null);
            return providers != null && !providers.isEmpty();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Nullable
    private PinnedAppItem pinnedAppAt(int index) {
        if (pinnedItems == null || index < 0 || index >= pinnedItems.size()) return null;
        PinnedItem item = pinnedItems.get(index);
        return item instanceof PinnedAppItem ? (PinnedAppItem) item : null;
    }

    private void showFolderContextPopup(@NonNull PinnedFolderItem folder, int pinnedIndex, @NonNull View anchor) {
        showFolderContextPopup(folder, pinnedIndex, anchor, null);
    }

    /** The folder menu; one held from Terl's App deck ({@code deck}) deletes with an Undo. */
    private void showFolderContextPopup(@NonNull PinnedFolderItem folder, int pinnedIndex,
                                        @NonNull View anchor, @Nullable DockFolderDeck deck) {
        dismissAppContextPopup();
        dismissFolderPopup();

        LinearLayout shell = menuRows.newShell();
        pendingMenuRows.clear();
        menuHighlight.clear();
        shortcutsMainRowView = null;
        activeAppMenuContext = null;
        activeAppMenuShortcuts = null;

        TextView header = new TextView(getContext());
        String title = TextUtils.isEmpty(folder.title) ? "Folder" : folder.title;
        header.setText(title);
        header.setTextColor(resolveLauncherTextColor());
        header.setTextSize(12f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(8), dp(4), dp(8), dp(6));
        shell.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int tintBase = folder.tintOverrideEnabled ? (folder.tintColor & 0x00FFFFFF) : (inheritedTintColor & 0x00FFFFFF);
        menuHighlight.setTintBase(tintBase);

        TextView renameRow = menuRows.addActionRow(shell, "Rename", tintBase, () -> {
            dismissAppContextPopup();
            showFolderPopup(folder, anchor, true, deck);
        });
        pendingMenuRows.add(new MenuRow(renameRow, () -> {
            dismissAppContextPopup();
            showFolderPopup(folder, anchor, true, deck);
        }, false));

        TextView chooseAppsRow = menuRows.addActionRow(shell, "Choose apps", tintBase, () -> {
            dismissAppContextPopup();
            int folderIndex = pinnedIndex >= 0 ? pinnedIndex : findPinnedFolderIndex(folder);
            if (folderIndex >= 0) {
                showFolderContentsEditor(folderIndex, folder);
            }
        });
        pendingMenuRows.add(new MenuRow(chooseAppsRow, () -> {
            dismissAppContextPopup();
            int folderIndex = pinnedIndex >= 0 ? pinnedIndex : findPinnedFolderIndex(folder);
            if (folderIndex >= 0) {
                showFolderContentsEditor(folderIndex, folder);
            }
        }, false));

        Runnable delete = () -> {
            dismissAppContextPopup();
            if (deck != null) {
                // Terl's deck takes it off with an Undo, as Unpin does.
                deck.delete(folder.id);
                return;
            }
            int folderIndex = pinnedIndex >= 0 ? pinnedIndex : findPinnedFolderIndex(folder);
            if (folderIndex >= 0) {
                removePinnedAt(folderIndex);
            }
        };
        TextView deleteRow = menuRows.addActionRow(shell, "Delete", tintBase, delete);
        pendingMenuRows.add(new MenuRow(deleteRow, delete, false));

        int rowWidth = MenuRowWidths.normalize(pendingMenuRows);
        int contentWidth = MenuRowWidths.constrainHeader(header, rowWidth);
        MenuRowWidths.constrainRows(pendingMenuRows, contentWidth);

        appContextMenu.show(MenuSpec.of(shell, tintBase).rows(pendingMenuRows).build(), anchor);
    }

    private void showShortcutsPopup(@NonNull AppMenuContext context, @NonNull List<ShortcutInfo> shortcuts, @Nullable View shortcutsRowAnchor) {
        dismissShortcutsPopup();
        if (shortcuts.isEmpty()) return;

        // The side menu is the App menu's card again: the same rows, shades and type.
        List<AppMenuCard.Item> items = new ArrayList<>(shortcuts.size());
        View[][] sources = new View[shortcuts.size()][1];
        for (int i = 0; i < shortcuts.size(); i++) {
            ShortcutInfo info = shortcuts.get(i);
            View[] source = sources[i];
            String label = info.getShortLabel() != null ? info.getShortLabel().toString() : info.getId();
            items.add(AppMenuCard.Item.withIcon(label, shortcutIcon(info),
                R.drawable.ic_app_menu_shortcut, () -> {
                    launchShortcut(info, source[0]);
                    dismissAppContextPopup();
                }));
        }
        AppMenuCard card = AppMenuCard.build(getContext(), menuRows,
            java.util.Collections.singletonList(items));
        for (int i = 0; i < sources.length; i++) sources[i][0] = card.rows.get(i).rowView;

        if (shortcutsRowAnchor != null && appContextMenu.isShowing()) {
            shortcutsMenu.showAppMenuBeside(card, shortcutsRowAnchor, appContextMenu);
        } else {
            Rect anchorRect = new Rect();
            int[] at = new int[2];
            context.anchor.getLocationOnScreen(at);
            anchorRect.set(at[0], at[1], at[0] + context.anchor.getWidth(),
                at[1] + context.anchor.getHeight());
            shortcutsMenu.showAppMenu(card, anchorRect, null,
                getResources().getString(R.string.app_menu_more_shortcuts));
        }
    }

    @NonNull
    private List<ShortcutInfo> queryEntryShortcuts(@NonNull LauncherAppEntry entry) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return new ArrayList<>();
        String cacheKey = entry.appRef.stableId();
        List<ShortcutInfo> cached = shortcutCache.get(cacheKey);
        if (cached != null) {
            return new ArrayList<>(cached);
        }
        try {
            LauncherApps launcherApps = (LauncherApps) getContext().getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (launcherApps == null) return new ArrayList<>();
            LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery();
            query.setPackage(entry.appRef.packageName);
            if (!TextUtils.isEmpty(entry.appRef.activityName)) {
                String activityName = entry.appRef.activityName;
                if (activityName.startsWith(".")) {
                    activityName = entry.appRef.packageName + activityName;
                }
                query.setActivity(new ComponentName(entry.appRef.packageName, activityName));
            }
            int flags = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED;
            query.setQueryFlags(flags);
            UserHandle user = Process.myUserHandle();
            List<ShortcutInfo> shortcuts = launcherApps.getShortcuts(query, user);
            List<ShortcutInfo> result = shortcuts == null ? new ArrayList<>() : new ArrayList<>(shortcuts);
            shortcutCache.put(cacheKey, result);
            return new ArrayList<>(result);
        } catch (Throwable throwable) {
            Log.d(LOG_TAG, "shortcut query failed for " + entry.appRef.stableId() + ": " + throwable.getMessage());
            return new ArrayList<>();
        }
    }

    public void invalidateShortcutCache(@Nullable String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            shortcutCache.clear();
            return;
        }
        List<String> keysToRemove = new ArrayList<>();
        for (String key : shortcutCache.keySet()) {
            if (key.startsWith(packageName + "/")) {
                keysToRemove.add(key);
            }
        }
        for (String key : keysToRemove) {
            shortcutCache.remove(key);
        }
    }

    private void launchShortcut(@NonNull ShortcutInfo shortcutInfo) {
        launchShortcut(shortcutInfo, activeAppMenuContext != null ? activeAppMenuContext.anchor : null);
    }

    private void launchShortcut(@NonNull ShortcutInfo shortcutInfo, @Nullable View sourceView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return;
        boolean touchAnimation = shouldUseTouchLaunchAnimation(sourceView);
        long launchDelay = 0L;
        if (touchAnimation && sourceView != null) {
            launchDelay = APP_LAUNCH_TOUCH_DELAY_MS;
        }
        Runnable launcherRunnable = () -> doLaunchShortcut(shortcutInfo, touchAnimation ? sourceView : null);
        if (launchDelay > 0L && sourceView != null) {
            sourceView.postDelayed(launcherRunnable, launchDelay);
        } else {
            launcherRunnable.run();
        }
    }

    private void doLaunchShortcut(@NonNull ShortcutInfo shortcutInfo, @Nullable View sourceView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return;
        try {
            LauncherApps launcherApps = (LauncherApps) getContext().getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (launcherApps == null) return;
            LaunchAnimationContext animationContext = shouldUseTouchLaunchAnimation(sourceView)
                ? buildLaunchAnimationContext(sourceView)
                : null;
            launcherApps.startShortcut(
                shortcutInfo.getPackage(),
                shortcutInfo.getId(),
                animationContext != null ? animationContext.sourceBounds : null,
                animationContext != null && animationContext.options != null
                    ? animationContext.options
                    : ActivityOptions.makeBasic().toBundle(),
                Process.myUserHandle()
            );
            dismissFolderPopup();
            if (lastTerminalView != null) {
                lastTerminalView.clearInputLine();
            }
        } catch (Throwable throwable) {
            Log.d(LOG_TAG, "shortcut launch failed for " + shortcutInfo.getId() + ": " + throwable.getMessage());
        }
    }

    private void openAppInfo(@NonNull LauncherAppEntry entry) {
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + entry.appRef.packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
        } catch (Throwable throwable) {
            Log.d(LOG_TAG, "app info open failed for " + entry.appRef.packageName + ": " + throwable.getMessage());
        }
    }

    private void requestUninstall(@NonNull LauncherAppEntry entry) {
        try {
            Intent intent = new Intent(Intent.ACTION_DELETE);
            intent.setData(Uri.parse("package:" + entry.appRef.packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
        } catch (Throwable throwable) {
            Log.d(LOG_TAG, "uninstall intent failed for " + entry.appRef.packageName + ": " + throwable.getMessage());
        }
    }

    private void removeFromContextSource(@NonNull AppMenuContext context) {
        if (context.pinnedIndex >= 0) {
            removePinnedAt(context.pinnedIndex);
            return;
        }
        if (context.sourceFolderId != null && context.folderEntryRef != null) {
            dismissFolderPopup();
            refreshPinnedItemsFromRepository();
            PinnedFolderItem folder = resolveLatestFolder(context.sourceFolderId);
            if (folder != null) {
                removeAppFromFolder(folder, context.folderEntryRef);
                persistPinsAndReload();
            }
        }
    }

    private void moveContextEntryToDock(@NonNull AppMenuContext context) {
        if (context.sourceFolderId == null || context.folderEntryRef == null) {
            pinEntryToTopLevel(context.entry);
            return;
        }

        dismissFolderPopup();
        refreshPinnedItemsFromRepository();
        PinnedFolderItem sourceFolder = resolveLatestFolder(context.sourceFolderId);
        if (sourceFolder == null) return;
        AppRef resolved = resolveForSelectionRef(context.folderEntryRef);
        PinnedAppItem folderApp = findFolderApp(sourceFolder, resolved);
        int existingPinnedIndex = findPinnedAppIndex(resolved);
        int sourceFolderIndex = findPinnedFolderIndex(sourceFolder);
        removeAppFromFolder(sourceFolder, resolved);
        if (existingPinnedIndex >= 0) {
            persistPinsAndReload();
            return;
        }

        int survivingFolderIndex = findPinnedFolderIndex(sourceFolder);
        int insertionIndex;
        if (survivingFolderIndex >= 0) {
            insertionIndex = survivingFolderIndex + 1;
        } else if (sourceFolderIndex >= 0) {
            insertionIndex = Math.min(sourceFolderIndex + 1, pinnedItems.size());
        } else {
            insertionIndex = pinnedItems.size();
        }
        PinnedIconOverride override = folderApp == null ? null : folderApp.iconOverride;
        pinnedItems.add(clamp(insertionIndex, 0, pinnedItems.size()), new PinnedAppItem(resolved, override));
        persistPinsAndReload();
    }

    private int findPinnedAppIndex(@NonNull AppRef ref) {
        AppRef resolved = resolveForSelectionRef(ref);
        String targetStable = resolved.stableId();
        for (int i = 0; i < pinnedItems.size(); i++) {
            PinnedItem item = pinnedItems.get(i);
            if (!(item instanceof PinnedAppItem)) continue;
            AppRef pinnedRef = resolveForSelectionRef(((PinnedAppItem) item).appRef);
            if (targetStable.equals(pinnedRef.stableId())) {
                return i;
            }
        }
        return -1;
    }

    @Nullable
    private PinnedAppItem findFolderApp(@Nullable PinnedFolderItem folder, @NonNull AppRef ref) {
        if (folder == null) return null;
        AppRef resolved = resolveForSelectionRef(ref);
        String targetStable = resolved.stableId();
        for (PinnedAppItem folderApp : folder.apps) {
            if (targetStable.equals(resolveForSelectionRef(folderApp.appRef).stableId())) {
                return folderApp;
            }
        }
        return null;
    }

    @Nullable
    private PinnedFolderItem resolveLatestFolder(@Nullable String folderId) {
        if (folderId == null) return null;
        if (configRepository != null) {
            PinnedFolderItem folder = configRepository.loadSnapshot().folder(folderId);
            if (folder != null) return folder;
        }
        for (PinnedItem item : pinnedItems) {
            if (item instanceof PinnedFolderItem
                && folderId.equals(((PinnedFolderItem) item).id)) return (PinnedFolderItem) item;
        }
        return null;
    }

    private void refreshPinnedItemsFromRepository() {
        if (configRepository != null) pinnedItems = configRepository.loadPinnedItems();
    }

    private void pinEntryToTopLevel(@NonNull LauncherAppEntry entry) {
        if (findPinnedAppIndex(entry.appRef) >= 0) return;
        pinnedItems.add(new PinnedAppItem(resolveForSelectionRef(entry.appRef)));
        persistPinsAndReload();
    }

    private void changeAppIconForEntry(@NonNull LauncherAppEntry entry) {
        AppRef ref = resolveForSelectionRef(entry.appRef);
        showIconPackPicker(new PinnedAppItem(ref), override -> {
            if (configRepository == null) return;
            configRepository.saveAppIconOverride(ref, override);
            refreshAfterAppIconOverride();
        });
    }

    private void resetAppIcon(@NonNull LauncherAppEntry entry) {
        if (configRepository == null) return;
        configRepository.saveAppIconOverride(resolveForSelectionRef(entry.appRef), null);
        refreshAfterAppIconOverride();
    }

    private void refreshAfterAppIconOverride() {
        dismissAppContextPopup();
        invalidateIconArtwork();
        resolvedRefCache.clear();
        if (appDataProvider != null) appDataProvider.invalidate();
        allApps = new ArrayList<>();
        reloadAllApps();
    }

    /**
     * The untreated artwork for an entry, from the entry itself when it carries bespoke artwork and
     * otherwise from the bounded store. Null when the app has none — the sites that test for that
     * are asking whether there is a picture at all, so they must not see the system stand-in.
     */
    @Nullable
    private Drawable artworkOrNull(@Nullable LauncherAppEntry entry) {
        if (entry == null) return null;
        if (entry.icon != null) return entry.icon;
        return LauncherAppDataProvider.getInstance(getContext()).icons().artwork(entry);
    }

    /**
     * Opens the shortcuts menu because the finger came to rest on the row that owns it. The tracker
     * knows the row wants a submenu; only this view knows what goes in it.
     */
    private void openShortcutsForFocusedRow() {
        if (activeAppMenuContext != null && activeAppMenuShortcuts != null
            && !activeAppMenuShortcuts.isEmpty()) {
            showShortcutsPopup(activeAppMenuContext, activeAppMenuShortcuts, shortcutsMainRowView);
        }
    }

    private void dismissAppContextPopup() {
        dismissShortcutsPopup();
        menuHighlight.clear();
        pendingMenuRows.clear();
        activeAppMenuContext = null;
        activeAppMenuShortcuts = null;
        shortcutsMainRowView = null;
        appContextMenu.dismiss();
    }

    private void dismissShortcutsPopup() {
        menuHighlight.clear();
        shortcutsMenu.dismiss();
    }

    /**
     * Closes every context surface anchored to a launcher icon. Surfaces outside this view (the app
     * drawer) call this when their own anchors go away — a recycled or scrolled-away cell would
     * otherwise leave a menu floating over nothing.
     */
    public void dismissContextPopups() {
        // The drawer calls this from onScrolled, i.e. on every frame of every scroll. With no
        // surface showing there is nothing to dismiss, and the individual dismissers below do
        // unconditional state-clearing work even then.
        if (appContextMenu.window() == null && folderPopupWindow == null
            && shortcutsMenu.window() == null && categoryPickerMenu.window() == null) {
            return;
        }
        dismissAppContextPopup();
        dismissFolderPopup();
        dismissShortcutsPopup();
        dismissCategoryPickerPopup();
    }

    /**
     * The Material popup listing every non-synthetic {@link AppDrawerCategory} plus "Automatic",
     * opened from the "Category" row of the drawer app-context popup. Replaces the old
     * {@code AlertDialog}-based picker with the same glass/blur shell every other launcher popup uses.
     */
    public void showCategoryPickerPopup(
        @NonNull LauncherAppEntry entry,
        @NonNull View anchor,
        @NonNull List<AppDrawerCategory> categories,
        @Nullable AppDrawerCategory current,
        @NonNull java.util.function.Consumer<AppDrawerCategory> onPick
    ) {
        dismissContextPopups();
        LinearLayout shell = menuRows.newShell();

        TextView header = new TextView(getContext());
        header.setText(entry.label);
        header.setTextColor(resolveLauncherTextColor());
        header.setTextSize(12f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(6), dp(8), dp(7));
        shell.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int tintBase = inheritedTintColor & 0x00FFFFFF;
        List<MenuRow> rows = new ArrayList<>();
        rows.add(new MenuRow(addCategoryPickRow(shell,
            getResources().getString(R.string.app_drawer_category_automatic), current == null, tintBase, () -> {
                dismissCategoryPickerPopup();
                onPick.accept(null);
            }), () -> {}));
        for (AppDrawerCategory category : categories) {
            rows.add(new MenuRow(addCategoryPickRow(shell,
                getResources().getString(category.labelRes), category == current, tintBase, () -> {
                    dismissCategoryPickerPopup();
                    onPick.accept(category);
                }), () -> {}));
        }

        int rowWidth = MenuRowWidths.normalize(rows);
        MenuRowWidths.constrainHeader(header, rowWidth);

        categoryPickerMenu.show(MenuSpec.of(shell, tintBase).rows(rows).build(), anchor);
    }

    @NonNull
    private TextView addCategoryPickRow(@NonNull LinearLayout shell, @NonNull String title,
                                        boolean checked, int tintBase, @NonNull Runnable action) {
        return menuRows.addCheckableRow(shell, title, R.drawable.ic_symbol_check_circle, checked,
            tintBase, action);
    }

    /** The drawer's folders {@code entry} can still join, from the shared store. */
    @NonNull
    private List<PinnedFolderItem> drawerFoldersFor(@NonNull LauncherAppEntry entry) {
        if (configRepository == null) return java.util.Collections.emptyList();
        return com.termux.app.launcher.folder.DrawerFolderChoices.offered(
            configRepository.loadSnapshot().drawerFolders(), entry.appRef);
    }

    /**
     * The choice behind the App menu's Add to folder row: the drawer's folders by name, in the
     * same shell as the category picker. A pick adds the app through the store a drop used to use.
     */
    private void showAddToFolderPopup(@NonNull LauncherAppEntry entry, @NonNull View anchor) {
        List<PinnedFolderItem> folders = drawerFoldersFor(entry);
        dismissContextPopups();
        LinearLayout shell = menuRows.newShell();

        TextView header = new TextView(getContext());
        header.setText(entry.label);
        header.setTextColor(resolveLauncherTextColor());
        header.setTextSize(12f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(6), dp(8), dp(7));
        shell.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int tintBase = inheritedTintColor & 0x00FFFFFF;
        List<MenuRow> rows = new ArrayList<>();
        for (PinnedFolderItem folder : folders) {
            String folderId = folder.id;
            rows.add(new MenuRow(menuRows.addActionRow(shell, folder.title, tintBase, () -> {
                dismissCategoryPickerPopup();
                addDrawerAppToFolderFromMenu(folderId, entry);
            }), () -> {}));
        }

        if (!newFolderSecondApps(entry).isEmpty()) {
            rows.add(new MenuRow(menuRows.addActionRow(shell,
                getContext().getString(R.string.app_menu_new_folder_with), tintBase, () -> {
                    dismissCategoryPickerPopup();
                    showSecondAppPopup(entry, anchor);
                }), () -> {}));
        }

        int rowWidth = MenuRowWidths.normalize(rows);
        MenuRowWidths.constrainHeader(header, rowWidth);
        categoryPickerMenu.show(MenuSpec.of(shell, tintBase).rows(rows).build(), anchor);
    }

    @NonNull
    private List<LauncherAppEntry> newFolderSecondApps(@NonNull LauncherAppEntry entry) {
        if (configRepository == null || allApps == null) return java.util.Collections.emptyList();
        List<LauncherAppEntry> second = com.termux.app.launcher.folder.DrawerFolderChoices.secondApps(
            allApps, configRepository.loadSnapshot().drawerFolders(), entry.appRef);
        List<LauncherAppEntry> android = new ArrayList<>(second.size());
        for (LauncherAppEntry e : second) {
            if (!com.termux.app.x11.X11Apps.isLinuxApp(e.appRef)) android.add(e);
        }
        return android;
    }

    /** The second app of a new folder: a plain scrolling list of the drawer's free apps. */
    private void showSecondAppPopup(@NonNull LauncherAppEntry first, @NonNull View anchor) {
        List<LauncherAppEntry> candidates = newFolderSecondApps(first);
        if (candidates.isEmpty()) return;
        LinearLayout shell = menuRows.newShell();

        TextView header = new TextView(getContext());
        header.setText(R.string.app_menu_pick_second_app);
        header.setTextColor(resolveLauncherTextColor());
        header.setTextSize(12f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(6), dp(8), dp(7));
        shell.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int tintBase = inheritedTintColor & 0x00FFFFFF;
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        List<MenuRow> rows = new ArrayList<>();
        for (LauncherAppEntry second : candidates) {
            String stableId = second.appRef.stableId();
            rows.add(new MenuRow(menuRows.addActionRow(list, second.label, tintBase, () -> {
                dismissCategoryPickerPopup();
                createDrawerFolderFromMenu(first, stableId);
            }), () -> {}));
        }
        int rowWidth = MenuRowWidths.normalize(rows);
        MenuRowWidths.constrainHeader(header, rowWidth);
        android.widget.ScrollView scroll = new android.widget.ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        shell.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(Math.min(candidates.size(), 7) * 36)));
        categoryPickerMenu.show(MenuSpec.of(shell, tintBase).rows(rows).build(), anchor);
    }

    private void createDrawerFolderFromMenu(@NonNull LauncherAppEntry first,
                                            @NonNull String secondStableId) {
        if (configRepository == null) return;
        createDrawerFolder(configRepository.loadSnapshot().revision, first, secondStableId);
    }

    private void addDrawerAppToFolderFromMenu(@NonNull String folderId,
                                              @NonNull LauncherAppEntry entry) {
        if (configRepository == null) return;
        LauncherConfigRepository.MutationResult result = addDrawerAppToFolder(
            configRepository.loadSnapshot().revision, folderId, entry.appRef.stableId());
        if (result == LauncherConfigRepository.MutationResult.CAPACITY) {
            AppNotice.show(getContext(), R.string.folder_capacity_reached, false);
        }
    }

    private void dismissCategoryPickerPopup() {
        categoryPickerMenu.dismiss();
    }

    private void showNotificationPopup(
        @NonNull LauncherAppEntry entry,
        @NonNull View anchor
    ) {
        showNotificationPopup(entry, anchor, false);
    }

    private void showNotificationPopup(
        @NonNull LauncherAppEntry entry,
        @NonNull View anchor,
        boolean foregroundRetried
    ) {
        List<StatusBarNotification> notifications =
            LauncherNotificationBadgeStore.getNotificationsForPackage(entry.appRef.packageName);
        if (notifications.isEmpty()) return;
        dismissNotificationPopup();
        dismissAppContextPopup();
        dismissFolderPopup();

        Activity hostActivity = findHostActivity();
        if (!foregroundRetried && hostActivity != null && !hostActivity.hasWindowFocus()) {
            // A translucent call can leave the launcher visible while another task still owns the
            // focused window. Bring this user-selected reply surface forward before attaching its
            // PopupWindow, otherwise Android cannot route an input connection to it.
            Intent foregroundIntent = new Intent(hostActivity, hostActivity.getClass());
            foregroundIntent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            hostActivity.startActivity(foregroundIntent);
            postDelayed(() -> {
                if (isAttachedToWindow() && anchor.isAttachedToWindow())
                    showNotificationPopup(entry, anchor, true);
            }, 120L);
            return;
        }

        NotificationCardSurface.Content content = notificationCards.buildContent(
            entry.label, iconForDisplay(entry, dp(24)), notifications);

        // Notification content must remain readable even when the dock itself is configured as
        // nearly transparent. Keep the Material surface hue and let blur provide the glass feel.
        int tintBase = resolveLauncherPanelColor() & 0x00FFFFFF;
        final PopupWindow[] holder = new PopupWindow[1];
        // Detached: this window is focusable from creation, carries its own dim, and its dismiss
        // bookkeeping spans two fields, so the view keeps the reference and the module only builds,
        // places and animates it away.
        notificationPopupWindow = detachedMenuSurface.buildDetached(
            MenuSpec.of(content.shell, tintBase)
                .tightWrap(false)
                .width(notificationCards.preferredWidth(notifications))
                .minimumOpacityPercent(88)
                .verticalScrollbar(false)
                .onDismiss(() -> {
                    if (notificationPopupWindow == holder[0]) {
                        notificationPopupWindow = null;
                        notificationPopupPackage = null;
                        notificationPopupKeys = Collections.emptySet();
                        notificationReplyEditor = null;
                    }
                    if (notificationInteractionPopup == holder[0]) {
                        notificationInteractionPopup = null;
                        if (notificationPopupInteractionListener != null)
                            notificationPopupInteractionListener.onNotificationPopupDismissed();
                    }
                })
                .build());
        holder[0] = notificationPopupWindow;
        // Focusability is a window creation concern on current Android releases. Retrofitting it
        // with PopupWindow.update() can leave a focused EditText whose window is never registered
        // as the IME target.
        notificationPopupWindow.setFocusable(true);
        notificationPopupWindow.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        notificationPopupWindow.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
        notificationInteractionPopup = notificationPopupWindow;
        notificationPopupPackage = entry.appRef.packageName;
        Set<String> shownKeys = new HashSet<>();
        for (StatusBarNotification sbn : notifications) {
            shownKeys.add(sbn.getKey() + "@" + sbn.getPostTime());
        }
        notificationPopupKeys = Collections.unmodifiableSet(shownKeys);
        // The window is focusable from creation (see setFocusable above — retrofitting focus with
        // PopupWindow.update() can leave a focused EditText whose window is never registered as the
        // IME target). The handoff that follows removes the embedded keyboard before an inline reply
        // asks for IME focus.
        detachedMenuSurface.placeAtAnchor(notificationPopupWindow, anchor, true);
        if (notificationPopupWindow instanceof com.termux.app.launcher.popup.LayerPopupWindow) {
            // In the launcher's layer nothing resizes for the system keyboard: the popup is placed
            // again above it whenever it comes, goes or changes height.
            ((com.termux.app.launcher.popup.LayerPopupWindow) notificationPopupWindow).setOnImeMoved(
                () -> detachedMenuSurface.moveToAnchor(holder[0], anchor));
        }
        applyNotificationPopupDim(notificationPopupWindow);
        if (notificationPopupInteractionListener != null)
            notificationPopupInteractionListener.onNotificationPopupShown();
        // Swiping a pinned icon means "reply to this app", so open a composer whenever there is
        // one to open. getNotificationsForPackage sorts newest-first and each card keeps only its
        // first free-form action, so target 0 is the latest conversation — which is what the gesture
        // means. The card is highlighted and scrolled to, so which one it picked is never a mystery.
        NotificationCardSurface.ReplyTarget autoReplyTarget = shouldAutoOpenNotificationReply(
            content.replyTargets.size()) ? content.replyTargets.get(0) : null;
        NotificationCardSurface.ReplyTarget finalAutoReplyTarget = autoReplyTarget;
        if (finalAutoReplyTarget != null) notificationCards.highlightReplyCard(finalAutoReplyTarget);
        if (finalAutoReplyTarget != null) {
            post(() -> {
                if (notificationPopupWindow != holder[0] || !holder[0].isShowing()) return;
                notificationCards.beginReply(finalAutoReplyTarget);
            });
        }
    }

    /** @see NotificationCardSurface#shouldAutoOpenReply(int) */
    static boolean shouldAutoOpenNotificationReply(int replyTargetCount) {
        return NotificationCardSurface.shouldAutoOpenReply(replyTargetCount);
    }

    /** @see NotificationCardSurface#shouldDismissOnKeyChange(boolean, boolean) */
    static boolean shouldDismissNotificationPopupOnKeyChange(boolean keysChanged,
                                                            boolean composing) {
        return NotificationCardSurface.shouldDismissOnKeyChange(keysChanged, composing);
    }

    /** @see NotificationCardSurface#adaptiveWidth(int, int, int, int) */
    static int adaptiveNotificationPopupWidth(
        int preferredWidth,
        int requiredActionWidth,
        int minimumWidth,
        int maximumWidth
    ) {
        return NotificationCardSurface.adaptiveWidth(
            preferredWidth, requiredActionWidth, minimumWidth, maximumWidth);
    }

    /** Composing means the reply field has focus or already holds text. */
    private boolean isComposingReply() {
        EditText editor = notificationReplyEditor;
        if (editor == null) return false;
        return editor.isFocused() || !TextUtils.isEmpty(editor.getText());
    }

    @Nullable
    private Activity findHostActivity() {
        Context context = getContext();
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == context) break;
            context = base;
        }
        return context instanceof Activity ? (Activity) context : null;
    }

    /** How much the notification popup dims what is behind it. */
    private static final float NOTIFICATION_POPUP_DIM = 0.74f;

    private void applyNotificationPopupDim(@NonNull PopupWindow popup) {
        if (popup instanceof com.termux.app.launcher.popup.LayerPopupWindow) {
            // Under Terl the popup stands in the launcher's own window: its root is the
            // launcher's, so the dim is drawn in the layer rather than asked of a window.
            ((com.termux.app.launcher.popup.LayerPopupWindow) popup).setDimBehind(NOTIFICATION_POPUP_DIM);
            return;
        }
        View content = popup.getContentView();
        if (content == null) return;
        content.post(() -> {
            if (!popup.isShowing()) return;
            View popupDecor = content.getRootView();
            ViewGroup.LayoutParams rawParams = popupDecor.getLayoutParams();
            if (!(rawParams instanceof WindowManager.LayoutParams)) return;
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) rawParams;
            params.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            params.dimAmount = NOTIFICATION_POPUP_DIM;
            WindowManager windowManager =
                (WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE);
            if (windowManager != null) {
                try {
                    windowManager.updateViewLayout(popupDecor, params);
                } catch (IllegalArgumentException ignored) {
                    // The popup may have been dismissed between posting and applying the dim.
                }
            }
        });
    }

    /**
     * The IME side of an inline reply: only this window's owner can flip its soft-input mode and
     * chase window focus, so the card surface asks for it through its listener.
     */
    private void enableNotificationReplyInput(@NonNull EditText reply) {
        PopupWindow popup = notificationPopupWindow;
        if (popup == null || !popup.isShowing()) return;
        // Under Terl the launcher takes the system keyboard's hold (AGENTS.md: the system IME).
        if (popup instanceof com.termux.app.launcher.popup.LayerPopupWindow
            && notificationPopupInteractionListener != null)
            notificationPopupInteractionListener.onSystemImeRequested();
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        popup.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        popup.update();
        applyNotificationPopupDim(popup);
        reply.post(() -> requestNotificationReplyIme(reply, popup, 0));
    }

    /**
     * The held-icon card's reply, in place (#458): the card's window takes the keyboard, the field
     * the focus, and the card is laid out again above the keyboard as it comes up (and for its
     * composer, which stands where its actions were).
     */
    private void enableHeldCardReplyInput(@NonNull EditText reply) {
        PopupWindow popup = appContextMenu.window();
        if (popup == null || !appContextMenu.takeAppMenuTyping()) return;
        View content = popup.getContentView();
        if (popup instanceof com.termux.app.launcher.popup.LayerPopupWindow && content != null) {
            // In the launcher's layer the card hears the keyboard from the activity's own insets
            // pass, not from insets that would have to reach it through the sheets host.
            ((com.termux.app.launcher.popup.LayerPopupWindow) popup).setOnImeMoved(() -> {
                if (appContextMenu.window() == popup) appContextMenu.refitAppMenu(content);
            });
        }
        if (content != null) {
            // Fitted again only when the frame the keyboard leaves has changed (AnchoredMenu).
            ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
                if (appContextMenu.window() == popup) appContextMenu.refitAppMenu(view);
                return insets;
            });
        }
        // The launcher takes the system keyboard's hold before it shows (AGENTS.md: the system IME).
        if (notificationPopupInteractionListener != null)
            notificationPopupInteractionListener.onSystemImeRequested();
        reply.post(() -> {
            if (appContextMenu.window() != popup || !popup.isShowing()) return;
            // The composer stands where the actions were: fitted for what the card holds now.
            appContextMenu.refitAppMenuNow(reply);
            requestReplyIme(reply, () -> appContextMenu.window() == popup && popup.isShowing(), 0);
        });
        // Below Android 11 no window insets carry the keyboard: the card is fitted once it is up.
        reply.postDelayed(() -> {
            if (appContextMenu.window() == popup && popup.isShowing()) appContextMenu.refitAppMenu(reply);
        }, HELD_CARD_REFIT_MS);
    }

    /** When the held-icon card is fitted again after its reply raised the keyboard, below Android 11. */
    private static final long HELD_CARD_REFIT_MS = 350L;

    private void requestNotificationReplyIme(
        @NonNull EditText reply,
        @NonNull PopupWindow popup,
        int attempt
    ) {
        requestReplyIme(reply, () -> notificationPopupWindow == popup && popup.isShowing(), attempt);
    }

    /** Gives {@code reply} the focus and the keyboard while {@code open} holds, retrying a few times. */
    private void requestReplyIme(
        @NonNull EditText reply,
        @NonNull java.util.function.BooleanSupplier open,
        int attempt
    ) {
        if (!open.getAsBoolean()) return;
        reply.requestFocus();
        InputMethodManager inputMethodManager =
            (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (inputMethodManager != null)
            inputMethodManager.showSoftInput(reply, InputMethodManager.SHOW_IMPLICIT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            && reply.getWindowInsetsController() != null) {
            reply.getWindowInsetsController().show(WindowInsets.Type.ime());
        }
        // Bringing the launcher above a translucent call or overlay is asynchronous. Retry only
        // while this reply field has not yet acquired window focus.
        if (!reply.hasWindowFocus() && attempt < 4) {
            reply.postDelayed(() -> requestReplyIme(reply, open, attempt + 1), 90L);
        }
    }

    private void dismissNotificationPopup() {
        if (notificationPopupWindow == null) return;
        PopupWindow popup = notificationPopupWindow;
        notificationPopupWindow = null;
        notificationPopupPackage = null;
        notificationPopupKeys = Collections.emptySet();
        notificationReplyEditor = null;
        detachedMenuSurface.dismissAnimated(popup, null);
    }

    private void dismissIconPickerPopup() {
        if (iconPickerDialog != null) {
            final Dialog dialog = iconPickerDialog;
            iconPickerDialog = null;
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
        }
    }


    private int findPinnedFolderIndex(@NonNull PinnedFolderItem folder) {
        for (int i = 0; i < pinnedItems.size(); i++) {
            PinnedItem item = pinnedItems.get(i);
            if (!(item instanceof PinnedFolderItem)) continue;
            if (((PinnedFolderItem) item).id.equals(folder.id)) return i;
        }
        return -1;
    }

    private void updateFolderDragInsertionPreview(int targetIndex) {
        if (targetIndex < 0) {
            clearFolderDragInsertionPreview();
            return;
        }
        int maxSlots = Math.max(1, maxButtonCount);
        int clamped = clamp(targetIndex, 0, maxSlots - 1);
        if (folderDragHoverIndex == clamped) return;
        folderDragHoverIndex = clamped;
        applyBarDragTransforms();
    }

    private void clearFolderDragInsertionPreview() {
        if (folderDragHoverIndex < 0) return;
        folderDragHoverIndex = -1;
        applyBarDragTransforms();
    }

    private void applyBarDragTransforms() {
        int maxSlots = Math.max(1, maxButtonCount);
        float insertShift = (folderDragHoverIndex >= 0) ? Math.max(dp(10), getWidth() / (float) Math.max(4, maxSlots) * 0.35f) : 0f;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child == null) continue;
            // The Drawer tile and the palette tile are not apps the drop shifts; the apps before
            // them are its children in their own order.
            if (child == drawerTileSlot || child == paletteTileSlot || child == floatTileSlot) continue;
            float tx = 0f;
            if (folderDragHoverIndex >= 0 && i >= folderDragHoverIndex) {
                tx += insertShift;
            }
            child.animate().translationX(tx).setDuration(90).setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private static final class AppMenuContext {
        final LauncherAppEntry entry;
        final View anchor;
        final int pinnedIndex;
        @Nullable final String sourceFolderId;
        @Nullable final AppRef folderEntryRef;
        /** Set for an icon on Home: what its Remove from Home row runs. */
        @Nullable final Runnable removeFromHome;
        /** The icon was pressed on the dock's row itself, so the card offers Edit dock. */
        boolean onDock;
        /** The icon was pressed in the drawer (grid, search result or category tile). */
        boolean fromDrawer;
        /** The icon was held on the Terl bar: the card is the bar's (Remove from dock, Edit dock). */
        boolean fromBar;

        AppMenuContext(
            @NonNull LauncherAppEntry entry,
            @NonNull View anchor,
            int pinnedIndex,
            @Nullable String sourceFolderId,
            @Nullable AppRef folderEntryRef
        ) {
            this(entry, anchor, pinnedIndex, sourceFolderId, folderEntryRef, null);
        }

        AppMenuContext(
            @NonNull LauncherAppEntry entry,
            @NonNull View anchor,
            int pinnedIndex,
            @Nullable String sourceFolderId,
            @Nullable AppRef folderEntryRef,
            @Nullable Runnable removeFromHome
        ) {
            this.entry = entry;
            this.anchor = anchor;
            this.pinnedIndex = pinnedIndex;
            this.sourceFolderId = sourceFolderId;
            this.folderEntryRef = folderEntryRef;
            this.removeFromHome = removeFromHome;
        }
    }

    private static final class LongPressPickupState {
        final View sourceView;
        final int pinnedIndex;
        float downRawX;
        float downRawY;
        /**
         * Whether {@link #downRawX}/{@link #downRawY} are where this finger went down. A state the
         * long press had to make itself saw no DOWN, so it takes the first MOVE as its origin
         * rather than the screen's corner, which read as a long drag the moment the menu opened.
         */
        boolean downKnown = true;
        /** The farthest the finger has got from its origin since the menu opened, in px. */
        float maxTravelPx = 0f;
        boolean menuShown = false;
        boolean dragStarted = false;
        boolean selectionArmed = false;
        boolean leftAnchor = false;
        boolean notificationSwipeStarted = false;
        /** The DOWN landed on an icon wearing a badge, so a quick reply is this stream's to arm. */
        boolean notificationBadged = false;
        /** A toward-centre swipe has armed but not yet committed; only a contested edge gets here. */
        boolean notificationArmed = false;
        long downAtMs = 0L;

        LongPressPickupState(@NonNull View sourceView, int pinnedIndex, float downRawX, float downRawY) {
            this.sourceView = sourceView;
            this.pinnedIndex = pinnedIndex;
            this.downRawX = downRawX;
            this.downRawY = downRawY;
        }
    }

    @NonNull
    private static List<String> buildDisplayLabels(@NonNull List<LauncherAppEntry> apps) {
        Map<String, Integer> counts = new HashMap<>();
        for (LauncherAppEntry app : apps) {
            String key = normalizeLookupValue(app.label);
            counts.put(key, counts.containsKey(key) ? counts.get(key) + 1 : 1);
        }

        List<String> labels = new ArrayList<>(apps.size());
        for (LauncherAppEntry app : apps) {
            String label = app.label == null ? "" : app.label.trim();
            if (label.isEmpty()) {
                labels.add(app.appRef.packageName);
                continue;
            }
            String key = normalizeLookupValue(label);
            if (counts.get(key) != null && counts.get(key) > 1) {
                labels.add(label + " (" + app.appRef.packageName + ")");
            } else {
                labels.add(label);
            }
        }
        return labels;
    }

    @NonNull
    private static String buildSearchableAppText(@NonNull LauncherAppEntry app) {
        String label = app.label == null ? "" : app.label;
        String packageName = app.appRef.packageName == null ? "" : app.appRef.packageName;
        String activityName = app.appRef.activityName == null ? "" : app.appRef.activityName;
        return label + " " + packageName + " " + activityName;
    }

    private static boolean matchesLookupQuery(@NonNull String query, @NonNull String haystack) {
        String trimmed = query.trim();
        if (trimmed.isEmpty()) return true;
        String lowerQuery = trimmed.toLowerCase(Locale.ROOT);
        String lowerHaystack = haystack.toLowerCase(Locale.ROOT);
        if (lowerHaystack.contains(lowerQuery)) {
            return true;
        }
        String normalizedQuery = normalizeLookupValue(trimmed);
        return !normalizedQuery.isEmpty() && normalizeLookupValue(haystack).contains(normalizedQuery);
    }

    @NonNull
    private static String normalizeLookupValue(@Nullable String value) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder normalized = new StringBuilder(value.length());
        boolean previousWasSpace = true;
        for (int i = 0; i < value.length(); i++) {
            char c = Character.toLowerCase(value.charAt(i));
            if (Character.isLetterOrDigit(c)) {
                normalized.append(c);
                previousWasSpace = false;
            } else if (!previousWasSpace) {
                normalized.append(' ');
                previousWasSpace = true;
            }
        }
        int length = normalized.length();
        if (length > 0 && normalized.charAt(length - 1) == ' ') {
            normalized.setLength(length - 1);
        }
        return normalized.toString();
    }

    @NonNull
    private List<PinnedAppItem> collectSelectedFolderApps(
        @NonNull PinnedFolderItem folder,
        @NonNull List<LauncherAppEntry> source,
        @NonNull Set<String> selectedIds
    ) {
        Map<String, PinnedIconOverride> existingOverrides = folderIconOverridesByStableId(folder);
        List<PinnedAppItem> selectedApps = new ArrayList<>();
        for (LauncherAppEntry app : source) {
            if (selectedIds.contains(app.appRef.stableId())) {
                AppRef ref = resolveForSelectionRef(app.appRef);
                selectedApps.add(new PinnedAppItem(ref, existingOverrides.get(ref.stableId())));
            }
        }
        return normalizePinnedAppItems(selectedApps);
    }

    @NonNull
    private List<PinnedAppItem> normalizePinnedAppItems(@NonNull List<PinnedAppItem> apps) {
        List<PinnedAppItem> normalized = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (PinnedAppItem app : apps) {
            AppRef resolved = resolveForSelectionRef(app.appRef);
            if (TextUtils.isEmpty(resolved.packageName)) {
                continue;
            }
            if (seen.add(resolved.stableId())) {
                normalized.add(new PinnedAppItem(resolved, app.iconOverride));
            }
        }
        return normalized;
    }

    @NonNull
    private static Map<String, PinnedIconOverride> folderIconOverridesByStableId(@NonNull PinnedFolderItem folder) {
        Map<String, PinnedIconOverride> overrides = new HashMap<>();
        for (PinnedAppItem folderApp : folder.apps) {
            if (folderApp.iconOverride != null && folderApp.iconOverride.isValid()) {
                overrides.put(folderApp.appRef.stableId(), folderApp.iconOverride);
            }
        }
        return overrides;
    }

    private void applyNormalizedFolderSelection(int folderIndex, @NonNull PinnedFolderItem folder, @NonNull List<PinnedAppItem> selectedApps) {
        int resolvedIndex = folderIndex >= 0 ? folderIndex : findPinnedFolderIndex(folder);
        if (resolvedIndex < 0 || resolvedIndex >= pinnedItems.size()) {
            applyDrawerFolderSelection(folder, selectedApps);
            return;
        }
        if (selectedApps.isEmpty()) {
            pinnedItems.remove(resolvedIndex);
        } else if (selectedApps.size() == 1) {
            pinnedItems.set(resolvedIndex, selectedApps.get(0));
        } else {
            folder.apps.clear();
            folder.apps.addAll(selectedApps);
            pinnedItems.set(resolvedIndex, folder);
        }
        persistPinsAndReload();
    }

    /**
     * Persists an edit to a drawer-only folder (one with no dock slot) by mutating the shared
     * snapshot entity: {@code savePinnedItems} retains drawer entities and its normalize pass
     * collapses folders left with fewer than two members.
     */
    private void applyDrawerFolderSelection(@NonNull PinnedFolderItem folder, @NonNull List<PinnedAppItem> selectedApps) {
        if (configRepository == null) return;
        PinnedFolderItem entity = resolveLatestFolder(folder.id);
        if (entity == null) return;
        entity.apps.clear();
        entity.apps.addAll(selectedApps);
        persistPinsAndReload();
    }

    /** Deletes a drawer-only folder entity; the repository publish recomposes dock and drawer. */
    private void dissolveDrawerFolder(@NonNull String folderId) {
        if (configRepository == null) return;
        configRepository.dissolveFolder(configRepository.loadSnapshot().revision, folderId);
    }


    private void showFolderAppendRejected(@NonNull LauncherFolderMutator.AppendResult result) {
        int message = result == LauncherFolderMutator.AppendResult.CAPACITY
            ? R.string.folder_capacity_reached : R.string.folder_already_contains_app;
        AppNotice.show(getContext(), message, false);
    }

    private static void syncFolderChecks(@NonNull ListView listView, @NonNull List<LauncherAppEntry> apps, @NonNull Set<String> selectedIds) {
        for (int i = 0; i < apps.size(); i++) {
            listView.setItemChecked(i, selectedIds.contains(apps.get(i).appRef.stableId()));
        }
    }

    private boolean startPinnedDrag(@NonNull View view, int sourceIndex) {
        ClipData clip = ClipData.newPlainText("pinned-item", Integer.toString(sourceIndex));
        PinnedDragState dragState = new PinnedDragState(sourceIndex);
        Drawable ghost = renderedDragGhost(sourceIndex, Math.max(1, iconSizePx()));
        if (ghost == null) return false;
        View.DragShadowBuilder shadow = createRaisedDragShadow(ghost, Math.max(1, iconSizePx()));
        activePinnedDragSourceView = view;
        activePinnedDragState = dragState;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            view.startDragAndDrop(clip, shadow, dragState, 0);
        } else {
            view.startDrag(clip, shadow, dragState, 0);
        }
        return true;
    }

    /**
     * Window-level drag out of the folder popup, mirroring {@link #startPinnedDrag}: the drag
     * carries the member's folder id + ref instead of a dock index. The popup is hidden — not
     * dismissed — so the system drag keeps its source window; the dock's drag listener finishes
     * the dismissal on ACTION_DRAG_ENDED.
     */
    private boolean startFolderEntryDrag(@NonNull View view, @NonNull LauncherAppEntry entry,
                                         @NonNull String sourceFolderId) {
        int sizePx = Math.max(1, iconSizePx());
        Drawable ghost = getRenderedIcon(entry, sizePx);
        if (ghost == null) return false;
        FolderEntryDragState dragState = new FolderEntryDragState(sourceFolderId,
            resolveForSelectionRef(entry.appRef));
        ClipData clip = ClipData.newPlainText(FOLDER_ENTRY_CLIP_LABEL, dragState.appRef.stableId());
        View.DragShadowBuilder shadow = createRaisedDragShadow(ghost, sizePx);
        activePinnedDragSourceView = view;
        activeFolderEntryDragState = dragState;
        boolean started;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            started = view.startDragAndDrop(clip, shadow, dragState, crossWindowDragFlags());
        } else {
            started = view.startDrag(clip, shadow, dragState, 0);
        }
        if (!started) {
            activePinnedDragSourceView = null;
            activeFolderEntryDragState = null;
            return false;
        }
        sharedFolderPopup.hideForDrag();
        return true;
    }

    @NonNull
    private Drawable renderedDragGhost(int sourceIndex, int sizePx) {
        if (sourceIndex < 0 || sourceIndex >= pinnedItems.size()) return null;
        PinnedItem item = pinnedItems.get(sourceIndex);
        PinnedAppItem app = item instanceof PinnedAppItem ? (PinnedAppItem) item
            : item instanceof PinnedFolderItem && !((PinnedFolderItem) item).apps.isEmpty()
                ? ((PinnedFolderItem) item).apps.get(0) : null;
        LauncherAppEntry entry = app == null ? null : resolvePinnedApp(app);
        return entry == null ? null : getRenderedIcon(entry, sizePx);
    }

    @NonNull
    private View.DragShadowBuilder createRaisedDragShadow(@NonNull Drawable drawable, int sizePx) {
        return new View.DragShadowBuilder() {
            @Override
            public void onProvideShadowMetrics(@NonNull Point outShadowSize, @NonNull Point outShadowTouchPoint) {
                outShadowSize.set(sizePx, sizePx);
                outShadowTouchPoint.set(sizePx / 2, Math.min(sizePx - 1, Math.round(sizePx * 0.86f)));
            }

            @Override public void onDrawShadow(@NonNull Canvas canvas) {
                Rect previous = new Rect(drawable.getBounds());
                drawable.setBounds(0, 0, sizePx, sizePx);
                drawable.draw(canvas);
                drawable.setBounds(previous);
            }
        };
    }

    /** Invalidates pickup/local state before the dock row is hidden. */
    public void cancelActiveDockDrag() {
        abortDockLift();
        carryLeave();
        PinnedDragState state = activePinnedDragState;
        if (state != null) state.cancelled = true;
        FolderEntryDragState folderState = activeFolderEntryDragState;
        if (folderState != null) {
            folderState.cancelled = true;
            sharedFolderPopup.dismissImmediate();
        }
        View source = activePinnedDragSourceView;
        if (source != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) source.cancelDragAndDrop();
        activePinnedDragSourceView = null;
        activePinnedDragState = null;
        activeFolderEntryDragState = null;
        activeLongPressPickupState = null;
        clearFolderDragInsertionPreview();
        reorderExit();
    }

    // ---- Icons carried onto and out of the row ------------------------------------------------

    /**
     * What the dock asks of the launcher around it while one of its icons is lifted out of the
     * row: Home, to put it down on, and the band and dress for the Remove and Uninstall targets.
     * Without one, an icon lifted out of the row reorders the row only, as it always did.
     */
    public interface LiftHost {
        /** Home, to put a lifted icon down on; null where there is none. */
        @Nullable com.termux.app.launcher.widget.HomeAppDrop.Target homeAppDropTarget();
        /** The status chrome along the top of the screen, on screen; false with none there. */
        default boolean dropTargetBand(@NonNull Rect outOnScreen) { return false; }
        /** What the terminal is wearing, for the targets to wear the notice pill's dress. */
        @Nullable default com.termux.app.notice.TerminalDress.Source dropTargetDress() {
            return null;
        }
        boolean reducedMotion();
        /** How the slot a lifted icon left is hidden while it is in the air; the lift's owner's. */
        @NonNull com.termux.app.dock.LiftSourceSlot.Shade<View> liftSourceShade();
    }

    @Nullable private LiftHost liftHost;

    /** Who takes an icon lifted out of the row; null keeps a lift to reordering the row. */
    public void setLiftHost(@Nullable LiftHost host) {
        liftHost = host;
    }

    /**
     * A point along the pinned row as a drop sees it: the app slot under it, the pin a drop there
     * lands on (or the end of the list), and how far across the slot it is. One instance, refilled.
     */
    private static final class DropSlot {
        /** The page's app slot under the point, around the Drawer tile where the row has one. */
        int hoveredSlot;
        int targetIndex;
        @Nullable PinnedItem targetItem;
        float dropXRatio;
    }

    private final DropSlot dropSlot = new DropSlot();

    /** The slot a drop at {@code localX} along the row lands on, from the page as drawn. */
    @NonNull
    private DropSlot dropSlotAt(float localX) {
        int drawerColumn = shownDrawerColumn();
        int paletteColumn = shownPaletteColumn();
        int floatColumn = shownFloatColumn();
        boolean tiles = drawerColumn >= 0 || paletteColumn >= 0 || floatColumn >= 0;
        int slotCount = tiles
            ? pinnedColumnCount(drawerTileAppSlots) : Math.max(1, maxButtonCount);
        float width = Math.max(1f, getWidth());
        float x = Math.max(0f, Math.min(width, localX));
        float slotWidth = width / slotCount;
        int hoveredSlot = clamp((int) (x / Math.max(1f, slotWidth)), 0, slotCount - 1);
        float slotStartX = hoveredSlot * slotWidth;
        float dropXRatio = slotWidth <= 0f ? 0.5f
            : Math.max(0f, Math.min(1f, (x - slotStartX) / slotWidth));
        if (tiles) {
            // Columns around the still tiles hold the page's apps in order; a drop on a tile
            // itself lands beside the nearest app, on the side the finger is, or the other where
            // none is.
            int app = com.termux.app.dock.PaletteTilePolicy.appAt(hoveredSlot, drawerColumn,
                paletteColumn, floatColumn, drawerTileAppSlots);
            if (app < 0) {
                int after = -1;
                for (int c = hoveredSlot + 1; c < slotCount && after < 0; c++)
                    after = com.termux.app.dock.PaletteTilePolicy.appAt(c, drawerColumn,
                        paletteColumn, floatColumn, drawerTileAppSlots);
                int before = -1;
                for (int c = hoveredSlot - 1; c >= 0 && before < 0; c--)
                    before = com.termux.app.dock.PaletteTilePolicy.appAt(c, drawerColumn,
                        paletteColumn, floatColumn, drawerTileAppSlots);
                boolean right = (dropXRatio >= 0.5f && after >= 0) || before < 0;
                app = Math.max(0, right ? after : before);
                dropXRatio = right ? 0f : 1f;
            }
            hoveredSlot = app;
        }
        int pageOffset = Math.max(0, pinnedPageIndex) * Math.max(1, pinnedItemsPerPage);
        int size = pinnedItems == null ? 0 : pinnedItems.size();
        int targetIndex = clamp(pinnedIndexAtDrawnSlot(drawnPinnedIndices, hoveredSlot,
            pageOffset), 0, size);
        DropSlot slot = dropSlot;
        slot.hoveredSlot = hoveredSlot;
        slot.targetIndex = targetIndex;
        slot.targetItem = pinnedItems != null && targetIndex < size
            ? pinnedItems.get(targetIndex) : null;
        slot.dropXRatio = dropXRatio;
        return slot;
    }

    // ---- Live reorder of the row ----------------------------------------------------------

    private final DockReorderPolicy reorder = new DockReorderPolicy();
    /** Whether {@link #reorder} has begun for the page in view and this drag. */
    private boolean reorderActive;
    /** The page-local slot of the carried pin on the page in view, or -1. */
    private int reorderSource = -1;
    /** How many drawn pins the reorder began with. */
    private int reorderCount;
    private boolean[] reorderMergeable = new boolean[8];
    private final Runnable reorderTick = this::tickReorder;
    /** When the posted {@link #reorderTick} runs, or -1 with none posted. */
    private long reorderTickDueMs = -1L;

    /**
     * The finger is at {@code localX} along the row with a pin or app in hand: the icons part
     * around the slot it rests on and the one it rests on arms to take it as a folder
     * ({@link DockReorderPolicy}). Begins on the first hover of a drag and again after a page turn.
     *
     * @param sourceIndex  the carried pin's index in the stored list, or -1 for one from outside
     * @param carriedApp   what is carried is an app, which a folder or an icon can take
     * @param appsTakeIt   an app icon can take it as a folder (a member of a folder does not)
     * @param ownFolderId  the folder a carried member came from, which does not take it back
     */
    private void reorderHover(float localX, int sourceIndex, boolean carriedApp,
                              boolean appsTakeIt, @Nullable String ownFolderId) {
        if (vertical) return;
        DropSlot slot = dropSlotAt(localX);
        if (!reorderActive) beginReorder(sourceIndex, carriedApp, appsTakeIt, ownFolderId);
        if (reorder.hover(slot.hoveredSlot, slot.dropXRatio, SystemClock.uptimeMillis())) {
            applyReorder();
        }
        scheduleReorderTick();
    }

    /** A release at {@code localX}: what the drop does, read from {@link #reorder}. */
    @NonNull
    private DockReorderPolicy.Kind settleReorder(float localX, int sourceIndex, boolean carriedApp,
                                                 boolean appsTakeIt, @Nullable String ownFolderId) {
        DropSlot slot = dropSlotAt(localX);
        if (!reorderActive) beginReorder(sourceIndex, carriedApp, appsTakeIt, ownFolderId);
        reorder.hover(slot.hoveredSlot, slot.dropXRatio, SystemClock.uptimeMillis());
        return reorder.release();
    }

    private void beginReorder(int sourceIndex, boolean carriedApp, boolean appsTakeIt,
                              @Nullable String ownFolderId) {
        int[] drawn = drawnPinnedIndices;
        int count = Math.min(drawn == null ? 0 : drawn.length, pageAppViews.size());
        if (reorderMergeable.length < count) reorderMergeable = new boolean[count];
        reorderSource = -1;
        for (int i = 0; i < count; i++) {
            int pin = drawn[i];
            if (pin == sourceIndex) reorderSource = i;
            PinnedItem item = pinnedItems != null && pin >= 0 && pin < pinnedItems.size()
                ? pinnedItems.get(pin) : null;
            boolean takes = false;
            if (carriedApp && pin != sourceIndex) {
                if (item instanceof PinnedFolderItem) {
                    PinnedFolderItem folder = (PinnedFolderItem) item;
                    takes = folder.apps.size() < PinnedFolderItem.MAX_APPS
                        && !folder.id.equals(ownFolderId);
                } else {
                    takes = item instanceof PinnedAppItem && appsTakeIt;
                }
            }
            reorderMergeable[i] = takes;
        }
        reorderCount = count;
        reorder.begin(count, Math.max(1, pinnedItemsPerPage), reorderSource, reorderMergeable);
        reorderActive = true;
    }

    private void tickReorder() {
        reorderTickDueMs = -1L;
        if (!reorderActive) return;
        int was = reorder.gap();
        if (reorder.tick(SystemClock.uptimeMillis())) {
            applyReorder();
            if (reorder.gap() != was) {
                Haptics.tick(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
        }
        scheduleReorderTick();
    }

    /** One pending run, at the moment the policy next has something to commit. */
    private void scheduleReorderTick() {
        long due = reorder.nextDueMs();
        // A finger moving within one slot keeps the run already posted for it.
        if (due == reorderTickDueMs) return;
        removeCallbacks(reorderTick);
        reorderTickDueMs = due;
        if (due >= 0L) postDelayed(reorderTick, Math.max(0L, due - SystemClock.uptimeMillis()));
    }

    /** The column app {@code slot} of the page in view stands in. */
    private int reorderColumn(int slot) {
        if (drawerTileAppSlots <= 0) return slot;
        return com.termux.app.dock.PaletteTilePolicy.slotOf(slot, shownDrawerColumn(),
            shownPaletteColumn(), shownFloatColumn(), drawerTileAppSlots);
    }

    /**
     * Eases every drawn app to where {@link #reorder} shows it: a whole column per slot, an icon
     * pushed off the page faded out, the armed one swollen. The still tiles do not move.
     */
    private void applyReorder() {
        int columns = Math.max(1, getColumnCount());
        float step = getWidth() / (float) columns
            * (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1f : 1f);
        boolean instant = liftHost != null && liftHost.reducedMotion();
        int perPage = Math.max(1, pinnedItemsPerPage);
        int count = Math.min(reorderCount, pageAppViews.size());
        for (int i = 0; i < count; i++) {
            if (i == reorderSource) continue;
            View view = pageAppViews.get(i);
            if (view == null) continue;
            int own = reorderColumn(i);
            boolean pushed = reorder.pushed(i);
            int to = pushed ? reorderColumn(perPage - 1) + 1 : reorderColumn(reorder.shownSlot(i));
            if (own < 0 || to < 0) continue;
            float tx = (to - own) * step;
            float alpha = pushed ? 0f : 1f;
            float scale = reorder.armed() == i
                ? com.termux.app.launcher.widget.HomeFolderPolicy.MERGE_TARGET_SCALE : 1f;
            view.animate().cancel();
            if (instant) {
                view.setTranslationX(tx);
                view.setAlpha(alpha);
                view.setScaleX(scale);
                view.setScaleY(scale);
                continue;
            }
            boolean slides = view.getTranslationX() != tx || view.getAlpha() != alpha;
            view.animate().translationX(tx).alpha(alpha).scaleX(scale).scaleY(scale)
                .setDuration(slides ? DockReorderPolicy.SLIDE_MS : 120L)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    /** The finger left the row or the drag ended: the icons ease back and the reorder is over. */
    private void reorderExit() {
        removeCallbacks(reorderTick);
        reorderTickDueMs = -1L;
        if (!reorderActive) return;
        reorderActive = false;
        reorder.leave();
        applyReorder();
    }

    /** The row is drawn again, or the drop re-lays it: the reorder is over, views left as they are. */
    private void reorderDiscard() {
        removeCallbacks(reorderTick);
        reorderTickDueMs = -1L;
        reorderActive = false;
    }

    /** The pin drawn at page-local slot {@code item}, or null. */
    @Nullable
    private PinnedItem drawnPinAt(int item) {
        int[] drawn = drawnPinnedIndices;
        if (pinnedItems == null || drawn == null || item < 0 || item >= drawn.length) return null;
        int pin = drawn[item];
        return pin >= 0 && pin < pinnedItems.size() ? pinnedItems.get(pin) : null;
    }

    /**
     * The index in the stored list that an insertion at {@code at} among the page's other pins is:
     * the index of the pin it goes before, or just past the page's last drawn one.
     */
    private int globalInsertion(int at) {
        int[] drawn = drawnPinnedIndices;
        int pageOffset = Math.max(0, pinnedPageIndex) * Math.max(1, pinnedItemsPerPage);
        if (drawn == null || drawn.length == 0) return pageOffset;
        if (at < reorder.listSize()) return drawn[reorder.itemAt(at)];
        return drawn[drawn.length - 1] + 1;
    }

    /** Whether a carried icon is over the row now, its gap open. */
    private boolean carryHovering;
    /** Which end of the row the carried icon rests at (-1, +1), or 0; and where along it, in px. */
    private int carryEdgeDirection;
    private float carryEdgeX;
    private final Runnable carryEdgeFlip = this::flipCarriedPage;
    private final int[] carryLocation = new int[2];

    /**
     * Whether the row takes an icon carried onto it: lying down, on its pinned pages (not the A–Z
     * row or a typed line's suggestions), on screen, with somewhere to keep its pins.
     */
    private boolean takesCarriedIcons() {
        return !vertical && configRepository != null && isShown() && activeAzLetter == null
            && !azPreviewRendered && TextUtils.isEmpty(lastInput.trim());
    }

    /**
     * A carried icon at ({@code rawX}, {@code rawY}) on screen: over the row, a gap opens at the
     * slot under it and a rest at either end turns the page ({@link DockDropPolicy}). The gap moves
     * only when the slot under the finger changes, so a resting finger costs nothing.
     */
    private boolean carryHover(float rawX, float rawY) {
        if (!takesCarriedIcons()) {
            carryLeave();
            return false;
        }
        getLocationOnScreen(carryLocation);
        float x = rawX - carryLocation[0];
        float y = rawY - carryLocation[1];
        // Just above or below the row is still the row until the icon is Home's: the lift's
        // slab may sink the row under a finger near its top edge.
        if (getWidth() <= 0 || !DockDropPolicy.carriedOverRow(y, 0f, getHeight(), density())) {
            carryLeave();
            return false;
        }
        // Beside the row is still the row: its end slot, and the end that turns the page.
        x = Math.max(0f, Math.min(getWidth() - 1f, x));
        carryHovering = true;
        DockLift lift = dockLift;
        reorderHover(x, lift == null ? -1 : liftSourceIndex(lift), true, true, null);
        watchCarryEdge(x);
        return true;
    }

    /** The carried icon left the row, or was let go: the gap closes and the ends stop turning. */
    private void carryLeave() {
        stopCarryEdge();
        carryHovering = false;
        reorderExit();
    }

    /** A carried icon resting in the band at either end of the row turns the page after a pause. */
    private void watchCarryEdge(float localX) {
        carryEdgeX = localX;
        int direction = DockDropPolicy.edgeDirection(localX, getWidth(),
            dp((float) DockDropPolicy.EDGE_BAND_DP), pinnedPageIndex, getPinnedPagesCount());
        if (direction == carryEdgeDirection) return;
        carryEdgeDirection = direction;
        removeCallbacks(carryEdgeFlip);
        if (direction != 0) postDelayed(carryEdgeFlip, DockDropPolicy.EDGE_HOLD_MS);
    }

    private void stopCarryEdge() {
        removeCallbacks(carryEdgeFlip);
        carryEdgeDirection = 0;
    }

    /**
     * The rest at the row's end lasted: the next page slides in, as a swipe brings it, and the one
     * after follows after the same pause for as long as the icon stays there.
     */
    private void flipCarriedPage() {
        int direction = DockDropPolicy.edgeDirection(carryEdgeX, getWidth(),
            dp((float) DockDropPolicy.EDGE_BAND_DP), pinnedPageIndex, getPinnedPagesCount());
        carryEdgeDirection = direction;
        if (direction == 0) return;
        animatePageSwitch(direction, 0f);
        postDelayed(carryEdgeFlip, DockDropPolicy.EDGE_HOLD_MS);
    }

    /**
     * An app carried in from Home let go over the row: into the slot under the finger on the page
     * in view (a full page gives its last icon to the next), onto an icon to make a folder, or into
     * the folder under it ({@link DockDropPolicy#outcome}).
     */
    private boolean carryDropApp(@NonNull AppRef app, float rawX, float rawY) {
        if (!takesCarriedIcons() || pinnedItems == null) return false;
        getLocationOnScreen(carryLocation);
        DockReorderPolicy.Kind kind = settleReorder(rawX - carryLocation[0], -1, true, true, null);
        boolean merge = kind == DockReorderPolicy.Kind.MERGE;
        AppRef ref = resolveForSelectionRef(app);
        PinnedItem target = merge ? drawnPinAt(reorder.index()) : null;
        PinnedFolderItem folder = target instanceof PinnedFolderItem
            ? (PinnedFolderItem) target : null;
        DockDropPolicy.Outcome outcome = DockDropPolicy.outcome(findPinnedAppIndex(ref) >= 0,
            target instanceof PinnedAppItem, folder != null,
            folder != null && folder.containsApp(ref),
            folder != null && folder.apps.size() < PinnedFolderItem.MAX_APPS, merge);
        switch (outcome) {
            case ALREADY_THERE:
                AppNotice.show(getContext(), R.string.dock_already_has_app, false);
                return false;
            case FOLDER_FULL:
                showFolderAppendRejected(LauncherFolderMutator.AppendResult.CAPACITY);
                return false;
            case ADD_TO_FOLDER:
                folder.apps.add(new PinnedAppItem(ref));
                break;
            case MAKE_FOLDER:
                pinnedItems.set(drawnPinnedIndices[reorder.index()],
                    dockFolderOf((PinnedAppItem) target, new PinnedAppItem(ref)));
                break;
            case INSERT:
            default:
                if (kind == DockReorderPolicy.Kind.NONE) return false;
                pinnedItems.add(DockDropPolicy.insertIndex(pinnedPageIndex,
                    Math.max(1, pinnedItemsPerPage), pinnedItems.size(),
                    globalInsertion(reorder.index())), new PinnedAppItem(ref));
                break;
        }
        reorderDiscard();
        persistPinsAndReload();
        return true;
    }

    /**
     * A new dock folder in the place of {@code target}, holding it and {@code added} (unless they
     * are the same app), as dropping one icon on another makes one.
     */
    @NonNull
    private PinnedFolderItem dockFolderOf(@NonNull PinnedAppItem target,
                                          @Nullable PinnedAppItem added) {
        AppRef targetRef = resolveForSelectionRef(target.appRef);
        PinnedFolderItem folder = new PinnedFolderItem(UUID.randomUUID().toString(), "Folder");
        folder.apps.add(new PinnedAppItem(targetRef, target.iconOverride));
        if (added != null) {
            AppRef addedRef = resolveForSelectionRef(added.appRef);
            if (!targetRef.stableId().equals(addedRef.stableId())) {
                folder.apps.add(new PinnedAppItem(addedRef, added.iconOverride));
            }
        }
        return folder;
    }

    /**
     * The row as a place to put down an app carried in from Home or the drawer: apps only (a
     * stack's apps, in pick order); it settles the slot under the point itself.
     */
    @NonNull
    public com.termux.app.launcher.items.ItemTarget dockTarget() {
        return dockTarget;
    }

    private final int[] dockTargetAt = new int[2];

    private final com.termux.app.launcher.items.ItemTarget dockTarget =
            new com.termux.app.launcher.items.ItemTarget() {
        @NonNull @Override public com.termux.app.launcher.items.ItemTargets.Kind kind() {
            return com.termux.app.launcher.items.ItemTargets.Kind.V1_DOCK;
        }

        @Override public boolean accepts(@NonNull com.termux.app.launcher.items.Payload p) {
            return isShown() && com.termux.app.launcher.items.ItemTargets.takes(kind(), p);
        }

        @Override public boolean hover(@NonNull com.termux.app.launcher.items.Payload p,
                                       float rawX, float rawY) {
            if (!com.termux.app.launcher.items.ItemTargets.takes(kind(), p)) {
                carryLeave();
                return false;
            }
            return carryHover(rawX, rawY);
        }

        @Override public void leave() {
            carryLeave();
        }

        @Nullable @Override public Landing landing(@NonNull com.termux.app.launcher.items.Payload p,
                                                   float rawX, float rawY) {
            return hover(p, rawX, rawY) ? Landing.at(rawX, rawY) : null;
        }

        @Nullable @Override public Landing landingAt(@NonNull com.termux.app.launcher.items.Payload p) {
            if (!accepts(p) || getWidth() == 0) return null;
            getLocationOnScreen(dockTargetAt);
            // The far end, mid-height: the slot after the last icon.
            return Landing.at(dockTargetAt[0] + getWidth() - 1, dockTargetAt[1] + getHeight() / 2f);
        }

        @NonNull @Override public Dropped drop(@NonNull com.termux.app.launcher.items.Payload p,
                                               @NonNull Landing landing) {
            if (landing.kind != Landing.Kind.POINT) return Dropped.REFUSED;
            if (p instanceof com.termux.app.launcher.items.Payload.App) {
                boolean taken = carryDropApp(((com.termux.app.launcher.items.Payload.App) p).app,
                    landing.rawX, landing.rawY);
                carryLeave();
                return Dropped.of(taken);
            }
            if (!(p instanceof com.termux.app.launcher.items.Payload.Stack)) return Dropped.REFUSED;
            List<com.termux.app.launcher.items.Payload> apps =
                com.termux.app.launcher.items.ItemTargets.takenOf(kind(),
                    (com.termux.app.launcher.items.Payload.Stack) p);
            // Each goes down at the same slot, pushing the one before along: the last first,
            // so the row reads in pick order.
            List<com.termux.app.launcher.items.Payload> took = new ArrayList<>();
            for (int i = apps.size() - 1; i >= 0; i--) {
                com.termux.app.launcher.items.Payload app = apps.get(i);
                if (carryDropApp(((com.termux.app.launcher.items.Payload.App) app).app,
                        landing.rawX, landing.rawY)) {
                    took.add(0, app);
                }
            }
            carryLeave();
            // v1's row writes its own store: the move offers no Undo of its own.
            return Dropped.took(took, null);
        }
    };

    /** An app icon lifted out of the row, riding the finger that lifted it. */
    private static final class DockLift {
        @NonNull final com.termux.app.launcher.widget.IconCarry carry;
        /** The pin as it was lifted, matched by identity when the row has changed since. */
        @NonNull final PinnedAppItem pin;
        final int sourceIndex;
        @NonNull final LauncherAppEntry entry;
        /** The slot it left, hidden while it is in the air, shown again however the lift ends. */
        @NonNull final com.termux.app.dock.LiftSourceSlot<View> source;
        /** The row's children have been told the stream is no longer theirs. */
        boolean childrenCancelled;
        /** The pointer that lifted the icon and carries it. */
        final int carryPointerId;
        /** Where that pointer was last, on screen. */
        float carryRawX;
        float carryRawY;
        /** A second pointer turning the dock page: its id (-1 none) and where it came down. */
        int pagingPointerId = -1;
        float pagingDownRawX;
        float pagingDownRawY;
        @Nullable VelocityTracker pagingVelocity;

        DockLift(@NonNull com.termux.app.launcher.widget.IconCarry carry,
                 @NonNull PinnedAppItem pin, int sourceIndex, @NonNull LauncherAppEntry entry,
                 int carryPointerId, float rawX, float rawY,
                 @NonNull com.termux.app.dock.LiftSourceSlot.Shade<View> shade) {
            this.source = new com.termux.app.dock.LiftSourceSlot<>(shade);
            this.carryPointerId = carryPointerId;
            this.carryRawX = rawX;
            this.carryRawY = rawY;
            this.carry = carry;
            this.pin = pin;
            this.sourceIndex = sourceIndex;
            this.entry = entry;
        }
    }

    @Nullable private DockLift dockLift;
    /** The row drops every event up to the end of the stream whose carrying finger has lifted. */
    private boolean swallowDockLiftStream;

    /**
     * Lifts the app at {@code pinnedIndex} out of the row under the finger, which goes on from
     * here as a carry ({@code IconCarry}): back onto the row reorders it, onto Home puts it there
     * and unpins it (a move), onto Remove unpins it with an Undo, onto Uninstall asks the system.
     * False for what is not lifted this way (a folder, a rail, no host), which keeps the row's own
     * drag.
     */
    private boolean beginDockLift(@NonNull View pressTarget, int pinnedIndex, float rawX,
                                  float rawY, int pointerId) {
        LiftHost lifts = liftHost;
        if (lifts == null || vertical || pinnedItems == null || pinnedIndex < 0
            || pinnedIndex >= pinnedItems.size()) return false;
        PinnedItem item = pinnedItems.get(pinnedIndex);
        if (!(item instanceof PinnedAppItem)) return false;
        PinnedAppItem pin = (PinnedAppItem) item;
        LauncherAppEntry entry = resolvePinnedApp(pin);
        if (entry == null) return false;
        int size = Math.max(1, iconSizePx());
        Drawable icon = getRenderedIcon(entry, size);
        if (icon == null) return false;
        View slot = pressTarget;
        while (slot.getParent() != this && slot.getParent() instanceof View) {
            slot = (View) slot.getParent();
        }
        if (slot.getParent() != this) return false;
        int[] at = carryLocation;
        pressTarget.getLocationOnScreen(at);
        float dx = at[0] + (pressTarget.getWidth() - size) / 2f - rawX;
        float dy = at[1] + (pressTarget.getHeight() - size) / 2f - rawY;
        com.termux.app.launcher.widget.HomeAppDrop drop =
            new com.termux.app.launcher.widget.HomeAppDrop(entry.appRef,
                entry.label == null ? "" : entry.label, icon, size);
        List<com.termux.app.launcher.widget.HomeDropTargets.Target> targets =
            com.termux.app.launcher.widget.LiftDropPolicy.targetsFor(
                com.termux.app.launcher.widget.LiftDropPolicy.Item.DOCK_APP,
                com.termux.app.launcher.widget.LiftOverlay.canUninstall(getContext(),
                    entry.appRef));
        DockLift[] made = new DockLift[1];
        com.termux.app.launcher.widget.IconCarry carry = new com.termux.app.launcher.widget.IconCarry(
            this, com.termux.app.launcher.widget.LiftDropPolicy.Item.DOCK_APP, drop, targets,
            new com.termux.app.launcher.widget.IconCarry.Host() {
                @Override @Nullable
                public com.termux.app.launcher.widget.HomeAppDrop.Target home() {
                    return lifts.homeAppDropTarget();
                }
                @Override public boolean hoverDock(float x, float y) { return carryHover(x, y); }
                @Override public void leaveDock() { carryLeave(); }
                @Override public boolean handsOverToHome(float x, float y) {
                    getLocationOnScreen(carryLocation);
                    return DockDropPolicy.handsOverToHome(x, y, carryLocation[0],
                        carryLocation[1], carryLocation[0] + getWidth(),
                        carryLocation[1] + getHeight(), density());
                }
                @Override public boolean dropOnDock(float x, float y) {
                    DockLift lift = made[0];
                    return lift != null && dropLiftedOnRow(lift, x);
                }
                @Override public boolean targetBand(@NonNull Rect out) {
                    return lifts.dropTargetBand(out);
                }
                @Override @Nullable
                public com.termux.app.notice.TerminalDress.Source targetDress() {
                    return lifts.dropTargetDress();
                }
                @Override public void onTarget(
                        @NonNull com.termux.app.launcher.widget.HomeDropTargets.Target target) {
                    DockLift lift = made[0];
                    if (lift == null) return;
                    if (target == com.termux.app.launcher.widget.HomeDropTargets.Target.UNINSTALL) {
                        revealLiftSource(lift);
                        requestUninstall(lift.entry);
                    } else {
                        unpinWithUndo(lift.pin);
                    }
                }
                @Override public void onPlacedOnHome() {
                    DockLift lift = made[0];
                    // Moved, not copied: it leaves the row, and a move takes no Undo.
                    if (lift != null) unpin(lift.pin);
                }
                @Override public void onReturned() {
                    DockLift lift = made[0];
                    if (lift != null) revealLiftSource(lift);
                }
                @Override public void onEnded() {
                    // Every end, the edge of the screen and a cancel included: nothing the row
                    // hid for the lift stays hidden.
                    DockLift lift = made[0];
                    if (lift != null) revealLiftSource(lift);
                }
                @Override public boolean reducedMotion() { return lifts.reducedMotion(); }
            });
        DockLift lift = new DockLift(carry, pin, pinnedIndex, entry, pointerId, rawX, rawY,
            lifts.liftSourceShade());
        made[0] = lift;
        dockLift = lift;
        lift.source.hide(slot);
        if (!carry.begin(icon, size, dx, dy, rawX, rawY)) {
            dockLift = null;
            lift.source.end();
            return false;
        }
        return true;
    }

    /**
     * The finger that lifted an icon out of the row, from the event after the lift to its release:
     * the row's children are told once that the stream is no longer theirs, and every move of the
     * carrying pointer goes to the carry. The row's own gesture state then stands down as for a
     * cancel.
     *
     * <p>A second finger that lands while the icon is carried turns the dock page when it lifts, by
     * the plain swipe's rule ({@link DockDropPolicy#secondFingerTurn}), and the carry goes on over
     * the new page. It must land on the row (or another view in the row's touch chain): with
     * motion-event splitting on, a finger elsewhere goes to the view under it and never reaches
     * here. The carrying finger lifting first ends the carry there, and the rest of the stream is
     * swallowed.
     */
    private void routeDockLift(@NonNull DockLift lift, @NonNull MotionEvent event) {
        if (!lift.childrenCancelled) {
            lift.childrenCancelled = true;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }
        int action = event.getActionMasked();
        int carryIndex = event.findPointerIndex(lift.carryPointerId);
        if (carryIndex >= 0) {
            lift.carryRawX = rawXOf(event, carryIndex);
            lift.carryRawY = rawYOf(event, carryIndex);
        }
        if (lift.pagingVelocity != null) lift.pagingVelocity.addMovement(event);
        if (action == MotionEvent.ACTION_MOVE) {
            if (carryIndex >= 0) lift.carry.move(lift.carryRawX, lift.carryRawY);
            return;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            int index = event.getActionIndex();
            if (lift.pagingPointerId < 0 && event.getPointerId(index) != lift.carryPointerId) {
                lift.pagingPointerId = event.getPointerId(index);
                lift.pagingDownRawX = rawXOf(event, index);
                lift.pagingDownRawY = rawYOf(event, index);
                lift.pagingVelocity = VelocityTracker.obtain();
                lift.pagingVelocity.addMovement(event);
            }
            return;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            int index = event.getActionIndex();
            int id = event.getPointerId(index);
            if (id == lift.pagingPointerId) {
                turnDockPageBySecondFinger(lift, event, index);
                return;
            }
            if (id != lift.carryPointerId) return;
            endDockLift(lift, event, lift.carryRawX, lift.carryRawY, false);
            swallowDockLiftStream = true;
            return;
        }
        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL
            && action != MotionEvent.ACTION_DOWN) return;
        endDockLift(lift, event, event.getRawX(), event.getRawY(),
            action != MotionEvent.ACTION_UP);
    }

    /** Ends the carry at ({@code rawX}, {@code rawY}) and stands the row's own gesture down. */
    private void endDockLift(@NonNull DockLift lift, @NonNull MotionEvent event, float rawX,
                             float rawY, boolean canceled) {
        dockLift = null;
        releaseDockLiftPaging(lift);
        lift.carry.end(rawX, rawY, canceled);
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    /** The second finger lifted: its travel turns the page, or does not, and it is done either way. */
    private void turnDockPageBySecondFinger(@NonNull DockLift lift, @NonNull MotionEvent event,
                                            int index) {
        VelocityTracker tracker = lift.pagingVelocity;
        float vx = 0f;
        if (tracker != null) {
            tracker.computeCurrentVelocity(1000);
            vx = tracker.getXVelocity(lift.pagingPointerId);
        }
        float dx = rawXOf(event, index) - lift.pagingDownRawX;
        float dy = rawYOf(event, index) - lift.pagingDownRawY;
        releaseDockLiftPaging(lift);
        int delta = DockDropPolicy.secondFingerTurn(dx, dy, vx, resolvePageSwipeCommitDistancePx(),
            density(), pinnedPageIndex, getPinnedPagesCount());
        if (delta == 0) return;
        if (!animatePageSwitch(delta, DockPagingModel.settleVelocityHint(dx, vx))) return;
        // The next turn at the row's end needs a full hold again.
        stopCarryEdge();
    }

    private static void releaseDockLiftPaging(@NonNull DockLift lift) {
        lift.pagingPointerId = -1;
        if (lift.pagingVelocity != null) {
            lift.pagingVelocity.recycle();
            lift.pagingVelocity = null;
        }
    }

    /** The pointer's position on screen: {@code getRawX(int)} is API 29, the row's floor is 26. */
    private static float rawXOf(@NonNull MotionEvent event, int index) {
        return event.getX(index) + (event.getRawX() - event.getX());
    }

    private static float rawYOf(@NonNull MotionEvent event, int index) {
        return event.getY(index) + (event.getRawY() - event.getY());
    }

    /** Ends an icon's lift that the row can no longer finish (it is hidden or torn down). */
    private void abortDockLift() {
        DockLift lift = dockLift;
        if (lift == null) return;
        dockLift = null;
        releaseDockLiftPaging(lift);
        lift.carry.end(0f, 0f, true);
    }

    /**
     * The lifted icon let go back over the row: the row's own reorder, onto an icon a folder, onto
     * a folder into it, exactly as the row's drag does.
     */
    private boolean dropLiftedOnRow(@NonNull DockLift lift, float rawX) {
        if (pinnedItems == null || !takesCarriedIcons()) return false;
        int source = liftSourceIndex(lift);
        if (source < 0) return false;
        getLocationOnScreen(carryLocation);
        DockReorderPolicy.Kind kind = settleReorder(rawX - carryLocation[0], source, true, true,
            null);
        // Back onto its own slot, or onto nothing: nothing moves.
        if (kind == DockReorderPolicy.Kind.NONE) return false;
        boolean merge = kind == DockReorderPolicy.Kind.MERGE;
        boolean moved = applyPinnedDrop(new PinnedDragState(source),
            merge ? drawnPinnedIndices[reorder.index()] : -1,
            merge ? -1 : globalInsertion(reorder.index()));
        if (moved) reorderDiscard();
        return moved;
    }

    /** Where in the stored list the lifted pin is now: its own index, or where its twin went. */
    private int liftSourceIndex(@NonNull DockLift lift) {
        if (pinnedItems == null) return -1;
        return lift.sourceIndex < pinnedItems.size()
            && pinnedItems.get(lift.sourceIndex) == lift.pin
            ? lift.sourceIndex : indexOfSamePin(pinnedItems, lift.pin);
    }

    /**
     * The slot the lifted icon left shows again: the one the row drew for it last, since every
     * drawing during the lift hands its slot to the lift. Drawing the row again would not do: a
     * drawing that matches the one on screen is skipped, and left the slot hidden.
     */
    private void revealLiftSource(@NonNull DockLift lift) {
        lift.source.end();
    }

    /**
     * Hides a Linux app from the drawer through the same switch its settings page holds, and offers
     * it back. Pins and folders keep pointing at it: only discovery is hidden.
     */
    private void hideAppWithUndo(@NonNull LauncherAppEntry entry) {
        Context context = getContext();
        // One store for every app: a Linux app's own settings switch writes the same set.
        com.termux.app.launcher.data.LauncherHiddenAppsStore store =
            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(context).hiddenApps();
        AppRef ref = entry.appRef;
        store.setHidden(ref, true);
        refreshDrawerAfterHiddenChange();
        AppNotice.undoable(context, context.getString(R.string.app_menu_hidden, entry.label),
            context.getString(R.string.home_item_removed_undo_hint), () -> {
                store.setHidden(ref, false);
                refreshDrawerAfterHiddenChange();
            }, com.termux.app.launcher.widget.HomeItemUndo.HOLD_MS, R.drawable.ic_rl_eye_off);
    }

    /** The bar's Remove from dock: the pin leaves the dock and an Undo puts it back where it was. */
    private void removeFromDockWithUndo(@NonNull LauncherAppEntry entry, int pinnedIndex) {
        PinnedAppItem pin = pinnedAppAt(pinnedIndex);
        if (pin == null && configRepository != null) {
            String target = resolveForSelectionRef(entry.appRef).stableId();
            for (PinnedItem item : configRepository.loadPinnedItems()) {
                if (item instanceof PinnedAppItem && target.equals(resolveForSelectionRef(
                        ((PinnedAppItem) item).appRef).stableId())) {
                    pin = (PinnedAppItem) item;
                    break;
                }
            }
        }
        if (pin != null) unpinWithUndo(pin);
    }

    /** The drawer reads the provider's filtered list again, so the icon leaves (or returns) at once. */
    private void refreshDrawerAfterHiddenChange() {
        if (appDataProvider != null) allApps = appDataProvider.getAllApps();
        resolvedRefCache.clear();
        invalidateAzRankCache();
        if (hiddenAppsChangedListener != null) hiddenAppsChangedListener.run();
    }

    public void setHiddenAppsChangedListener(@Nullable Runnable listener) {
        this.hiddenAppsChangedListener = listener;
    }

    /** Takes {@code pin} out of the row as the store holds it now, without an Undo. */
    private void unpin(@NonNull PinnedItem pin) {
        unpinFromStore(pin);
    }

    /** Takes {@code pin} out of the row and offers it back for five seconds, as Home's Remove does. */
    private void unpinWithUndo(@NonNull PinnedItem pin) {
        int index = unpinFromStore(pin);
        if (index < 0) return;
        Context context = getContext();
        AppNotice.undoable(context, context.getString(R.string.dock_item_removed),
            context.getString(R.string.home_item_removed_undo_hint), () -> restorePin(pin, index),
            com.termux.app.launcher.widget.HomeItemUndo.HOLD_MS, R.drawable.ic_rl_delete);
    }

    /**
     * Removes {@code pin} from the list the store holds now (the row's copy may be behind it), and
     * returns where it was, or -1 when it was not there.
     */
    private int unpinFromStore(@NonNull PinnedItem pin) {
        if (configRepository == null) {
            int index = pinnedItems == null ? -1 : indexOfSamePin(pinnedItems, pin);
            if (index >= 0) {
                pinnedItems.remove(index);
                persistPinsAndReload();
            }
            return index;
        }
        List<PinnedItem> stored = configRepository.loadPinnedItems();
        int index = indexOfSamePin(stored, pin);
        pinnedItems = stored;
        if (index < 0) {
            reloadWithInput("", lastTerminalView);
            return -1;
        }
        stored.remove(index);
        persistPinsAndReload();
        return index;
    }

    /** The Undo of {@link #unpinWithUndo}: the pin goes back where it was, unless it is back already. */
    private void restorePin(@NonNull PinnedItem pin, int index) {
        List<PinnedItem> stored = configRepository != null
            ? configRepository.loadPinnedItems() : pinnedItems;
        if (stored == null || indexOfSamePin(stored, pin) >= 0) return;
        stored.add(DockDropPolicy.restoreIndex(index, stored.size()), pin);
        pinnedItems = stored;
        persistPinsAndReload();
    }

    private final int[] homeDropAt = new int[2];

    /**
     * An app carried out of the drawer: the row hears the drag so Home's follower gets every
     * point over it. Home drives the row through {@code dockDrop()}; nothing is reordered here.
     */
    private boolean handleHomeAppDropEvent(@NonNull View targetView,
            @NonNull com.termux.app.launcher.widget.HomeAppDrop drop, @NonNull DragEvent event) {
        int action = event.getAction();
        if (action != DragEvent.ACTION_DRAG_LOCATION && action != DragEvent.ACTION_DROP) return true;
        com.termux.app.launcher.widget.HomeAppDrop.Follower follower = drop.follower();
        if (follower == null) return action != DragEvent.ACTION_DROP;
        targetView.getLocationOnScreen(homeDropAt);
        float rawX = homeDropAt[0] + event.getX();
        float rawY = homeDropAt[1] + event.getY();
        if (action == DragEvent.ACTION_DRAG_LOCATION) {
            follower.moveTo(rawX, rawY);
            return true;
        }
        return follower.releaseAt(rawX, rawY);
    }

    private boolean handlePinnedBarDragEvent(@NonNull View targetView, @NonNull DragEvent event) {
        Object localState = event.getLocalState();
        if (localState instanceof com.termux.app.launcher.widget.HomeAppDrop) {
            return handleHomeAppDropEvent(targetView,
                (com.termux.app.launcher.widget.HomeAppDrop) localState, event);
        }
        boolean pinnedDrag = localState instanceof PinnedDragState;
        FolderEntryDragState folderEntry = resolveFolderEntryDrag(event);
        boolean folderEntryDrag = folderEntry != null;
        if (!pinnedDrag && !folderEntryDrag) return false;

        DropSlot slot = dropSlotAt(event.getX());
        int hoveredSlot = slot.hoveredSlot;
        int targetIndex = slot.targetIndex;
        PinnedItem targetItem = slot.targetItem;
        float dropXRatio = slot.dropXRatio;
        // The row lying down opens its gap live; the rail keeps the nudge and the ratio.
        boolean live = !vertical;
        int sourceIndex = pinnedDrag ? ((PinnedDragState) localState).sourceIndex : -1;
        boolean carriedApp = !pinnedDrag || (pinnedItems != null && sourceIndex >= 0
            && sourceIndex < pinnedItems.size()
            && pinnedItems.get(sourceIndex) instanceof PinnedAppItem);
        String ownFolderId = folderEntryDrag ? folderEntry.folderId : null;

        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                if (live) reorderHover(event.getX(), sourceIndex, carriedApp, pinnedDrag, ownFolderId);
                else updateFolderDragInsertionPreview(hoveredSlot);
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                if (live) reorderHover(event.getX(), sourceIndex, carriedApp, pinnedDrag, ownFolderId);
                else updateFolderDragInsertionPreview(hoveredSlot);
                // A pin held at either end of the row turns its page, as a carried icon does.
                if (live) watchCarryEdge(event.getX());
                return true;
            case DragEvent.ACTION_DRAG_ENTERED:
                targetView.setAlpha(0.92f);
                if (live) reorderHover(event.getX(), sourceIndex, carriedApp, pinnedDrag, ownFolderId);
                else updateFolderDragInsertionPreview(hoveredSlot);
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                targetView.setAlpha(1f);
                stopCarryEdge();
                reorderExit();
                return true;
            case DragEvent.ACTION_DROP: {
                targetView.setAlpha(1f);
                stopCarryEdge();
                clearFolderDragInsertionPreview();
                int mergeIndex = -1;
                int insertion;
                if (live) {
                    DockReorderPolicy.Kind kind = settleReorder(event.getX(), sourceIndex,
                        carriedApp, pinnedDrag, ownFolderId);
                    if (kind == DockReorderPolicy.Kind.NONE) {
                        reorderExit();
                        return false;
                    }
                    boolean merge = kind == DockReorderPolicy.Kind.MERGE;
                    mergeIndex = merge ? drawnPinnedIndices[reorder.index()] : -1;
                    insertion = merge ? -1 : globalInsertion(reorder.index());
                } else {
                    if (targetItem instanceof PinnedFolderItem
                        || (targetItem instanceof PinnedAppItem
                            && DockDropPolicy.onIcon(dropXRatio))) {
                        mergeIndex = targetIndex;
                    }
                    insertion = computeInsertionIndex(targetIndex, targetItem, dropXRatio);
                }
                boolean done = folderEntryDrag
                    ? applyFolderEntryDrop(folderEntry, mergeIndex, insertion)
                    : applyPinnedDrop((PinnedDragState) localState, mergeIndex, insertion);
                if (done) reorderDiscard();
                else reorderExit();
                return done;
            }
            case DragEvent.ACTION_DRAG_ENDED:
                targetView.setAlpha(1f);
                stopCarryEdge();
                clearFolderDragInsertionPreview();
                reorderExit();
                // A folder-entry drag left its source popup hidden but alive; finish it now.
                if (folderEntryDrag) sharedFolderPopup.dismissImmediate();
                activePinnedDragSourceView = null;
                activePinnedDragState = null;
                activeFolderEntryDragState = null;
                return true;
            default:
                return false;
        }
    }

    /**
     * The pin a drop over drawn column {@code slot} lands on: the pin that column draws, or just
     * past the last drawn pin for a column beyond it. A pin that does not resolve is not drawn, so
     * the column alone (the page offset plus the column) would name its neighbour.
     *
     * @param drawn each drawn column's index in the stored list, or null before a pinned render
     */
    static int pinnedIndexAtDrawnSlot(@Nullable int[] drawn, int slot, int pageOffset) {
        if (drawn == null || drawn.length == 0) return pageOffset + slot;
        if (slot < drawn.length) return drawn[Math.max(0, slot)];
        return drawn[drawn.length - 1] + 1 + (slot - drawn.length);
    }

    /**
     * Applies the drop of a pin of the row: onto the item at {@code mergeIndex} (a folder it joins,
     * an app it makes a folder with), or, with none, into the list at {@code insertionIndex}, a
     * position before the move that takes the pin out.
     */
    private boolean applyPinnedDrop(@NonNull PinnedDragState dragState, int mergeIndex,
                                    int insertionIndex) {
        if (dragState.cancelled) return false;
        if (dragState.sourceIndex < 0 || dragState.sourceIndex >= pinnedItems.size()) return false;
        if (mergeIndex >= pinnedItems.size()) return false;
        PinnedItem targetItem = mergeIndex >= 0 ? pinnedItems.get(mergeIndex) : null;

        PinnedItem sourceItem = pinnedItems.get(dragState.sourceIndex);
        boolean sourceIsApp = sourceItem instanceof PinnedAppItem;
        PinnedAppItem sourceApp = sourceIsApp ? (PinnedAppItem) sourceItem : null;
        AppRef sourceRef = sourceApp == null ? null : resolveForSelectionRef(sourceApp.appRef);

        if (sourceIsApp && targetItem instanceof PinnedFolderItem) {
            PinnedFolderItem folder = (PinnedFolderItem) targetItem;
            LauncherFolderMutator.AppendResult result = sourceApp == null
                ? LauncherFolderMutator.AppendResult.MISSING
                : LauncherFolderMutator.moveTopLevelAppIntoFolder(pinnedItems,
                    dragState.sourceIndex, folder, sourceApp);
            if (result != LauncherFolderMutator.AppendResult.APPLIED) {
                showFolderAppendRejected(result);
                return false;
            }
            persistPinsAndReload();
            return true;
        }

        if (sourceIsApp && targetItem instanceof PinnedAppItem) {
            PinnedAppItem targetApp = (PinnedAppItem) targetItem;
            AppRef targetRef = resolveForSelectionRef(targetApp.appRef);
            int source = dragState.sourceIndex;
            int target = mergeIndex;
            if (source < target) {
                pinnedItems.remove(source);
                target = target - 1;
            } else {
                pinnedItems.remove(source);
            }
            target = clamp(target, 0, Math.max(0, pinnedItems.size() - 1));
            pinnedItems.set(target, dockFolderOf(targetApp, sourceApp));
            persistPinsAndReload();
            return true;
        }

        return movePinnedItem(dragState.sourceIndex, insertionIndex);
    }

    /**
     * Applies a folder-member drop onto the dock row: the member leaves its folder and lands on
     * the hovered slot (top-level insert, or append when the slot holds another folder). Dropping
     * back onto the source folder's own tile cancels. Folder collapse (0/1 members left) rides
     * the repository's normalize pass during {@link #persistPinsAndReload}.
     */
    private boolean applyFolderEntryDrop(@NonNull FolderEntryDragState dragState, int mergeIndex,
                                         int insertionIndex) {
        if (dragState.cancelled) return false;
        if (mergeIndex >= 0 && (pinnedItems == null || mergeIndex >= pinnedItems.size())) {
            return false;
        }
        PinnedItem targetItem = mergeIndex >= 0 ? pinnedItems.get(mergeIndex) : null;
        PinnedFolderItem sourceFolder = resolveLatestFolder(dragState.folderId);
        PinnedAppItem member = findFolderApp(sourceFolder, dragState.appRef);
        if (sourceFolder == null || member == null) return false;
        if (targetItem instanceof PinnedFolderItem
            && sourceFolder.id.equals(((PinnedFolderItem) targetItem).id)) {
            return false;
        }
        AppRef resolved = resolveForSelectionRef(member.appRef);
        if (targetItem instanceof PinnedFolderItem) {
            PinnedFolderItem destination = (PinnedFolderItem) targetItem;
            if (destination.containsApp(resolved)) {
                showFolderAppendRejected(LauncherFolderMutator.AppendResult.DUPLICATE);
                return false;
            }
            if (destination.apps.size() >= PinnedFolderItem.MAX_APPS) {
                showFolderAppendRejected(LauncherFolderMutator.AppendResult.CAPACITY);
                return false;
            }
            destination.apps.add(new PinnedAppItem(resolved, member.iconOverride));
            removeAppFromFolder(sourceFolder, resolved);
            persistPinsAndReload();
            return true;
        }
        if (findPinnedAppIndex(resolved) >= 0) {
            // Already docked top-level: leaving the folder must not create a duplicate slot.
            removeAppFromFolder(sourceFolder, resolved);
            persistPinsAndReload();
            return true;
        }
        LauncherFolderMutator.AppendResult result = LauncherFolderMutator.moveFolderAppToTopLevel(
            pinnedItems, sourceFolder, member.appRef.stableId(), insertionIndex);
        if (result != LauncherFolderMutator.AppendResult.APPLIED) return false;
        persistPinsAndReload();
        return true;
    }

    private int computeInsertionIndex(int targetIndex, @Nullable PinnedItem targetItem, float dropXRatio) {
        int insertionIndex = targetIndex;
        if (targetItem != null && dropXRatio >= 0.5f) {
            insertionIndex = targetIndex + 1;
        }
        return clamp(insertionIndex, 0, Math.max(0, pinnedItems.size()));
    }

    private boolean movePinnedItem(int fromIndex, int insertionIndex) {
        if (fromIndex < 0 || fromIndex >= pinnedItems.size()) return false;
        int boundedInsertion = clamp(insertionIndex, 0, pinnedItems.size());
        PinnedItem moved = pinnedItems.remove(fromIndex);
        if (fromIndex < boundedInsertion) boundedInsertion--;
        boundedInsertion = clamp(boundedInsertion, 0, pinnedItems.size());
        pinnedItems.add(boundedInsertion, moved);
        if (fromIndex == boundedInsertion) {
            return false;
        }
        persistPinsAndReload();
        return true;
    }

    private void removeAppFromFolder(@NonNull PinnedFolderItem folder, @NonNull AppRef appRef) {
        AppRef resolved = resolveForSelectionRef(appRef);
        for (int i = folder.apps.size() - 1; i >= 0; i--) {
            if (resolveForSelectionRef(folder.apps.get(i).appRef).stableId().equals(resolved.stableId())) {
                folder.apps.remove(i);
            }
        }
        if (folder.apps.isEmpty()) {
            for (int i = 0; i < pinnedItems.size(); i++) {
                PinnedItem item = pinnedItems.get(i);
                if (item instanceof PinnedFolderItem) {
                    if (((PinnedFolderItem) item).id.equals(folder.id)) {
                        pinnedItems.remove(i);
                        break;
                    }
                }
            }
        } else if (folder.apps.size() == 1) {
            PinnedAppItem surviving = folder.apps.get(0);
            for (int i = 0; i < pinnedItems.size(); i++) {
                PinnedItem item = pinnedItems.get(i);
                if (item instanceof PinnedFolderItem && ((PinnedFolderItem) item).id.equals(folder.id)) {
                    pinnedItems.set(i, new PinnedAppItem(resolveForSelectionRef(surviving.appRef), surviving.iconOverride));
                    break;
                }
            }
        }
    }

    @NonNull
    private static PinnedItem clonePinnedItem(@NonNull PinnedItem item) {
        if (item instanceof PinnedAppItem) {
            PinnedAppItem appItem = (PinnedAppItem) item;
            AppRef ref = appItem.appRef;
            return new PinnedAppItem(ref.copy(), appItem.iconOverride);
        }
        if (item instanceof PinnedFolderItem) {
            PinnedFolderItem folder = (PinnedFolderItem) item;
            PinnedFolderItem copy = new PinnedFolderItem(folder.id, folder.title);
            copy.rows = folder.rows;
            copy.cols = folder.cols;
            copy.tintOverrideEnabled = folder.tintOverrideEnabled;
            copy.tintColor = folder.tintColor;
            for (PinnedAppItem folderApp : folder.apps) {
                AppRef ref = folderApp.appRef;
                copy.apps.add(new PinnedAppItem(ref.copy(), folderApp.iconOverride));
            }
            return copy;
        }
        return item;
    }

    @Nullable
    private String resolveForSelectionId(@NonNull AppRef ref) {
        AppRef resolved = resolveForSelectionRef(ref);
        return resolved == null ? null : resolved.stableId();
    }

    @NonNull
    private AppRef resolveForSelectionRef(@NonNull AppRef ref) {
        if (!TextUtils.isEmpty(ref.activityName)) return ref;
        LauncherAppEntry resolved = resolveRef(ref);
        return resolved != null ? resolved.appRef : ref;
    }

    private static final class PinnedDragState {
        final int sourceIndex;
        boolean cancelled;

        PinnedDragState(int sourceIndex) {
            this.sourceIndex = sourceIndex;
        }
    }

    /**
     * The folder member leaves a {@link android.widget.PopupWindow}, and a plain (window-local)
     * system drag is delivered only to the window it started in — so the dock row and the app
     * drawer, which live in the activity window, never saw the drop. These flags let the drag cross
     * our own windows; below API 34, where the same-application flag does not exist, the global
     * flag is the only way to leave the popup window at all.
     */
    private static int crossWindowDragFlags() {
        if (Build.VERSION.SDK_INT >= 34) return View.DRAG_FLAG_GLOBAL_SAME_APPLICATION;
        return View.DRAG_FLAG_GLOBAL;
    }

    /**
     * A cross-window drag carries its local state only inside the source window, so the dock and
     * drawer identify a folder-member drag by clip label plus the live drag this view owns.
     *
     * @return the in-flight folder-member drag this event belongs to, or null when the event is
     *     some other drag.
     */
    @Nullable
    private FolderEntryDragState resolveFolderEntryDrag(@NonNull DragEvent event) {
        Object localState = event.getLocalState();
        if (localState instanceof FolderEntryDragState) return (FolderEntryDragState) localState;
        FolderEntryDragState active = activeFolderEntryDragState;
        if (active == null || active.cancelled) return null;
        ClipDescription description = event.getClipDescription();
        CharSequence label = description == null ? null : description.getLabel();
        return label != null && FOLDER_ENTRY_CLIP_LABEL.contentEquals(label) ? active : null;
    }

    /** True while this event belongs to a member being dragged out of the shared folder popup. */
    public boolean isFolderEntryDrag(@NonNull DragEvent event) {
        return resolveFolderEntryDrag(event) != null;
    }

    /**
     * Drops a folder member onto the app drawer: it leaves the folder and reappears in the drawer's
     * plain list, since the drawer composer suppresses exactly the apps a folder holds. A folder
     * left with fewer than two members collapses in the repository's normalize pass.
     *
     * @return true when the member was removed, so the drawer can consume the drop.
     */
    public boolean dropFolderEntryOnDrawer(@NonNull DragEvent event) {
        FolderEntryDragState dragState = resolveFolderEntryDrag(event);
        if (dragState == null || configRepository == null) return false;
        LauncherConfigSnapshot snapshot = configRepository.loadSnapshot();
        PinnedFolderItem folder = snapshot.folder(dragState.folderId);
        PinnedAppItem member = findFolderApp(folder, dragState.appRef);
        if (folder == null || member == null) return false;
        LauncherConfigRepository.MutationResult result = configRepository.removeAppFromFolder(
            snapshot.revision, folder.id, member.appRef.stableId());
        if (result != LauncherConfigRepository.MutationResult.APPLIED) return false;
        dragState.cancelled = true;
        activeFolderEntryDragState = null;
        activePinnedDragSourceView = null;
        // The popup is only hidden while a drag is in flight, and the dock's own drag listener —
        // the usual place that finishes it — may be hidden behind the open drawer.
        sharedFolderPopup.dismissImmediate();
        refreshPinnedItemsFromRepository();
        return true;
    }

    /** Local drag state for a member dragged out of a folder popup. */
    private static final class FolderEntryDragState {
        @NonNull final String folderId;
        @NonNull final AppRef appRef;
        boolean cancelled;

        FolderEntryDragState(@NonNull String folderId, @NonNull AppRef appRef) {
            this.folderId = folderId;
            this.appRef = appRef;
        }
    }

    private static int parseInt(CharSequence value, int fallback) {
        try {
            return Integer.parseInt(stringValue(value));
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String stringValue(CharSequence value) {
        return value == null ? "" : value.toString();
    }

    @Nullable
    private static Integer parseColor(String value) {
        try {
            String clean = value.startsWith("#") ? value.substring(1) : value;
            if (clean.length() == 6) {
                return (int) (0xFF000000L | Long.parseLong(clean, 16));
            }
            if (clean.length() == 8) {
                return (int) Long.parseLong(clean, 16);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private float computeAzAnchorPosition(char letter, int slots) {
        if (slots <= 1) return 0f;
        Set<Character> available = getAvailableAzLetters();
        List<Character> ordered = new ArrayList<>();
        for (char c : AZ_ORDER) {
            if (available.contains(c)) {
                ordered.add(c);
            }
        }
        if (ordered.isEmpty()) return (slots - 1) / 2f;
        char target = Character.toUpperCase(letter);
        int index = ordered.indexOf(target);
        if (index < 0) index = 0;
        if (ordered.size() == 1) return (slots - 1) / 2f;
        float normalized = (float) index / (float) (ordered.size() - 1);
        return Math.max(0f, Math.min(slots - 1, normalized * (slots - 1)));
    }

    /**
     * Starts the pinned row's page switch, and reports whether it took the decision.
     *
     * <p>False means nothing will happen: a switch is already in flight, the row has a single
     * page, or the target is the page already shown. It used to return void while the caller
     * reported the gesture handled either way, which made a dropped page switch
     * indistinguishable from a completed one both at the source and in any log.
     */
    private boolean animatePageSwitch(int pageDelta, float velocityPxPerSec) {
        if (pageSwitchAnimating) {
            logPaging("animatePageSwitch dropped: a switch is already animating");
            return false;
        }
        int totalPages = getPinnedPagesCount();
        if (totalPages <= 1) {
            logPaging("animatePageSwitch dropped: totalPages=" + totalPages);
            return false;
        }
        int targetPage = DockPagingModel.wrap(pinnedPageIndex + pageDelta, totalPages);
        if (targetPage == pinnedPageIndex) {
            logPaging("animatePageSwitch dropped: target is the current page " + targetPage);
            return false;
        }

        performPinnedPageTransitionHaptic(targetPage);
        pageSwitchAnimating = true;
        swipePagePosition = targetPage;
        notifyOverflowPagePositionChanged();
        final int direction = pageDelta > 0 ? 1 : -1;
        final long duration = computePinnedPageAnimDuration(velocityPxPerSec);
        Runnable updateContent = () -> {
            pinnedPageIndex = targetPage;
            reloadWithInput("", lastTerminalView);
            // A carried icon's gap goes with the old page: part the new one under the finger.
            DockLift carried = dockLift;
            if (carried != null) carried.carry.move(carried.carryRawX, carried.carryRawY);
        };
        if (swipePageDragging && swipePreviewPageIndex == targetPage) {
            logPaging("animatePageSwitch settle to page " + targetPage + " (swipe preview)");
            runSwipePreviewPageSwitch(direction, duration, updateContent, null);
        } else {
            logPaging("animatePageSwitch settle to page " + targetPage + " (unified bar)");
            final float travel = Math.max(dp(24), getWidth() * 0.24f);
            runUnifiedAppsBarPageSwitch(direction, travel, duration, updateContent, null);
        }
        return true;
    }

    private void performPinnedPageTransitionHaptic(int targetPage) {
        if (!rowHapticsEnabled)
            return;
        Haptics.tick(this, pinnedPageTransitionHaptic(
            isMostUsedDynamicPage(targetPage), Build.VERSION.SDK_INT));
    }

    static int pinnedPageTransitionHaptic(boolean mostUsedPage, int sdkInt) {
        if (mostUsedPage) {
            return sdkInt >= Build.VERSION_CODES.R
                ? android.view.HapticFeedbackConstants.GESTURE_END
                : android.view.HapticFeedbackConstants.CONTEXT_CLICK;
        }
        return sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            ? android.view.HapticFeedbackConstants.SEGMENT_TICK
            : android.view.HapticFeedbackConstants.CLOCK_TICK;
    }

    private void animateAzPageSwitch(int pageDelta, float velocityPxPerSec) {
        if (pageSwitchAnimating) return;
        int totalPages = getAzPagesCount();
        if (totalPages <= 1) return;
        int targetPage = DockPagingModel.wrap(activeAzPageIndex + pageDelta, totalPages);

        pageSwitchAnimating = true;
        swipePagePosition = targetPage;
        notifyOverflowPagePositionChanged();
        final int direction = pageDelta > 0 ? 1 : -1;
        final long duration = computePinnedPageAnimDuration(velocityPxPerSec);
        final boolean[] rendered = new boolean[1];
        Runnable updateContent = () -> {
            activeAzPageIndex = targetPage;
            if (activeAzLetter != null) {
                refreshActiveAzCandidates(activeAzLetter);
            }
            rendered[0] = renderButtons(activeAzCandidates, true);
        };
        Runnable completed = () -> {
            if (rendered[0] && activeAzLetter != null) {
                captureAzRenderState(activeAzLetter, activeAzPageIndex, Math.max(1, maxButtonCount), activeAzCandidates);
            }
        };
        if (swipePageDragging && swipePreviewPageIndex == targetPage) {
            runSwipePreviewPageSwitch(direction, duration, updateContent, completed);
        } else {
            final float travel = Math.max(dp(24), getWidth() * 0.24f);
            runUnifiedAppsBarPageSwitch(direction, travel, duration, updateContent, completed);
        }
    }

    private float resolveCurrentSwipePagePosition() {
        if (activeAzLetter != null && hasAzOverflowPages()) {
            return getAzCurrentPageIndex();
        }
        if (hasPinnedOverflowPages()) {
            return getPinnedCurrentPageIndex();
        }
        return 0f;
    }

    private void applySwipePageDragFeedback(float dx) {
        if (!hasGesturePageSurface()) {
            return;
        }
        int pageDelta = DockPagingModel.dragPageDelta(dx);
        boolean canMove = canMoveGesturePage(pageDelta);
        if (!canMove) {
            // Do not stage a fake neighbouring page at either end of the pinned row. The old edge
            // resistance translated the current page and then snapped it back, which looked like a
            // completed page scroll that mysteriously landed on the same content.
            cancelSwipePreviewAnimations();
            swipePageDragging = false;
            swipePagePosition = resolveCurrentSwipePagePosition();
            clearSwipePagePreview();
            invalidate();
            return;
        }
        float easedProgress = DockPagingModel.dragEasedProgress(dx, resolvePageSwipeCommitDistancePx());

        swipePageDragging = true;
        swipeVisualOffsetPx = DockPagingModel.dragVisualOffsetPx(dx, pageAxisLengthPx(), density());
        swipeDragProgress = easedProgress;
        prepareSwipePagePreview(pageDelta);

        float base = activeAzLetter != null ? getAzCurrentPageIndex() : getPinnedCurrentPageIndex();
        int pageCount = activeAzLetter != null ? getAzPagesCount() : getPinnedPagesCount();
        swipePagePosition = DockPagingModel.dragPagePosition(base, dx, easedProgress, pageCount);
        notifyOverflowPagePositionChanged();
        notifyIconsMoved();
        invalidate();
    }

    private float resolvePageSwipeCommitDistancePx() {
        return DockPagingModel.commitDistancePx(pageAxisLengthPx(), density());
    }

    /**
     * The bar's length along the axis its pages travel on: across a row, down a rail. Every piece
     * of the swipe — the commit distance, the rubber-banding, the preview page's offset — is a
     * fraction of this, so the gesture feels the same whichever way the bar stands.
     */
    private int pageAxisLengthPx() {
        return vertical ? getHeight() : getWidth();
    }

    private boolean hasGesturePageSurface() {
        if (!TextUtils.isEmpty(lastInput.trim())) {
            return false;
        }
        return activeAzLetter != null ? hasAzOverflowPages() : hasPinnedOverflowPages();
    }

    private boolean canMoveGesturePage(int pageDelta) {
        if (activeAzLetter != null) {
            return hasAzOverflowPages();
        }
        if (!hasPinnedOverflowPages()) {
            return false;
        }
        return DockPagingModel.hasOverflowPages(getPinnedPagesCount());
    }

    private void prepareSwipePagePreview(int pageDelta) {
        int direction = pageDelta > 0 ? 1 : -1;
        int targetPage = resolveSwipePreviewTargetPage(pageDelta);
        if (targetPage < 0) {
            swipePreviewDirection = direction;
            swipePreviewPageIndex = -1;
            swipePreviewEntries = Collections.emptyList();
            swipePreviewPinnedItems = Collections.emptyList();
            swipePreviewFolderEntries = Collections.emptyList();
            return;
        }
        if (swipePreviewDirection == direction && swipePreviewPageIndex == targetPage && !swipePreviewEntries.isEmpty()) {
            return;
        }
        swipePreviewDirection = direction;
        swipePreviewPageIndex = targetPage;
        swipePreviewPinnedItems = activeAzLetter != null
            ? Collections.emptyList()
            : buildSwipePreviewPinnedItems(targetPage);
        swipePreviewEntries = buildSwipePreviewEntries(targetPage);
        swipePreviewFolderEntries = buildSwipePreviewFolderEntries(swipePreviewPinnedItems);
    }

    private int resolveSwipePreviewTargetPage(int pageDelta) {
        if (activeAzLetter != null) {
            int totalPages = getAzPagesCount();
            return DockPagingModel.hasOverflowPages(totalPages)
                ? DockPagingModel.wrap(activeAzPageIndex + pageDelta, totalPages) : -1;
        }
        if (!hasPinnedOverflowPages()) {
            return -1;
        }
        return DockPagingModel.wrap(pinnedPageIndex + pageDelta, getPinnedPagesCount());
    }

    @NonNull
    private List<LauncherAppEntry> buildSwipePreviewEntries(int pageIndex) {
        if (activeAzLetter != null) {
            int perPage = Math.max(1, maxButtonCount);
            int offset = getAzPageStart(activeAzCandidates, pageIndex, perPage);
            List<LauncherAppEntry> pageEntries = new ArrayList<>();
            for (int i = offset; i < activeAzCandidates.size() && pageEntries.size() < perPage; i++) {
                pageEntries.add(activeAzCandidates.get(i));
            }
            return pageEntries;
        }
        if (isMostUsedDynamicPage(pageIndex)) {
            return new ArrayList<>(resolveMostUsedPageEntries());
        }
        List<PinnedItem> pageItems = swipePreviewPinnedItems.isEmpty()
            ? buildSwipePreviewPinnedItems(pageIndex)
            : swipePreviewPinnedItems;
        return entriesForPinnedItems(pageItems);
    }

    @NonNull
    private List<PinnedItem> buildSwipePreviewPinnedItems(int pageIndex) {
        if (pinnedItems == null || pinnedItems.isEmpty()) {
            return Collections.emptyList();
        }
        int perPage = Math.max(1, computePinnedItemsPerPage());
        int offset = pageIndex * perPage;
        List<PinnedItem> pageItems = new ArrayList<>();
        for (int i = offset; i < pinnedItems.size() && pageItems.size() < perPage; i++) {
            PinnedItem item = pinnedItems.get(i);
            if (item != null) pageItems.add(item);
        }
        return pageItems;
    }

    @NonNull
    private List<List<LauncherAppEntry>> buildSwipePreviewFolderEntries(
        @NonNull List<PinnedItem> previewItems
    ) {
        if (previewItems.isEmpty()) {
            return Collections.emptyList();
        }
        List<List<LauncherAppEntry>> resolved = new ArrayList<>(previewItems.size());
        for (PinnedItem item : previewItems) {
            if (!(item instanceof PinnedFolderItem)) {
                resolved.add(Collections.emptyList());
                continue;
            }
            List<LauncherAppEntry> folderEntries = new ArrayList<>(4);
            for (PinnedAppItem folderApp : ((PinnedFolderItem) item).apps) {
                if (folderEntries.size() >= 4) break;
                LauncherAppEntry entry = resolvePinnedApp(folderApp);
                if (artworkOrNull(entry) != null) {
                    folderEntries.add(entry);
                }
            }
            resolved.add(folderEntries);
        }
        return resolved;
    }

    private void drawSwipePreviewPage(@NonNull Canvas canvas) {
        if (swipePreviewEntries.isEmpty() || swipePreviewDirection == 0 || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        int previewAlpha = clamp(Math.round(255f * (0.72f + (0.24f * swipeDragProgress))), 0, 255);
        int slotCount = swipePreviewSlotCount();
        int[] azColumns = swipePreviewColumns(slotCount);
        float pageOffset = swipeVisualOffsetPx + (swipePreviewDirection * pageAxisLengthPx());
        int iconSize = iconSizePx();
        // The staged page's apps stand around the Drawer tile's slot, as they will once it lands.
        int columns = azColumns != null ? slotCount : pinnedColumnCount(slotCount);
        for (int i = 0; i < swipePreviewEntries.size() && i < slotCount; i++) {
            int col = azColumns != null ? azColumns[i] : pinnedColumnOf(i, slotCount);
            float cx;
            float cy;
            if (vertical) {
                // A rail's slots are a fixed pitch measured from the top, not an even share of the
                // column, so the preview page is laid out the way the page it previews will be.
                cx = getWidth() * 0.5f;
                cy = pageOffset + (railSlotLengthPx() * (col + 0.5f));
            } else {
                float left = pageOffset + ((getWidth() * col) / (float) columns);
                float right = pageOffset + ((getWidth() * (col + 1)) / (float) columns);
                cx = (left + right) * 0.5f;
                cy = getHeight() * 0.5f;
            }
            LauncherAppEntry entry = swipePreviewEntries.get(i);
            PinnedItem pinnedItem = (activeAzLetter == null && i < swipePreviewPinnedItems.size())
                ? swipePreviewPinnedItems.get(i)
                : null;
            if (pinnedItem instanceof PinnedFolderItem) {
                List<LauncherAppEntry> folderEntries = i < swipePreviewFolderEntries.size()
                    ? swipePreviewFolderEntries.get(i) : Collections.emptyList();
                drawSwipePreviewFolder(canvas, (PinnedFolderItem) pinnedItem, folderEntries,
                    cx, cy, iconSize, previewAlpha);
            } else {
                drawSwipePreviewIcon(canvas, entry, cx, cy, iconSize, previewAlpha);
            }
        }
    }

    private void drawSwipePreviewFolder(
        @NonNull Canvas canvas,
        @NonNull PinnedFolderItem folder,
        @NonNull List<LauncherAppEntry> miniEntries,
        float cx,
        float cy,
        int iconSize,
        int alpha
    ) {
        float radius = iconSize * 0.5f;
        swipePreviewFolderPaint.setColor(
            com.termux.app.chrome.ChromeShade.fill(PINNED_FOLDER_FILL_COLOR));
        swipePreviewFolderStrokePaint.setStrokeWidth(1f);
        swipePreviewFolderStrokePaint.setColor(
            com.termux.app.chrome.ChromeShade.rim(PINNED_FOLDER_STROKE_COLOR));
        canvas.drawCircle(cx, cy, radius, swipePreviewFolderPaint);
        canvas.drawCircle(cx, cy, radius - dp(0.5f), swipePreviewFolderStrokePaint);

        int miniSize = Math.max(dp(9), Math.round(iconSize * 0.42f));
        float miniGap = pinnedFolderMiniIconMarginPx() * 2f;
        int count = miniEntries.size();
        if (count == 1) {
            drawSwipePreviewIcon(canvas, miniEntries.get(0), cx, cy, miniSize, alpha, false);
        } else if (count == 2) {
            float groupWidth = (miniSize * 2f) + miniGap;
            float left = cx - (groupWidth * 0.5f);
            for (int i = 0; i < count; i++) {
                float miniCx = left + (i * (miniSize + miniGap)) + (miniSize * 0.5f);
                drawSwipePreviewIcon(canvas, miniEntries.get(i), miniCx, cy, miniSize, alpha, false);
            }
        } else if (count > 0) {
            float groupWidth = (miniSize * 2f) + miniGap;
            float groupHeight = (miniSize * 2f) + miniGap;
            float left = cx - (groupWidth * 0.5f);
            float top = cy - (groupHeight * 0.5f);
            for (int i = 0; i < count; i++) {
                int row = i / 2;
                int col = i % 2;
                if (count == 3 && i == 2) {
                    col = 0;
                }
                float miniCx = left + (col * (miniSize + miniGap)) + (miniSize * 0.5f);
                if (count == 3 && i == 2) {
                    miniCx = cx;
                }
                float miniCy = top + (row * (miniSize + miniGap)) + (miniSize * 0.5f);
                drawSwipePreviewIcon(canvas, miniEntries.get(i), miniCx, miniCy, miniSize, alpha, false);
            }
        }

        if (notificationBadgesEnabled && folderHasNotification(folder)) {
            drawSwipePreviewBadge(canvas, cx + (iconSize * 0.30f), cy - (iconSize * 0.30f), iconSize);
        }
    }

    private void drawSwipePreviewIcon(
        @NonNull Canvas canvas,
        @NonNull LauncherAppEntry entry,
        float cx,
        float cy,
        int iconSize,
        int alpha
    ) {
        drawSwipePreviewIcon(canvas, entry, cx, cy, iconSize, alpha, true);
    }

    private void drawSwipePreviewIcon(
        @NonNull Canvas canvas,
        @NonNull LauncherAppEntry entry,
        float cx,
        float cy,
        int iconSize,
        int alpha,
        boolean showBadge
    ) {
        // Same harmonized/cached drawable as the resting buttons → no size jump entering a page.
        Drawable icon = iconForDisplay(entry, iconSize);
        if (icon == null) {
            icon = iconCache.rawArtwork(entry);
        }
        int half = Math.max(1, iconSize / 2);
        int saveAlpha = icon.getAlpha();
        ColorFilter oldFilter = icon.getColorFilter();
        swipePreviewIconBounds.set(icon.getBounds());
        icon.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half, Math.round(cy) + half);
        icon.setAlpha(alpha);
        icon.setColorFilter(appIconColorFilter);
        icon.draw(canvas);
        icon.setColorFilter(oldFilter);
        icon.setAlpha(saveAlpha);
        icon.setBounds(swipePreviewIconBounds);
        if (showBadge && notificationBadgesEnabled && notificationBadgePackages.contains(entry.appRef.packageName)) {
            drawSwipePreviewBadge(canvas, cx + (iconSize * 0.30f), cy - (iconSize * 0.30f), iconSize);
        }
    }

    private void drawSwipePreviewBadge(@NonNull Canvas canvas, float dotX, float dotY, int iconSize) {
        swipePreviewBadgePaint.setColor(resolveNotificationBadgeColor());
        swipePreviewBadgeStrokePaint.setStrokeWidth(dp(1.4f));
        swipePreviewBadgeStrokePaint.setColor(resolveNotificationBadgeStrokeColor());
        float radius = Math.max(dp(3.5f), iconSize * 0.075f);
        canvas.drawCircle(dotX, dotY, radius + dp(1f), swipePreviewBadgeStrokePaint);
        canvas.drawCircle(dotX, dotY, radius, swipePreviewBadgePaint);
    }

    private boolean folderHasNotification(@NonNull PinnedFolderItem folder) {
        for (PinnedAppItem folderApp : folder.apps) {
            if (folderApp != null && folderApp.appRef != null
                && notificationBadgePackages.contains(folderApp.appRef.packageName)) {
                return true;
            }
        }
        return false;
    }

    private void clearSwipePagePreview() {
        swipeVisualOffsetPx = 0f;
        swipeDragProgress = 0f;
        swipePreviewDirection = 0;
        swipePreviewPageIndex = -1;
        swipePreviewEntries = Collections.emptyList();
        swipePreviewPinnedItems = Collections.emptyList();
        swipePreviewFolderEntries = Collections.emptyList();
        notifyIconsMoved();
    }

    /** Whether the dock's page-gesture trace is on, so a call site can skip building its string. */
    private static boolean pagingLogEnabled() {
        return Logger.getLogLevel() >= Logger.LOG_LEVEL_DEBUG;
    }

    private static void logPaging(@NonNull String message) {
        if (pagingLogEnabled()) Logger.logDebug(PAGING_LOG_TAG, message);
    }

    /**
     * The page commit, wrapped so it runs exactly once from whichever path the switch animation
     * ends on — its own end, or a cancel.
     *
     * <p>Both switch animations used to commit the new page only from their end callback, and both
     * drop that callback when cancelled: {@code ACTION_DOWN} on the row, a stable-draw release and
     * {@link #resetTransientVisualState()} all cancel a switch that is still settling. The gesture
     * had already qualified and the row had already played the whole slide, so the swipe looked
     * committed and then silently landed back on the page it came from — the ghost swipe. A
     * qualified swipe is a decision; the animation is only how it is shown.
     */
    private static final class PageCommitOnce {
        @Nullable private final Runnable commit;
        @NonNull private final String animation;
        private boolean done;

        PageCommitOnce(@Nullable Runnable commit, @NonNull String animation) {
            this.commit = commit;
            this.animation = animation;
        }

        /** Commits the page the first time it is asked, and records which listener asked. */
        void runFrom(@NonNull String listener) {
            if (done) {
                logPaging(animation + ": commit already done, " + listener + " ignored");
                return;
            }
            done = true;
            logPaging(animation + ": commit fired from " + listener);
            if (commit != null) commit.run();
        }
    }

    private void runSwipePreviewPageSwitch(
        int direction,
        long duration,
        @Nullable Runnable updateContent,
        @Nullable Runnable onCompleted
    ) {
        cancelSwipePreviewAnimations();
        animate().cancel();
        setListenerSafe(null);
        setTranslationX(0f);
        setAlpha(1f);

        final float startOffset = swipeVisualOffsetPx;
        final float targetOffset = -direction * Math.max(1f, pageAxisLengthPx());
        final float distanceRatio =
            clamp01(Math.abs(targetOffset - startOffset) / Math.max(1f, pageAxisLengthPx()));
        final long settleDuration = clamp(Math.round(duration * (0.72f + (0.28f * distanceRatio))), 240, 420);
        swipePageDragging = true;
        final PageCommitOnce commit = new PageCommitOnce(updateContent, "swipe-preview");
        ValueAnimator settle = ValueAnimator.ofFloat(startOffset, targetOffset);
        swipePreviewSettleAnimator = settle;
        settle.setDuration(settleDuration);
        settle.setInterpolator(pageSettleInterpolator());
        settle.addUpdateListener(animation -> {
            swipeVisualOffsetPx = (Float) animation.getAnimatedValue();
            swipeDragProgress =
                clamp01(Math.abs(swipeVisualOffsetPx) / Math.max(1f, pageAxisLengthPx() * 0.42f));
            notifyIconsMoved();
            invalidate();
        });
        settle.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationEnd(Animator animation) {
                // Guarded on this listener's own state, not on a field anything else can
                // reassign: cancelSwipePreviewAnimations() nulls the field before it cancels, so
                // an identity check here would skip the whole teardown on every cancel.
                if (cancelled) return;
                if (swipePreviewSettleAnimator == animation) swipePreviewSettleAnimator = null;
                commit.runFrom("settle end");
                finishSwipeSettle();
                if (onCompleted != null) onCompleted.run();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
                if (swipePreviewSettleAnimator == animation) swipePreviewSettleAnimator = null;
                // The page the swipe asked for is committed here either way, and the slide is torn
                // down the same way it would have been had it finished. Whoever cancelled sets up
                // whatever comes next — a new gesture, a reset — and does so after this returns,
                // so it still owns the state it cares about; what it must never inherit is half a
                // slide, which is a row left translated off its own page with frozen ticks.
                commit.runFrom("settle cancel");
                finishSwipeSettle();
            }
        });
        settle.start();
    }

    /**
     * The one way a page settle ends, whichever way it ended: run to its last frame, or cut short
     * by a new gesture or a host reset. Both listeners land here, so an interrupted slide can never
     * leave the row translated off its own page, a neighbouring page still staged behind it, or the
     * ticks counting a page the row is no longer on.
     */
    private void finishSwipeSettle() {
        pageSwitchAnimating = false;
        swipePageDragging = false;
        swipePagePosition = resolveCurrentSwipePagePosition();
        clearSwipePagePreview();
        setTranslationX(0f);
        setAlpha(1f);
        setRowInteractionActive(false);
        publishPageTicks();
        invalidate();
    }

    /** Stops whichever swipe-preview animation is running: the settle, the rebound, or both. */
    private void cancelSwipePreviewAnimations() {
        if (swipePreviewSettleAnimator != null) {
            ValueAnimator animator = swipePreviewSettleAnimator;
            swipePreviewSettleAnimator = null;
            animator.cancel();
        }
        if (swipePreviewReboundAnimator != null) {
            ValueAnimator animator = swipePreviewReboundAnimator;
            swipePreviewReboundAnimator = null;
            animator.cancel();
        }
    }

    private void animateSwipePageDragBack() {
        if (!swipePageDragging && Math.abs(swipeVisualOffsetPx) < 0.5f && Math.abs(getTranslationX()) < 0.5f) {
            clearSwipePagePreview();
            setTranslationX(0f);
            setAlpha(1f);
            swipePagePosition = resolveCurrentSwipePagePosition();
            notifyOverflowPagePositionChanged();
            return;
        }
        swipePagePosition = resolveCurrentSwipePagePosition();
        notifyOverflowPagePositionChanged();
        animate().cancel();
        setListenerSafe(null);
        final float startOffset = swipeVisualOffsetPx;
        cancelSwipePreviewAnimations();
        swipePreviewReboundAnimator = ValueAnimator.ofFloat(startOffset, 0f);
        long reboundDuration = clamp(Math.round(150f + (70f * clamp01(Math.abs(startOffset)
            / Math.max(1f, pageAxisLengthPx() * 0.38f)))), 150, 220);
        swipePreviewReboundAnimator.setDuration(reboundDuration);
        swipePreviewReboundAnimator.setInterpolator(pageSettleInterpolator());
        swipePreviewReboundAnimator.addUpdateListener(animation -> {
            swipeVisualOffsetPx = (Float) animation.getAnimatedValue();
            swipeDragProgress = startOffset == 0f ? 0f : Math.abs(swipeVisualOffsetPx / startOffset);
            notifyIconsMoved();
            invalidate();
        });
        swipePreviewReboundAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (swipePreviewReboundAnimator != animation) {
                    return;
                }
                swipePreviewReboundAnimator = null;
                swipePageDragging = false;
                clearSwipePagePreview();
                setTranslationX(0f);
                setAlpha(1f);
                invalidate();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (swipePreviewReboundAnimator == animation) {
                    swipePreviewReboundAnimator = null;
                }
            }
        });
        swipePreviewReboundAnimator.start();
    }

    private void notifyOverflowPagePositionChanged() {
        if (overflowInteractionListener != null) {
            overflowInteractionListener.onOverflowPagePositionChanged(swipePagePosition);
        }
        publishPageTicks();
    }

    /**
     * Who is told the row's page ticks: the owner of the one strip, wherever the row is standing.
     * The dock used to paint its own set from an FX layer over the glass while a finger owned the
     * row, which is why a row moved off the dock showed two indicators at once and neither knew
     * about the other; the row only says what the ticks are now, and the owner draws them.
     * The listener is told the current ticks at once.
     */
    public void setPageTicksListener(@Nullable PageTicksListener listener) {
        if (pageTicksListener == listener) return;
        pageTicksListener = listener;
        publishPageTicks();
    }

    /**
     * What the strip draws: how many pages the bar has and where between them it stands.
     *
     * <p>Whichever set of pages the bar is showing is the one the ticks count: the matches for a
     * held letter while the A–Z index has the row, the pinned apps otherwise. That is the same
     * choice the dock's FX ticks made, kept in the one place the page model already lives.
     */
    @NonNull
    public PageTicks pageTicks() {
        boolean azPages = hasAzOverflowPages();
        boolean overflow = azPages || hasPinnedOverflowPages();
        int accent = resolvePageIndicatorAccentColor();
        if (!azPages && railCarriesMostUsed()) {
            // The rail's two pages are the pins and the most-used apps after them in one column:
            // the same two ticks a row shows, lit by the scroll, not a page turn.
            return new PageTicks(2, railScrollPagePosition(), true, vertical,
                tickBackdrop, tickInk, accent);
        }
        int pages = azPages ? getAzVisiblePageCount()
            : (overflow ? getPinnedVisiblePageCount() : 1);
        float position = azPages ? getAzVisualPagePosition()
            : (overflow ? getPinnedVisualPagePosition() : 0f);
        // Not shown is INVISIBLE rather than GONE (the writer's): the band the ticks hold is the
        // row's own air, and a row that gained a page would otherwise grow by it.
        return new PageTicks(pages, position,
            overflow, vertical, tickBackdrop, tickInk, accent);
    }

    /**
     * Hands the listener the ticks. Cheap and idempotent (the strip invalidates only on a real
     * change), so every path that can move the bar between pages ends here instead of each of them
     * knowing about the strip.
     */
    public void publishPageTicks() {
        PageTicksListener listener = pageTicksListener;
        if (listener == null) return;
        listener.onPageTicks(pageTicks());
    }

    /** A rail's scroll moved its column, so the ticks move with it. */
    @Override
    public void onRailScrolled() {
        if (vertical) publishPageTicks();
    }

    /**
     * Whether the rail's column holds its pins with the most-used apps after them, as last
     * rendered. Read off the column rather than resolved afresh: the ticks describe what is drawn,
     * and a resolve while the catalogue reloads answers no apps for a column still showing five.
     */
    private boolean railCarriesMostUsed() {
        return vertical && railMostUsedSlots > 0;
    }

    /**
     * Where the rail's scroll stands between its two pages: 0 at the top of the pins, 1 with the
     * column scrolled to its end, where the most-used apps are; 0 while the column fits.
     */
    private float railScrollPagePosition() {
        ViewParent parent = getParent();
        if (!(parent instanceof View)) return 0f;
        // The scroller the rail sits in: its scroll is what the ticks follow, a read for the
        // indicator and not a number the rail places itself by.
        View scroller = (View) parent;
        int inside = scroller.getHeight() - scroller.getPaddingTop() - scroller.getPaddingBottom();
        int range = getHeight() - inside;
        if (range <= 0) return 0f;
        return Math.max(0f, Math.min(1f, scroller.getScrollY() / (float) range));
    }

    /** The ticks' accent: the launcher's own, which is what the dock's ticks were drawn from. */
    private int resolvePageIndicatorAccentColor() {
        return MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary,
            ContextCompat.getColor(getContext(), R.color.termux_primary));
    }

    /**
     * What the launcher's chrome measured under this dock: the opaque colour anything drawn on it
     * is really standing on, or {@link android.graphics.Color#TRANSPARENT} before the wallpaper has
     * been sampled.
     *
     * <p>Pushed in by the activity, which is the only thing that owns a measurer, and read by the
     * two painted things the dock lends colours to rather than draws itself: the page ticks
     * (the page ticks) and the drawer's A&ndash;Z rope, neither of which is a band of its
     * own. One value for both, so the rope and the dock's own A&ndash;Z rail cannot disagree.</p>
     */
    public void setGlassInk(int surfaceColor, int inkColor) {
        if (glassBackdrop == surfaceColor && glassInk == inkColor) return;
        glassBackdrop = surfaceColor;
        glassInk = inkColor;
        publishPageTicks();
    }

    /** The opaque colour measured under this dock; see {@link #setGlassInk}. */
    public int glassBackdrop() {
        return glassBackdrop;
    }

    /**
     * The ink the chrome settled on for that surface. Carried beside it because the side it is on
     * <em>is</em> the polarity: anything else drawn on this glass takes its own colour from its own
     * role, and resolved on its own a near-black role colour and a pale one land on opposite sides
     * of the same band. The rope and the ticks read the side off this.
     */
    public int glassInk() {
        return glassInk;
    }

    private int glassBackdrop = android.graphics.Color.TRANSPARENT;
    private int glassInk = android.graphics.Color.TRANSPARENT;

    /**
     * What the page ticks stand on and the ink chosen there: the dock's surface where they are
     * drawn on the slab, the wallpaper behind them where they stand over it
     * ({@link com.termux.app.launcher.paging.PageTickStrip#standsOnWallpaper}). Pushed in by the
     * activity beside {@link #setGlassInk}, which the drawer's A&ndash;Z rope keeps reading.
     */
    public void setTickGround(int surfaceColor, int inkColor) {
        if (tickBackdrop == surfaceColor && tickInk == inkColor) return;
        tickBackdrop = surfaceColor;
        tickInk = inkColor;
        publishPageTicks();
    }

    private int tickBackdrop = android.graphics.Color.TRANSPARENT;
    private int tickInk = android.graphics.Color.TRANSPARENT;

    private void setRowInteractionActive(boolean active) {
        if (rowInteractionActive == active) {
            return;
        }
        rowInteractionActive = active;
        if (overflowInteractionListener != null) {
            overflowInteractionListener.onOverflowInteractionChanged(active);
            overflowInteractionListener.onOverflowPagePositionChanged(resolveCurrentSwipePagePosition());
        }
    }

    private long computePinnedPageAnimDuration(float velocityPxPerSec) {
        return DockPagingModel.settleDurationMs(velocityPxPerSec);
    }

    @NonNull
    private Interpolator pageSettleInterpolator() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return new PathInterpolator(0.2f, 0f, 0f, 1f);
        }
        return new DecelerateInterpolator(1.8f);
    }

    private void runUnifiedAppsBarPageSwitch(
        int direction,
        float travel,
        long duration,
        @Nullable Runnable updateContent,
        @Nullable Runnable onCompleted
    ) {
        animate().cancel();
        setListenerSafe(null);
        setRotationY(0f);
        setScaleX(1f);
        setScaleY(1f);

        final Interpolator settleInterpolator = pageSettleInterpolator();
        // Whatever follows the icons (the dock's Lens beads) follows the slide and the fade.
        animate().setUpdateListener(unifiedSwitchMotion);
        final long outgoingDuration = Math.max(92L, Math.round(duration * 0.44f));
        final long incomingDuration = Math.max(118L, duration - outgoingDuration);
        final PageCommitOnce commit = new PageCommitOnce(updateContent, "unified bar");

        animate()
            .translationX(-direction * (travel * 0.78f))
            .alpha(0f)
            .setDuration(outgoingDuration)
            .setInterpolator(settleInterpolator)
            .setListener(new AnimatorListenerAdapter() {
                private boolean completed;
                private boolean cancelled;

                @Override
                public void onAnimationCancel(Animator animation) {
                    cancelled = true;
                    // Commit before the reset: the page is the swipe's decision, and the incoming
                    // half that would otherwise have carried it is not going to run.
                    commit.runFrom("outgoing cancel");
                    finish(false);
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (completed || cancelled) {
                        return;
                    }
                    completed = true;
                    commit.runFrom("outgoing end");
                    setTranslationX(direction * travel);
                    setAlpha(0f);
                    animate()
                        .translationX(0f)
                        .alpha(1f)
                        .setDuration(incomingDuration)
                        .setInterpolator(settleInterpolator)
                        .setListener(new AnimatorListenerAdapter() {
                            private boolean incomingCompleted;

                            @Override
                            public void onAnimationCancel(Animator animation) {
                                finish(false);
                            }

                            @Override
                            public void onAnimationEnd(Animator animation) {
                                if (incomingCompleted) {
                                    return;
                                }
                                incomingCompleted = true;
                                finish(true);
                            }

                            private void finish(boolean callCompleted) {
                                setListenerSafe(null);
                                animate().setUpdateListener(null);
                                pageSwitchAnimating = false;
                                swipePageDragging = false;
                                swipePagePosition = resolveCurrentSwipePagePosition();
                                clearSwipePagePreview();
                                setRotationY(0f);
                                setScaleX(1f);
                                setScaleY(1f);
                                setTranslationX(0f);
                                setAlpha(1f);
                                setRowInteractionActive(false);
                                if (callCompleted && onCompleted != null) onCompleted.run();
                            }
                        })
                        .start();
                }

                private void finish(boolean callCompleted) {
                    setListenerSafe(null);
                    animate().setUpdateListener(null);
                    pageSwitchAnimating = false;
                    swipePageDragging = false;
                    swipePagePosition = resolveCurrentSwipePagePosition();
                    clearSwipePagePreview();
                    setRotationY(0f);
                    setScaleX(1f);
                    setScaleY(1f);
                    setTranslationX(0f);
                    setAlpha(1f);
                    setRowInteractionActive(false);
                    if (callCompleted && onCompleted != null) onCompleted.run();
                }
            })
            .start();
    }

    private void setListenerSafe(@Nullable AnimatorListenerAdapter adapter) {
        animate().setListener(adapter);
    }

    private View createPopupEntryButton(@NonNull LauncherAppEntry entry, int sizePx,
                                        @NonNull String sourceFolderId) {
        ImageButton button = new ImageButton(getContext());
        bindRenderedIcon(button, entry, sizePx);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setAdjustViewBounds(true);
        button.setPadding(0, 0, 0, 0);
        button.setBackgroundColor(0x00000000);
        button.setMinimumWidth(sizePx);
        button.setMinimumHeight(sizePx);
        button.setLayoutParams(new ViewGroup.LayoutParams(sizePx, sizePx));
        applyAppIconColorFilter(button);
        button.setOnClickListener(v -> launchEntryFromTouch(v, entry, lastTerminalView));
        PinnedFolderItem sourceFolder = resolveLatestFolder(sourceFolderId);
        if (sourceFolder != null) bindAppContextLongPress(button, entry, -1, sourceFolder,
            resolveForSelectionRef(entry.appRef), true);
        button.setContentDescription(entry.label);
        registerLaunchTarget(entry.appRef, button);
        return button;
    }

    private void registerLaunchTarget(@NonNull AppRef appRef, @NonNull View view) {
        String key = componentKeyFromRef(appRef);
        if (key == null) return;
        launchTargetViews.put(key, new WeakReference<>(view));
        launchTargetViewsByPackage.put(appRef.packageName, new WeakReference<>(view));
        String fullKey = componentFullKeyFromRef(appRef);
        if (fullKey != null) {
            launchTargetViews.put(fullKey, new WeakReference<>(view));
        }
    }

    @Nullable
    private Rect getSourceBoundsOnScreen(@NonNull View sourceView) {
        if (!sourceView.isAttachedToWindow()) {
            return null;
        }
        int[] location = new int[2];
        sourceView.getLocationOnScreen(location);
        int width = Math.max(1, sourceView.getWidth());
        int height = Math.max(1, sourceView.getHeight());
        return new Rect(location[0], location[1], location[0] + width, location[1] + height);
    }

    @Nullable
    private View findFirstAttachedLaunchTargetForPackage(@NonNull String packageName) {
        for (Map.Entry<String, WeakReference<View>> entry : launchTargetViews.entrySet()) {
            if (!entry.getKey().startsWith(packageName + "/")) {
                continue;
            }
            View candidate = entry.getValue().get();
            if (candidate != null && candidate.isAttachedToWindow()) {
                return candidate;
            }
        }
        return null;
    }

    private static final class LaunchAnimationContext {
        @Nullable final Rect sourceBounds;
        @Nullable final Bundle options;

        LaunchAnimationContext(@Nullable Rect sourceBounds, @Nullable Bundle options) {
            this.sourceBounds = sourceBounds;
            this.options = options;
        }
    }

    @Nullable
    private String componentKeyFromRef(@Nullable AppRef appRef) {
        if (appRef == null || TextUtils.isEmpty(appRef.packageName) || TextUtils.isEmpty(appRef.activityName)) {
            return null;
        }
        String activity = appRef.activityName;
        if (activity.startsWith(".")) {
            activity = appRef.packageName + activity;
        }
        ComponentName componentName = new ComponentName(appRef.packageName, activity);
        return componentName.flattenToShortString();
    }

    @Nullable
    private String componentFullKeyFromRef(@Nullable AppRef appRef) {
        if (appRef == null || TextUtils.isEmpty(appRef.packageName) || TextUtils.isEmpty(appRef.activityName)) {
            return null;
        }
        String activity = appRef.activityName;
        if (activity.startsWith(".")) {
            activity = appRef.packageName + activity;
        }
        return new ComponentName(appRef.packageName, activity).flattenToString();
    }

    private boolean shouldUseTouchLaunchAnimation(@Nullable View sourceView) {
        if (sourceView == null) return false;
        return !ReducedMotion.isEnabled(getContext());
    }

    private void animateLaunchPressDown(@NonNull View sourceView) {
        if (sourceView.getWidth() <= 0 || sourceView.getHeight() <= 0) {
            return;
        }
        cancelLaunchTouchAnimator(sourceView);
        sourceView.animate().cancel();
        sourceView.setPivotX(sourceView.getWidth() * 0.5f);
        sourceView.setPivotY(sourceView.getHeight());
        float lift = dp(4.2f);
        sourceView.animate()
            .translationY(-lift)
            .scaleX(1.08f)
            .scaleY(1.08f)
            .setDuration(120L)
            .setInterpolator(new DecelerateInterpolator())
            .start();
    }

    private void animateLaunchReleaseBounce(@NonNull View sourceView) {
        if (sourceView.getWidth() <= 0 || sourceView.getHeight() <= 0) {
            return;
        }
        cancelLaunchTouchAnimator(sourceView);
        sourceView.animate().cancel();
        sourceView.setPivotX(sourceView.getWidth() * 0.5f);
        sourceView.setPivotY(sourceView.getHeight());

        final float startTranslationY = sourceView.getTranslationY();
        final float startScaleX = sourceView.getScaleX();
        final float startScaleY = sourceView.getScaleY();
        final float lift = dp(4.2f);
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(760L);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float decay = (float) Math.exp(-3.9f * t);
            float wave = (float) Math.cos((float) (Math.PI * 4.65f * t));
            float simulatedY = -lift * decay * wave;
            float latch = Math.max(0f, Math.min(1f, t / 0.12f));
            float translationY = startTranslationY + ((simulatedY - startTranslationY) * latch);
            float impact = clamp01(translationY / lift);
            float stretch = clamp01((-translationY) / lift);
            float carry = (1f - Math.max(0f, Math.min(1f, t / 0.2f)));
            float carryScaleX = 1f + ((startScaleX - 1f) * carry);
            float carryScaleY = 1f + ((startScaleY - 1f) * carry);

            float targetScaleX = 1f + (0.085f * impact) - (0.018f * stretch);
            float targetScaleY = 1f - (0.108f * impact) + (0.03f * stretch);
            sourceView.setTranslationY(translationY);
            sourceView.setScaleX(lerp(carryScaleX, targetScaleX, 1f - carry));
            sourceView.setScaleY(lerp(carryScaleY, targetScaleY, 1f - carry));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                launchTouchAnimators.remove(sourceView);
                sourceView.setTranslationY(0f);
                sourceView.setScaleX(1f);
                sourceView.setScaleY(1f);
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                launchTouchAnimators.remove(sourceView);
                sourceView.setTranslationY(0f);
                sourceView.setScaleX(1f);
                sourceView.setScaleY(1f);
            }
        });
        launchTouchAnimators.put(sourceView, animator);
        animator.start();
    }

    private void cancelLaunchTouchAnimator(@NonNull View sourceView) {
        ValueAnimator animator = launchTouchAnimators.remove(sourceView);
        if (animator != null) {
            animator.cancel();
        }
    }

    /**
     * Puts every transient transform on the row and its children back to rest.
     *
     * <p>Refuses to run while the app drawer's transition is on screen, and re-applies the current
     * progress instead. Three callers reach here for reasons that have nothing to do with the drawer
     * — {@code onAttachedToWindow}, a window turning visible, and the HOME intent — and each of them
     * would otherwise reset the pinned icons to alpha 1 in the middle of a fade the controller is
     * still driving, or, worse, land after the last frame and leave them at the alpha the
     * <em>transition</em> wanted forever. The controller's own close path calls back with progress 0,
     * which is what actually restores them.
     */
    public void resetTransientVisualState() {
        if (drawerTransitionProgress > 0f) {
            setDrawerTransitionProgress(drawerTransitionProgress);
            return;
        }
        animate().cancel();
        cancelSwipePreviewAnimations();
        swipePageDragging = false;
        swipePagePosition = resolveCurrentSwipePagePosition();
        clearSwipePagePreview();
        setTranslationX(0f);
        setTranslationY(0f);
        setScaleX(1f);
        setScaleY(1f);
        setAlpha(1f);
        pageSwitchAnimating = false;
        // The reset moved the row back onto a whole page, so the ticks are told the same way every
        // other path that moves it tells them.
        publishPageTicks();
        clearAzFocusedEntry();
        List<View> animatedViews = new ArrayList<>(launchTouchAnimators.keySet());
        for (View view : animatedViews) {
            if (view == null) continue;
            cancelLaunchTouchAnimator(view);
            view.animate().cancel();
            view.setTranslationX(0f);
            view.setTranslationY(0f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setAlpha(1f);
        }
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child == null) continue;
            child.animate().cancel();
            child.setTranslationX(0f);
            child.setTranslationY(0f);
            child.setScaleX(1f);
            child.setScaleY(1f);
            child.setAlpha(1f);
            View pressTarget = resolvePrimaryPressTarget(child);
            if (pressTarget != child) {
                pressTarget.animate().cancel();
                pressTarget.setTranslationX(0f);
                pressTarget.setTranslationY(0f);
                pressTarget.setScaleX(1f);
                pressTarget.setScaleY(1f);
                pressTarget.setAlpha(1f);
            }
        }
    }

    private static float lerp(float start, float end, float t) {
        return start + ((end - start) * t);
    }

    private void refreshActiveAzCandidates(char letter) {
        if (appDataProvider == null) {
            return;
        }
        activeAzCandidates = rankedAzCandidates(letter);
        azCachedRankLetter = letter;
        azCachedRankedCandidates = activeAzCandidates;
    }

    /** The catalogue's matches for a letter, in the order the A–Z preview shows them. */
    @NonNull
    private List<LauncherAppEntry> rankedAzCandidates(char letter) {
        if (appDataProvider == null) {
            return new ArrayList<>();
        }
        return getUsageStatsStore().rankForAz(appDataProvider.getAppsForLetter(letter));
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    @NonNull
    private static String stableEntryKey(@NonNull LauncherAppEntry entry) {
        return entry.appRef.stableId();
    }

    private void invalidateAzRankCache() {
        azCachedRankLetter = null;
        azCachedRankedCandidates = new ArrayList<>();
        invalidateMostUsedCache();
    }

    private void invalidateAzRenderState() {
        azLastRenderLetter = null;
        azLastRenderPageIndex = -1;
        azLastRenderSlots = -1;
        azLastRenderSignature = 0;
    }

    private boolean shouldSkipAzPreviewRender(char letter, int pageIndex, int slots, @NonNull List<LauncherAppEntry> rankedCandidates) {
        if (!azPreviewRendered || azLastRenderLetter == null) return false;
        int signature = computeAzPageSignature(rankedCandidates, pageIndex, slots);
        return azLastRenderLetter == letter
            && azLastRenderPageIndex == pageIndex
            && azLastRenderSlots == slots
            && azLastRenderSignature == signature;
    }

    private void captureAzRenderState(char letter, int pageIndex, int slots, @NonNull List<LauncherAppEntry> rankedCandidates) {
        azLastRenderLetter = letter;
        azLastRenderPageIndex = pageIndex;
        azLastRenderSlots = slots;
        azLastRenderSignature = computeAzPageSignature(rankedCandidates, pageIndex, slots);
    }

    private int computeAzPageSignature(@NonNull List<LauncherAppEntry> rankedCandidates, int pageIndex, int slots) {
        return DockPagingModel.azPageSignature(entryDigest(rankedCandidates), pageIndex, slots);
    }

    /** Adapts the ranked A–Z candidates to what the pure paging model needs to fingerprint a page. */
    @NonNull
    private static DockPagingModel.EntryDigest entryDigest(@NonNull List<LauncherAppEntry> entries) {
        return new DockPagingModel.EntryDigest() {
            @Override
            public int size() {
                return entries.size();
            }

            @Override
            public String keyAt(int index) {
                return stableEntryKey(entries.get(index));
            }

            @Override
            public boolean hasIconAt(int index) {
                // Deliberately the entry's own artwork and not the store's. This is one bit of a
                // change-detection hash computed per layout, next to the stable ids that already
                // identify the page; asking the store here would put an artwork lookup — and on a
                // miss, a load — on a hot path, to distinguish pages the ids already distinguish.
                return entries.get(index).icon != null;
            }
        };
    }

    private int computeFolderPopupIconSize(int rows, int cols, int screenW, int screenH) {
        int maxPopupWidth = Math.min(screenW - dp(24), (int) (screenW * 0.9f));
        int maxPopupHeight = Math.min(screenH - dp(80), (int) (screenH * 0.45f));
        int headerHeight = dp(30);
        int horizontalPadding = dp(20);
        int verticalPadding = dp(20) + headerHeight;
        int cellMargin = dp(4);
        int byWidth = (maxPopupWidth - horizontalPadding - (cellMargin * cols * 2)) / Math.max(cols, 1);
        int byHeight = (maxPopupHeight - verticalPadding - (cellMargin * rows * 2)) / Math.max(rows, 1);
        int candidate = Math.min(iconSizePx(), Math.min(byWidth, byHeight));
        return clamp(candidate, dp(16), iconSizePx());
    }

    private void styleIconButton(@NonNull ImageButton button, int paddingPx) {
        button.setBackgroundColor(0x00000000);
        button.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setColorFilter(resolveLauncherTextColor());
    }

    /**
     * Slots one page holds. Lying down that is the user's own icons-per-page; standing up it is
     * every pin, in one column its scrolling host shows as much of as its band holds
     * ({@code DockLayoutPolicy.railFit}).
     *
     * <p>A rail paged by its own length for a while, which a column inside a scroll cannot read
     * right: its box is never shorter than what it holds, so a band that shrank under it (the
     * keyboard coming up, Floating's taller dock) kept the old count and ran its last slot on
     * under the dock. One column scrolled by its host has no length to go stale.
     */
    int computePinnedItemsPerPage() {
        if (vertical) return Math.max(1, pinnedItemCount());
        return DockPagingModel.pinnedItemsPerPage(pinnedRowAppSlots());
    }

    /** Pages occupied by the user's persisted pinned items (excludes the dynamic most-used page). */
    private int getRealPinnedPagesCount() {
        // Pass the slot count rather than maxButtonCount: lying down the field is 1 until the first
        // successful pinned render and after az/non-pinned renders, so feeding *that* here would
        // report one page per pinned item (the "dozens of empty page ticks" failure), while
        // standing up maxButtonCount is the wrong number entirely — the column decides.
        return DockPagingModel.realPinnedPageCount(pinnedItemCount(),
            vertical ? computePinnedItemsPerPage() : pinnedRowAppSlots());
    }

    private int pinnedItemCount() {
        return pinnedItems == null ? 0 : pinnedItems.size();
    }

    private int getPinnedPagesCount() {
        return DockPagingModel.pinnedPageCount(pinnedItemCount(),
            vertical ? computePinnedItemsPerPage() : pinnedRowAppSlots(), hasMostUsedTrailingPage());
    }

    /**
     * The optional dynamic page is shown only when the toggle is on AND there is at least one
     * most-used candidate to fill it. Must NOT call {@link #getPinnedPagesCount()} (recursion).
     * The same answer standing up: a rail carries the page too, at the end of its column
     * ({@link #railMostUsedEntries}).
     */
    private boolean hasMostUsedDynamicPage() {
        return mostUsedPageEnabled && !resolveMostUsedPageEntries().isEmpty();
    }

    /**
     * Whether the most-used apps are a page of their own after the pins, as they are lying down.
     * A rail scrolls along the axis a page would turn on, so it stays one page and stands them
     * after its last pin instead.
     */
    private boolean hasMostUsedTrailingPage() {
        return !vertical && hasMostUsedDynamicPage();
    }

    /** The most-used apps a rail stands after its last pin; none lying down or with the page off. */
    @NonNull
    private List<LauncherAppEntry> railMostUsedEntries() {
        return vertical ? resolveMostUsedPageEntries() : Collections.emptyList();
    }

    /** The dynamic page is always the trailing page, right after the real pinned pages. */
    private boolean isMostUsedDynamicPage(int pageIndex) {
        return DockPagingModel.isMostUsedDynamicPage(pageIndex, pinnedItemCount(),
            vertical ? computePinnedItemsPerPage() : pinnedRowAppSlots(), hasMostUsedTrailingPage());
    }

    /** Page index of the dynamic most-used page, or -1 when it isn't shown. */
    public int getPinnedDynamicPageIndex() {
        return DockPagingModel.dynamicPageIndex(pinnedItemCount(),
            vertical ? computePinnedItemsPerPage() : pinnedRowAppSlots(), hasMostUsedTrailingPage());
    }

    /**
     * Top most-used apps (excluding currently pinned), filling one page of the row lying down.
     * Standing up that is still the row's page, not the rail's every-pin column, so the rail
     * carries the same few apps the row's trailing page would. Cached until dirty.
     */
    @NonNull
    private List<LauncherAppEntry> resolveMostUsedPageEntries() {
        if (!mostUsedPageEnabled) return java.util.Collections.emptyList();
        if (mostUsedEntriesCache != null) return mostUsedEntriesCache;
        List<LauncherAppEntry> result = new ArrayList<>();
        if (allApps != null && !allApps.isEmpty()) {
            Set<String> pinnedIds = new HashSet<>();
            if (pinnedItems != null) {
                for (PinnedItem item : pinnedItems) {
                    if (item instanceof PinnedAppItem) {
                        pinnedIds.add(((PinnedAppItem) item).appRef.stableId());
                    } else if (item instanceof PinnedFolderItem) {
                        for (PinnedAppItem folderApp : ((PinnedFolderItem) item).apps) {
                            pinnedIds.add(folderApp.appRef.stableId());
                        }
                    }
                }
            }
            List<LauncherAppEntry> candidates = new ArrayList<>();
            for (LauncherAppEntry entry : allApps) {
                if (!pinnedIds.contains(entry.appRef.stableId())) candidates.add(entry);
            }
            List<LauncherAppEntry> ranked = getUsageStatsStore().rankForAz(candidates);
            int limit = DockPagingModel.pinnedItemsPerPage(pinnedRowAppSlots());
            for (int i = 0; i < ranked.size() && result.size() < limit; i++) {
                result.add(ranked.get(i));
            }
        }
        mostUsedEntriesCache = result;
        return result;
    }

    private void invalidateMostUsedCache() {
        mostUsedEntriesCache = null;
    }

    public void setMostUsedPageEnabled(boolean enabled) {
        if (mostUsedPageEnabled == enabled) return;
        mostUsedPageEnabled = enabled;
        invalidateMostUsedCache();
        // Caller (applySuggestionBarPreferences) re-renders afterwards; just keep the page index valid.
        pinnedPageIndex = DockPagingModel.clampPage(pinnedPageIndex, getPinnedPagesCount());
    }

    private int getAzPagesCount() {
        return DockPagingModel.azPageCount(
            activeAzCandidates == null ? 0 : activeAzCandidates.size(), maxButtonCount);
    }

    private int getAzPageStart(@Nullable List<LauncherAppEntry> entries, int pageIndex, int slots) {
        return DockPagingModel.azPageStart(entries == null ? 0 : entries.size(), pageIndex, slots);
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private float screenDensity() {
        return getResources().getDisplayMetrics().density;
    }

    /**
     * One icon's size in the form the bar is standing in: exactly what the dock handed over
     * ({@link #setDockLayout}), the slot's icon lying down and the rail's standing up. Zero while
     * it has handed none, and a row with no size draws no icons rather than guess one.
     * Package-visible for the tests.
     */
    int iconSizePx() {
        return vertical ? railIconSizePx() : dockIconSizePx;
    }

    @NonNull
    private static List<LauncherAppEntry> injectedToEntries(@Nullable List<? extends SuggestionBarButton> buttons) {
        List<LauncherAppEntry> out = new ArrayList<>();
        if (buttons == null) return out;
        for (int i = 0; i < buttons.size(); i++) {
            SuggestionBarButton button = buttons.get(i);
            if (button == null) continue;
            String label = button.getText() == null ? "" : button.getText();
            AppRef ref = new AppRef("injected.test", "entry" + i);
            out.add(new LauncherAppEntry(ref, label, button.getIcon()));
        }
        return out;
    }

    public void releaseResources() {
        // A catalogue refresh still in flight finishes on the main thread after the activity is
        // gone; it must not call back into it.
        appCatalogChangedListener = null;
        removeCallbacks(azResetRunnable);
        removeCallbacks(azPostLaunchClearRunnable);
        clearAzFocusedEntry();
        dismissShortcutsPopup();
        dismissAppContextPopup();
        dismissFolderPopup();
        if (swipeVelocityTracker != null) {
            swipeVelocityTracker.recycle();
            swipeVelocityTracker = null;
        }
        searchExecutor.shutdownNow();
    }
}
