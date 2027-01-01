package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.RetroCase;
import com.termux.app.chrome.RetroCaseSkin;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.PaneRetroEffect;
import com.termux.app.terminal.PaneRetroStyle;
import com.termux.app.terminal.TerminalSampleTile;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.view.TerminalView;

import java.util.ArrayList;
import java.util.List;

/**
 * The Terminal widget: a live shell on a Home page, typed into in place. The widget is the frame
 * of a hosted Home float ({@link HostedFloatSlot}): its pane is the terminal pane controller's,
 * put in here while the widget is on screen and taken out when it leaves, so the shell keeps
 * running off screen and nothing is drawn for it there. Its size is the terminal's size: resizing
 * the widget in edit mode changes the rows and columns.
 *
 * <p>Every size is one layout, the pane filling the card, so it is never zoomed. While its shell
 * has ended the card says so, and a tap starts a new one.</p>
 */
public final class TerminalWidgetView extends BuiltinWidgetView implements HostedFloatSlot {

    /** The lines the picker's card shows: a prompt, its answer, and the next prompt. */
    private static final String PREVIEW_TEXT = "~ $ ls\nnotes  projects\n~ $ █";

    @Nullable private FrameLayout paneFrame;
    @Nullable private TextView endedLabel;
    private boolean ended;

    public TerminalWidgetView(@NonNull Context context, @NonNull BuiltinWidgetServices services,
                              @NonNull BuiltinWidgetStyle style) {
        super(context, BuiltinWidgetKind.TERMINAL, services, style);
    }

    @Override protected boolean zoomsToFill(@NonNull BuiltinWidgetSpan span) { return false; }

    /** One layout for every size: a resize is the terminal's new size, not a new card. */
    @Override protected boolean rebuildsForSpan() { return false; }

    @Override
    protected void onBuild(@NonNull FrameLayout frame, @NonNull BuiltinWidgetSpan span,
                           @NonNull BuiltinWidgetUi ui) {
        BuiltinWidgetStyle style = style();
        // The outline is this view's own drawing: a switch moved draws it again.
        caseSkin.setCase(isPreview() ? null : caseWorn());
        invalidate();
        if (isPreview()) {
            TextView sample = ui.mono(PREVIEW_TEXT, 11f);
            sample.setSingleLine(false);
            sample.setMaxLines(3);
            sample.setTextColor(style.onSurface);
            sample.setGravity(Gravity.START | Gravity.BOTTOM);
            int pad = ui.dp(WidgetTokens.INSET_COMPACT_DP);
            sample.setPadding(pad, pad, pad, pad);
            frame.addView(sample, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            paneFrame = null;
            endedLabel = null;
            return;
        }
        FrameLayout pane = new FrameLayout(getContext());
        FrameLayout.LayoutParams paneParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        frame.addView(pane, paneParams);
        paneFrame = pane;
        TextView label = ui.sans(getResources().getText(R.string.terminal_widget_ended), 13f, false);
        label.setSingleLine(false);
        label.setMaxLines(3);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setTextColor(style.onSurfaceVariant);
        label.setPadding(ui.dp(WidgetTokens.INSET_DP), ui.dp(WidgetTokens.GAP_DP), ui.dp(WidgetTokens.INSET_DP), ui.dp(WidgetTokens.GAP_DP));
        label.setVisibility(ended ? VISIBLE : GONE);
        frame.addView(label, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        endedLabel = label;
    }

    @Override protected void onStart() {
        if (widgetId() != NO_WIDGET_ID) services.host().attachTerminalWidget(widgetId(), this);
    }

    @Override protected void onStop() {
        removeCallbacks(redressPane);
        if (widgetId() != NO_WIDGET_ID) services.host().detachTerminalWidget(widgetId(), this);
    }

    // ----- the outline ----------------------------------------------------------------------

    /** The widget's Outline switch in its settings; absent, only a Bare Terminal has one. */
    static final String KEY_OUTLINE = "outline";

    /** What a boundary needs on what it lies on to be seen: WCAG's non-text contrast. */
    static final float OUTLINE_CONTRAST = 3f;

    private final android.graphics.Paint outline =
        new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    /** The terminal's ground as the pane last wore it (ARGB); clear while no pane is dressed. */
    private int paneGround;
    /** The wallpaper behind the widget when that ground was worn. */
    private int groundOver;

    /**
     * Whether the outline is drawn: as its switch says, and until that is moved on a Bare Terminal
     * alone. With no card and a palette ground the wallpaper may swallow, an idle prompt would
     * leave nothing to show where the widget stands. Read from what is chosen, as the switch is:
     * a Bare Terminal on its stand-in card (high-contrast text) keeps the line the switch shows.
     */
    boolean isOutlined() {
        String stored = config().getString(KEY_OUTLINE);
        if (ConfigField.ON.equals(stored)) return true;
        return !ConfigField.OFF.equals(stored) && bareChosen();
    }

    /** The outline goes over the pane, which fills the card with its own ground. */
    @Override protected void dispatchDraw(@NonNull android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!isOutlined() || getWidth() <= 0 || getHeight() <= 0) return;
        if (caseSkin.worn() != null) {
            caseSkin.drawCabinet(canvas, cabinet, getWidth(), getHeight(), cardRadiusPx());
            return;
        }
        BuiltinWidgetStyle style = style();
        float stroke = Math.max(1f, style.density);
        outline.setStyle(android.graphics.Paint.Style.STROKE);
        outline.setStrokeWidth(stroke);
        outline.setColor(outlineColour(style.onSurfaceVariant, outlinedOn(), paneGround));
        float half = stroke / 2f;
        float radius = Math.max(0f, cardRadiusPx() - half);
        canvas.drawRoundRect(half, half, getWidth() - half, getHeight() - half, radius, radius,
            outline);
    }

    /** What draws the case, in a CRT's colours while the outline is one ({@link #caseWorn}). */
    private final RetroCaseSkin caseSkin = new RetroCaseSkin(getResources().getDisplayMetrics().density);
    private final RetroCaseSkin.Cabinet cabinet = new RetroCaseSkin.Cabinet();

    /**
     * The television case the outline is with a CRT on, as a Workspace pane has (ADR 0074); null for
     * the thin line of a terminal with no effect or one that is no television, and with no outline.
     */
    @Nullable private RetroCase caseWorn() {
        if (!isCased()) return null;
        // Only its cabinet is drawn, which is the same in every control style.
        return RetroCase.of(ownScreenEffect(), RetroCase.Finish.GRAPHITE, style().primary);
    }

    boolean isCased() {
        return isOutlined() && PaneRetroEffect.available() && ownScreenEffect().usesCrt();
    }

    /** A set is nearly square, whatever the Look rounds its cards to. */
    @Override protected float mostCornerPx() {
        return isCased() ? RetroCaseSkin.cabinetCornerPx(getResources().getDisplayMetrics().density)
            : super.mostCornerPx();
    }

    /**
     * The outline's colour on {@code pane}, the terminal's ground, over {@code surface}, what the
     * widget stands on: {@code ink} (the widget's secondary ink) at the least alpha at which it
     * stands {@link #OUTLINE_CONTRAST} there, so it shows the widget's bounds without reading as a
     * frame. The ink is measured for the card, and a palette may be dark on a light one: where it
     * cannot stand out, black or white does.
     */
    static int outlineColour(int ink, int surface, int pane) {
        int ground = androidx.core.graphics.ColorUtils.compositeColors(pane,
            androidx.core.graphics.ColorUtils.setAlphaComponent(surface, 255));
        for (int colour : new int[] {ink, android.graphics.Color.WHITE}) {
            int opaque = androidx.core.graphics.ColorUtils.setAlphaComponent(colour, 255);
            int alpha = androidx.core.graphics.ColorUtils.calculateMinimumAlpha(opaque, ground,
                OUTLINE_CONTRAST);
            if (alpha >= 0) {
                return androidx.core.graphics.ColorUtils.setAlphaComponent(opaque, alpha);
            }
        }
        return androidx.core.graphics.ColorUtils.setAlphaComponent(android.graphics.Color.BLACK,
            androidx.core.graphics.ColorUtils.calculateMinimumAlpha(android.graphics.Color.BLACK,
                ground, OUTLINE_CONTRAST));
    }

    @Override public void woreGround(int argb) {
        int over = wallpaperBehind();
        if (paneGround == argb && groundOver == over) return;
        boolean had = groundInContent();
        paneGround = argb;
        groundOver = over;
        if (groundInContent() != had) onGroundInContentChanged();
        invalidate();
    }

    @Override public int behindGround(int foreground) { return isBare() ? groundSurface() : textWallpaperBehind(foreground); }

    /** What the pane's ground lies on: the wallpaper while it is the card's own, else the card (or, Bare, what that measured). */
    int outlinedOn() { return groundInContent() && !isBare() ? groundOver : groundSurface(); }

    /** The terminal fills the card with the palette's background, which is the card's ground then. */
    @Override protected boolean groundInContent() {
        return android.graphics.Color.alpha(paneGround) != 0;
    }

    /**
     * A hold on a widget is Home's, and opens its editor: the terminal's own, shorter hold would
     * select text first and leave it standing behind the editor. On a locked Home no editor
     * opens, so the terminal keeps its hold.
     */
    @Override public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            exemptHold(paneFrame, !services.host().isHomeLayoutLocked());
        }
        boolean handled = super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            exemptHold(paneFrame, false);
        }
        return handled;
    }

    private static void exemptHold(@Nullable View view, boolean exempt) {
        if (view instanceof TerminalView) {
            ((TerminalView) view).setHoldExempt(exempt);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) exemptHold(group.getChildAt(i), exempt);
        }
    }

    /** A tap reaches the card only where the terminal is not: on the ended card it starts a shell. */
    @Override protected void onTap() {
        if (ended && widgetId() != NO_WIDGET_ID) services.host().restartTerminalWidget(widgetId());
    }

    /** The shell ended and none runs here ({@code true}), or one does again. */
    public void showEnded(boolean value) {
        if (ended == value) return;
        ended = value;
        // No pane stands on the card until a shell runs again.
        if (value) {
            layGround = null;
            woreGround(0);
        }
        if (endedLabel != null) endedLabel.setVisibility(value ? VISIBLE : GONE);
    }

    /** Whether the card shows that its shell ended. */
    public boolean isShowingEnded() { return ended; }

    // ----- the screen effect ----------------------------------------------------------------

    /** The widget's own screen effect in its settings; absent is none. */
    static final String KEY_EFFECT = "screen_effect";

    /**
     * The outline, then the screen effects, each as a small terminal wearing it; no effects on a
     * phone that draws none.
     */
    @NonNull @Override public List<ConfigField> configFields() {
        Context context = getContext();
        List<ConfigField> fields = new ArrayList<>();
        fields.add(ConfigField.toggle(KEY_OUTLINE, context.getString(R.string.terminal_widget_outline), false)
            .fallbackWhile(BuiltinWidgetGlass.CONFIG_KEY, BuiltinWidgetGlass.BARE, ConfigField.ON));
        if (!PaneRetroEffect.available()) return fields;
        String[] values = getResources().getStringArray(R.array.settings_terminal_retro_effect_values);
        String[] names = getResources().getStringArray(R.array.settings_terminal_retro_effect_entries);
        List<ConfigField.Option> options = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            options.add(new ConfigField.Option(values[i], names[i]));
        }
        // The sliders are the Terminal card's: a widget has its own look, not its own amounts.
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        int strength = prefs == null ? TERMUX_APP.DEFAULT_VALUE_TERMINAL_RETRO_STRENGTH
            : prefs.getTerminalRetroStrength();
        int curve = prefs == null ? TERMUX_APP.DEFAULT_VALUE_TERMINAL_RETRO_CURVE
            : prefs.getTerminalRetroCurve();
        boolean composite = prefs != null && prefs.isTerminalRetroCompositeEnabled();
        TerminalSampleTile.Painter painter = new TerminalSampleTile.Painter();
        fields.add(ConfigField.choice(KEY_EFFECT,
            context.getString(R.string.edit_mode_effect), PaneRetroStyle.NONE.id(), options,
            (tileContext, value) -> TerminalSampleTile.effectSample(tileContext, value, painter,
                strength, curve, composite)));
        return fields;
    }

    /** The widget's own, None included: it never follows the one the other terminals share. */
    @Override @NonNull public PaneRetroStyle ownScreenEffect() {
        return PaneRetroStyle.fromId(config().getString(KEY_EFFECT));
    }

    /** The slab under the card takes the terminal's bend, its rect moved into the widget's px. */
    @Override public void curved(float bend, @NonNull float[] rect) {
        float x = 0f;
        float y = 0f;
        for (View v = paneFrame(); v != this; v = (View) v.getParent()) {
            x += v.getLeft();
            y += v.getTop();
            if (!(v.getParent() instanceof View)) return;
        }
        curveGlass(bend, new float[] {rect[0] + x, rect[1] + y, rect[2] + x, rect[3] + y});
    }

    // ----- hosted float slot ----------------------------------------------------------------

    @Override @NonNull public FrameLayout paneFrame() {
        if (paneFrame == null) {
            // Asked before the first build: the frame the next build keeps is made now.
            paneFrame = new FrameLayout(getContext());
            content().addView(paneFrame, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return paneFrame;
    }

    /** The cell the grid lays this widget out in: that is what moves, so the whole card rises. */
    @Override @NonNull public View liftTarget() {
        return getParent() instanceof View ? (View) getParent() : this;
    }

    /**
     * The corner the terminal's text keeps clear of: the Look's though a case is squarer, so the case
     * stands in the room kept and the rows and columns stay; no less than what clears the case itself.
     */
    @Override public float cornerRadiusPx() {
        return isCased() ? Math.max(ownLookCornerPx(), CASE_CLEAR_DP * getResources().getDisplayMetrics().density)
            : lookCornerRadiusPx();
    }

    /** The corner whose clearance ({@link com.termux.app.terminal.PaneShape#contentInsetPx}) is the case's own thickness and a little air. */
    private static final float CASE_CLEAR_DP = 18f;

    /** The card's ground: whole on the solid card, as see-through as any widget's on glass. */
    @Override public int groundAlpha() { return cardAlpha(); }

    /**
     * On glass, the card's own see-through ({@link #groundAlpha()}): this is the card's one tint
     * ({@link #groundInContent}), and only Thicker glass behind text ({@link #floorShare}) takes it
     * toward {@link #terminalGroundAlpha}. A Bare terminal has no glass to match and keeps that whole.
     */
    @Override public int groundAlpha(int paletteBackground, int paletteForeground) {
        int card = cardAlpha();
        if (isBare()) return terminalGroundAlpha(card, groundSurface(), paletteBackground, paletteForeground);
        int share = floorShare();
        if (share <= 0) return card;
        return com.termux.app.look.TrmxGlass.lift(card, terminalGroundAlpha(card, wallpaperBehind(),
            groundColour(paletteBackground), paletteForeground), share);
    }

    /** The palette's background with the Look's Tint, which the card's own tint would have brought. */
    @Override public int groundColour(int paletteBackground) { return glassTinted(paletteBackground); }

    /**
     * The palette's background at the smallest alpha, no less than {@code cardAlpha}, at which its
     * foreground reads at 4.5:1 and its dim (faint) foreground at 3:1 over {@code groundSurface}.
     */
    static int terminalGroundAlpha(int cardAlpha, int groundSurface, int paletteBackground,
                                   int paletteForeground) {
        if (cardAlpha >= 255) return 255;
        com.termux.app.chrome.OnGlass.Resolution veil =
            com.termux.app.chrome.OnGlass.resolveFixedInk(groundSurface,
                android.graphics.Color.TRANSPARENT, paletteForeground,
                com.termux.app.chrome.OnGlass.TARGET_BODY_TEXT,
                com.termux.app.terminal.PaneGlass.dimTerminalInk(paletteForeground),
                com.termux.app.chrome.OnGlass.TARGET_LARGE_TEXT, paletteBackground, 255);
        return Math.max(cardAlpha, android.graphics.Color.alpha(veil.veil));
    }

    /**
     * How long the card or its corner has to rest before the pane in it is dressed again. A
     * slider drags them through many values; the card's own clip and the terminal's ground follow
     * every one in place, and the pane (its text clearance) is dressed once, where the slider settles.
     */
    static final long REDRESS_SETTLE_MS = 250L;

    private final Runnable redressPane = this::redressPane;

    /** Lays the ground of the pane in this card again; null with none, as it holds the pane and its shell. */
    @Nullable private Runnable layGround;

    @Override public void groundedBy(@NonNull Runnable layAgain) { layGround = layAgain; }

    @Override protected void onCardChanged() {
        // Bare came or went, or its inks moved: the outline is drawn again.
        invalidate();
        if (layGround != null) layGround.run();
        scheduleRedress();
    }

    @Override protected void onCornerChanged() {
        // The outline follows a Corners slider with the card's own clip.
        invalidate();
        scheduleRedress();
    }

    private void scheduleRedress() {
        removeCallbacks(redressPane);
        if (isStarted() && widgetId() != NO_WIDGET_ID) postDelayed(redressPane, REDRESS_SETTLE_MS);
    }

    /** The pane in the card is dressed again, in place, as it is when it comes on screen. */
    private void redressPane() {
        if (isStarted() && widgetId() != NO_WIDGET_ID) {
            services.host().attachTerminalWidget(widgetId(), this);
        }
    }
}
