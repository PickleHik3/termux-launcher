package com.termux.app.surfaces;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.AzScrubRowView;
import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.popup.AnchoredMenu;
import com.termux.app.launcher.popup.AnchoredMenuTheme;
import com.termux.app.launcher.popup.AppMenuCard;
import com.termux.app.launcher.popup.MenuRowFactory;
import com.termux.app.material.M3;
import com.termux.app.place.PlaceLayout;
import com.termux.app.terminal.inappkeyboard.FloatingKeyboardFrame;
import com.termux.app.surfaces.SurfaceLongPressRoute.Answer;
import com.termux.app.surfaces.SurfaceLongPressRoute.Box;
import com.termux.app.surfaces.SurfaceLongPressRoute.Target;
import com.termux.app.surfaces.SurfaceLongPressRoute.Zone;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The long-press popup on the keyboard and on Home's side letters (editor-redesign §3): watches
 * every touch the window gets, and a hold that stays still for the long-press timeout on one of
 * them, where no child keeps a long-press of its own
 * ({@link SurfaceLongPressRoute}), opens a small card in the App menu's style beside it, with
 * the target outlined. Edit opens the target's card through its door, Hide puts the target away
 * as its card does, and the keyboard's card adds Docked and Floating.
 *
 * <pre>
 *   // TermuxActivity.dispatchTouchEvent, before anything else sees the event:
 *   if (mSurfaceLongPress.onWindowTouch(ev)) return true;
 * </pre>
 *
 * <p>Once the card opens the finger's stream is the popup's: the views get a cancel, so the bar
 * under the finger lets go of its press and no tap lands on release, and every later event of
 * the stream is swallowed. A move past the touch slop before the timeout is a swipe, a scrub or
 * a drag, and the hold is forgotten.</p>
 */
public final class SurfaceLongPress {

    /** The activity's half: its views, its doors, its place. */
    public interface Host {
        @NonNull Context context();

        /** The layer the targets stand in: the card is shown from it, the outline drawn over it. */
        @NonNull View root();

        @Nullable View findView(@IdRes int id);

        /**
         * Whether a press at this screen point is someone else's before any target is asked: the
         * editor is open, the drawer covers the dock, the finger is on the A–Z pull tab.
         */
        boolean pressBlocked(float rawX, float rawY);

        /** The window's views are sent {@code cancel}, as if the stream had been taken from them. */
        void cancelViewStream(@NonNull MotionEvent cancel);

        /** Opens the editor through {@code door} (which logs its line). */
        void openCard(@NonNull EditorDoor door);

        /** Home's letters go off its Dock, as its card's own choice takes them. */
        void hideLetters();

        /** The in-app keyboard as the popup meets it; null where there is none. */
        @Nullable Keyboard keyboard();
    }

    /**
     * The in-app keyboard, as the popup's Hide, its Docked and Floating segment and the route
     * meet it: one place for what the keyboard on screen wears and where its handles stand.
     */
    public interface Keyboard {
        /** Turns the keyboard off on the page on screen, and it goes down. */
        void hide();

        /** The type of the layout the keyboard on screen wears, which the segment shows. */
        @NonNull PlaceLayout.KeyboardForm form();

        /** Writes {@code form} into the layout the keyboard on screen wears; the chrome follows. */
        void setForm(@NonNull PlaceLayout.KeyboardForm form);

        /**
         * Adds to {@code out} the screen boxes of the keyboard's grab handles shown now (the
         * docked grip's touch area, {@link SurfaceLongPressRoute#gripBox}; the Floating card's
         * handle band): a press there is the handle's, and its long press opens the handle's popup.
         */
        void handleBoxes(@NonNull List<Box> out);
    }

    private static final float OUTLINE_STROKE_DP = 2f;
    private static final float OUTLINE_RADIUS_DP = 12f;

    @NonNull private final Host mHost;
    @NonNull private final Handler mHandler = new Handler(Looper.getMainLooper());
    @NonNull private final Runnable mFire = this::fire;
    @NonNull private final int[] mLocation = new int[2];

    @Nullable private Zone mArmed;
    private float mDownX;
    private float mDownY;
    private long mDownTime;
    /** From the card's opening to the finger's lift: the stream is the popup's. */
    private boolean mOwnsStream;

    @Nullable private AnchoredMenu mMenu;
    /** What the card on screen is about; null with none. */
    @Nullable private Target mShown;
    @Nullable private GradientDrawable mOutline;

    public SurfaceLongPress(@NonNull Host host) {
        mHost = host;
    }

    // ------------------------------------------------------------------------ the touch

    /**
     * Sees one window touch event before any view does.
     *
     * @return whether the popup owns this event and the views are to see nothing of it
     */
    public boolean onWindowTouch(@NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                disarm();
                mOwnsStream = false;
                arm(ev);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (mOwnsStream) return true;
                if (mArmed != null && !SurfaceLongPressRoute.stillHolding(ev.getRawX() - mDownX,
                        ev.getRawY() - mDownY, slopPx()))
                    disarm();
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                disarm();
                return mOwnsStream;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                disarm();
                boolean owned = mOwnsStream;
                mOwnsStream = false;
                return owned;
            }
            default:
                return mOwnsStream;
        }
    }

    /** Puts the card away, as Back or a page change would. */
    public void dismiss() {
        disarm();
        if (mMenu != null) mMenu.dismiss();
    }

    /** The keyboard went down: its own card goes with it. */
    public void onKeyboardPutDown() {
        if (mShown == Target.KEYBOARD) dismiss();
    }

    /** The App menu's Edit dock: the Dock card. */
    public void editDock() {
        mHost.openCard(EditorDoor.APP_MENU_EDIT_DOCK);
    }

    private void arm(@NonNull MotionEvent ev) {
        float x = ev.getRawX();
        float y = ev.getRawY();
        if (mHost.pressBlocked(x, y)) return;
        List<Zone> zones = zones();
        if (zones.isEmpty()) return;
        List<Box> owners = new ArrayList<>(2);
        // A press on the keyboard's handle is the handle's: its own long press opens its popup.
        List<Box> handles = new ArrayList<>(2);
        Keyboard keyboard = mHost.keyboard();
        if (keyboard != null) keyboard.handleBoxes(handles);
        // Only the zone under the finger is walked for children that keep a long-press.
        Answer probe = SurfaceLongPressRoute.route(x, y, zones, Collections.emptyList(), handles);
        if (probe.zone == null) return;
        collectOwners(viewOf(probe.zone), x, y, owners);
        Answer answer = SurfaceLongPressRoute.route(x, y, zones, owners, handles);
        if (!answer.opensPopup()) return;
        mArmed = answer.zone;
        mDownX = x;
        mDownY = y;
        mDownTime = ev.getDownTime();
        mHandler.postDelayed(mFire, ViewConfiguration.getLongPressTimeout());
    }

    private void disarm() {
        mArmed = null;
        mHandler.removeCallbacks(mFire);
    }

    private void fire() {
        Zone zone = mArmed;
        mArmed = null;
        if (zone == null) return;
        mOwnsStream = true;
        View root = mHost.root();
        Haptics.tick(root, HapticFeedbackConstants.LONG_PRESS);
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(mDownTime, now, MotionEvent.ACTION_CANCEL,
            mDownX, mDownY, 0);
        try {
            mHost.cancelViewStream(cancel);
        } finally {
            cancel.recycle();
        }
        show(zone, mDownX, mDownY);
    }

    private int slopPx() {
        return ViewConfiguration.get(mHost.context()).getScaledTouchSlop();
    }

    // ------------------------------------------------------------------------ the targets

    /** The view each zone of the last {@link #zones()} was read off, for the owners' walk. */
    private final java.util.Map<Zone, View> mZoneViews = new java.util.IdentityHashMap<>();

    /** Every target on screen now, in the route's priority order. */
    @NonNull
    private List<Zone> zones() {
        mZoneViews.clear();
        List<Zone> zones = new ArrayList<>(8);
        addZone(zones, Target.KEYBOARD, R.id.inapp_keyboard_container);
        addZone(zones, Target.LETTERS, R.id.place_az_bar_host);
        return zones;
    }

    private void addZone(@NonNull List<Zone> out, @NonNull Target target, @IdRes int id) {
        View view = mHost.findView(id);
        // A Floating keyboard's frame is its card: the handle row above the keys included.
        if (target == Target.KEYBOARD && view != null
            && view.getParent() instanceof FloatingKeyboardFrame)
            view = (View) view.getParent();
        Box box = boxOf(view);
        if (box == null || box.isEmpty()) return;
        Zone zone = new Zone(target, box);
        mZoneViews.put(zone, view);
        out.add(zone);
    }

    @Nullable
    private View viewOf(@NonNull Zone zone) {
        return mZoneViews.get(zone);
    }

    /** {@code view}'s box on the screen, or null while it is not on screen. */
    @Nullable
    private Box boxOf(@Nullable View view) {
        if (view == null || !view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0)
            return null;
        view.getLocationOnScreen(mLocation);
        return new Box(mLocation[0], mLocation[1], mLocation[0] + view.getWidth(),
            mLocation[1] + view.getHeight());
    }

    /**
     * The boxes of the children under ({@code x}, {@code y}) that keep a long-press of their own:
     * anything long-clickable, the A–Z letters, and the keyboard's keys (only on a key's core: its
     * drawn rectangle, {@link juloo.keyboard2.Keyboard2View#drawnKeyRectAt}, inset
     * {@link SurfaceLongPressRoute#POPUP_KEY_CORE_INSET_DP} on each side).
     */
    private void collectOwners(@Nullable View view, float x, float y, @NonNull List<Box> out) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        Box box = boxOf(view);
        if (box != null && box.contains(x, y)) {
            if (view instanceof juloo.keyboard2.Keyboard2View) {
                // Only a key's core is the key's: the gaps, each key's outer band and the
                // margins round the rows are the frame, so a hold there opens the popup.
                if (onKeyCore((juloo.keyboard2.Keyboard2View) view, box, x, y))
                    out.add(box);
            } else if (ownsLongPress(view)) {
                out.add(box);
            }
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++)
            collectOwners(group.getChildAt(i), x, y, out);
    }

    private final RectF mKeyRect = new RectF();

    /** Whether the screen point ({@code x}, {@code y}) is on a key's core in {@code keyboard}. */
    private boolean onKeyCore(@NonNull juloo.keyboard2.Keyboard2View keyboard, @NonNull Box box,
                              float x, float y) {
        if (!keyboard.drawnKeyRectAt(x - box.left, y - box.top, mKeyRect)) return false;
        Box drawn = new Box(box.left + mKeyRect.left, box.top + mKeyRect.top,
            box.left + mKeyRect.right, box.top + mKeyRect.bottom);
        float insetPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
            SurfaceLongPressRoute.POPUP_KEY_CORE_INSET_DP,
            keyboard.getResources().getDisplayMetrics());
        return SurfaceLongPressRoute.onKeyCore(x, y, drawn, insetPx);
    }

    public static boolean ownsLongPress(@NonNull View view) {
        return view.isLongClickable() || view instanceof AzScrubRowView;
    }

    // ------------------------------------------------------------------------ the card

    private void show(@NonNull Zone zone, float x, float y) {
        Context context = mHost.context();
        View root = mHost.root();
        Target target = zone.target;
        String title = context.getString(target == Target.LETTERS ? R.string.editor_dock_bar_az
            : target.card.titleRes);

        List<List<AppMenuCard.Item>> groups = new ArrayList<>(2);
        groups.add(Arrays.asList(AppMenuCard.Item.header(title),
            new AppMenuCard.Item(context.getString(R.string.surface_popup_edit),
                R.drawable.ic_rl_edit, () -> {
                    dismiss();
                    mHost.openCard(target.door);
                })));
        List<AppMenuCard.Item> second = new ArrayList<>(2);
        second.add(new AppMenuCard.Item(context.getString(R.string.surface_popup_hide),
            R.drawable.ic_ms_visibility_off, () -> {
                dismiss();
                hide(target);
            }));
        if (target.offersForm()) second.add(AppMenuCard.Item.custom(formChoice(context)));
        groups.add(second);

        if (mMenu == null) mMenu = new AnchoredMenu(root, menuTheme(context));
        AppMenuCard card = AppMenuCard.build(context, new MenuRowFactory(context,
            menuTheme(context)), groups);
        Box anchor = SurfaceLongPressRoute.anchor(zone.box, x, y);
        Rect anchorRect = new Rect(Math.round(anchor.left), Math.round(anchor.top),
            Math.round(anchor.right), Math.round(anchor.bottom));
        outline(zone.box);
        mShown = target;
        mMenu.showAppMenu(card, anchorRect, this::onCardClosed,
            context.getString(R.string.surface_popup_a11y_pane, title));
    }

    /** Docked and Floating, the keyboard's form as it stands marked; a pick applies at once. */
    @NonNull
    private View formChoice(@NonNull Context context) {
        PlaceLayout.KeyboardForm form = keyboardForm();
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(100f * density);
        track.setColor(Color.TRANSPARENT);
        track.setStroke(Math.max(1, Math.round(density)), M3.outlineVariant(context));
        pill.setBackground(track);
        pill.addView(formSegment(context, R.string.appearance_form_docked,
                form == PlaceLayout.KeyboardForm.DOCKED, PlaceLayout.KeyboardForm.DOCKED),
            new LinearLayout.LayoutParams(0, Math.round(36 * density), 1f));
        pill.addView(formSegment(context, R.string.appearance_form_floating,
                form == PlaceLayout.KeyboardForm.FLOATING, PlaceLayout.KeyboardForm.FLOATING),
            new LinearLayout.LayoutParams(0, Math.round(36 * density), 1f));
        return pill;
    }

    @NonNull
    private TextView formSegment(@NonNull Context context, int labelRes, boolean selected,
                                 @NonNull PlaceLayout.KeyboardForm form) {
        float density = context.getResources().getDisplayMetrics().density;
        TextView segment = new TextView(context);
        M3.textAppearance(segment, com.google.android.material.R.attr.textAppearanceLabelLarge);
        segment.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        segment.setText(labelRes);
        segment.setSingleLine(true);
        segment.setGravity(Gravity.CENTER);
        segment.setMinWidth(0);
        segment.setTextColor(selected ? M3.color(context,
            com.google.android.material.R.attr.colorOnSecondaryContainer,
            android.R.color.black) : M3.onSurface(context));
        if (selected) {
            GradientDrawable fill = new GradientDrawable();
            fill.setCornerRadius(100f * density);
            fill.setColor(M3.color(context,
                com.google.android.material.R.attr.colorSecondaryContainer,
                android.R.color.darker_gray));
            segment.setBackground(fill);
        }
        segment.setSelected(selected);
        segment.setClickable(true);
        segment.setOnClickListener(v -> {
            dismiss();
            setKeyboardForm(form);
        });
        return segment;
    }

    /** The pressed target outlined while its card is up, drawn over the window's views. */
    private void outline(@NonNull Box box) {
        removeOutline();
        View root = mHost.root();
        float density = root.getResources().getDisplayMetrics().density;
        int stroke = Math.max(1, Math.round(OUTLINE_STROKE_DP * density));
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(Color.TRANSPARENT);
        outline.setStroke(stroke, M3.primary(root.getContext()));
        outline.setCornerRadius(OUTLINE_RADIUS_DP * density);
        root.getLocationOnScreen(mLocation);
        // Inside the box by half the stroke, so the whole line is on the target.
        int inset = stroke / 2;
        outline.setBounds(Math.round(box.left) - mLocation[0] + inset,
            Math.round(box.top) - mLocation[1] + inset,
            Math.round(box.right) - mLocation[0] - inset,
            Math.round(box.bottom) - mLocation[1] - inset);
        root.getOverlay().add(outline);
        mOutline = outline;
    }

    private void onCardClosed() {
        mShown = null;
        removeOutline();
    }

    private void removeOutline() {
        if (mOutline == null) return;
        mHost.root().getOverlay().remove(mOutline);
        mOutline = null;
    }

    // ------------------------------------------------------------------------ the actions

    /** Puts the target away, as its card's own choice does, which is also the way back. */
    private void hide(@NonNull Target target) {
        if (target == Target.LETTERS) {
            mHost.hideLetters();
            return;
        }
        Keyboard keyboard = mHost.keyboard();
        if (keyboard != null) keyboard.hide();
    }

    @NonNull
    private PlaceLayout.KeyboardForm keyboardForm() {
        Keyboard keyboard = mHost.keyboard();
        return keyboard == null ? PlaceLayout.KeyboardForm.DOCKED : keyboard.form();
    }

    private void setKeyboardForm(@NonNull PlaceLayout.KeyboardForm form) {
        Keyboard keyboard = mHost.keyboard();
        if (keyboard == null || keyboard.form() == form) return;
        keyboard.setForm(form);
    }

    // ------------------------------------------------------------------------ the material

    /** The App menu's card draws its own shades; the theme only colours the rows' ink. */
    @NonNull
    private static AnchoredMenuTheme menuTheme(@NonNull Context context) {
        int ink = M3.onSurface(context);
        return new AnchoredMenuTheme() {
            @Override public int opacityPercent() { return 100; }
            @Override public boolean blurEnabled() { return false; }
            @Override public int blurRadiusDp() { return 0; }
        };
    }
}
