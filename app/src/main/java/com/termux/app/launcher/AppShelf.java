package com.termux.app.launcher;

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
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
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
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.data.IconPack;
import com.termux.app.launcher.data.IconPackDrawableItem;
import com.termux.app.launcher.data.IconPackRepository;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.data.LauncherConfigSnapshot;
import com.termux.app.launcher.data.LauncherIconResolver;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.data.PinnedArtworkMemo;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerPickupDelegate;
import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.launcher.folder.DockFolderPopupDrag;
import com.termux.app.launcher.folder.FolderRenameModel;
import com.termux.app.launcher.folder.FolderRenameTitleView;
import com.termux.app.launcher.folder.LauncherFolderPopupController;
import com.termux.app.launcher.icon.AsyncIconBinder;
import com.termux.app.launcher.icon.DockIconCache;
import com.termux.app.launcher.icon.FocusOutlineRenderer;
import com.termux.app.launcher.icon.RenderedIconDrawable;
import com.termux.app.launcher.items.carry.DockDropPolicy;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.IconPackInfo;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedIconOverride;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.notifications.LauncherNotificationBadgeStore;
import com.termux.app.launcher.notifications.NotificationCardSurface;
import com.termux.app.launcher.notifications.NotificationDots;
import com.termux.app.launcher.popup.AnchoredMenu;
import com.termux.app.launcher.popup.AnchoredMenuTheme;
import com.termux.app.launcher.popup.AppMenuCard;
import com.termux.app.launcher.popup.AppMenuPlan;
import com.termux.app.launcher.popup.MenuHighlightTracker;
import com.termux.app.launcher.popup.MenuRow;
import com.termux.app.launcher.popup.MenuRowFactory;
import com.termux.app.launcher.popup.MenuRowWidths;
import com.termux.app.launcher.popup.MenuSpec;
import com.termux.app.notice.AppNotice;
import com.termux.launcherctl.LauncherCtlNotificationListener;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.theme.ThemeUtils;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The launcher's apps, for every surface that shows them: the App menu with its shortcuts and
 * notifications, the folder popup, the icon and app pickers, rendered icons, launches, the
 * notification dots, and the letters' ranked matches. One per window. It draws nothing at rest:
 * the drawer, Home, the Dock and app search hold the views and ask here.
 */
public final class AppShelf {

    private static final String LOG_TAG = "AppShelf";
    private static final long APP_LAUNCH_TOUCH_DELAY_MS = 120L;
    private static final float MENU_SELECTION_ARM_SLOP_FACTOR = 0.8f;

    @NonNull private final View host;
    /** Between {@link #attach()} and {@link #detach()}. */
    private boolean attached;
    /** The catalogue came while the window was away; it is taken in on the way back. */
    private boolean catalogueArrivedAway;
    /** The last list the provider held: what {@link #apps} answers while it reads another. */
    @NonNull private List<LauncherAppEntry> heldApps = new ArrayList<>();
    /**
     * The rendered-icon subsystem: harmonized artwork shared with the drawer, budgeted in bytes.
     * See {@link DockIconCache}.
     */
    private final DockIconCache iconCache;
    private final AsyncIconBinder iconBinder;
    private final Map<Drawable, FocusOutlineRenderer.Visual> focusOutlineVisualCache = new WeakHashMap<>();
    private int appBarOpacity = 80;
    /** Whether the wallpaper blurs here (the host's call); the menus' radius is the Sheets'. */
    private boolean wallpaperBlurs = false;
    /** The host's radius, used only without a store to read the Sheets element from. */
    private int hostBlurRadiusDp = 10;
    private int inheritedTintColor = 0;
    private boolean notificationBadgesEnabled = false;
    @Nullable private Runnable notificationDotsObserver;
    private final Set<View> notificationDotViews = new HashSet<>();
    private boolean rowHapticsEnabled = true;
    @NonNull private Set<String> notificationBadgePackages = Collections.emptySet();
    @Nullable private LauncherNotificationBadgeStore.Listener notificationBadgeListener;
    private final Map<View, ValueAnimator> launchTouchAnimators = new WeakHashMap<>();
    private final Map<String, LauncherAppEntry> resolvedRefCache = new HashMap<>();
    /** The {@link LauncherAppDataProvider#catalogueRevision} those were looked up in. */
    private int resolvedRefCatalogue;
    /**
     * What {@link #resolvePinnedApp} last answered per pinned item, so a dock rebuild does not
     * load each override or pinned-pack drawable from its pack again. Keyed on the item, its
     * override, the packs in force with their versions and the day (calendar icons); cleared with
     * the rendered caches whenever artwork is invalidated.
     */
    private final PinnedArtworkMemo<Drawable, LauncherIconResolver.ResolvedIcon> pinnedArtworkMemo =
        new PinnedArtworkMemo<>(64);
    private final Map<String, List<ShortcutInfo>> shortcutCache = new HashMap<>();

    private LauncherAppDataProvider appDataProvider;
    private LauncherConfigRepository configRepository;
    private LauncherIconResolver iconResolver;
    private IconPackRepository iconPackRepository;
    private List<PinnedItem> pinnedItems = new ArrayList<>();

    private PopupWindow folderPopupWindow;
    /** The drag of the folder popup opened from Trmx's App deck; null for any other popup. */
    @Nullable private DockFolderPopupDrag folderPopupDrag;
    /** Where the finger was when a folder popup's app was picked up. */
    private float folderPickupRawX;
    private float folderPickupRawY;
    private final LauncherFolderPopupController sharedFolderPopup =
        new LauncherFolderPopupController();
    @Nullable private FolderEntryDragState activeFolderEntryDragState;
    /** Identifies a folder-member drag in windows the drag's local state does not reach. */
    static final String FOLDER_ENTRY_CLIP_LABEL = "folder-entry";
    public void setSystemImeRequest(@Nullable Runnable request) {
        systemImeRequest = request;
    }

    /**
     * The launcher's look-and-feel, read live by the popup module. Menus and folders are sheets:
     * they wear Global's glass with the sheets' opacity floor (ADR 0031); whether
     * blur can run at all (the wallpaper blurs here) stays the host's call ({@link #setBlurConfig}).
     */
    private final AnchoredMenuTheme menuTheme = new AnchoredMenuTheme() {
        @Override public int opacityPercent() {
            com.termux.app.look.TrmxGlass.Worn sheets = sheetsGlass();
            return sheets == null ? appBarOpacity : sheets.opacityPercent;
        }
        // Blur runs where the wallpaper blurs and Global's Frost stop is above 0 (ADR 0031).
        @Override public boolean blurEnabled() {
            return com.termux.app.chrome.ChromePolicy.dockBlurEnabled(blurRadiusDp());
        }
        @Override public int blurRadiusDp() {
            if (!wallpaperBlurs) return 0;
            com.termux.app.look.TrmxGlass.Worn sheets = sheetsGlass();
            return sheets == null ? hostBlurRadiusDp : sheets.blurDp;
        }
        @Override public int grainPercent() {
            com.termux.app.look.TrmxGlass.Worn sheets = sheetsGlass();
            return sheets == null ? 0 : sheets.grainPercent;
        }
        // Under Trmx the plate's corners are Trmx's.
        @Override public float cornerRadiusPx() {
            com.termux.app.look.TrmxGlass.Worn sheets = sheetsGlass();
            return sheets == null ? -1f : dp(sheets.cornersDp);
        }
        // Under Trmx the menu's plate also carries Trmx's Tint colour at its amount.
        @Override public int plateTint(int tintBase) {
            com.termux.app.look.TrmxGlass.Worn sheets = sheetsGlass();
            if (sheets == null) return tintBase;
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(getContext(), false);
            return com.termux.app.chrome.SheetLook.tinted(sheets, getContext(), com.termux.app.chrome.GlassLook.of(preferences), tintBase,
                com.google.android.material.color.MaterialColors.getColor(getContext(),
                    androidx.appcompat.R.attr.colorPrimary, tintBase));
        }
    };

    /**
     * The glass every popup wears, a raised sheet's (PopupGlass#trmxLook), which the menus wear;
     * null without a store.
     */
    @androidx.annotation.Nullable
    private com.termux.app.look.TrmxGlass.Worn sheetsGlass() {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(getContext(), false);
        return preferences == null ? null : com.termux.app.chrome.SheetLook.sheets(preferences);
    }
    private final MenuRowFactory menuRows;

    /** The dock's menu look, lent to the popup a folder on Home opens so the two match. */
    @NonNull public AnchoredMenuTheme menuTheme() { return menuTheme; }
    /** The app/folder context menu, and the shortcuts menu that opens beside it. */
    private final AnchoredMenu appContextMenu;
    private final AnchoredMenu shortcutsMenu;
    /** The drawer's categories picker, which Move to category opens; null while no drawer is bound. */
    @Nullable private com.termux.app.launcher.drawer.AppDrawerCategoryChoiceListener categoryChoiceHandler;

    public void setCategoryChoiceHandler(
            @Nullable com.termux.app.launcher.drawer.AppDrawerCategoryChoiceListener handler) {
        categoryChoiceHandler = handler;
    }

    private final AnchoredMenu categoryPickerMenu;
    /**
     * Surface used to build the two popups whose windows are owned elsewhere: the folder grid (the
     * shared folder controller runs its own spring and dim) and the notification stack (focusable
     * from creation, with its own dim and IME handoff).
     */
    private final AnchoredMenu detachedMenuSurface;
    /**
     * Card building, swipe-to-dismiss and the inline reply composer for the mirrored notification
     * stack. The surface only builds content and reports back through its listener.
     */
    private final NotificationCardSurface.Host notificationCardHost =
        new NotificationCardSurface.Host() {
            @NonNull @Override public Context context() { return getContext(); }
            @Override public int dp(int value) { return AppShelf.this.dp(value); }
            @Override public int textColor() { return resolveLauncherTextColor(); }
            @Override public int subtleTextColor() { return resolveLauncherSubtleTextColor(); }
            @Override public int panelColor() { return resolveLauncherPanelColor(); }
            @Override public int outlineColor() { return resolveLauncherOutlineColor(); }
            @Override public int sendButtonTextColor() {
                return MaterialColors.getColor(host,
                    com.google.android.material.R.attr.colorOnPrimaryContainer,
                    resolveLauncherTextColor());
            }
            @Override public int sendButtonBackgroundColor() {
                return MaterialColors.getColor(host,
                    com.google.android.material.R.attr.colorPrimaryContainer,
                    resolveLauncherPanelColor());
            }
            @Override public void postDelayed(@NonNull Runnable action, long delayMs) {
                AppShelf.this.postDelayed(action, delayMs);
            }
            @Override public void cancelNotification(@NonNull String key) {
                LauncherCtlNotificationListener.dismissNotification(key);
            }
            @Override public boolean hasActiveNotifications(@NonNull String packageName) {
                return !LauncherNotificationBadgeStore
                    .getNotificationsForPackage(packageName).isEmpty();
            }
        };
    /**
     * The list inside the held-icon card (Trmx): the same cards, with the time. A Reply types in the
     * card itself (#458, Trmx decisions 2026-11-28): the card's window takes the keyboard and stands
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
    private final MenuHighlightTracker menuHighlight;
    @Nullable private FolderRenameHost folderRenameHost;
    /**
     * Run before a reply typed in the held-icon card shows the system keyboard: the launcher takes
     * the system keyboard's hold first ({@code TermuxActivity.onSystemImeRequested}).
     */
    @Nullable private Runnable systemImeRequest;
    @Nullable private Dialog iconPickerDialog;

    @Nullable private LongPressPickupState activeLongPressPickupState;
    @Nullable private AppMenuContext activeAppMenuContext;
    @Nullable private List<ShortcutInfo> activeAppMenuShortcuts;
    /** Rows being composed for the menu currently under construction, before it is shown. */
    private final List<MenuRow> pendingMenuRows = new ArrayList<>();
    @Nullable private TextView shortcutsMainRowView;
    @Nullable private LauncherUsageStatsStore usageStatsStore;
    @Nullable private Runnable appCatalogChangedListener;
    @Nullable private Runnable drawerConfigChangedListener;
    /** Tells the drawer the hidden set moved, which the catalogue listener does not carry. */
    @Nullable private Runnable hiddenAppsChangedListener;
    /** A config change that landed while the folder popup was up; replayed when it closes. */
    private boolean pendingDrawerConfigRefresh;
    /**
     * The icon pack changed somewhere this class cannot see — the settings screen. Drop what is
     * held; the rendered caches live here, not in the provider.
     */
    private final LauncherAppDataProvider.IconArtworkListener iconArtworkListener =
        this::dropRendersOfOldArtwork;
    /** The icons the last config chose; null before the first. */
    @Nullable private String configIconSignature;
    private final LauncherConfigRepository.Listener configListener = snapshot -> post(() -> {
        pinnedItems = new ArrayList<>(snapshot.dockItems);
        dropIconsIfChanged(snapshot);
        if (appCatalogChangedListener != null) appCatalogChangedListener.run();
        // Recomposing the drawer dismisses its popups, so a change made from inside the folder
        // popup (a rename, a removal) must not tear the popup down under the finger.
        if (sharedFolderPopup.isShowing()) pendingDrawerConfigRefresh = true;
        else notifyDrawerConfigChanged();
    });
    private final ExecutorService searchExecutor = newIdleFriendlyExecutor();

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

    private interface IconOverrideApplier {
        void apply(@NonNull PinnedIconOverride override);
    }

    /** {@code host} is a view of the window the menus open over; it lends its context and its queue. */
    public AppShelf(@NonNull View host) {
        this.host = host;
        iconCache = new DockIconCache(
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

                @Override
                public boolean monochrome() {
                    return LauncherAppDataProvider.getInstance(getContext()).icons().isMonochrome();
                }
            });
        // Binds icons without rendering on the main thread: an icon the cache holds binds at once, a
        // missing one is rendered on the icon thread — into the same budgeted caches — and fades in
        // over a quiet tile (AsyncIconBinder). Only this class holds the binder; what it queues
        // reaches it, and through it this class and the cache, weakly.
        iconBinder = new AsyncIconBinder(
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
        appContextMenu = new AnchoredMenu(host, menuTheme);
        shortcutsMenu = new AnchoredMenu(host, menuTheme);
        categoryPickerMenu = new AnchoredMenu(host, menuTheme);
        detachedMenuSurface = new AnchoredMenu(host, menuTheme);
        menuRows = new MenuRowFactory(getContext(), menuTheme);
        menuHighlight = new MenuHighlightTracker(host, menuRows, appContextMenu, shortcutsMenu);
        inheritedTintColor = resolveLauncherPanelColor();
        menuHighlight.setTintBase(inheritedTintColor & 0x00FFFFFF);
        // Deciding what the shortcuts menu holds is this class's business, not the tracker's.
        menuHighlight.setSubmenuOpener(this::openShortcutsForFocusedRow);
        menuHighlight.setSubmenuDismisser(this::dismissShortcutsPopup);
    }

    @NonNull private Context getContext() { return host.getContext(); }

    @NonNull private Resources getResources() { return host.getResources(); }

    private void post(@NonNull Runnable action) { host.post(action); }

    private void postDelayed(@NonNull Runnable action, long delayMs) { host.postDelayed(action, delayMs); }

    /** Starts listening: to the store, the notifications and the artwork. The window has opened. */
    public void attach() {
        if (attached) return;
        attached = true;
        attachNotificationBadgeListener();
        // Renders parked while the window was away, for cells still waiting on them.
        iconBinder.resumeAll();
        if (configRepository != null) {
            configRepository.addListener(configListener);
            // The listener was off while the window was away: catch up on any pin written meanwhile.
            pinnedItems = configRepository.loadPinnedItems();
        }
        LauncherAppDataProvider.getInstance(getContext()).addIconArtworkListener(iconArtworkListener);
        if (catalogueArrivedAway) {
            catalogueArrivedAway = false;
            reloadAllApps();
        }
    }

    /** Stops listening and renders nothing more: the window has gone. */
    public void detach() {
        if (!attached) return;
        attached = false;
        LauncherNotificationBadgeStore.removeListener(notificationBadgeListener);
        notificationBadgeListener = null;
        if (configRepository != null) configRepository.removeListener(configListener);
        LauncherAppDataProvider existing = LauncherAppDataProvider.peekInstance();
        if (existing != null) existing.removeIconArtworkListener(iconArtworkListener);
        // Nothing is rendered, or kept queued, for a window that has gone.
        iconBinder.cancelAll();
    }

    @NonNull
    private static ExecutorService newIdleFriendlyExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            0, 1, 15L, TimeUnit.SECONDS, new LinkedBlockingQueue<>()
        );
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    /**
     * Counts every change to what a cell outside this view takes from it when it binds: the rendered
     * icons and the text colour. A list that bound its cells at one count has nothing to rebind
     * while the count stands, so the app drawer reads it before rebinding on an open.
     */
    public int cellLookRevision() {
        return cellLookRevision;
    }

    private int cellLookRevision;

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
        dropRendersOfOldArtwork();
    }

    /** The provider changed all the artwork and holds the new: only what was rendered here is old. */
    private void dropRendersOfOldArtwork() {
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

    private void invalidateRenderedIconCaches() {
        cellLookRevision++;
        launcherTextColorCache = null;
        iconCache.invalidateAll();
        pinnedArtworkMemo.clear();
        focusOutlineVisualCache.clear();
    }

    public void setAppBarOpacity(int appBarOpacity) {
        this.appBarOpacity = appBarOpacity;
    }

    public void setBlurConfig(boolean wallpaperBlurs, int blurRadiusDp) {
        this.wallpaperBlurs = wallpaperBlurs;
        this.hostBlurRadiusDp = Math.max(0, blurRadiusDp);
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
        return MaterialColors.getColor(host, com.google.android.material.R.attr.colorOnSurface,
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

    private int resolveLauncherSubtleTextColor() {
        return MaterialColors.getColor(host, com.google.android.material.R.attr.colorOnSurfaceVariant,
            ContextCompat.getColor(getContext(), R.color.termux_on_surface_variant));
    }

    private int resolveLauncherPanelColor() {
        return MaterialColors.getColor(host, com.google.android.material.R.attr.colorSurfaceContainerHigh,
            ContextCompat.getColor(getContext(), R.color.termux_surface_panel_high));
    }

    private int resolveLauncherOutlineColor() {
        return ThemeUtils.getSystemAttrColor(getContext(), com.termux.shared.R.attr.termuxColorOutlineVariant,
            ContextCompat.getColor(getContext(), R.color.termux_outline_variant));
    }

    private int resolveNotificationBadgeColor() {
        int tertiary = MaterialColors.getColor(host, com.google.android.material.R.attr.colorTertiary,
            ContextCompat.getColor(getContext(), R.color.termux_accent_container));
        return blendColors(tertiary, resolveLauncherTextColor(), 0.10f);
    }

    private int resolveNotificationBadgeStrokeColor() {
        return MaterialColors.getColor(host, com.google.android.material.R.attr.colorSurfaceContainerHigh,
            ContextCompat.getColor(getContext(), R.color.termux_surface_panel_high));
    }

    private void attachNotificationBadgeListener() {
        if (notificationBadgeListener != null) return;
        notificationBadgeListener = packages -> post(() -> {
            notificationBadgePackages = notificationBadgesEnabled ? packages : Collections.emptySet();
            invalidateNotificationBadgeViews();
        });
        LauncherNotificationBadgeStore.addListener(notificationBadgeListener);
    }

    private void invalidateNotificationBadgeViews() {
        for (View dotView : notificationDotViews) dotView.invalidate();
        Runnable observer = notificationDotsObserver;
        if (observer != null) observer.run();
    }

    /** Told after every change to the dots (the store, the setting), for views drawn elsewhere. */
    public void setNotificationDotsObserver(@Nullable Runnable observer) {
        notificationDotsObserver = observer;
    }

    /** Whether the Trmx dot shows for {@code packageName}: dots on, and the app has a notification. */
    public boolean showsNotificationDot(@Nullable String packageName) {
        return NotificationDots.shows(notificationBadgesEnabled, packageName, notificationBadgePackages);
    }

    /** Whether any of {@code packages} (a folder's apps) carries the Trmx dot. */
    public boolean showsAnyNotificationDot(@NonNull Set<String> packages) {
        for (String packageName : packages) if (showsNotificationDot(packageName)) return true;
        return false;
    }

    /** The packages whose icons carry a dot right now; empty while dots are off. */
    @NonNull
    public Set<String> notificationDotPackages() {
        return notificationBadgesEnabled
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

    /** The App menu for an app held on the Trmx bar: the bar's own rows, not the drawer's. */
    /**
     * Trmx's App deck: dock folder {@code folderId}'s apps in the dock's folder popup over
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
     * Trmx's App deck: dock folder {@code folderId}'s menu (Rename, Choose apps, Delete) over
     * {@code anchor}; Delete goes through {@code deck}, which offers it back.
     */
    public void showDockFolderMenuFor(@NonNull View anchor, @NonNull String folderId,
                                      @NonNull DockFolderDeck deck) {
        dismissShortcutsPopup();
        refreshPinnedItemsFromRepository();
        PinnedFolderItem folder = resolveLatestFolder(folderId);
        if (folder != null) showFolderContextPopup(folder, anchor, deck);
    }

    public void showAppMenuFor(@NonNull View anchor, @NonNull LauncherAppEntry entry) {
        dismissShortcutsPopup();
        AppMenuContext menu = new AppMenuContext(entry, anchor, null, null);
        menu.fromBar = true;
        showAppContextPopup(menu);
    }

    /** The menu of an app in the Dock's Frequent apps item; {@code hide} leaves it out of them. */
    public void showFrequentAppMenuFor(@NonNull View anchor, @NonNull LauncherAppEntry entry, @NonNull Runnable hide) {
        dismissShortcutsPopup();
        AppMenuContext menu = new AppMenuContext(entry, anchor, null, null);
        menu.hideFromFrequent = hide;
        showAppContextPopup(menu);
    }

    private static int withAlphaComponent(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    public void setConfigRepository(@Nullable LauncherConfigRepository configRepository) {
        if (this.configRepository != null) this.configRepository.removeListener(configListener);
        this.configRepository = configRepository;
        if (this.configRepository != null) {
            this.configRepository.addListener(configListener);
            // The icons drawn so far are this config's: its first change keeps them unless it
            // changes an icon too.
            configIconSignature = this.configRepository.loadSnapshot().iconSignature();
            pinnedItems = this.configRepository.loadPinnedItems();
        }
    }

    @NonNull
    public LauncherConfigSnapshot getLauncherConfigSnapshot() {
        if (configRepository != null) return configRepository.loadSnapshot();
        // Tests may construct the shelf without persistence; use an empty in-memory store.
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
        for (LauncherAppEntry entry : apps())
            if (stableId.equals(entry.appRef.stableId())) return entry;
        return null;
    }

    public void setAppDataProvider(@Nullable LauncherAppDataProvider appDataProvider) {
        this.appDataProvider = appDataProvider;
        syncIconPackIdentity();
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

    public void setFolderRenameHost(@Nullable FolderRenameHost host) {
        this.folderRenameHost = host;
        // A key of the keyboard the rename is typed with must not close the popup under it.
        sharedFolderPopup.setOutsideTouchGuard(host == null ? null : host::isFolderRenameTypingTouch);
    }

    /** No-op when nothing hosts the rename flow (the popup is then just a folder grid). */
    private void cancelFolderRename() {
        if (folderRenameHost != null) folderRenameHost.cancelFolderRename();
    }

    /** The launcher went out of sight or came back: nothing of the shelf's stays open behind it. */
    public void setHostVisible(boolean visible) {
        if (visible) return;
        dismissShortcutsPopup();
        dismissAppContextPopup();
        dismissFolderPopup();
        dismissIconPickerPopup();
    }

    private LauncherUsageStatsStore getUsageStatsStore() {
        if (usageStatsStore == null) {
            usageStatsStore = LauncherUsageStatsStore.getInstance(getContext());
        }
        return usageStatsStore;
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

    public void reloadAllApps() {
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
                // The catalogue arrived while the window was away: taken in on the way back.
                if (attached) takeCatalogue();
                else catalogueArrivedAway = true;
            });
            return;
        }
        takeCatalogue();
    }

    /**
     * The launchable apps as the provider lists them now, the launcher's own entries included: not every
     * refresh comes through here. While it loads another list, the last one stands.
     */
    @NonNull
    private List<LauncherAppEntry> apps() {
        if (appDataProvider != null && appDataProvider.hasLoadedApps())
            heldApps = appDataProvider.getAllApps();
        return heldApps;
    }

    /** The apps the drawer lists, for what its app menu offers. */
    @NonNull
    private List<LauncherAppEntry> drawerApps() {
        return appDataProvider == null ? java.util.Collections.emptyList() : appDataProvider.getDrawerApps();
    }

    /** Takes in a new list, drops what was resolved from the old one and tells the others. */
    private void takeCatalogue() {
        heldApps = appDataProvider.getAllApps();
        resolvedRefCache.clear();
        shortcutCache.clear();
        pruneUnavailablePinnedItems();
        if (appCatalogChangedListener != null) appCatalogChangedListener.run();
    }

    /**
     * Whether the catalogue has been loaded. A package change heard then is taken in through
     * {@link #refreshAllApps}, which keeps the list current.
     */
    public boolean holdsCatalogue() {
        return appDataProvider != null && appDataProvider.hasLoadedApps();
    }

    /**
     * Refreshes the catalogue in place after a package change: the current apps stay while the
     * provider rebuilds in the background, then everything swaps at once.
     *
     * <p>{@code changedPackages} scopes the rebuild — entries of untouched packages are reused
     * wholesale. Null forces a full rebuild, and so does an update to an icon pack in use
     * ({@link LauncherAppDataProvider#refreshAfterPackageChange}).
     */
    public void refreshAllApps(@Nullable Set<String> changedPackages) {
        if (!holdsCatalogue()) {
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
            return;
        }
        appDataProvider.refreshAfterPackageChange(changedPackages, () -> {
            // An updated app's icon is found under its new version; the others' still hold, unless
            // the packs moved.
            if (!iconCache.iconPackIdentity().equals(appDataProvider.iconPackIdentity())) dropRendersOfOldArtwork();
            takeCatalogue();
        });
    }

    /**
     * Removes pinned references that no longer resolve to installed launchable apps.
     * This prevents stale "ghost" pinned slots after apps are uninstalled.
     */
    private void pruneUnavailablePinnedItems() {
        if (configRepository == null || apps().isEmpty()) return;
        // Prune what the store holds, not the copy here: the cleaned list is written back whole,
        // so a copy that missed a write would take those pins off the dock with the unresolved.
        pinnedItems = configRepository.loadPinnedItems();
        if (pinnedItems.isEmpty()) return;

        List<PinnedItem> cleaned = new ArrayList<>();
        boolean changed = false;

        for (PinnedItem item : pinnedItems) {
            if (item instanceof PinnedAppItem) {
                PinnedAppItem appItem = (PinnedAppItem) item;
                if (staysPinnedUnlisted(appItem.appRef)) {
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
                    AppRef normalizedRef = staysPinnedUnlisted(folderApp.appRef)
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
        // was, and no surface may show a dock the store does not hold.
        pinnedItems = configRepository.loadPinnedItems();
    }

    /**
     * Whether a pin stays when the catalogue does not list it. The launcher's own entries (Terminal,
     * Display) are not installed apps: a catalogue reload that has not resolved them yet must not
     * take them off the dock. Nor does switching Show Linux apps in drawer off uninstall one.
     */
    private boolean staysPinnedUnlisted(@NonNull AppRef ref) {
        return com.termux.app.launcher.LauncherEntries.isEntry(ref)
            || (com.termux.app.x11.X11Apps.isLinuxApp(ref)
                && !LauncherAppDataProvider.getInstance(getContext()).hasLinuxApps());
    }

    @Nullable
    private AppRef resolveNormalizedPinnedRef(@NonNull AppRef ref) {
        LauncherAppEntry resolved = resolveRef(ref);
        if (resolved == null) {
            return null;
        }
        return resolveForSelectionRef(resolved.appRef);
    }

    /** Launches a match picked off the floating strip; there is no row view to launch from. */
    public boolean launchAzStripEntry(@Nullable LauncherAppEntry entry) {
        if (entry == null) {
            return false;
        }
        launchEntry(entry, null);
        return true;
    }

    @NonNull
    public Set<Character> getAvailableAzLetters() {
        if (apps().isEmpty()) {
            reloadAllApps();
        }
        LinkedHashSet<Character> letters = new LinkedHashSet<>();
        for (LauncherAppEntry app : apps()) {
            char letter = LauncherAppDataProvider.normalizeLetter(app.label == null ? "" : app.label);
            letters.add(letter);
        }
        if (letters.isEmpty()) {
            letters.add('#');
        }
        return letters;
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
    public FocusOutlineRenderer.Visual resolveFocusOutlineVisual(@Nullable Drawable drawable, int sizePx) {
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
     * {@link #bindRenderedIcon(ImageView, LauncherAppEntry, int)} in a place written in {@code ink}:
     * the launcher's own entries, bare glyphs, wear it there, as they do in every other list.
     */
    public void bindRenderedIcon(@NonNull ImageView view, @NonNull LauncherAppEntry entry, int sizePx,
                                 @androidx.annotation.ColorInt int ink) {
        if (!LauncherEntries.wearsGlyph(entry)) {
            bindRenderedIcon(view, entry, sizePx);
            return;
        }
        AsyncIconBinder.cancel(view);
        view.setImageDrawable(LauncherAppDataProvider.artworkFor(getContext(), entry, ink));
    }

    /** Whether {@code ref} is an app or entry there is now, one of the launcher's own that is off left out. */
    public boolean isListedNow(@NonNull AppRef ref) {
        return resolveRef(ref) != null;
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

    private void launchEntry(@NonNull LauncherAppEntry entry, @Nullable View launchSourceView) {
        if (entry.appRef.packageName.startsWith("injected.test")) {
            return;
        }
        Context context = getContext();
        if (com.termux.app.x11.X11Apps.isLinuxApp(entry.appRef)
                || com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef)) {
            // A Linux app, or the launcher's own Terminal or Display entry: the launcher's runner
            // takes it, with the same bookkeeping a launch gets.
            if (!LauncherAppLauncher.launchEntry(context, entry)) return;
            getUsageStatsStore().recordLaunch(entry.appRef.stableId());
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
                if (later && !attached) return;
                getUsageStatsStore().recordLaunch(entry.appRef.stableId());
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
        getUsageStatsStore().recordLaunch(entry.appRef.stableId());

        dismissFolderPopup();
        dismissAppContextPopup();
        dismissShortcutsPopup();
    }

    private void launchEntryFromTouch(@NonNull View sourceView, @NonNull LauncherAppEntry entry) {
        boolean touchAnimation = shouldUseTouchLaunchAnimation(sourceView);
        long launchDelay = touchAnimation ? APP_LAUNCH_TOUCH_DELAY_MS : 0L;
        Runnable launch = () -> launchEntry(entry,
            touchAnimation ? sourceView : null);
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
     * ladder — clone/work-profile branch, activity fallbacks, launch transition, usage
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
        if (sourceView != null) launchEntryFromTouch(sourceView, entry);
        else launchEntry(entry, null);
        return true;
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
            if (resolvedIcon.drawable != globalArtwork)
                resolvedIcon = new LauncherIconResolver.ResolvedIcon(asShown(resolvedIcon.drawable),
                    resolvedIcon.iconPackArtwork, resolvedIcon.provisional);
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
        return entry.withIcon(pinnedIcon, resolvedIcon.iconPackArtwork);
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

    @Nullable
    private LauncherAppEntry resolveRef(@NonNull AppRef ref) {
        String cacheKey = ref.stableId();
        if (appDataProvider == null) {
            appDataProvider = LauncherAppDataProvider.getInstance(getContext());
        }
        int catalogue = appDataProvider.catalogueRevision();
        if (catalogue != resolvedRefCatalogue) {
            // Not every refresh comes through this row: the palette and the Linux apps have their own.
            resolvedRefCache.clear();
            resolvedRefCatalogue = catalogue;
        }
        LauncherAppEntry cached = resolvedRefCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        if (!TextUtils.isEmpty(ref.activityName)) {
            LauncherAppEntry exact = appDataProvider.findByRef(ref);
            if (exact != null) {
                resolvedRefCache.put(cacheKey, exact);
                return exact;
            }
        }
        // The launcher's entries share one made-up package: the by-package fallbacks below would
        // answer a Display pin the catalogue does not list with the Terminal entry. So do the Linux
        // apps: a removed one would come back as another.
        if (com.termux.app.launcher.LauncherEntries.isEntry(ref)
            || com.termux.app.x11.X11Apps.isLinuxApp(ref)) return null;
        LauncherAppEntry resolved = appDataProvider.findDefaultByPackage(ref.packageName);
        if (resolved != null) {
            resolvedRefCache.put(cacheKey, resolved);
            return resolved;
        }
        ComponentName defaultComponent = null;
        Intent pkgDefault = getContext().getPackageManager().getLaunchIntentForPackage(ref.packageName);
        if (pkgDefault != null) {
            defaultComponent = pkgDefault.getComponent();
        }
        if (defaultComponent != null) {
            String defaultClassName = defaultComponent.getClassName();
            for (LauncherAppEntry entry : apps()) {
                if (entry.appRef.packageName.equals(ref.packageName)
                    && defaultClassName.equals(entry.appRef.activityName)) {
                    resolvedRefCache.put(cacheKey, entry);
                    return entry;
                }
            }
        }
        for (LauncherAppEntry entry : apps()) {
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
        return new LauncherAppEntry(resolvedRef, label, provisional ? null : asShown(icon), iconPackArtwork,
            ApplicationInfo.CATEGORY_UNDEFINED, 0L,
            LauncherAppDataProvider.artworkVersionOf(packageManager, resolvedRef.packageName));
    }

    /** An icon resolved here for an entry to carry, dressed as the store dresses its own. */
    @Nullable
    private Drawable asShown(@Nullable Drawable icon) {
        return LauncherAppDataProvider.getInstance(getContext()).icons().dressed(icon);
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

    private void showFolderContentsEditor(final int folderIndex, @NonNull final PinnedFolderItem folder) {
        if (apps().isEmpty()) reloadAllApps();

        BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), 0, dp(16), dp(12));
        root.addView(new com.google.android.material.bottomsheet.BottomSheetDragHandleView(getContext()),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(getContext());
        title.setText(TextUtils.isEmpty(folder.title) ? getContext().getString(R.string.folder_apps_title) : folder.title);
        com.termux.app.material.M3.textAppearance(title, com.google.android.material.R.attr.textAppearanceTitleMedium);
        title.setTextColor(com.termux.app.material.M3.onSurface(getContext()));

        final Set<String> selectedIds = new LinkedHashSet<>();
        for (PinnedAppItem folderApp : folder.apps) {
            selectedIds.add(resolveForSelectionId(folderApp.appRef));
        }

        final List<LauncherAppEntry> source = new ArrayList<>(apps());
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
        folderSearchLayout.setHint(R.string.launcher_search_apps);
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
        delete.setContentDescription(getContext().getString(R.string.folder_delete));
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
        cancel.setText(android.R.string.cancel);
        cancel.setOnClickListener(v -> dialog.dismiss());

        com.google.android.material.button.MaterialButton save = new com.google.android.material.button.MaterialButton(getContext());
        save.setText(R.string.launcher_save);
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

    private void resetPinnedIcon(int index, @NonNull PinnedAppItem item) {
        if (index >= 0 && index < pinnedItems.size()) {
            pinnedItems.set(index, new PinnedAppItem(item.appRef));
            persistPins();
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
            persistPins();
        });
    }

    private void resetFolderAppIcon(@NonNull AppMenuContext context) {
        refreshPinnedItemsFromRepository();
        if (context.sourceFolderId == null || context.folderEntryRef == null) return;
        PinnedFolderItem folder = resolveLatestFolder(context.sourceFolderId);
        if (folder != null && updateFolderAppIconOverride(folder, context.folderEntryRef, null)) {
            persistPins();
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
                persistPins();
            }
        });
    }

    private void showIconPackPicker(@NonNull PinnedAppItem item, @NonNull IconOverrideApplier applier) {
        dismissIconPickerPopup();
        List<IconPackInfo> packs = getIconPackRepository().discoverIconPacks();
        if (packs.isEmpty()) {
            showIconPickerMessagePopup(getContext().getString(R.string.icon_picker_change_icon),
                getContext().getString(R.string.icon_picker_no_packs));
            return;
        }

        CharSequence[] labels = new CharSequence[packs.size()];
        for (int i = 0; i < packs.size(); i++) {
            labels[i] = packs.get(i).label;
        }
        iconPickerDialog = new MaterialAlertDialogBuilder(getContext())
            .setTitle(R.string.icon_pack_page_title)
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
                    if (attached) showIconDrawablePicker(item, packInfo, applier);
                });
            });
            return;
        }
        IconPack pack = lookup.pack;
        if (pack == null || pack.drawableItems().isEmpty()) {
            showIconPickerMessagePopup(packInfo.label, getContext().getString(R.string.icon_picker_no_icons));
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
        searchLayout.setHint(R.string.icon_picker_search);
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

    /** The folder popup; one opened from Trmx's App deck ({@code deck}) drags its apps. */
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
        // The Dock's deck lays its folder out as Home does (DockFolderPopupGrid); a folder opened
        // elsewhere keeps its own grid, sized from the row's icons, which the deck does not have.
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
        int overlayBase = folder.tintOverrideEnabled ? (folder.tintColor & 0x00FFFFFF) : (inheritedTintColor & 0x00FFFFFF);
        // The panel's ink, as Home's folder popup takes it: legible on this glass in every look.
        int ink = com.termux.app.launcher.folder.FolderPanelInk.resolve(getContext(), menuTheme, overlayBase);

        RecyclerView grid = new RecyclerView(getContext());
        grid.setLayoutManager(new GridLayoutManager(getContext(), cols));
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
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
                    popupFolderId, ink);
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

        FolderRenameTitleView title = new FolderRenameTitleView(getContext());
        title.setTextColor(ink);
        title.bind(new FolderRenameModel(TextUtils.isEmpty(folder.title) ? getContext().getString(R.string.folder_unnamed) : folder.title),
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
            if (storedIndex < 0) return;
            stored.remove(storedIndex);
        } else {
            pinnedItems.remove(index);
        }
        persistPins();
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

    private void persistPins() {
        dismissAppContextPopup();
        dismissShortcutsPopup();
        if (configRepository != null) {
            configRepository.savePinnedItems(pinnedItems);
            pinnedItems = configRepository.loadPinnedItems();
        }
        if (configRepository != null) dropIconsIfChanged(configRepository.loadSnapshot());
        else invalidateRenderedIconCaches();
    }

    /**
     * Drops the rendered icons only when the config now chooses different ones: dropping them for
     * a pin or a folder made every icon in an open drawer blink to a blank tile and fade back in.
     */
    private void dropIconsIfChanged(@NonNull com.termux.app.launcher.data.LauncherConfigSnapshot snapshot) {
        String icons = snapshot.iconSignature();
        if (icons.equals(configIconSignature)) return;
        configIconSignature = icons;
        invalidateRenderedIconCaches();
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
     * The open folder popup's tile moved to {@code anchor} (Trmx's bar riding the keyboard): the
     * popup is placed over it again. Left alone while an app is dragged out of it.
     */
    public void moveFolderPopup(@NonNull View anchor) {
        PopupWindow popup = folderPopupWindow;
        if (popup == null || !sharedFolderPopup.isShowing() || sharedFolderPopup.isHiddenForDrag())
            return;
        detachedMenuSurface.moveToAnchor(popup, anchor);
    }

    /**
     * The open folder popup's tile left the bar: the popup closes. One an app is being dragged out
     * of holds the finger that carries it, so it stays, unseen, until the finger lifts.
     */
    public void closeFolderWithoutTile() {
        if (!sharedFolderPopup.isHiddenForDrag()) closeFolderPopup();
    }

    private void dismissFolderPopup() {
        cancelFolderRename();
        if (folderPopupWindow != null) {
            sharedFolderPopup.dismiss();
        }
    }

    /** Binds the App menu to a folder popup's app, and its lift out of the folder. */
    private void bindFolderMemberLongPress(@NonNull View pressTarget, @NonNull LauncherAppEntry entry,
                                           @NonNull PinnedFolderItem folder, @NonNull AppRef memberRef) {
        bindContextLongPressGesture(pressTarget, () -> {
            dismissShortcutsPopup();
            showAppContextPopup(new AppMenuContext(entry, pressTarget, folder.id, memberRef));
        }, null, null, () -> {
            // The Dock's popup drags the app within it and out onto the deck; the drawer's starts
            // the system drag the drawer takes.
            DockFolderPopupDrag drag = folderPopupDrag;
            if (drag != null) drag.begin(pressTarget, entry, folderPickupRawX, folderPickupRawY);
            else startFolderEntryDrag(pressTarget, entry, folder.id);
        });
    }

    /**
     * Binds the App menu onto an app drawer cell: press-down animation, slide-to-select,
     * drag-back-to-cancel and the lift out of the grid. {@code categoryAction} is no longer shown:
     * the App menu has no category row (decided 2026-10-23, #151), so the categories grid's callers
     * pass it for nothing.
     */
    public void bindDrawerAppContextLongPress(@NonNull View pressTarget,
                                              @NonNull LauncherAppEntry entry,
                                              @Nullable AppDrawerPickupDelegate pickupDelegate,
                                              @Nullable Runnable categoryAction) {
        bindContextLongPressGesture(pressTarget,
            () -> showDrawerAppContextPopup(pressTarget, entry, categoryAction),
            pickupDelegate, entry, null);
    }

    /**
     * Shows the App menu anchored to a drawer view, outside the long-press gesture.
     * {@code categoryAction} is ignored, as above.
     */
    public void showDrawerAppContextPopup(@NonNull View anchor, @NonNull LauncherAppEntry entry,
                                          @Nullable Runnable categoryAction) {
        dismissShortcutsPopup();
        AppMenuContext menu = new AppMenuContext(entry, anchor, null, null);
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
        showAppContextPopup(new AppMenuContext(entry, anchor, null, null, removeFromHome));
    }

    private void bindContextLongPressGesture(
        @NonNull View pressTarget,
        @NonNull Runnable showContextPopup,
        @Nullable AppDrawerPickupDelegate drawerPickup,
        @Nullable LauncherAppEntry drawerPickupEntry,
        @Nullable Runnable folderEntryPickup
    ) {
        pressTarget.setLongClickable(true);
        // The menu's LONG_PRESS goes through the app's haptics switch when it opens, not the
        // view's own long-click buzz, so the open is felt exactly once and a refused press not at all.
        pressTarget.setHapticFeedbackEnabled(false);
        pressTarget.setOnLongClickListener(v -> {
            LongPressPickupState state = activeLongPressPickupState;
            boolean touched = state != null && state.sourceView == pressTarget;
            // A long click with no finger behind it (TalkBack, Voice Access) has no gesture to claim.
            if (touched && drawerPickup != null && drawerPickupEntry != null
                && !drawerPickup.claimContext(pressTarget, drawerPickupEntry)) return true;
            showContextPopup.run();
            Haptics.tick(host, android.view.HapticFeedbackConstants.LONG_PRESS);
            // The finger now slides onto the menu or picks the icon up; no parent of the icon
            // (a rail's scrolling host, the drawer's list and its pull-to-close) may take that
            // slide for its own. Asked from the icon's own parent, so the whole chain hears it.
            ViewParent parent = pressTarget.getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
            if (!touched) {
                state = new LongPressPickupState(pressTarget, 0f, 0f);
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
                activeLongPressPickupState = new LongPressPickupState(pressTarget,
                    event.getRawX(), event.getRawY());
            } else if (action == MotionEvent.ACTION_MOVE) {
                LongPressPickupState state = activeLongPressPickupState;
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
                    boolean liftable = drawerPickup != null || folderEntryPickup != null;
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
                        } else {
                            // The folder popup owns this drag's source window: start the drag
                            // first, then hide (not dismiss) the popup so the window survives
                            // until the drag ends (see startFolderEntryDrag).
                            folderPickupRawX = rawX;
                            folderPickupRawY = rawY;
                            folderEntryPickup.run();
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
        int topPinnedIndex = findPinnedAppIndex(entry.appRef);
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
            : context.hideFromFrequent != null ? AppMenuPlan.Source.FREQUENT
            : folderSource ? AppMenuPlan.Source.FOLDER_MEMBER
            : context.removeFromHome != null ? AppMenuPlan.Source.HOME
            : topPinned ? AppMenuPlan.Source.PINNED : AppMenuPlan.Source.UNPINNED;
        inputs.pinnedToDock = topPinned || context.fromBar;
        inputs.onDock = (context.fromBar || context.hideFromFrequent != null)
            && editDockListener != null;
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
                drawerApps(), configRepository.loadSnapshot().drawerFolders(), entry.appRef);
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
                } else if (row == AppMenuPlan.Row.NOTIFICATIONS) {
                    // The notifications themselves, in the card. A slab with no action of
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
            Haptics.tick(host, android.view.HapticFeedbackConstants.LONG_PRESS);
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
            host, com.termux.app.launcher.widget.LiftDropPolicy.Item.SHORTCUT, drop,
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
            case HIDE_FROM_FREQUENT: {
                Runnable hide = context.hideFromFrequent;
                return appMenuItem(R.string.app_menu_hide_from_frequent, R.drawable.ic_rl_eye_off, () -> {
                    if (hide != null) hide.run();
                });
            }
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

    /** The menu of a folder held on the Dock's App deck ({@code deck}), which deletes with an Undo. */
    private void showFolderContextPopup(@NonNull PinnedFolderItem folder, @NonNull View anchor,
                                        @NonNull DockFolderDeck deck) {
        dismissAppContextPopup();
        dismissFolderPopup();

        LinearLayout shell = menuRows.newShell();
        pendingMenuRows.clear();
        menuHighlight.clear();
        shortcutsMainRowView = null;
        activeAppMenuContext = null;
        activeAppMenuShortcuts = null;

        TextView header = new TextView(getContext());
        String title = TextUtils.isEmpty(folder.title) ? getContext().getString(R.string.folder_unnamed) : folder.title;
        header.setText(title);
        header.setTextColor(resolveLauncherTextColor());
        header.setTextSize(12f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(8), dp(4), dp(8), dp(6));
        shell.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int tintBase = folder.tintOverrideEnabled ? (folder.tintColor & 0x00FFFFFF) : (inheritedTintColor & 0x00FFFFFF);
        menuHighlight.setTintBase(tintBase);

        TextView renameRow = menuRows.addActionRow(shell, getContext().getString(R.string.folder_rename), tintBase, () -> {
            dismissAppContextPopup();
            showFolderPopup(folder, anchor, true, deck);
        });
        pendingMenuRows.add(new MenuRow(renameRow, () -> {
            dismissAppContextPopup();
            showFolderPopup(folder, anchor, true, deck);
        }, false));

        TextView chooseAppsRow = menuRows.addActionRow(shell, getContext().getString(R.string.folder_choose_apps), tintBase, () -> {
            dismissAppContextPopup();
            int folderIndex = findPinnedFolderIndex(folder);
            if (folderIndex >= 0) {
                showFolderContentsEditor(folderIndex, folder);
            }
        });
        pendingMenuRows.add(new MenuRow(chooseAppsRow, () -> {
            dismissAppContextPopup();
            int folderIndex = findPinnedFolderIndex(folder);
            if (folderIndex >= 0) {
                showFolderContentsEditor(folderIndex, folder);
            }
        }, false));

        Runnable delete = () -> {
            dismissAppContextPopup();
            deck.delete(folder.id);
        };
        TextView deleteRow = menuRows.addActionRow(shell, getContext().getString(R.string.launcher_delete), tintBase, delete);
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
        if (context.sourceFolderId != null && context.folderEntryRef != null) {
            dismissFolderPopup();
            refreshPinnedItemsFromRepository();
            PinnedFolderItem folder = resolveLatestFolder(context.sourceFolderId);
            if (folder != null) {
                removeAppFromFolder(folder, context.folderEntryRef);
                persistPins();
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
            persistPins();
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
        persistPins();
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

    /**
     * Who shows an app pinned from the App menu arriving on the dock: it clears what covers the
     * dock (the drawer), then runs {@code commit}, which stores the pin. Null stores it at once.
     */
    public interface PinLanding {
        void land(@NonNull LauncherAppEntry entry, @NonNull Runnable commit);
    }

    @Nullable private PinLanding pinLanding;

    public void setPinLanding(@Nullable PinLanding landing) {
        pinLanding = landing;
    }

    private void pinEntryToTopLevel(@NonNull LauncherAppEntry entry) {
        if (findPinnedAppIndex(entry.appRef) >= 0) return;
        Runnable commit = () -> {
            if (findPinnedAppIndex(entry.appRef) >= 0) return;
            pinnedItems.add(new PinnedAppItem(resolveForSelectionRef(entry.appRef)));
            persistPins();
        };
        PinLanding landing = pinLanding;
        if (landing != null) landing.land(entry, commit);
        else commit.run();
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
        refreshAllApps(null);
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
     * The Material popup listing the given categories (the phone's, minus the synthetic views) plus "Automatic",
     * opened from the "Category" row of the drawer app-context popup. Replaces the old
     * {@code AlertDialog}-based picker with the same glass/blur shell every other launcher popup uses.
     */
    public void showCategoryPickerPopup(
        @NonNull LauncherAppEntry entry,
        @NonNull View anchor,
        @NonNull List<AppDrawerCategory> categories,
        @Nullable AppDrawerCategory current,
        @NonNull java.util.function.Consumer<AppDrawerCategory> onPick,
        @Nullable Runnable onNewCategory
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
                category.label(getResources()), category.equals(current), tintBase, () -> {
                    dismissCategoryPickerPopup();
                    onPick.accept(category);
                }), () -> {}));
        }
        if (onNewCategory != null) {
            rows.add(new MenuRow(menuRows.addActionRow(shell,
                getResources().getString(R.string.app_drawer_category_new), tintBase, () -> {
                    dismissCategoryPickerPopup();
                    onNewCategory.run();
                }), () -> {}));
        }

        int rowWidth = MenuRowWidths.normalize(rows);
        MenuRowWidths.constrainHeader(header, rowWidth);

        categoryPickerMenu.show(MenuSpec.of(shell, tintBase).rows(rows).build(), anchor);
    }

    /**
     * A category's own actions, held from its name in the drawer: one row per action, in the same
     * glass shell as the category picker, under the category's name.
     */
    public void showCategoryActionsPopup(@NonNull String title, @NonNull View anchor,
                                         @NonNull List<String> labels, @NonNull List<Runnable> actions) {
        dismissContextPopups();
        LinearLayout shell = menuRows.newShell();

        TextView header = new TextView(getContext());
        header.setText(title);
        header.setTextColor(resolveLauncherTextColor());
        header.setTextSize(12f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(6), dp(8), dp(7));
        shell.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int tintBase = inheritedTintColor & 0x00FFFFFF;
        List<MenuRow> rows = new ArrayList<>();
        for (int i = 0; i < labels.size() && i < actions.size(); i++) {
            Runnable action = actions.get(i);
            rows.add(new MenuRow(menuRows.addActionRow(shell, labels.get(i), tintBase, () -> {
                dismissCategoryPickerPopup();
                action.run();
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
        if (configRepository == null) return java.util.Collections.emptyList();
        List<LauncherAppEntry> second = com.termux.app.launcher.folder.DrawerFolderChoices.secondApps(
            drawerApps(), configRepository.loadSnapshot().drawerFolders(), entry.appRef);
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
        if (systemImeRequest != null) systemImeRequest.run();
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

    private static final class AppMenuContext {
        final LauncherAppEntry entry;
        final View anchor;
        @Nullable final String sourceFolderId;
        @Nullable final AppRef folderEntryRef;
        /** Set for an icon on Home: what its Remove from Home row runs. */
        @Nullable final Runnable removeFromHome;
        /** The icon was pressed in the drawer (grid, search result or category tile). */
        boolean fromDrawer;
        /** The icon was held on the Trmx bar: the card is the bar's (Remove from dock, Edit dock). */
        boolean fromBar;
        /** Set for an app of the Dock's Frequent apps item: what its Hide row runs. */
        @Nullable Runnable hideFromFrequent;

        AppMenuContext(
            @NonNull LauncherAppEntry entry,
            @NonNull View anchor,
            @Nullable String sourceFolderId,
            @Nullable AppRef folderEntryRef
        ) {
            this(entry, anchor, sourceFolderId, folderEntryRef, null);
        }

        AppMenuContext(
            @NonNull LauncherAppEntry entry,
            @NonNull View anchor,
            @Nullable String sourceFolderId,
            @Nullable AppRef folderEntryRef,
            @Nullable Runnable removeFromHome
        ) {
            this.entry = entry;
            this.anchor = anchor;
            this.sourceFolderId = sourceFolderId;
            this.folderEntryRef = folderEntryRef;
            this.removeFromHome = removeFromHome;
        }
    }

    private static final class LongPressPickupState {
        final View sourceView;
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

        LongPressPickupState(@NonNull View sourceView, float downRawX, float downRawY) {
            this.sourceView = sourceView;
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
        Set<String> shown = new HashSet<>();
        for (LauncherAppEntry app : source) {
            shown.add(app.appRef.stableId());
            if (selectedIds.contains(app.appRef.stableId())) {
                AppRef ref = resolveForSelectionRef(app.appRef);
                selectedApps.add(new PinnedAppItem(ref, existingOverrides.get(ref.stableId())));
            }
        }
        // What the list could not show was never unticked.
        for (PinnedAppItem app : folder.apps) {
            if (!shown.contains(app.appRef.stableId()) && staysPinnedUnlisted(app.appRef)) selectedApps.add(app);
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
        persistPins();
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
        persistPins();
    }

    /** Deletes a drawer-only folder entity; the repository publish recomposes dock and drawer. */
    private void dissolveDrawerFolder(@NonNull String folderId) {
        if (configRepository == null) return;
        configRepository.dissolveFolder(configRepository.loadSnapshot().revision, folderId);
    }

    private static void syncFolderChecks(@NonNull ListView listView, @NonNull List<LauncherAppEntry> apps, @NonNull Set<String> selectedIds) {
        for (int i = 0; i < apps.size(); i++) {
            listView.setItemChecked(i, selectedIds.contains(apps.get(i).appRef.stableId()));
        }
    }

    /**
     * Window-level drag out of the folder popup: the drag carries the member's folder id and ref.
     * The popup is hidden — not dismissed — so the system drag keeps its source window; the drawer
     * finishes the dismissal when the drag ends ({@link #endFolderEntryDrag}).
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
        activeFolderEntryDragState = dragState;
        boolean started;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            started = view.startDragAndDrop(clip, shadow, dragState, crossWindowDragFlags());
        } else {
            started = view.startDrag(clip, shadow, dragState, 0);
        }
        if (!started) {
            activeFolderEntryDragState = null;
            return false;
        }
        sharedFolderPopup.hideForDrag();
        return true;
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

    // ---- A shortcut carried to Home ------------------------------------------------------------

    /**
     * What a shortcut held in the App menu asks of the launcher around it: Home, to put it down on.
     * Without one, the shortcut has no hold.
     */
    public interface LiftHost {
        /** Home, to put the shortcut down on; null where there is none. */
        @Nullable com.termux.app.launcher.widget.HomeAppDrop.Target homeAppDropTarget();
        boolean reducedMotion();
    }

    @Nullable private LiftHost liftHost;

    public void setLiftHost(@Nullable LiftHost host) {
        liftHost = host;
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
        resolvedRefCache.clear();
        if (hiddenAppsChangedListener != null) hiddenAppsChangedListener.run();
    }

    public void setHiddenAppsChangedListener(@Nullable Runnable listener) {
        this.hiddenAppsChangedListener = listener;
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
                persistPins();
            }
            return index;
        }
        List<PinnedItem> stored = configRepository.loadPinnedItems();
        int index = indexOfSamePin(stored, pin);
        pinnedItems = stored;
        if (index < 0) return -1;
        stored.remove(index);
        persistPins();
        return index;
    }

    /** The Undo of {@link #unpinWithUndo}: the pin goes back where it was, unless it is back already. */
    private void restorePin(@NonNull PinnedItem pin, int index) {
        List<PinnedItem> stored = configRepository != null
            ? configRepository.loadPinnedItems() : pinnedItems;
        if (stored == null || indexOfSamePin(stored, pin) >= 0) return;
        stored.add(DockDropPolicy.restoreIndex(index, stored.size()), pin);
        pinnedItems = stored;
        persistPins();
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
            PinnedFolderItem copy = folder.emptyCopy(folder.id);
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
        sharedFolderPopup.dismissImmediate();
        refreshPinnedItemsFromRepository();
        return true;
    }

    /** The member's drag is over, dropped or not: the popup it was hidden from closes for real. */
    public void endFolderEntryDrag() {
        activeFolderEntryDragState = null;
        sharedFolderPopup.dismissImmediate();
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

    private static String stringValue(CharSequence value) {
        return value == null ? "" : value.toString();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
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
     * What the app drawer's card shows under its text, the ink that reads on it, and the ink that
     * reads on a category's tile, whose fill stands on the card; measured by the activity as {@link
     * #setGlassInk} is, all transparent while nothing can be read there.
     *
     * @return whether one moved, so an open drawer's text is to be coloured again
     */
    public boolean setDrawerCardInk(int face, int ink, int tileInk) {
        if (drawerCardFace == face && drawerCardInk == ink && drawerTileInk == tileInk) return false;
        drawerCardFace = face;
        // The bound cells wear the old ink: their lists bind again when next handed over.
        if (drawerCardInk != ink || drawerTileInk != tileInk) cellLookRevision++;
        drawerCardInk = ink;
        drawerTileInk = tileInk;
        return true;
    }

    /** The opaque face of the drawer's card; transparent until measured. */
    public int drawerCardFace() {
        return drawerCardFace;
    }

    /** The colour of text on the drawer's card: the measured ink, else the launcher's own. */
    public int drawerTextColor() {
        return android.graphics.Color.alpha(drawerCardInk) == 0 ? getLauncherTextColor() : drawerCardInk;
    }

    /** The colour of a category's name on its tile: the measured ink, else the launcher's own. */
    public int drawerTileTextColor() {
        return android.graphics.Color.alpha(drawerTileInk) == 0 ? getLauncherTextColor() : drawerTileInk;
    }

    private int drawerCardFace = android.graphics.Color.TRANSPARENT;
    private int drawerCardInk = android.graphics.Color.TRANSPARENT;
    private int drawerTileInk = android.graphics.Color.TRANSPARENT;

    private View createPopupEntryButton(@NonNull LauncherAppEntry entry, int sizePx,
                                        @NonNull String sourceFolderId, @androidx.annotation.ColorInt int ink) {
        ImageButton button = new ImageButton(getContext());
        bindRenderedIcon(button, entry, sizePx, ink);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setAdjustViewBounds(true);
        button.setPadding(0, 0, 0, 0);
        button.setBackgroundColor(0x00000000);
        button.setMinimumWidth(sizePx);
        button.setMinimumHeight(sizePx);
        button.setLayoutParams(new ViewGroup.LayoutParams(sizePx, sizePx));
        button.setOnClickListener(v -> launchEntryFromTouch(v, entry));
        PinnedFolderItem sourceFolder = resolveLatestFolder(sourceFolderId);
        if (sourceFolder != null) bindFolderMemberLongPress(button, entry, sourceFolder,
            resolveForSelectionRef(entry.appRef));
        button.setContentDescription(entry.label);
        return button;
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

    private static final class LaunchAnimationContext {
        @Nullable final Rect sourceBounds;
        @Nullable final Bundle options;

        LaunchAnimationContext(@Nullable Rect sourceBounds, @Nullable Bundle options) {
            this.sourceBounds = sourceBounds;
            this.options = options;
        }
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

    private static float lerp(float start, float end, float t) {
        return start + ((end - start) * t);
    }

    /** The catalogue's matches for a letter, in the order the A–Z preview shows them. */
    @NonNull
    public List<LauncherAppEntry> rankedAzCandidates(char letter) {
        if (appDataProvider == null) {
            return new ArrayList<>();
        }
        return getUsageStatsStore().rankForAz(appDataProvider.getAppsForLetter(letter));
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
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

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int iconSizePx() {
        return iconSizePx;
    }

    /** The size an icon outside the drawer is drawn at: a folder popup's, a carried shortcut's. */
    public void setIconSizePx(int px) {
        int size = Math.max(0, px);
        if (size == iconSizePx) return;
        iconSizePx = size;
        invalidateRenderedIconCaches();
    }

    private int iconSizePx;

    public void releaseResources() {
        // A catalogue refresh still in flight finishes on the main thread after the activity is
        // gone; it must not call back into it.
        appCatalogChangedListener = null;
        dismissShortcutsPopup();
        dismissAppContextPopup();
        dismissFolderPopup();
        detach();
    }

}
