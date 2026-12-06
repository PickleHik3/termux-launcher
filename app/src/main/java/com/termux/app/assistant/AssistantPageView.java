package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.Page;
import com.termux.app.page.PageHost;
import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.terminal.PaneBorderStyle;
import com.termux.app.terminal.PaneContentFrame;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneRim;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.terminal.inappkeyboard.TypingPage;

/**
 * The Assistant page (ADR 0022): one glass pane holding the chat and, over it, the Chats list. The
 * pane is dressed exactly as a Home widget card ({@link com.termux.app.chrome.HomeCardDress}; ADR
 * 0025 amended 2026-12-06): the Look's glass, tint, rim and veil with the widget card's lift, and
 * where a card wears its solid card, the widget card. Everything inside is opaque and takes its
 * colour roles from the theme. The wall owns this view; it builds it through
 * {@link AssistantPageHost}.
 */
public class AssistantPageView extends PaneContentFrame implements Page, TypingPage {

    private final PaneGlassBackdropView glass;
    /**
     * The pane's veil over its glass ({@link AssistantInk}): its own colour at the alpha the
     * legibility contract asks for what is under it. Gone when there is no glass to veil.
     */
    private final View veil;
    @Nullable private AssistantUi.Palette themePalette;
    private int veilColor = AssistantInk.NO_VEIL;
    private float veilRadiusPx = -1f;
    /** The solid card the pane's own background draws (transparent on glass), its rim and corner. */
    private int solidColor = android.graphics.Color.TRANSPARENT;
    private boolean solidEdge;
    private float solidRadiusPx = -1f;
    private final int[] inkLocation = new int[2];
    private final int[] inkRootLocation = new int[2];
    private final Rect inkRect = new Rect();
    private final int[] hitLocation = new int[2];
    private final PaneRim rim = new PaneRim();
    private final AssistantChatView chat;
    private final AssistantChatsView chats;
    private final AssistantPageController controller;
    private final PageHost host;
    /** The bot's director, bound by the controller; the page is its active state. */
    @Nullable private com.termux.app.assistant.face.BotDirector bot;
    private AssistantUi.Palette palette;
    @Nullable private PaneSurfaceStyle style;
    /** The Home card look the pane holds a frame of, so it can put it down again. */
    @Nullable private com.termux.app.chrome.LookGlassStyle heldLook;
    /**
     * The pane's glass entry, declared through this page as a Home widget card's is through Home
     * (ADR 0029 §1): with Live blur on the pane draws the picture the service grants. Made on the
     * first wear; null while the host has no glass service.
     */
    @Nullable private com.termux.app.chrome.DeclaredSlabs liveSlabs;
    /** Whether the pane wears its glass slab now (the Look's glass, not drawn solid). */
    private boolean slabWorn;
    /** The Look's blur radius the slab asks its picture at. */
    private int liveBlurDp;
    /** Watches battery saver, outline text and contrast while attached. */
    @Nullable private com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.SystemWatch
        systemWatch;
    /** The visibility the last dress was made for ({@link #onVisibilityAggregated}). */
    private boolean shownDressed;
    /** Whether the slab holds a glass entry. */
    private boolean liveAsked;
    /** The service moved the slab's kind: ask again. */
    private final Runnable liveRedress = this::syncLiveGlass;
    /** The card's dress, reused by every pass. */
    private final com.termux.app.chrome.WidgetBody.Answer body =
        new com.termux.app.chrome.WidgetBody.Answer();

    public AssistantPageView(@NonNull Context context) {
        this(context, PageHost.NONE);
    }

    public AssistantPageView(@NonNull Context context, @NonNull PageHost host) {
        this(context, host, null);
    }

    /** {@code faceClock} replaces the host's frame pipeline as the face's clock (tests). */
    AssistantPageView(@NonNull Context context, @NonNull PageHost host,
                      @Nullable com.termux.app.assistant.face.FaceClock faceClock) {
        super(context);
        this.host = host;
        setClipChildren(true);
        glass = new PaneGlassBackdropView(context);
        glass.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        glass.setVisibility(GONE);
        addView(glass, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        PaneGlass.followLayout(glass);
        veil = new View(context);
        veil.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        veil.setVisibility(GONE);
        addView(veil, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        palette = AssistantUi.Palette.read(this);
        // The thread's buttons call the controller, which needs the views: made first over a holder.
        final AssistantPageController[] holder = new AssistantPageController[1];
        chat = new AssistantChatView(context, palette, new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { holder[0].copy(text); }
            @Override public void share(@NonNull String text) { holder[0].share(text); }
            @Override public void retry(long messageId) { holder[0].retry(messageId); }
            @Override public void errorAction(@NonNull AssistantRows.Row row) { holder[0].errorAction(row); }
            @Override public void useE2b(@NonNull AssistantRows.Row row) { holder[0].useE2b(row); }
            @Override public void applyCard(long messageId) { holder[0].applyCard(messageId); }
            @Override public void undoCard(long messageId) { holder[0].undoCard(messageId); }
            @Override public void declineCard(long messageId) { holder[0].declineCard(messageId); }
            @Override public void openSettingsSearch(@NonNull String query) { holder[0].openSettingsSearch(query); }
        });
        chats = new AssistantChatsView(context, palette);
        addView(chat, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        addView(chats, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        controller = new AssistantPageController(context, this, host, this, chat, chats, palette,
            new AssistantPageController.FaceViews() {
                @Override public void bindBot(@NonNull com.termux.app.assistant.face.BotDirector director) {
                    bot = director;
                    chat.bindBot(director);
                }
                // The composer dresses for the page's screen; it compares first, so a repeat does nothing.
                @Override public void setScreen(@NonNull AssistantPageController.Screen screen) {
                    chat.setComposing(screen == AssistantPageController.Screen.COMPOSING);
                    chat.composer().setScreen(composerScreen(screen));
                }
            }, faceClock != null ? faceClock : host.frames() == null ? null
                : new com.termux.app.assistant.face.PipelineFaceClock(host.frames()));
        holder[0] = controller;
        applyStyle(null);
        // The views were made with the theme's roles; the first dress always reaches them.
        controller.applyPalette(palette);
    }

    /** The composer's dress for each of the page's screens: one to one. */
    @NonNull
    static AssistantComposer.Screen composerScreen(@NonNull AssistantPageController.Screen screen) {
        switch (screen) {
            case COMPOSING: return AssistantComposer.Screen.COMPOSING;
            case CONVERSATION: return AssistantComposer.Screen.CONVERSATION;
            default: return AssistantComposer.Screen.IDLE;
        }
    }

    /**
     * Dress the page from the wall's surface style: the pane wears the look a Home widget card
     * reads from it ({@link com.termux.app.chrome.HomeCardDress#look}), not the terminal's. Run
     * again on every style change; it also reads the colour roles again, so a scheme change
     * reaches the chat.
     */
    public void applyStyle(@Nullable PaneSurfaceStyle style) {
        this.style = style;
        shownDressed = isShown();
        com.termux.app.chrome.LookGlassStyle look = com.termux.app.chrome.HomeCardDress.look(style);
        com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.SystemAsks asks =
            com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.SystemAsks.current(getContext());
        // Held and declared only while the page is shown: the wall keeps off-screen pages attached.
        holdLook(isAttachedToWindow() && isShown()
            && com.termux.app.chrome.HomeCardDress.holdsFrame(asks) ? look : null);
        float density = getResources().getDisplayMetrics().density;
        float radiusPx = look == null ? 24f * density : PaneGlass.radiusPx(look, density);
        boolean slab = look != null && com.termux.app.chrome.HomeCardDress.glassWorn(look,
            look.widgetFrameReady(), asks) && PaneGlass.apply(look, this, glass, radiusPx);
        if (!slab) PaneGlass.apply(null, this, glass, radiusPx);
        slabWorn = slab;
        if (look != null) liveBlurDp = look.spec().blurDp;
        syncLiveGlass();
        themePalette = AssistantUi.Palette.read(this);
        // The pane's roles on the page's ink polarity, as a Home widget's card takes them.
        boolean dark = AssistantInk.darkSide(themePalette,
            look == null ? null : look.widgetPolarity());
        AssistantUi.Palette dressed = AssistantInk.onSide(themePalette, dark);
        setPaneShape(radiusPx, true);
        if (slab) rim.apply(this, true, radiusPx, PaneBorderStyle.lone(), look);
        else rim.clear(this);
        measureInk(look, slab, dark, radiusPx, dressed);
        if (!AssistantInk.same(palette, dressed)) {
            palette = dressed;
            controller.applyPalette(palette);
        }
    }

    /**
     * As a Home widget card's slab ({@code BuiltinWidgetView.syncLiveGlass}): while the pane wears
     * its glass ({@link com.termux.app.launcher.widget.builtin.WidgetLiveGlass#wants}) the slab
     * holds a glass entry and draws the kind the service grants (Live blur's picture, or the
     * stored frame); otherwise it gives the entry back and draws the stored frame.
     */
    private void syncLiveGlass() {
        syncLiveGlass(isAttachedToWindow());
    }

    /** {@code attached} is false from onDetachedFromWindow, where the view still reads attached. */
    private void syncLiveGlass(boolean attached) {
        boolean want = attached && isShown() && glass.getVisibility() == VISIBLE
            && com.termux.app.launcher.widget.builtin.WidgetLiveGlass.wants(
                android.os.Build.VERSION.SDK_INT, slabWorn);
        if (want && liveSlabs == null) liveSlabs = host.glassSlabs();
        if (want && liveSlabs != null) {
            liveAsked = true;
            glass.setLivePicture(liveSlabs.wear("assistant",
                com.termux.app.glass.GlassEntry.PRIORITY_WIDGET, glass, liveBlurDp, liveRedress));
        } else if (liveAsked || glass.livePicture() != null) {
            liveAsked = false;
            glass.setLivePicture(null);
            if (liveSlabs != null) liveSlabs.drop(glass);
        }
    }

    /** Holds the Home card look's blur frame while the pane may wear it; null puts it down. */
    private void holdLook(@Nullable com.termux.app.chrome.LookGlassStyle look) {
        if (heldLook == look) return;
        if (heldLook != null) heldLook.setPaneWorn(false);
        heldLook = look;
        if (look != null) look.setPaneWorn(true);
    }

    /**
     * Holds the chat and the Chats list {@code rowPx} below the card's top, where the status bar
     * stands as the thin row in the card (PaneRowPolicy.pageRoomPx, the room a Terminal's top
     * pane holds); the glass and the veil keep the whole card. Compares first: a layout only on a
     * change.
     */
    @Override
    public void setStatusRowPx(int rowPx) {
        super.setStatusRowPx(rowPx);
        holdBelowRow(chat, statusRowPx());
        holdBelowRow(chats, statusRowPx());
    }

    private static void holdBelowRow(@Nullable View view, int roomPx) {
        if (view == null || !(view.getLayoutParams() instanceof MarginLayoutParams)) return;
        MarginLayoutParams params = (MarginLayoutParams) view.getLayoutParams();
        if (params.topMargin == roomPx) return;
        params.topMargin = roomPx;
        view.setLayoutParams(params);
    }

    /**
     * Dresses the card as a Home widget's is where it is laid out
     * ({@link com.termux.app.chrome.HomeCardDress#solve}): on glass, the card's lift and the veil
     * that holds its weakest text to the body target over the wallpaper under it (ADR 0014), and
     * the slab's even-out; on the solid card, the widget card with its rim where it would vanish.
     * Memoised by the band on the rect; asked on a dress pass and when the pane moves, never per
     * frame.
     */
    private void measureInk(@Nullable com.termux.app.chrome.LookGlassStyle look, boolean slab,
                            boolean dark, float radiusPx, @NonNull AssistantUi.Palette dressed) {
        int card = com.termux.app.chrome.HomeCardDress.card(getContext(), dark);
        // On the solid card the bubbles must read apart from it; the dress below rebinds on change.
        AssistantInk.apart(dressed, card);
        int fill = slab ? com.termux.app.chrome.WidgetBody.lift(card, look.paneGlassTintColor())
            : android.graphics.Color.TRANSPARENT;
        boolean edge = false;
        if (!slab || look == null) glass.setEvenOut(null);
        if (look != null && getWidth() > 0 && getHeight() > 0) {
            com.termux.app.chrome.GlassAnchor.layoutOriginOnScreen(this, inkLocation, inkRootLocation);
            inkRect.set(inkLocation[0], inkLocation[1], inkLocation[0] + getWidth(),
                inkLocation[1] + getHeight());
            com.termux.app.chrome.HomeCardDress.solve(getContext(), look, inkRect, slab, dark,
                slab ? look.paneGlassTintColor() : android.graphics.Color.TRANSPARENT,
                dressed.onSurfaceVariant, dressed.primary, body);
            if (slab) {
                fill = body.fill;
                glass.setEvenOut(body.evenOut);
            } else {
                edge = com.termux.app.chrome.HomeCardDress.edgeRimWanted(card,
                    look.widgetWallpaper(inkRect));
            }
        }
        // The solid card is the pane's own background; on glass the veil carries the fill.
        int solid = slab ? android.graphics.Color.TRANSPARENT : card;
        if (solid != solidColor || edge != solidEdge || radiusPx != solidRadiusPx) {
            solidColor = solid;
            solidEdge = edge;
            solidRadiusPx = radiusPx;
            android.graphics.drawable.GradientDrawable ground = slab ? null
                : AssistantUi.fill(card, radiusPx);
            if (ground != null && edge) {
                ground.setStroke(Math.round(Math.max(1f, getResources().getDisplayMetrics().density)),
                    dressed.outline);
            }
            setBackground(ground);
        }
        if (fill == veilColor && radiusPx == veilRadiusPx) return;
        veilColor = fill;
        veilRadiusPx = radiusPx;
        boolean shown = android.graphics.Color.alpha(fill) > 0;
        veil.setBackground(shown ? AssistantUi.fill(fill, radiusPx) : null);
        AssistantUi.setVisible(veil, shown);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // The veil belongs to the laid-out rect: measured again once there is one.
        if (w > 0 && h > 0) post(() -> applyStyle(style));
    }

    /**
     * Whether a sideways swipe that starts at the screen point ({@code rawX}, {@code rawY}) pages
     * the wall: anywhere on the page but over a view that scrolls sideways itself (a code block,
     * the recent chats rail), which keeps it.
     */
    public boolean bodySwipePagesWall(float rawX, float rawY) {
        return !scrollsSideways(this, rawX, rawY);
    }

    private boolean scrollsSideways(@NonNull View view, float rawX, float rawY) {
        if (view.getVisibility() != VISIBLE) return false;
        view.getLocationOnScreen(hitLocation);
        if (rawX < hitLocation[0] || rawY < hitLocation[1]
            || rawX >= hitLocation[0] + view.getWidth()
            || rawY >= hitLocation[1] + view.getHeight()) return false;
        if (view != this && (view.canScrollHorizontally(1) || view.canScrollHorizontally(-1))) {
            return true;
        }
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            if (scrollsSideways(group.getChildAt(i), rawX, rawY)) return true;
        }
        return false;
    }

    /** How much of the page's rim the wall's slide leaves showing. */
    public void setOutlineTravelAlpha(float alpha) {
        rim.setTravelAlpha(alpha);
    }

    /**
     * Ends the pane {@code cutPx} above its laid-out bottom and lifts the chat's foot (the composer
     * and the strips over it) as far, so both stay on the control bar's drawn top while the
     * keyboard rides it ({@code com.termux.app.controlbar.PageKeyboardRide}); 0 at rest. Its
     * outline and the foot's translation only, so a frame of the ride lays nothing out.
     */
    public void setKeyboardRidePx(int cutPx) {
        int cut = Math.max(0, cutPx);
        setTravelBottomInsetPx(cut);
        chat.setFootLiftPx(cut);
        chat.setRideCutPx(cut);
        // A ride up lays nothing out at its start (the page stays where it was), so the chat is
        // asked once, after this pass, to read the keyboard's change into its band.
        boolean up = host.keyboardUp();
        if (up != keyboardSeen) {
            keyboardSeen = up;
            post(chatRelayout);
        }
        checkKeyboard();
    }

    private final Runnable keyboardCheck = this::keyboardCheckNow;
    private final Runnable chatRelayout = this::chatRelayoutNow;
    private boolean keyboardSeen;

    private void chatRelayoutNow() {
        chat.requestLayout();
    }

    private void keyboardCheckNow() {
        controller.keyboardMayHaveChanged();
    }

    /** Asks, after the pass, whether the keyboard went down under a focused field; nothing is posted without one. */
    private void checkKeyboard() {
        if (controller != null && controller.watchesKeyboard()) post(keyboardCheck);
    }

    /**
     * The chat reads the host's keyboard in its measure, where the bot's band is written when
     * {@code BotBand}'s answer changes: at a ride's start and landing, never on a frame of it.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        keyboardSeen = host.keyboardUp();
        chat.setKeyboardUp(keyboardSeen);
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        checkKeyboard();
    }

    @Nullable private AssistantFieldKeys fieldKeys;

    /** Whether one of the page's text fields holds focus, which is when the launcher's keyboard types into it. */
    @Override
    public boolean isTyping() {
        return chat.composer().isTyping() || chats.isSearchTyping();
    }

    /**
     * The in-app keyboard's interceptor for this page: its keys edit whichever field has focus.
     * Enter sends from the composer and does nothing in the search.
     */
    @NonNull
    @Override
    public com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler.KeyValueInterceptor typingKeys() {
        if (fieldKeys == null) {
            AssistantComposer composer = chat.composer();
            fieldKeys = new AssistantFieldKeys(
                () -> chats.isSearchTyping() ? chats.search()
                    : composer.isTyping() ? composer.field() : null,
                field -> { if (field == composer.field()) composer.submit(); },
                com.termux.app.terminal.ClipboardText.forContext(getContext()));
        }
        return fieldKeys;
    }

    /**
     * The face's director, for the control bar's mark: it keeps running for the bar while the page
     * is away during a request, and is released with {@link #destroy()}.
     */
    @NonNull
    public com.termux.app.assistant.face.FaceDirector faceDirector() {
        return controller.faceDirector();
    }

    @NonNull AssistantChatView chatForTest() {
        return chat;
    }

    @NonNull AssistantPageController controllerForTest() {
        return controller;
    }

    /** The wall is dropping this page for good: the face lets go of its clock and listeners. */
    public void destroy() {
        controller.releaseFace();
    }

    @NonNull @Override public PageKind kind() { return PageKind.ASSISTANT; }

    @NonNull @Override public View view() { return this; }

    @NonNull
    @Override
    public Rest rest(@NonNull Rest.Inputs in) {
        return AssistantRest.of(in);
    }

    /** No work: the chat follows the view's visibility, and the keys follow the front through the host's typing claim. */
    @Override public void onFront() { }

    @Override public void offFront() { }

    @Override
    public boolean onBack() {
        return handleBack();
    }

    /** The pane's slab, while it wears glass ({@link #syncLiveGlass}). */
    @Override
    public void declareGlass(@NonNull java.util.List<com.termux.app.glass.GlassEntry> out) {
        if (liveSlabs != null) liveSlabs.declare(out);
    }

    /** Back closes the Chats list first; false when there is nothing for it to do. */
    public boolean handleBack() {
        return controller.handleBack();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (controller == null) return;
        // The pane's glass entry and blur frame follow the page's visibility, as a Home widget's.
        if (isVisible != shownDressed) {
            shownDressed = isVisible;
            applyStyle(style);
        }
        if (bot != null) bot.setActive(isVisible);
        if (isVisible) controller.onShown();
        else controller.onHidden();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) controller.onWindowFocusGained();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Battery saver, outline text and high contrast re-dress the pane as they do Home's cards.
        if (systemWatch == null) {
            systemWatch = new com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass
                .SystemWatch(getContext(), () -> applyStyle(style));
        }
        systemWatch.start();
        // A dress may have come before there was a window to read the theme from.
        applyStyle(style);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        rim.cancel();
        if (systemWatch != null) systemWatch.stop();
        holdLook(null);
        // Detached: the slab gives its entry back; the next attach dresses it again.
        syncLiveGlass(false);
        if (bot != null) bot.setActive(false);
        controller.onHidden();
    }
}
