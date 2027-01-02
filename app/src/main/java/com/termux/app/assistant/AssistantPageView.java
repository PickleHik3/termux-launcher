package com.termux.app.assistant;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.Page;
import com.termux.app.page.PageHost;
import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.terminal.PaneContentFrame;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneRim;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.terminal.inappkeyboard.TypingPage;

/**
 * The Assistant page (ADR 0043, ADR 0099): the chat and, over it, the Chats list, on one sheet of the Look's glass that runs
 * from one end of the screen to the other, under the bar at its top, its field and the keyboard ({@link #stretch}). A
 * veil over it holds every word that stands on it ({@link AssistantInk}); with no glass in the Look the sheet is solid.
 * With a terminal effect the page is a screen in a case instead: a pane with its frame, dressed as a Home widget card is
 * ({@link com.termux.app.chrome.HomeCardSkin}). The wall owns this view; it builds it through {@link AssistantPageHost}.
 */
public class AssistantPageView extends PaneContentFrame
    implements Page, TypingPage, com.termux.app.wall.DressedPage {

    private final PaneGlassBackdropView glass;
    /**
     * The pane's veil over its glass ({@link AssistantInk}): its own colour at the alpha the
     * legibility contract asks for what is under it. Gone when there is no glass to veil.
     */
    private final View veil;
    @Nullable private AssistantUi.Palette themePalette;
    private int veilColor = AssistantInk.NO_VEIL;
    private float veilRadiusPx = -1f;
    /** It wears an effect's case, and is a pane; else the sheet runs under everything. */
    private boolean framed;
    private boolean framedKnown;
    /** What an effect puts under and over the page's words. */
    private final com.termux.app.assistant.screen.ScreenSkin screen;
    /** The frame a CRT's screen stands in; nothing for any other. */
    private final AssistantCabinet cabinet;

    /** The solid card the pane's own background draws (transparent on glass), its rim and corner. */
    private int solidColor = android.graphics.Color.TRANSPARENT;
    private boolean solidEdge;
    private float solidRadiusPx = -1f;
    private final int[] hitLocation = new int[2];
    private final PaneRim rim = new PaneRim();
    private final AssistantChatView chat;
    /** Over the page while a card stands on it. */
    private final View dim;
    private final AssistantPageController controller;
    private final PageHost host;
    private AssistantUi.Palette palette;
    @Nullable private PaneSurfaceStyle style;
    /**
     * The pane's dress, shared with a Home widget card: the held blur frame, the glass entry
     * (declared through this page as a card's is through Home, ADR 0029 section 1) and the solved
     * card. Its glass door is made on the first wear; none while the host has no glass service.
     */
    @Nullable private com.termux.app.chrome.DeclaredSlabs liveSlabs;
    private final com.termux.app.chrome.HomeCardSkin skin =
        new com.termux.app.chrome.HomeCardSkin(this::syncLiveGlass);
    /** Whether the pane wears its glass slab now (the Look's glass, not drawn solid). */
    private boolean slabWorn;
    /** The Look's blur radius the slab asks its picture at. */
    private int liveBlurDp;
    /** The visibility the last dress was made for ({@link #onVisibilityAggregated}). */
    private boolean shownDressed;

    public AssistantPageView(@NonNull Context context) {
        this(context, PageHost.NONE);
    }

    public AssistantPageView(@NonNull Context context, @NonNull PageHost host) {
        super(context);
        this.host = host;
        skin.setDoorSource(() -> {
            liveSlabs = host.glassSlabs();
            return liveSlabs == null ? null
                : com.termux.app.chrome.HomeCardSkin.declaredDoor(liveSlabs);
        });
        setClipChildren(false);
        glass = new PaneGlassBackdropView(context);
        glass.wearAs(com.termux.app.look.Wearer.TILED_WINDOW);
        glass.setOnHidesGroundChanged(() -> {
            if (!framed && inDock == null) layVeil();
        });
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
            @Override public void typeInTerminal(@NonNull String command) { holder[0].typeInTerminal(command); }
            @Override public void onAnswer(@NonNull AssistantThreadAdapter.Held held) { holder[0].onAnswer(held); }
            @Override public void askAbout(@NonNull String words) { holder[0].askAbout(words); }
            @Override public void toggleThoughts(long messageId) { holder[0].toggleThoughts(messageId); }
            @Override public void onHeld(@NonNull View at, long messageId, @NonNull String text) { holder[0].onHeld(at, messageId, text); }
            @Override public void showPicture(@NonNull android.widget.ImageView view, @NonNull String path) { holder[0].showPicture(view, path); }
            @Override public void showPicture(@NonNull android.widget.ImageView view, @NonNull String path, int leastPx) { holder[0].showPicture(view, path, leastPx); }
            @Nullable @Override public java.io.File pictureNamed(@NonNull String said, @NonNull java.util.Collection<String> made) { return holder[0].pictureNamed(said, made); }
            @Override public void retry(long messageId) { holder[0].retry(messageId); }
            @Override public void takeBack(@NonNull String text) { holder[0].takeBack(text); }
            @Override public void applyCard(long messageId) { holder[0].applyCard(messageId); }
            @Override public void undoCard(long messageId) { holder[0].undoCard(messageId); }
            @Override public void undoChat(long messageId) { holder[0].undoChat(messageId); }
            @Override public void declineCard(long messageId) { holder[0].declineCard(messageId); }
            @Override public void openNotification(@NonNull AssistantMissed.App app) { holder[0].openNotification(app); }
            @Override public void allowNotifications(long messageId, @NonNull AssistantMissed.Kind missing) { holder[0].allowNotifications(messageId, missing); }
            @Override public void allowDots() { holder[0].allowDots(); }
            @Override public void showIcon(@NonNull android.widget.ImageView view, @NonNull String packageName) { holder[0].showIcon(view, packageName); }
            @Override public void openSettingsSearch(@NonNull String query) { holder[0].openSettingsSearch(query); }
            @Override public void openChat(long chatId) { holder[0].openChat(chatId); }
            @Override public void openAgent(long chatId) { holder[0].openAgent(chatId); }
            @Override public void stopChat(long chatId) { holder[0].stopChat(chatId); }
            @Override public void openChats() { holder[0].openChats(); }
            @Override public void openTerminal() { holder[0].openTerminal(); }
            @Override public void unfold(@NonNull AssistantRows.Row row, boolean unfold) { holder[0].unfold(row, unfold); }
            @Nullable @Override public java.io.File fileNamed(@NonNull String said, @NonNull java.util.Collection<String> made) { return holder[0].fileNamed(said, made); }
            @Override public void openFile(@NonNull java.io.File file) { holder[0].openFile(file); }
            @Override public void showChanges(long messageId, @NonNull String path) { holder[0].showChanges(messageId, path); }
            @Override public void onFile(@NonNull View at, @NonNull java.io.File file) { holder[0].onFile(at, file); }
            @Override public void swapEarlier(long messageId, int step) { holder[0].swapEarlier(messageId, step); }
            @Override public void showTerminal() { holder[0].showTerminal(); }
            @Override public void goToWorkspace(int pane) { holder[0].goToWorkspace(pane); }
        });
        screen = new com.termux.app.assistant.screen.ScreenSkin(context);
        addView(screen, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        cabinet = new AssistantCabinet(context);
        addView(cabinet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        if (host.frames() != null) chat.setFrames(host.frames());
        addView(chat, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        dim = new View(context);
        dim.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        dim.setVisibility(INVISIBLE);
        addView(dim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        controller = new AssistantPageController(context, this, host, this, chat, new AssistantPageController.Shade() {
            @Override public void setShaded(boolean shaded) { shade(shaded); }

            @NonNull @Override public AssistantGlass.Body cardBody() { return slabWorn ? AssistantGlass.Body.CARD : AssistantGlass.Body.SOLID; }

            @Override public void setCardLies(@Nullable android.graphics.RectF at, float cornerPx) { cutUnderCard(at, cornerPx); }
        }, palette);
        holder[0] = controller;
        applyStyle(null);
        // The views were made with the theme's roles; the first dress always reaches them.
        controller.applyPalette(palette);
        dressField();
        if (host.dock() != null) host.dock().setField(chat.composer(), seat);
        else chat.composer().setAlone(true);
    }

    // ------------------------------------------------------------------------------- the field and the Dock

    /** The field is in the Dock, and the Dock's ink and accent then. */
    private boolean fieldDocked;
    /** The Dock is not drawn, and the field stands on the page's own ground. */
    private boolean free;
    private int dockInk;
    private int dockAccent;

    /** The field where the Dock has it, or at the page's foot. */
    private final com.termux.app.page.PageDock.Seat seat = new com.termux.app.page.PageDock.Seat() {
        @Override public void take(@NonNull View field) {
            chat.takeField();
            fieldDocked = false;
            dressField();
        }

        @Override public void giveUp(@NonNull View field) {
            chat.giveUpField();
            fieldDocked = true;
            dressField();
        }

        @Override public void wear(int ink, int accent) {
            dockInk = ink;
            dockAccent = accent;
            dressField();
        }

        @Override public void alone(boolean alone) {
            chat.composer().setAlone(alone);
        }

        @Override public void free(@Nullable com.termux.app.page.PageDock.Free carried) {
            free = carried != null;
            if (inDock == null) chat.composer().setFree(carried);
            dressField();
        }

        @Override public void move(@NonNull Runnable reparent) {
            chat.composer().move(reparent);
        }
    };

    /** On the Dock's plate, or in the case a page with an effect stands in, the field wears the Dock's ink; else the page's roles. */
    private void dressField() {
        AssistantComposer composer = chat.composer();
        if (inDock != null) {
            composer.setCase(null);
            composer.applyPalette(palette, () -> AssistantUi.fill(palette.fillStrong(), chat.composer().pieceRadiusPx()), AssistantGlass.Body.CLEAR);
            return;
        }
        boolean onDock = fieldDocked && !free, cased = !onDock && framed && host.dock() != null && host.dock().plate() != null;
        composer.setDocked(fieldDocked);
        composer.setCase(host.effect().worn);
        composer.applyPalette(dockInk != 0 && (onDock || cased) ? AssistantInk.onBar(themePalette == null ? palette : themePalette, dockInk, dockAccent)
            : palette, cased ? () -> host.dock().plate() : null, slabWorn ? AssistantGlass.Body.CLEAR : AssistantGlass.Body.SOLID);
    }

    // ------------------------------------------------------------------------------- open in a place's Dock

    /** Who has the page's chat open in a Dock, and what they hear of it. */
    interface InDock extends AssistantChatView.InDock {
        /** The Dock's ink and accent. */
        int ink();

        int accent();

        /** The user sent something, or opened a chat. */
        void looks();

        /** The chat is wanted on its page. */
        void openPage();
    }

    /** Null while the page stands on the wall. */
    @Nullable private InDock inDock;

    /** So much of its upper end is over the edge of the Dock's card yet. */
    void setOverEdgePx(int px) { chat.setOverEdgePx(px); }

    /** Only its chat stands in {@code dock}, on that one's glass, {@code calls}: for a question about the screen; null: the page on the wall. */
    void standIn(@Nullable InDock dock, boolean calls) {
        if (inDock == dock) return;
        inDock = dock;
        com.termux.app.page.PageDock own = host.dock();
        // The field goes with the chat, wherever the page's Dock had it.
        if (own != null) own.lendField(dock != null);
        controller.setInDock(dock, calls);
        chat.setInDock(dock);
        applyStyle(style);
        requestLayout();
    }

    /** The Dock's ink is another. */
    void dressInDock() {
        if (inDock != null) applyStyle(style);
    }

    /** The field takes the keys, and the keyboard comes. */
    void write() {
        // A new user who is asked who answers has no field, and a keyboard that is up would take the card's room.
        if (chat.composer().asksWho()) host.lowerKeyboard();
        else chat.composer().write();
    }

    /** Listens: what is said goes into the field. */
    void talk() {
        controller.onMic();
    }

    void openFolder() {
        controller.openFolder();
    }

    void beginCall(@NonNull AssistantSeen seen) {
        controller.beginCall(seen);
    }

    boolean callSees(@NonNull AssistantSeen seen, @NonNull java.io.File picture) {
        return controller.callSees(seen, picture);
    }

    /** Put away; with nothing asked, what it was shown goes back. */
    void endCall() {
        controller.endCall();
    }

    /** The page goes on with the called chat, sent or not. */
    void keepCall() {
        controller.keepCall();
    }

    boolean stepsBack() {
        return controller.stepsBack();
    }

    boolean isFieldEmpty() {
        return chat.composer().field().length() == 0;
    }

    /** The field lets go of the keys; what is written stays. */
    void leaveField() {
        controller.leaveField();
    }

    /** In the Dock there is nothing round the chat: the glass, the ground and an effect's case are the page's. */
    private void wearDock(@NonNull InDock dock) {
        skin.holdFrame(null);
        PaneGlass.apply(null, this, glass, 0f);
        slabWorn = false;
        syncLiveGlass();
        com.termux.app.chrome.PageEffect none = com.termux.app.chrome.PageEffect.NONE;
        screen.wear(none.style, none.amount);
        cabinet.wear(none, 0f);
        setFramed(false);
        setPaneShape(0f, false);
        rim.clear(this);
        solidColor = android.graphics.Color.TRANSPARENT;
        solidEdge = false;
        solidRadiusPx = -1f;
        setBackground(null);
        veilColor = AssistantInk.NO_VEIL;
        veilRadiusPx = -1f;
        veil.setBackground(null);
        AssistantUi.setVisible(veil, false);
        dim.setVisibility(INVISIBLE);
        AssistantUi.Palette dressed = AssistantInk.onBar(themePalette, dock.ink(), dock.accent());
        dressed.plain = true;
        if (!AssistantInk.same(palette, dressed)) {
            palette = dressed;
            controller.applyPalette(palette);
        }
        dressField();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (inDock == null) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }
        chat.measure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        setMeasuredDimension(chat.getMeasuredWidth(), chat.getMeasuredHeight());
    }

    /** What the Dock's button or item of {@code tool} does here; false for one that is not the page's. */
    public boolean dockAction(@NonNull String tool) {
        return controller.dockAction(tool);
    }

    /** Goes to this chat, or to {@link AssistantEntry#CHATS}. */
    public void showChat(long chatId) {
        if (chatId == AssistantEntry.CHATS) controller.openChats();
        else controller.showChat(chatId);
    }

    /** Another app shared this: it stands in the field of a new chat. */
    public void share(@NonNull AssistantEntry.Shared shared) {
        controller.share(shared);
    }

    /**
     * Dress the page from the wall's surface style: it wears a Workspace window's glass
     * ({@link PaneSurfaceStyle#windowGlass}) and a terminal's ground over it
     * ({@link PageHost#windowGround}), so it is as clear, as blurred and as dark as the windows are
     * set to be (ADR 0099). Run again on every style change; it also reads the colour roles again,
     * so a scheme change reaches the chat.
     */
    @Override
    public void applyStyle(@Nullable PaneSurfaceStyle style) {
        this.style = style;
        shownDressed = isShown();
        if (inDock != null) {
            themePalette = AssistantUi.Palette.read(this);
            wearDock(inDock);
            return;
        }
        com.termux.app.chrome.LookGlassStyle look = style == null ? null : style.windowGlass();
        com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.SystemAsks asks =
            com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.SystemAsks.current(getContext());
        // A window keeps its glass in battery saver, where a widget's card goes solid.
        asks = new com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.SystemAsks(false, asks.outlineText, asks.highContrast);
        // Held and declared only while the page is shown: the wall keeps off-screen pages attached.
        skin.holdFrame(com.termux.app.chrome.HomeCardSkin.frameWanted(isAttachedToWindow(),
            isShown(), asks) ? look : null);
        float density = getResources().getDisplayMetrics().density;
        setFramed(!host.effect().isNone());
        // Without a frame the sheet goes on past the screen: no edge of it bends the wallpaper.
        glass.setOpen(!framed);
        float radiusPx = !framed ? 0f : look == null ? 24f * density : PaneGlass.radiusPx(look, density);
        boolean slab = look != null && com.termux.app.chrome.HomeCardSkin.glassWorn(look,
            look.widgetFrameReady(), asks) && (framed ? PaneGlass.apply(look, this, glass, radiusPx)
            // The veil is the sheet's one colour.
            : PaneGlass.applyUntinted(look, this, glass, 0f));
        if (!slab) PaneGlass.apply(null, this, glass, radiusPx);
        slabWorn = slab;
        if (look != null) liveBlurDp = look.spec().blurDp;
        syncLiveGlass();
        themePalette = AssistantUi.Palette.read(this);
        window = framed ? null : windowGround();
        // The pane's roles on the page's ink polarity: a terminal's, or in a frame a Home widget's card's.
        // An effect's screen is a dark one, as its case is the same in light and dark.
        com.termux.app.chrome.PageEffect effect = host.effect();
        boolean dark = !effect.isNone() || (window != null ? window.pale
            : AssistantInk.darkSide(themePalette, look == null ? null : look.widgetPolarity()));
        AssistantUi.Palette dressed = AssistantInk.onScreen(AssistantInk.onSide(themePalette, dark), effect);
        screen.wear(effect.style, effect.amount);
        cabinet.wear(effect, radiusPx);
        setPaneShape(radiusPx, framed);
        if (slab && framed) rim.apply(this, true, radiusPx, look);
        else rim.clear(this);
        if (framed) {
            host.ground(android.graphics.Color.TRANSPARENT);
            measureInk(look, slab, dark, radiusPx, dressed);
        } else {
            layGround(!PaneGlass.isActive(look) || asks.outlineText || asks.highContrast, dark, dressed);
        }
        if (!AssistantInk.same(palette, dressed)) {
            palette = dressed;
            controller.applyPalette(palette);
        }
        // Also for the theme's own roles, which the Dock's ink is laid over.
        if (controller != null) dressField();
    }

    /** A terminal's ground where the page lies, as last asked; null in a frame, and where there are no windows. */
    @Nullable private com.termux.app.tiling.desktop.WindowGround window;

    @Nullable
    private com.termux.app.tiling.desktop.WindowGround windowGround() {
        skin.place(this);
        return host.windowGround(new android.graphics.Rect(skin.rect()), themePalette.surface, themePalette.onSurface);
    }

    /**
     * What a window's ground is made of may have moved: the wallpaper, the terminals' colours, or what nobody may read
     * while the page slides in. Asks for it again, and dresses the page only where it did.
     */
    public void groundMayHaveMoved() {
        if (inDock != null || framed || themePalette == null) return;
        if (!java.util.Objects.equals(window, windowGround())) applyStyle(style);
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
        skin.syncLive(glass, slabWorn, attached && isShown(), liveBlurDp);
        if (!framed && inDock == null) layVeil();
    }

    /**
     * The ground of the page as a sheet: a window's, or whole ({@code solid}) where no wallpaper shows and for who asked
     * Android for contrast. Its words are held to read on it ({@link AssistantInk#reads}).
     */
    private void layGround(boolean solid, boolean dark, @NonNull AssistantUi.Palette dressed) {
        int ground = window != null ? window.colour : com.termux.app.chrome.HomeCardSkin.card(getContext(), dark);
        if (solid || window == null) ground |= 0xFF000000;
        if (android.graphics.Color.alpha(ground) == 255) AssistantInk.apart(dressed, ground);
        if (window != null) AssistantInk.reads(dressed, solid ? ground : window.face, dark, window.target);
        if (solidColor != android.graphics.Color.TRANSPARENT || solidEdge || getBackground() != null) {
            solidColor = android.graphics.Color.TRANSPARENT;
            solidEdge = false;
            solidRadiusPx = -1f;
            setBackground(null);
        }
        glass.setEvenOut(null);
        if (ground != veilColor || veilRadiusPx != 0f) {
            veilColor = ground;
            veilRadiusPx = 0f;
            veil.setBackgroundColor(ground);
        }
        layVeil();
        // All clear is a ground too, where the host takes transparent for none.
        host.ground(android.graphics.Color.alpha(ground) == 0 ? 0x00FFFFFF : ground);
    }

    /**
     * The screen lays the page's ground under the page too ({@link PageHost#ground}): where the glass lets that through,
     * without Blur or with Live blur's picture, it is there already, and a second one would make the page darker than a
     * window.
     */
    private void layVeil() {
        boolean shown = android.graphics.Color.alpha(veilColor) == 255 || slabWorn && glass.hidesGround();
        // Not gone: a live picture is ready inside a pre-draw, and the veil leaves in that same frame, without a layout.
        int visibility = shown ? VISIBLE : INVISIBLE;
        if (veil.getVisibility() != visibility) veil.setVisibility(visibility);
    }

    /**
     * Dresses the card as a Home widget's is where it is laid out
     * ({@link com.termux.app.chrome.HomeCardSkin#solve}): on glass, the card's lift and the veil
     * that holds its weakest text to the body target over the wallpaper under it (ADR 0014), and
     * the slab's even-out; on the solid card, the widget card with its rim where it would vanish.
     * Memoised by the band on the rect; asked on a dress pass and when the pane moves, never per
     * frame.
     */
    private void measureInk(@Nullable com.termux.app.chrome.LookGlassStyle look, boolean slab,
                            boolean dark, float radiusPx, @NonNull AssistantUi.Palette dressed) {
        int card = com.termux.app.chrome.HomeCardSkin.card(getContext(), dark);
        // On the solid card the bubbles must read apart from it; the dress below rebinds on change.
        AssistantInk.apart(dressed, card);
        skin.solve(this, look == null ? null : look.onAssistant(), glass, slab, card,
            look == null ? android.graphics.Color.TRANSPARENT : look.paneGlassTintColor(),
            dressed.onSurfaceVariant, dressed.primary);
        int fill = host.effect().isNone() || AssistantInk.isNight(themePalette) ? skin.fill()
            : AssistantInk.screenVeil(skin.fill(), card);
        boolean edge = skin.edgeRim();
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
        if (w > 0 && h > 0 && inDock == null) post(() -> applyStyle(style));
    }

    /**
     * Whether a sideways swipe that starts at the screen point ({@code rawX}, {@code rawY}) pages
     * the wall: anywhere on the page but over a view that scrolls sideways itself (a code block,
     * a message's files), which keeps it.
     */
    @Override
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

    /** The wall moves the page: the stars of an effect stay behind it. */
    @Override
    public void setTranslationX(float x) {
        super.setTranslationX(x);
        if (screen != null) screen.slide(x);
        if (sides) trimSides();
    }

    /** How much of the page's rim the wall's slide leaves showing. */
    @Override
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
        // The Dock it is open in rides the keyboard itself.
        if (inDock != null) return;
        int cut = Math.max(0, cutPx);
        setTravelBottomInsetPx(framed ? cut : 0);
        cabinet.setCutPx(cut);
        chat.setFootLiftPx(cut);
        checkKeyboard();
    }

    private final Runnable keyboardCheck = this::keyboardCheckNow;

    private void keyboardCheckNow() {
        controller.keyboardMayHaveChanged();
    }

    /** Asks, after the pass, whether the keyboard went down under a focused field; nothing is posted without one. */
    private void checkKeyboard() {
        if (controller != null && controller.watchesKeyboard()) post(keyboardCheck);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (inDock != null) {
            chat.layout(0, 0, r - l, b - t);
            checkKeyboard();
            return;
        }
        super.onLayout(changed, l, t, r, b);
        stretch();
        checkKeyboard();
    }

    /** The screen's edges from the page's own, px, in the order left, top, right, bottom; and what they were at the last look. */
    private final int[] past = new int[4], pastSeen = new int[4];
    private final int[] origin = new int[2], rootOrigin = new int[2];
    /** The screen goes on beside the page: a Dock stands there, or a camera. */
    private boolean sides;
    private final android.graphics.Rect trim = new android.graphics.Rect();
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener moved = () -> {
        readPast();
        if (!framed && inDock == null && !java.util.Arrays.equals(past, pastSeen)) stretch();
    };

    private void readPast() {
        View root = getRootView();
        com.termux.app.chrome.GlassAnchor.layoutOriginOnScreen(this, origin, rootOrigin);
        int left = origin[0] - rootOrigin[0], top = origin[1] - rootOrigin[1];
        past[0] = Math.max(0, left);
        past[1] = Math.max(0, top);
        past[2] = Math.max(0, root.getWidth() - left - getWidth());
        past[3] = Math.max(0, root.getHeight() - top - getHeight());
    }

    /** Lays the sheet from one end of the screen to the other, past the page's own edges; within them while it is framed. */
    private void stretch() {
        if (framed) java.util.Arrays.fill(past, 0);
        else readPast();
        System.arraycopy(past, 0, pastSeen, 0, 4);
        int w = getWidth() + past[0] + past[2], h = getHeight() + past[1] + past[3];
        for (View each : new View[] {glass, veil, dim}) {
            if (each.getVisibility() == GONE) continue;
            each.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            each.layout(-past[0], -past[1], getWidth() + past[2], getHeight() + past[3]);
        }
        sides = past[0] > 0 || past[2] > 0;
        trimSides();
    }

    /** On its way over the wall the sheet lets go of what is beside the page, which is the next page's. */
    private void trimSides() {
        int by = Math.round(Math.abs(getTranslationX())), w = getWidth() + past[0] + past[2], h = getHeight() + past[1] + past[3];
        trim.set(Math.min(by, past[0]), 0, w - Math.min(by, past[2]), h);
        boolean cuts = sides && by > 0;
        glass.setClipBounds(cuts ? trim : null);
        veil.setClipBounds(cuts ? trim : null);
        dim.setClipBounds(cuts ? trim : null);
    }

    private final android.graphics.Path underCard = new android.graphics.Path();
    private final int[] corner = new int[2];

    /** Through a card's glass the ground is seen, and none of the chat's words: they would be read among the card's own. */
    private void cutUnderCard(@Nullable android.graphics.RectF inWindow, float cornerPx) {
        underCard.rewind();
        if (inWindow != null) {
            getLocationInWindow(corner);
            underCard.addRoundRect(inWindow.left - corner[0], inWindow.top - corner[1], inWindow.right - corner[0], inWindow.bottom - corner[1],
                cornerPx, cornerPx, android.graphics.Path.Direction.CW);
        }
        invalidate();
    }

    @Override
    protected boolean drawChild(@NonNull android.graphics.Canvas canvas, View child, long drawingTime) {
        if (child != chat || underCard.isEmpty()) return super.drawChild(canvas, child, drawingTime);
        int whole = canvas.save();
        canvas.clipOutPath(underCard);
        boolean more = super.drawChild(canvas, child, drawingTime);
        canvas.restoreToCount(whole);
        return more;
    }

    private static final long SHADE_MS = 220L;

    /** A card is over the page: all of it but the field, which stands before it in the Dock, is darker. */
    private void shade(boolean shaded) {
        // There the card stands in the chat's place.
        if (inDock != null) return;
        if (shaded) {
            int colour = AssistantInk.shade(palette);
            dim.setBackground(framed ? AssistantUi.fill(colour, veilRadiusPx) : new android.graphics.drawable.ColorDrawable(colour));
            if (dim.getVisibility() != VISIBLE) dim.setAlpha(0f);
            dim.setVisibility(VISIBLE);
        }
        dim.animate().cancel();
        dim.animate().alpha(shaded ? 1f : 0f).setDuration(SHADE_MS).withEndAction(shaded ? null : () -> dim.setVisibility(INVISIBLE)).start();
    }

    /** The parents that cut the page at the wall's edges, while it is let past them. */
    private final java.util.List<ViewGroup> opened = new java.util.ArrayList<>();
    /** It is laid out past the wall's foot, for the way of the keyboard. */
    private boolean pastWall;
    private boolean inSight;

    /** See {@link #pastWall}. */
    void setPastWall(boolean past) {
        if (pastWall == past) return;
        pastWall = past;
        openParents();
    }

    /**
     * In sight, the sheet goes under Android's clock and to the screen's foot, and a page laid out past the wall shows
     * there; with it gone the parents cut their other pages again.
     */
    private void openParents() {
        if (!inSight || inDock != null || !pastWall && (framed || !framedKnown)) {
            for (ViewGroup each : opened) each.setClipChildren(true);
            opened.clear();
            return;
        }
        for (android.view.ViewParent at = getParent(); at instanceof ViewGroup; at = at.getParent()) {
            ViewGroup each = (ViewGroup) at;
            if (!each.getClipChildren()) continue;
            each.setClipChildren(false);
            opened.add(each);
        }
    }

    private void setFramed(boolean framed) {
        if (this.framed == framed && framedKnown) return;
        framedKnown = true;
        this.framed = framed;
        setClipChildren(framed);
        openParents();
        requestLayout();
    }

    @Override
    public boolean framed() {
        return framed;
    }

    @Nullable private AssistantFieldKeys fieldKeys;

    /** Whether one of the page's text fields holds focus, which is when the launcher's keyboard types into it. */
    @Override
    public boolean isTyping() {
        return chat.composer().isTyping() || controller != null && controller.cardField() != null;
    }

    /**
     * A character typed while nothing on the page has the focus, and Ctrl+V: it goes into the message field, which has the
     * focus from then on. False where that field is out of sight, as in a call, and for every other chord.
     */
    public boolean typesUnfocused(int codePoint, boolean ctrlDown) {
        android.widget.EditText field = chat.composer().field();
        boolean paste = ctrlDown && Character.toLowerCase(codePoint) == 'v';
        if (!paste && (ctrlDown || !Character.isValidCodePoint(codePoint) || Character.isISOControl(codePoint))) return false;
        if (controller.cardField() != null || !field.isShown() || !field.requestFocus()) return false;
        AssistantFieldKeys keys = (AssistantFieldKeys) typingKeys();
        if (paste) keys.paste();
        else keys.insert(new String(Character.toChars(codePoint)));
        return true;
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
                () -> controller.cardField() != null ? controller.cardField() : composer.isTyping() ? composer.field() : null,
                field -> { if (field == composer.field()) composer.submit(); },
                com.termux.app.terminal.ClipboardText.forContext(getContext()));
        }
        return fieldKeys;
    }

    @NonNull AssistantChatView chatForTest() {
        return chat;
    }

    @NonNull AssistantPageController controllerForTest() {
        return controller;
    }

    /** The wall is dropping this page for good. */
    public void destroy() {
        controller.release();
        if (host.dock() != null) host.dock().removeField(chat.composer());
    }

    @Override
    public void release() {
        destroy();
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

    /** False when there is nothing for Back to do. */
    public boolean handleBack() {
        return controller.handleBack();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (controller == null) return;
        // The pane's glass entry and blur frame follow the page's visibility, as a Home widget's.
        inSight = isVisible;
        openParents();
        if (isVisible != shownDressed) {
            shownDressed = isVisible;
            applyStyle(style);
        }
        // Gone for a picture of another place, and back before the screen draws: nobody left it.
        if (com.termux.app.window.AtOnce.on()) return;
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
        skin.watchSystem(getContext(), () -> applyStyle(style));
        getViewTreeObserver().addOnGlobalLayoutListener(moved);
        // A dress may have come before there was a window to read the theme from.
        applyStyle(style);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        getViewTreeObserver().removeOnGlobalLayoutListener(moved);
        inSight = false;
        openParents();
        skin.unwatchSystem();
        // Detached: the frame is put down and the slab gives its entry back; the next attach
        // dresses it again.
        skin.release(glass);
        controller.onHidden();
    }
}
