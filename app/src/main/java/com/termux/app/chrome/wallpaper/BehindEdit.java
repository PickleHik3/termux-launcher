package com.termux.app.chrome.wallpaper;

import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.launcher.widget.BehindAppWidgets;
import com.termux.app.launcher.widget.WidgetCellRect;
import com.termux.app.launcher.widget.WidgetGridMetrics;
import com.termux.app.launcher.widget.WidgetProviderItem;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetConfigSheet;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetFactory;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetHost;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetView;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.AddItem;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ResizeBracket;
import com.termux.app.wall.BehindBox;
import com.termux.shared.logger.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The widget behind the subject in edit mode (ADR 0064): {@link ThingIds#BEHIND}, its ring and
 * resize corner on the live screen, a hand that moves, pulls or pinches it, its card's actions
 * (its settings, Replace, Remove), and what the Add sheet hands it when aimed at it. Depth effects
 * owns the draft and passes these on; every change here is a change of that draft. Main thread.
 */
final class BehindEdit {
    private static final String LOG_TAG = "BehindEdit";

    /** What Depth effects lends: its draft and the launcher. */
    interface Owner {
        @Nullable DepthDraft.Values values();

        /** Whether {@code values} draws its layers on the live screen now. */
        boolean live(@Nullable DepthDraft.Values values);

        /** One step. */
        void change(@NonNull DepthDraft.Values next);

        /** A drag's frame: shown, not yet a step. */
        void preview(@NonNull DepthDraft.Values next);

        /** The drag lifted: one step for what it did. */
        void settle();

        /** The drag was canceled: put back. */
        void cancelDrag();

        @NonNull DepthEffects.Host host();
    }

    /** The selected widget's ring's corner radius, dp. */
    static final float RING_RADIUS_DP = 12f;
    /** The selected widget's resize corner, its bracket. */
    static final String CORNER_HANDLE = "corner";

    static final int HAND_NONE = 0;
    static final int HAND_MOVE = 1;
    static final int HAND_CORNER = 2;
    static final int HAND_SCALE = 3;

    /** A new widget's width when nothing better is known, as a share of the home view's. */
    static final float NEW_WIDTH = 0.8f;
    /** The narrowest and widest a new widget starts, as shares of the home view's width. */
    static final float NEW_WIDTH_MIN = 0.4f;
    static final float NEW_WIDTH_MAX = 0.92f;

    @NonNull private final Context mApp;
    @NonNull private final Owner mOwner;
    @NonNull final DepthCards.Behind card;

    private boolean mSelected;
    private int mHand = HAND_NONE;
    /** Where the box and its home view stood on screen as the hand began, and the widget then. */
    @NonNull private final RectF mHandBox = new RectF();
    @NonNull private final RectF mHandHome = new RectF();
    @Nullable private BehindWidget mHandWidget;
    /** The highest the box's top may go on screen while a hand moves it: under the bars. */
    private float mHandFloor;
    private float mDownX, mDownY;
    @NonNull private final float[] mPlace = new float[BehindBox.PLACE_SIZE];
    @NonNull private final float[] mPulled = new float[2];
    @NonNull private final RectF mRingOnScreen = new RectF();
    @NonNull private final float[] mVertex = new float[2];
    @NonNull private final Rect mBox = new Rect();

    /** The Add sheet is open for this: a widget picked goes behind the subject. */
    private boolean mAimed;
    /** An app widget is being bound for this, outside the launcher. */
    private boolean mAdding;
    /** Bumped when edit mode closes: an add that ends later lands nowhere. */
    private int mVisit;

    BehindEdit(@NonNull Context app, @NonNull Owner owner) {
        mApp = app;
        mOwner = owner;
        card = new DepthCards.Behind(this);
    }

    // ---- What stands -----------------------------------------------------------------------

    /** What the draft stands behind the subject, while it is drawn; null for nothing. */
    @Nullable
    BehindWidget widget() {
        DepthDraft.Values now = mOwner.values();
        return now == null || !mOwner.live(now) ? null : now.look.behind;
    }

    /** The widget as a thing, under Depth effects; null while nothing stands. */
    @Nullable
    Thing thing() {
        BehindWidget widget = widget();
        if (widget == null) return null;
        // Under Depth effects: the bar's path reads Wallpaper › Depth effects › the widget, as Back goes.
        return new Thing(ThingIds.BEHIND, ThingIds.BEHIND, ThingIds.DEPTH, label(widget), () -> {
            WallpaperBackdropView backdrop = mOwner.host().backdrop();
            Rect box = new Rect();
            if (backdrop == null || !backdrop.behindBoxOnScreen(box)) return null;
            return new Thing.Box(box.left, box.top, box.right, box.bottom);
        });
    }

    /** The name a widget goes by: the launcher's own kind's, or what its app calls it. */
    @NonNull
    String label(@Nullable BehindWidget widget) {
        if (widget == null) return mApp.getString(R.string.depth_effects_behind_none);
        if (widget.isBuiltin()) {
            BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(widget.builtinKind);
            return kind == null ? widget.builtinKind : mApp.getString(kind.label);
        }
        BehindApps apps = mOwner.host().behindApps();
        AppWidgetProviderInfo info = apps == null ? null : apps.infoOf(widget.appWidgetId);
        if (info == null) return mApp.getString(R.string.depth_effects_behind_widget);
        CharSequence label = info.loadLabel(mApp.getPackageManager());
        return label == null ? mApp.getString(R.string.depth_effects_behind_widget) : label.toString();
    }

    /** Whether ({@code x}, {@code y}) is on the widget as it is drawn. */
    boolean contains(float x, float y) {
        WallpaperBackdropView backdrop = mOwner.host().backdrop();
        return widget() != null && backdrop != null && backdrop.behindBoxOnScreen(mBox)
            && mBox.contains(Math.round(x), Math.round(y));
    }

    // ---- Selection and hands -----------------------------------------------------------------

    void selectionChanged(boolean selected) {
        if (selected == mSelected) return;
        mSelected = selected;
        WallpaperBackdropView backdrop = mOwner.host().backdrop();
        if (backdrop == null) return;
        // Ringed with its resize bracket at the corner, as the Dock's selected item is.
        float radius = backdrop.getResources().getDisplayMetrics().density * RING_RADIUS_DP;
        backdrop.setBehindRing(selected ? EditSurfaceLook.ring(backdrop.getContext(), true, radius) : null,
            radius, selected ? EditSurfaceLook.accent(backdrop.getContext()) : 0);
    }

    /** Whether ({@code x}, {@code y}) is on the selected widget's resize bracket, as it is drawn. */
    boolean cornerAt(float x, float y) {
        WallpaperBackdropView backdrop = mOwner.host().backdrop();
        if (!mSelected || backdrop == null || widget() == null
            || !backdrop.behindBracketOnScreen(mRingOnScreen, mVertex)) {
            return false;
        }
        float scale = mOwner.host().miniatureScale();
        float hit = ResizeBracket.HIT_DP * backdrop.getResources().getDisplayMetrics().density
            / (scale > 0f ? scale : 1f);
        return ResizeBracket.hits(mRingOnScreen, mVertex[0], mVertex[1], hit, backdrop.behindBracketRtl(), x, y);
    }

    /** A hand on the widget begins ({@code hand}) at ({@code x}, {@code y}); false with nothing to hold. */
    boolean begin(int hand, float x, float y) {
        DepthDraft.Values now = mOwner.values();
        WallpaperBackdropView backdrop = mOwner.host().backdrop();
        BehindWidget widget = widget();
        if (now == null || widget == null || backdrop == null || !backdrop.behindHomeOnScreen(mHandHome)) {
            return false;
        }
        // The box from the draft, as the policy places it, so a hand that takes over from another
        // starts where the widget is drawn.
        float[] box = new float[BehindBox.BOX_SIZE];
        BehindBox.boxInto(mHandHome.left, mHandHome.top, mHandHome.right, mHandHome.bottom, widget.across,
            widget.height, widget.width, widget.shape, box);
        mHandBox.set(box[BehindBox.LEFT], box[BehindBox.TOP], box[BehindBox.RIGHT], box[BehindBox.BOTTOM]);
        if (mHandBox.width() <= 0f) return false;
        // The widget stops under the bars at the top of the screen, where it can still be held.
        mHandFloor = mOwner.host().topBarsBottomOnScreen();
        mHandWidget = widget;
        mHand = hand;
        mDownX = x;
        mDownY = y;
        return true;
    }

    /** The finger is at ({@code x}, {@code y}): a move or a corner pull follows it. */
    void moveTo(float x, float y) {
        float dx = x - mDownX;
        float dy = y - mDownY;
        if (mHand == HAND_MOVE) {
            place(mHandBox.left + dx, mHandBox.top + dy, mHandBox.width(), mHandBox.height(), true);
        } else if (mHand == HAND_CORNER) {
            WallpaperBackdropView backdrop = mOwner.host().backdrop();
            boolean rtl = backdrop != null && backdrop.behindBracketRtl();
            BehindBox.pulledInto(mHandBox.width(), mHandBox.height(), dx, dy, rtl, mPulled);
            float width = mPulled[0];
            place(rtl ? mHandBox.right - width : mHandBox.left, mHandBox.top, width, mPulled[1], false);
        }
    }

    /** A pinch by {@code factor}: the widget grows or shrinks about its middle, its shape kept. */
    void scale(float factor) {
        if (mHand != HAND_SCALE || Float.isNaN(factor) || factor <= 0f) return;
        float width = mHandBox.width() * factor;
        float height = mHandBox.height() * factor;
        place(mHandBox.centerX() - width / 2f, mHandBox.centerY() - height / 2f, width, height, false);
    }

    /** The hand let go: one step for what it did, or put back when {@code canceled}. */
    void end(boolean canceled) {
        if (mHand == HAND_NONE) return;
        mHand = HAND_NONE;
        mHandWidget = null;
        if (canceled) mOwner.cancelDrag();
        else mOwner.settle();
    }

    /** A move under way is handed over to a pinch: what it did stays in the draft. */
    void handOver() {
        if (mHand == HAND_MOVE) {
            mHand = HAND_NONE;
            mHandWidget = null;
        }
    }

    int hand() {
        return mHand;
    }

    private void place(float left, float top, float width, float height, boolean snap) {
        BehindWidget start = mHandWidget;
        DepthDraft.Values now = mOwner.values();
        if (start == null || now == null || now.look.behind == null) return;
        BehindBox.placeInto(mHandHome.left, mHandHome.top, mHandHome.right, mHandHome.bottom, left, top, width,
            height, mHandFloor, snap, mPlace);
        mOwner.preview(now.withBehind(now.look.behind.withBox(mPlace[BehindBox.ACROSS], mPlace[BehindBox.HEIGHT],
            mPlace[BehindBox.WIDTH], mPlace[BehindBox.SHAPE])));
    }

    // ---- The card's actions ------------------------------------------------------------------

    /** Edit mode's rows, which the card is built from. */
    @NonNull
    CardRows rows() {
        return mOwner.host().rows();
    }

    /** The card's ‹: up to the Depth card. */
    void up() {
        mOwner.host().select(ThingIds.DEPTH);
    }

    /** The Depth card's "Behind the subject": the widget's card, or the Add sheet aimed here with none. */
    void open() {
        if (widget() != null) {
            mOwner.host().select(ThingIds.BEHIND);
            return;
        }
        mAimed = true;
        mOwner.host().openAddAimedAt(ThingIds.DEPTH);
    }

    /** Whether the widget has settings to open: the launcher's own always, an app's when it offers them again. */
    boolean hasSettings() {
        BehindWidget widget = widget();
        if (widget == null) return false;
        if (widget.isBuiltin()) return BuiltinWidgetKind.fromId(widget.builtinKind) != null;
        BehindApps apps = mOwner.host().behindApps();
        return apps != null && apps.canReconfigure(widget.appWidgetId);
    }

    /** "Widget settings": the launcher's own sheet (each change one step), or the app's own screen. */
    void openSettings(@NonNull Context context) {
        BehindWidget widget = widget();
        if (widget == null) return;
        if (!widget.isBuiltin()) {
            BehindApps apps = mOwner.host().behindApps();
            if (apps != null) apps.reconfigure(widget.appWidgetId);
            return;
        }
        BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(widget.builtinKind);
        BuiltinWidgetHost builtins = mOwner.host().builtins();
        if (kind == null || builtins == null) return;
        // Behind the subject a widget always stands Bare: a setting that starts elsewhere on Bare says so.
        Bundle current = bundleOf(widget.settings);
        current.putString(BuiltinWidgetGlass.CONFIG_KEY, BuiltinWidgetGlass.BARE);
        BuiltinWidgetView sample = BuiltinWidgetFactory.create(context, kind, builtins.services(), builtins.style());
        sample.bind(current);
        List<BuiltinWidgetView.ConfigField> fields = sample.configFields();
        CharSequence title = context.getString(R.string.builtin_widget_settings_title, context.getString(kind.label));
        builtins.services().host().onSystemImeRequested();
        // No Glass card either, and the widget's own choice stays as it was stored.
        BuiltinWidgetConfigSheet.show(context, title, fields, current, config -> {
            DepthDraft.Values now = mOwner.values();
            if (now == null || now.look.behind == null || !now.look.behind.sameWidget(widget)) return false;
            Map<String, String> settings = mapOf(config);
            String glass = widget.settings.get(BuiltinWidgetGlass.CONFIG_KEY);
            if (glass == null) settings.remove(BuiltinWidgetGlass.CONFIG_KEY);
            else settings.put(BuiltinWidgetGlass.CONFIG_KEY, glass);
            mOwner.change(now.withBehind(now.look.behind.withSettings(settings)));
            return true;
        }, () -> builtins.services().host().onSystemImeReleased(), kind, false);
    }

    /** "Replace": the Add sheet in place of the widget. */
    void replace() {
        if (widget() == null) return;
        mAimed = true;
        mOwner.host().openAddReplacing(ThingIds.BEHIND);
    }

    /** "Remove": nothing stands behind the subject. */
    void remove() {
        DepthDraft.Values now = mOwner.values();
        if (now == null || now.look.behind == null) return;
        mOwner.change(now.withBehind(null));
        mOwner.host().select(ThingIds.DEPTH);
    }

    // ---- What the Add sheet hands here -------------------------------------------------------

    /** Whether the Add sheet's {@code item} goes behind the subject: any widget, while the sheet is aimed here. */
    boolean canPlace(@NonNull AddItem item, @Nullable String replacing) {
        if (!mAimed || mAdding) return false;
        if (replacing != null && !ThingIds.BEHIND.equals(replacing)) return false;
        if (!AddItem.KIND_WIDGET.equals(item.kind) || !(item.payload instanceof WidgetProviderItem)) return false;
        WidgetProviderItem widget = (WidgetProviderItem) item.payload;
        return widget.isBuiltin() ? BuiltinWidgetKind.fromId(widget.builtinKind) != null : widget.info != null;
    }

    /**
     * Stands {@code item} behind the subject, in the place of what stood there: the launcher's own
     * at once (its id returned, one step); an app's once it is bound and set up (null returned, the
     * pick handed on to the system's screens).
     */
    @Nullable
    String place(@NonNull AddItem item, @Nullable String replacing) {
        if (!canPlace(item, replacing)) return null;
        WidgetProviderItem picked = (WidgetProviderItem) item.payload;
        DepthDraft.Values now = mOwner.values();
        if (now == null || picked == null) return null;
        float[] box = newBox(picked);
        BehindWidget was = now.look.behind;
        float across = was == null ? BehindWidget.DEFAULT_ACROSS : was.across;
        float height = was == null ? BehindWidget.DEFAULT_HEIGHT : was.height;
        if (picked.isBuiltin()) {
            BuiltinWidgetHost builtins = mOwner.host().builtins();
            Bundle initial = builtins == null ? null : builtins.initialConfig(picked.builtinKind);
            mOwner.change(now.withBehind(BehindWidget.builtin(picked.builtinKind,
                initial == null ? new LinkedHashMap<>() : mapOf(initial), across, height, box[0], box[1])));
            return ThingIds.BEHIND;
        }
        BehindApps apps = mOwner.host().behindApps();
        if (picked.info == null || apps == null) return null;
        final int visit = mVisit;
        // Under way before it starts: the system may report back before begin returns.
        mAdding = true;
        mBeginning = true;
        mLandedAtOnce = false;
        boolean started = apps.begin(picked.info, new BehindAppWidgets.Added() {
            @Override public void added(int appWidgetId, @NonNull android.content.ComponentName provider,
                                        long profileSerial, @NonNull AppWidgetProviderInfo info) {
                mAdding = false;
                DepthDraft.Values current = mOwner.values();
                if (visit != mVisit || current == null || !mOwner.live(current)) {
                    Logger.logInfo(LOG_TAG, "Widget " + appWidgetId + " came back after edit mode closed");
                    return;
                }
                mOwner.change(current.withBehind(BehindWidget.app(appWidgetId, provider.flattenToString(),
                    profileSerial, across, height, box[0], box[1])));
                // Bound at once (consent given before, no setup): the pick returns it like the
                // launcher's own, and the sheet selects it as it closes.
                if (mBeginning) mLandedAtOnce = true;
                else mOwner.host().select(ThingIds.BEHIND);
            }

            @Override public void notAdded() {
                mAdding = false;
                Logger.logInfo(LOG_TAG, "The widget was not added behind the subject");
            }
        });
        mBeginning = false;
        if (!started) mAdding = false;
        return mLandedAtOnce ? ThingIds.BEHIND : null;
    }

    /** True while {@link #place} waits in the system's bind call; an answer then is at once. */
    private boolean mBeginning;
    /** The app widget {@link #place} began was bound and stood before the bind call returned. */
    private boolean mLandedAtOnce;

    /** True right after {@link #place} started an app widget's bind: the sheet steps aside. */
    boolean handedOn() {
        return mAdding;
    }

    /** The Add sheet closed: it is no longer aimed here (an add under way still lands). */
    void sheetClosed() {
        mAimed = false;
    }

    /** Edit mode closed: nothing is held, aimed or awaited, and the ring goes. */
    void close() {
        mVisit++;
        mAimed = false;
        mAdding = false;
        mHand = HAND_NONE;
        mHandWidget = null;
        selectionChanged(false);
    }

    /**
     * A new widget's width and shape ({@code out}: width share, then height over width): its size
     * on Home's grid, as a share of the screen's width, between {@link #NEW_WIDTH_MIN} and
     * {@link #NEW_WIDTH_MAX}.
     */
    @NonNull
    private float[] newBox(@NonNull WidgetProviderItem item) {
        WidgetGridMetrics metrics = mOwner.host().gridMetrics();
        int screen = mApp.getResources().getDisplayMetrics().widthPixels;
        if (metrics == null || screen <= 0) return new float[] {NEW_WIDTH, 0.5f};
        Rect cells = metrics.boundsFor(new WidgetCellRect(0, 0, Math.max(1, item.columnSpan),
            Math.max(1, item.rowSpan)));
        return newBox(cells.width(), cells.height(), screen);
    }

    /** {@link #newBox(WidgetProviderItem)} for a widget {@code widthPx} by {@code heightPx} on a screen {@code screenPx} wide. */
    @VisibleForTesting
    @NonNull
    static float[] newBox(int widthPx, int heightPx, int screenPx) {
        if (widthPx <= 0 || heightPx <= 0 || screenPx <= 0) return new float[] {NEW_WIDTH, 0.5f};
        float width = Math.max(NEW_WIDTH_MIN, Math.min(NEW_WIDTH_MAX, (float) widthPx / screenPx));
        return new float[] {width, (float) heightPx / widthPx};
    }

    @NonNull
    private static Bundle bundleOf(@NonNull Map<String, String> settings) {
        Bundle bundle = new Bundle();
        for (Map.Entry<String, String> entry : settings.entrySet()) bundle.putString(entry.getKey(), entry.getValue());
        return bundle;
    }

    @NonNull
    private static Map<String, String> mapOf(@NonNull Bundle bundle) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : bundle.keySet()) {
            Object value = bundle.get(key);
            if (value != null) out.put(key, String.valueOf(value));
        }
        return out;
    }
}
