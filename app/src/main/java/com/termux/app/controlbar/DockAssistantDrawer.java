package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.DockAssistant.Tap;
import com.termux.app.controlbar.DockAssistantLayout.Shows;
import com.termux.app.page.ModelMark;
import com.termux.app.page.PageDock;
import com.termux.app.tiling.PaneMarkLook;

import java.util.function.Supplier;

/**
 * The Dock's Assistant widget: the text field of its page, which turns into the job, the question and the answer. What
 * of that it shows is its size's to say ({@link DockItemForm}), and where ({@link DockAssistantLayout}).
 */
final class DockAssistantDrawer {

    private static final float LINE_SP = 15f, SMALL_SP = 13f, TITLE_SP = 20f, WORD_SP = 13.5f, CODE_SP = 14f, ANSWER_SP = 14f, PILL_SP = 14f, PATH_SP = 13f;
    /** Each one's line, as a share of its size. */
    private static final float LEAD = 1.27f, TITLE_LEAD = 1.35f;
    /** Of the ink: a plate, a button on it or one of the answers, a press, quiet words. */
    private static final int PLATE = 26, KEY = 36, PRESS = 30, QUIET = 184;
    private static final float CORNER_DP = 24f, PILL_PAD_DP = 12f, FOLDER_DP = 18f, ICON_DP = 21f;
    private static final float MARK_DP = 7f, MARK_HALO_DP = 1.5f;
    /** On a light bar the check is this much darker. */
    private static final float DARKER = .42f;
    /** Another picture of it comes in over so long. */
    static final long COMES_MS = 180L;
    private static final long MINUTE_MS = 60_000L;
    /** As many lines as the words take. */
    private static final int ANY = Integer.MAX_VALUE;

    /** The glyphs of its buttons. */
    static final class Art {
        @Nullable final Drawable mic, stop, up, chats, folder;

        Art(@Nullable Drawable mic, @Nullable Drawable stop, @Nullable Drawable up, @Nullable Drawable chats, @Nullable Drawable folder) {
            this.mic = mic;
            this.stop = stop;
            this.up = up;
            this.chats = chats;
            this.folder = folder;
        }
    }

    @NonNull private final BarDrawKit kit;
    @NonNull private final Context context;
    @NonNull private final ToolDrawer tools;
    @NonNull private final Art art;
    /** What the model's mark is drawn with. */
    @NonNull private final DockModelDrawer model;
    @NonNull private final Supplier<DockAssistantSign> signs;
    /** Null until it is first needed, and while nobody gives one: its place is empty then. {@link #rests}: the one of a field with nothing going on. */
    @Nullable private DockAssistantSign sign, rests;
    /** The sign of what goes on moves by itself, over the bar while that is at rest, or else with the bar. */
    @NonNull private final View bar;
    @NonNull private final DockSignView signView;
    @NonNull private final SignTurn signTurn;
    /** Where the bar drew it last, in what colours, the dot's with it (0: none); and whether this draw of the bar did. */
    @NonNull private final RectF signAt = new RectF();
    private int signLit, dotLit, dotUnder;
    private boolean drawing, apart, signDrawn;
    private float barTop;
    @NonNull private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final FittedWords.Measure measure = new FittedWords.Measure(paint);
    @NonNull private final DockAssistantLayout layout = new DockAssistantLayout();
    @NonNull private final DockAssistantLayout.Words words = new DockAssistantLayout.Words();
    @NonNull private final Block line = new Block(), body = new Block(), command = new Block(), said = new Block();
    @NonNull private final Supplier<Typeface> serif;
    @NonNull private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    @NonNull private DockAssistant value = DockAssistant.REST;
    /** When the picture it shows came; and what pressed. */
    private long came = Long.MIN_VALUE;
    @Nullable private Tap pressed;
    private long minutes = -1L;
    @NonNull private String minutesSaid = "";

    /** {@code signs} gives a sign, or null; {@code serif}: what is asked is written in it. */
    DockAssistantDrawer(@NonNull BarDrawKit kit, @NonNull View bar, @NonNull ToolDrawer tools, @NonNull Art art, @NonNull DockModelDrawer model,
                        @NonNull Supplier<Typeface> serif, @NonNull Supplier<DockAssistantSign> signs) {
        this.kit = kit;
        this.bar = bar;
        context = bar.getContext();
        signView = new DockSignView(bar, this::paintApart);
        signTurn = new SignTurn(context, this::step);
        this.tools = tools;
        this.art = art;
        this.model = model;
        this.serif = serif;
        this.signs = signs;
    }

    @NonNull
    DockAssistant value() {
        return value;
    }

    void set(@NonNull DockAssistant next, long now) {
        boolean another = next.state != value.state || (next.ask == null ? value.ask != null
            : value.ask == null || next.ask.message != value.ask.message || next.ask.step != value.ask.step);
        value = next;
        // Held still, it asks for nothing: what may move now is heard with the job's next step.
        signTurn.read();
        if (another) {
            // With animations off a change is there at once.
            came = signTurn.isStill() ? Long.MIN_VALUE : now;
            pressed = null;
        }
        // From what it was to what it is: the draw gives the colours.
        turn(now, colour(signState()));
    }

    /** The finger is on {@code tap}, or on nothing of it; whether that changes the picture. */
    boolean press(@Nullable Tap tap) {
        if (pressed == tap) return false;
        pressed = tap;
        return true;
    }

    private void turn(long now, int lit) {
        if (sign == null) sign = signs.get();
        if (sign != null) sign.show(signState(), lit, now, signTurn.isStill());
    }

    /** The bar came on screen or left it; whether it is then to be drawn. */
    boolean setVisible(boolean visible) {
        signTurn.setSeen(visible);
        return visible && !signAt.isEmpty();
    }

    /** The bar left its window. */
    void release() {
        signTurn.setSeen(false);
        signAt.setEmpty();
        signView.hide();
    }

    /** The bar moved, faded or was cut. */
    void barMoved() {
        signView.follow();
    }

    /**
     * Around the bar's own draw, as it stands on screen: its items begin {@code barTop} under its top. {@code rests}: none
     * of them is on its way, so the sign may stand over the bar.
     */
    void beginDraw(boolean rests, float barTop) {
        drawing = true;
        signDrawn = false;
        apart = rests && signView.stands();
        this.barTop = barTop;
    }

    void endDraw(boolean rests, long now) {
        drawing = false;
        if (!signDrawn) {
            signAt.setEmpty();
            signTurn.drawn(null, now);
        } else if (rests && !apart && sign != null && sign.waitAt(now) != DockAssistantSign.STILL) {
            signView.standSoon();
        }
        if (!signDrawn || !apart) signView.hide();
    }

    private void step() {
        if (apart) signView.step();
        else bar.invalidate();
    }

    private void paintApart(@NonNull Canvas canvas, float middle, long now) {
        canvas.translate(middle - signAt.centerX(), middle - signAt.centerY());
        paintSign(canvas, now);
    }

    private void paintSign(@NonNull Canvas canvas, long now) {
        turn(now, signLit);
        drawSign(canvas, signAt, sign, now);
        if (dotLit != 0) drawDot(canvas, signAt, dotLit, dotUnder);
        signTurn.drawn(sign, now);
    }

    @NonNull
    private State signState() {
        return value.ask != null ? State.ASKS : value.state;
    }

    /** The state's colour on this bar; on a display, the display's. */
    private int colour(@NonNull State state) {
        if (kit.glow != 0) return kit.accent;
        switch (state) {
            case ASKS: return value.ask != null && value.ask.loses ? AskInk.loses(pale()) : AskInk.waits(pale());
            case FAILED: return AskInk.loses(pale());
            case DONE: return pale() ? PaneMarkLook.FINISHED_RING : ColorUtils.blendARGB(PaneMarkLook.FINISHED_RING, 0xFF000000, DARKER);
            case WORKS: return kit.accent;
            default: return ColorUtils.blendARGB(kit.ink, kit.accent, .35f);
        }
    }

    /** The bar's ink is light, so what is under it is dark. */
    private boolean pale() {
        return ColorUtils.calculateLuminance(kit.ink) >= .4;
    }

    private int ofInk(int alpha) {
        return ColorUtils.setAlphaComponent(kit.ink, alpha);
    }

    private int accentInk() {
        return ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(kit.accent, 255)) > .35
            ? ColorUtils.blendARGB(kit.accent, 0xFF000000, .82f) : ColorUtils.blendARGB(kit.accent, 0xFFFFFFFF, .82f);
    }

    /** In how many ms all but its sign looks another way, as {@link DockAssistantSign#waitAt} says it. */
    long waitAt(long now) {
        if (comes(now) < 1f) return 0L;
        // The minutes go on where nothing else moves.
        if (value.state != State.WORKS || value.sinceMs <= 0L || layout.title.isEmpty()) return DockAssistantSign.STILL;
        return MINUTE_MS - Math.floorMod(System.currentTimeMillis() - value.sinceMs, MINUTE_MS);
    }

    private float comes(long now) {
        return came == Long.MIN_VALUE ? 1f : Math.max(0f, Math.min(1f, (now - came) / (float) COMES_MS));
    }

    // ------------------------------------------------------------------------------- what it shows, and where

    @NonNull
    private Shows shows(@NonNull DockAssistant now, @NonNull DockItemForm.Form form, @NonNull RectF cell) {
        if (now.ask != null) return holds(now, form, cell) ? Shows.ASKS : Shows.WAITS;
        // With a question put off a widget that has the field keeps it, and only its cursor is marked.
        if (now.state == State.ASKS || now.waits && now.state == State.REST && !hasField(form)) return Shows.WAITS;
        return now.state == State.REST ? Shows.REST : now.state == State.WORKS ? Shows.WORKS : Shows.ENDED;
    }

    private static boolean hasField(@NonNull DockItemForm.Form form) {
        return form != DockItemForm.Form.ASSISTANT_SIGN && form != DockItemForm.Form.ASSISTANT_TALL;
    }

    /** Whether a widget of {@code form} in {@code cell} asks {@code now}'s question itself: all of it is there to read, and its answers. */
    boolean holds(@NonNull DockAssistant now, @NonNull DockItemForm.Form form, @NonNull RectF cell) {
        if (now.ask == null || now.ask.whole || !now.ask.above) return false;
        if (form != DockItemForm.Form.ASSISTANT_CARD && form != DockItemForm.Form.ASSISTANT_FULL) return false;
        measure(now, form, cell);
        return DockAssistantLayout.holds(form, cell, kit.density, words);
    }

    private float width(@NonNull String said, float sp, @NonNull Typeface face) {
        return said.isEmpty() ? 0f : (float) Math.ceil(measure.width(said, kit.sp(sp), face));
    }

    private void measure(@NonNull DockAssistant now, @NonNull DockItemForm.Form form, @NonNull RectF cell) {
        DockAssistantLayout.Words w = words;
        w.line = kit.sp(LINE_SP) * LEAD;
        w.small = kit.sp(SMALL_SP) * LEAD;
        w.title = kit.sp(TITLE_SP) * TITLE_LEAD;
        w.asked = !now.asked.isEmpty();
        w.under = !under(now, form).isEmpty();
        w.count = width(now.count, PILL_SP, regular);
        w.time = width(minutes(now), PILL_SP, regular);
        w.folder = now.folder.isEmpty() ? 0f : width(now.folder, PATH_SP, Typeface.MONOSPACE) + kit.dp(2f * PILL_PAD_DP + FOLDER_DP + 7f);
        w.model = now.model.isEmpty() ? 0f : width(now.model, PILL_SP, medium) + kit.dp(2f * PILL_PAD_DP) + markRoom(now.model);
        if (form == DockItemForm.Form.ASSISTANT_TALL) {
            w.line = kit.sp(WORD_SP) * LEAD * line.linesOf(now.word(context), WORD_SP, medium, cell.width() - kit.dp(8f), 2);
        }
        w.says = 1;
        boolean half = form == DockItemForm.Form.ASSISTANT_HALF;
        if (now.ask == null && (half && now.state == State.WORKS || now.state == State.DONE || now.state == State.FAILED)) {
            boolean typed = now.typed && now.state == State.WORKS;
            w.says = said.linesOf(now.line(context), typed ? CODE_SP : LINE_SP, typed ? Typeface.MONOSPACE : now.state == State.WORKS ? medium : regular,
                DockAssistantLayout.saysRoom(half, cell.width(), kit.density), DockAssistantLayout.MOST);
        }
        DockAssistant.Ask ask = now.ask;
        if (ask == null) return;
        w.takes = width(ask.takes, SMALL_SP, regular);
        w.refuse = width(ask.no, ANSWER_SP, medium);
        w.run = width(ask.yes, ANSWER_SP, medium);
        w.always = width(ask.always, ANSWER_SP, medium);
        w.command = command.linesOf(ask.what, CODE_SP, ask.typed ? Typeface.MONOSPACE : regular,
            DockAssistantLayout.commandRoom(cell.width(), kit.density, w.takes), ANY);
    }

    /** For the mark of the model called {@code name}, where the bar was told of that one. */
    private float markRoom(@NonNull String name) {
        DockModel told = model.model();
        return told.state == PageDock.Model.NONE || !told.name.equals(name) ? 0f : kit.dp(ModelMark.SIDE_DP + 6f);
    }

    /** The small line under what it does: how far it is, or in the large ones what that runs; and where a question is that stands elsewhere. */
    @NonNull
    private String under(@NonNull DockAssistant now, @NonNull DockItemForm.Form form) {
        if (now.ask != null) return now.ask.above ? context.getString(R.string.dock_assistant_above) : "";
        return now.state != State.WORKS ? "" : form == DockItemForm.Form.ASSISTANT_HALF ? now.count : now.runs;
    }

    /** How long it is at it, from the first whole minute on. */
    @NonNull
    private String minutes(@NonNull DockAssistant now) {
        long gone = now.state != State.WORKS || now.sinceMs <= 0L ? 0L : Math.max(0L, (System.currentTimeMillis() - now.sinceMs) / MINUTE_MS);
        if (gone != minutes) {
            minutes = gone;
            minutesSaid = gone <= 0L ? "" : context.getString(R.string.dock_assistant_minutes, (int) gone);
        }
        return minutesSaid;
    }

    private void place(@NonNull DockAssistant now, @NonNull DockItemForm.Form form, @NonNull RectF cell) {
        Shows shows = shows(now, form, cell);
        measure(now, form, cell);
        layout.place(form, shows, cell, kit.density, words);
    }

    /** What a finger at ({@code x}, {@code y}) is on, in a widget {@code widthDp} by {@code lines}. */
    @NonNull
    Tap tapAt(@NonNull RectF cell, float widthDp, int lines, float x, float y) {
        if (isLow(cell)) return Tap.ELSEWHERE;
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.ASSISTANT, widthDp, lines);
        place(value, form, cell);
        Tap tap = layout.tapAt(x, y);
        if (!value.waits || value.ask != null || value.state != State.REST || !hasField(form) || tap != Tap.FIELD && tap != Tap.ELSEWHERE) return tap;
        // The marked cursor leads to the question that was put off, the rest to the field it names.
        return x <= layout.sign.right + kit.dp(5f) && Math.abs(y - layout.sign.centerY()) <= kit.dp(24f) ? Tap.ELSEWHERE : Tap.FIELD;
    }

    /** The buttons it has now, for who cannot see them; {@code out} takes where one stands. */
    @NonNull
    java.util.List<Tap> taps(@NonNull RectF cell, float widthDp, int lines) {
        java.util.List<Tap> there = new java.util.ArrayList<>();
        if (isLow(cell)) return there;
        place(value, DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.ASSISTANT, widthDp, lines), cell);
        for (Tap each : Tap.values()) {
            if (each == Tap.ELSEWHERE || each == Tap.JOB) continue;
            RectF at = layout.rectOf(each);
            if (!at.isEmpty() && layout.tapAt(at.centerX(), at.centerY()) == each) there.add(each);
        }
        return there;
    }

    /** What a tap on the widget itself is for, aimed at no button. */
    @NonNull
    Tap main(@NonNull RectF cell, float widthDp, int lines) {
        if (isLow(cell)) return Tap.ELSEWHERE;
        place(value, DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.ASSISTANT, widthDp, lines), cell);
        return layout.rest();
    }

    /** Where {@code tap} stood when {@link #taps} or the last tap was asked for. */
    @NonNull
    RectF rectOf(@NonNull Tap tap) {
        return layout.rectOf(tap);
    }

    @NonNull
    String nameOf(@NonNull Tap tap) {
        DockAssistant.Ask ask = value.ask;
        switch (tap) {
            case FIELD: return context.getString(R.string.assistant_composer_hint);
            case TALK: return context.getString(R.string.assistant_dictate);
            case STOP: return context.getString(R.string.assistant_stop);
            case CHATS: return context.getString(R.string.assistant_chats_button);
            case FOLDER: return context.getString(R.string.assistant_folder_pill, value.folder);
            case MODEL: return value.model;
            case REFUSE: return ask == null ? "" : ask.no;
            case RUN: return ask == null ? "" : ask.yes;
            case ALWAYS: return ask == null ? "" : ask.always;
            default: return value.spoken(context);
        }
    }

    /** A cell of the top bar. */
    private boolean isLow(@NonNull RectF cell) {
        return cell.height() < kit.dp(DockAssistantLayout.LOW_DP);
    }

    // ------------------------------------------------------------------------------- the picture

    /**
     * {@code grouped}: it stands on a plate with others, or on a display, and draws none of its own; {@code idle}: as it is
     * with nothing going on, for the editor.
     */
    void draw(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form, boolean grouped, boolean idle, long now) {
        if (cell.isEmpty()) return;
        // The bar's inks may have changed since it was told.
        if (!idle) turn(now, colour(signState()));
        if (rests == null) rests = signs.get();
        if (rests != null) rests.show(State.REST, colour(State.REST), now, true);
        DockAssistant shown = idle ? DockAssistant.REST.next(value.folder, value.model) : value;
        DockAssistantSign own = idle ? rests : sign;
        int saved = canvas.save();
        canvas.clipRect(cell);
        if (isLow(cell)) {
            drawLow(canvas, cell, form, shown, own, now);
            canvas.restoreToCount(saved);
            return;
        }
        place(shown, form, cell);
        Shows shows = shows(shown, form, cell);
        boolean plain = grouped || kit.glow != 0;
        if (!plain && !layout.plate.isEmpty()) plate(canvas, layout.plate, corner(), ofInk(PLATE));
        if (!plain && !layout.chats.isEmpty()) plate(canvas, layout.chats, layout.chats.height() / 2f, ofInk(PLATE));
        if (!idle && pressed != null) drawPress(canvas, grouped);
        float comes = idle ? 1f : comes(now);
        int layer = comes < 1f ? canvas.saveLayerAlpha(cell.left, cell.top, cell.right, cell.bottom, Math.round(255f * comes)) : -1;
        switch (shows) {
            case ASKS: drawAsks(canvas, shown); break;
            case ENDED: drawEnded(canvas, shown, form); break;
            case REST: drawRest(canvas, shown, form); break;
            default: drawJob(canvas, shown, form, shows); break;
        }
        if (layer >= 0) canvas.restoreToCount(layer);
        // The sign goes from one shape to the next by itself.
        boolean twoSigns = !layout.bodySign.isEmpty(), dot = !idle && value.waits && value.ask == null && value.state != State.ASKS;
        drawOwn(canvas, twoSigns ? layout.bodySign : layout.sign, own, dot && !twoSigns, now);
        if (twoSigns && rests != null) drawSign(canvas, layout.sign, rests, now);
        if (twoSigns && dot) drawDot(canvas, layout.sign, dotColour(), kit.haloBacking());
        canvas.restoreToCount(saved);
    }

    private float corner() {
        return Math.min(kit.dp(CORNER_DP), layout.plate.height() / 2f);
    }

    private void plate(@NonNull Canvas canvas, @NonNull RectF at, float corner, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawRoundRect(at, corner, corner, paint);
    }

    private void drawPress(@NonNull Canvas canvas, boolean grouped) {
        RectF at = layout.rectOf(pressed);
        if (at.isEmpty() || pressed == Tap.ELSEWHERE && !layout.chats.isEmpty()) return;
        boolean whole = at == layout.plate;
        if (whole && grouped) return;
        plate(canvas, at, whole ? corner() : at.height() / 2f, ofInk(PRESS));
    }

    /** The sign of the widget, and the {@code dot} on it: what goes on, which moves by itself where the bar is on screen, or the one at rest. */
    private void drawOwn(@NonNull Canvas canvas, @NonNull RectF at, @Nullable DockAssistantSign own, boolean dot, long now) {
        int lit = dot ? dotColour() : 0, under = dot ? kit.haloBacking() : 0;
        if (!drawing || own == null || own != sign || at.isEmpty()) {
            drawSign(canvas, at, own, now);
            if (dot) drawDot(canvas, at, lit, under);
            return;
        }
        signAt.set(at);
        signLit = colour(signState());
        dotLit = lit;
        dotUnder = under;
        signDrawn = true;
        if (apart) signView.show(at.centerX(), barTop + at.centerY());
        else paintSign(canvas, now);
    }

    private void drawSign(@NonNull Canvas canvas, @NonNull RectF at, @Nullable DockAssistantSign shown, long now) {
        if (shown != null && !at.isEmpty()) shown.draw(canvas, at.centerX(), at.centerY(), at.width(), now);
    }

    /** What was put off still waits: beside the cursor's head. */
    private void drawDot(@NonNull Canvas canvas, @NonNull RectF sign, int colour, int under) {
        if (sign.isEmpty()) return;
        float r = kit.dp(MARK_DP) / 2f, x = sign.centerX() + Math.max(.3f * sign.width(), r), y = sign.centerY() - .32f * sign.height();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(under);
        canvas.drawCircle(x, y, r + kit.dp(MARK_HALO_DP), paint);
        paint.setColor(colour);
        canvas.drawCircle(x, y, r, paint);
    }

    private int dotColour() {
        return kit.glow != 0 ? kit.accent : AskInk.waits(pale());
    }

    /** In the top bar: the sign and a word, in the middle of their cell. */
    private void drawLow(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form, @NonNull DockAssistant now, @Nullable DockAssistantSign own, long time) {
        float side = Math.min(kit.dp(DockAssistantLayout.SIGN_DP), cell.height() - kit.dp(4f)), gap = kit.dp(7f);
        String said = form == DockItemForm.Form.ASSISTANT_SIGN ? "" : FittedWords.cut(measure, now.words(context), Math.max(0f, cell.width() - side - gap - kit.dp(12f)),
            kit.sp(BarType.READING_SP), kit.readingFace, FittedWords.Cut.END);
        float text = said.isEmpty() ? 0f : gap + measure.width(said, kit.sp(BarType.READING_SP), kit.readingFace);
        float left = cell.centerX() - (side + text) / 2f;
        kit.scratch.set(left, cell.centerY() - side / 2f, left + side, cell.centerY() + side / 2f);
        drawOwn(canvas, kit.scratch, own, now.waits && now.state != State.ASKS, time);
        if (text > 0f) write(canvas, said, left + side + gap, cell.centerY(), BarType.READING_SP, kit.readingFace, kit.ink);
    }

    private void drawRest(@NonNull Canvas canvas, @NonNull DockAssistant now, @NonNull DockItemForm.Form form) {
        if (form == DockItemForm.Form.ASSISTANT_TALL) {
            line.draw(canvas, layout.line, now.word(context), WORD_SP, medium, kit.ink, 2, true);
            return;
        }
        if (form == DockItemForm.Form.ASSISTANT_SIGN) return;
        one(canvas, layout.line, now.line(context), LINE_SP, regular, ofInk(QUIET));
        drawButton(canvas, art.mic, true);
        if (!layout.title.isEmpty()) one(canvas, layout.title, context.getString(R.string.assistant_empty_heading), TITLE_SP, serif.get(), kit.ink);
        drawChats(canvas);
        pill(canvas, layout.folder, now.folder, true);
        pill(canvas, layout.model, now.model, false);
    }

    /** What it does, or that it waits where the question itself stands over the Dock's rows. */
    private void drawJob(@NonNull Canvas canvas, @NonNull DockAssistant now, @NonNull DockItemForm.Form form, @NonNull Shows shows) {
        if (form == DockItemForm.Form.ASSISTANT_SIGN) return;
        boolean waits = shows == Shows.WAITS;
        String says = waits ? context.getString(R.string.dock_assistant_needs) : now.line(context);
        if (form == DockItemForm.Form.ASSISTANT_TALL) {
            line.draw(canvas, layout.line, waits ? says : now.word(context), WORD_SP, medium, kit.ink, 2, true);
            return;
        }
        boolean typed = !waits && now.typed, card = form == DockItemForm.Form.ASSISTANT_CARD || form == DockItemForm.Form.ASSISTANT_FULL;
        String under = under(now, form);
        RectF at = layout.line;
        boolean small = !layout.detail.isEmpty();
        Typeface face = typed ? Typeface.MONOSPACE : medium;
        if (small && card) {
            kit.scratch.set(at.left, layout.detail.top - words.line, at.right, layout.detail.top);
            at = kit.scratch;
        }
        if (form == DockItemForm.Form.ASSISTANT_HALF && !small) line.draw(canvas, at, says, typed ? CODE_SP : LINE_SP, face, kit.ink, lines(at), false);
        else one(canvas, at, says, typed ? CODE_SP : LINE_SP, face, kit.ink);
        if (small) one(canvas, layout.detail, under, SMALL_SP, card && !waits ? Typeface.MONOSPACE : regular, ofInk(QUIET));
        if (!layout.count.isEmpty()) one(canvas, layout.count, now.count, PILL_SP, regular, ofInk(QUIET));
        drawButton(canvas, waits ? art.up : art.stop, false);
        if (!layout.title.isEmpty()) one(canvas, layout.title, now.asked, TITLE_SP, serif.get(), kit.ink);
        if (!layout.time.isEmpty()) one(canvas, layout.time, minutes(now), PILL_SP, regular, ofInk(QUIET));
        if (!layout.body.isEmpty()) body.draw(canvas, layout.body, now.said, LINE_SP, regular, ofInk(QUIET), 2, false);
    }

    private int lines(@NonNull RectF at) {
        return Math.max(1, Math.round(at.height() / words.line));
    }

    private void drawEnded(@NonNull Canvas canvas, @NonNull DockAssistant now, @NonNull DockItemForm.Form form) {
        if (form == DockItemForm.Form.ASSISTANT_SIGN) return;
        if (form == DockItemForm.Form.ASSISTANT_TALL) {
            line.draw(canvas, layout.line, now.word(context), WORD_SP, medium, kit.ink, 2, true);
            return;
        }
        if (form == DockItemForm.Form.ASSISTANT_LINE) {
            one(canvas, layout.line, now.line(context), LINE_SP, regular, kit.ink);
            drawButton(canvas, art.up, false);
            return;
        }
        if (form == DockItemForm.Form.ASSISTANT_HALF) {
            line.draw(canvas, layout.line, now.line(context), LINE_SP, regular, kit.ink, lines(layout.line), false);
            drawButton(canvas, art.up, false);
            return;
        }
        if (!layout.title.isEmpty()) one(canvas, layout.title, now.asked, TITLE_SP, serif.get(), kit.ink);
        body.draw(canvas, layout.body, now.line(context), LINE_SP, regular, kit.ink, lines(layout.body), false);
        one(canvas, layout.line, context.getString(R.string.assistant_composer_hint), LINE_SP, regular, ofInk(QUIET));
        drawButton(canvas, art.mic, true);
        drawChats(canvas);
    }

    private void drawAsks(@NonNull Canvas canvas, @NonNull DockAssistant now) {
        DockAssistant.Ask ask = now.ask;
        if (ask == null) return;
        if (!layout.title.isEmpty()) one(canvas, layout.title, now.asked, TITLE_SP, serif.get(), kit.ink);
        command.draw(canvas, layout.command, ask.what, CODE_SP, ask.typed ? Typeface.MONOSPACE : regular, kit.ink, ANY, false);
        if (!layout.takes.isEmpty()) one(canvas, layout.takes, ask.takes, SMALL_SP, regular, kit.glow != 0 ? kit.ink : AskInk.loses(pale()));
        tools.drawIcon(canvas, art.stop, layout.button, kit.dp(18f), kit.ink);
        answer(canvas, layout.refuse, ask.no, ofInk(KEY), kit.ink);
        boolean glows = kit.glow != 0;
        answer(canvas, layout.run, ask.yes, ask.loses && !glows ? AskInk.loses(pale()) : kit.accent, ask.loses && !glows ? AskInk.onLoses(pale()) : accentInk());
        if (!layout.always.isEmpty()) answer(canvas, layout.always, ask.always, ofInk(KEY), kit.ink);
    }

    private void answer(@NonNull Canvas canvas, @NonNull RectF at, @NonNull String says, int fill, int ink) {
        plate(canvas, at, at.height() / 2f, fill);
        float text = measure.width(says, kit.sp(ANSWER_SP), medium);
        write(canvas, says, at.centerX() - text / 2f, at.centerY(), ANSWER_SP, medium, ink);
    }

    private void drawChats(@NonNull Canvas canvas) {
        if (!layout.chats.isEmpty()) tools.drawIcon(canvas, art.chats, layout.chats, kit.dp(23f), kit.ink);
    }

    /** {@code talks}: the microphone, on the accent; Stop has a plate, and the arrow none. */
    private void drawButton(@NonNull Canvas canvas, @Nullable Drawable icon, boolean talks) {
        RectF at = layout.button;
        if (at.isEmpty()) return;
        boolean filled = talks && kit.glow == 0;
        if (icon != art.up) plate(canvas, at, at.height() / 2f, filled ? kit.accent : ofInk(KEY));
        tools.drawIcon(canvas, icon, at, kit.dp(ICON_DP), filled ? accentInk() : icon == art.up ? ofInk(QUIET) : kit.ink);
    }

    /** Where the next question works, with its folder's glyph; or the model, with its mark. */
    private void pill(@NonNull Canvas canvas, @NonNull RectF at, @NonNull String says, boolean folder) {
        if (at.isEmpty() || says.isEmpty()) return;
        if (kit.glow == 0) plate(canvas, at, at.height() / 2f, ofInk(PLATE));
        float pad = kit.dp(PILL_PAD_DP), left = at.left + pad, right = at.right - pad;
        if (folder) {
            float side = kit.dp(FOLDER_DP);
            kit.scratch.set(left, at.centerY() - side / 2f, left + side, at.centerY() + side / 2f);
            tools.drawIcon(canvas, art.folder, kit.scratch, side, kit.ink);
            left += side + kit.dp(7f);
        } else if (markRoom(says) > 0f) {
            float half = kit.dp(ModelMark.SIDE_DP) / 2f;
            // How full the chat before is does not go for the next one.
            model.drawDot(canvas, right - half, at.centerY());
            right -= markRoom(says);
        }
        // Of a path the end says more than its beginning.
        float sp = folder ? PATH_SP : PILL_SP;
        Typeface face = folder ? Typeface.MONOSPACE : medium;
        String shown = FittedWords.cut(measure, says, Math.max(0f, right - left), kit.sp(sp), face, folder ? FittedWords.Cut.START : FittedWords.Cut.END);
        write(canvas, shown, left, at.centerY(), sp, face, kit.ink);
    }

    /** One line of {@code says}, cut to {@code at}. */
    private void one(@NonNull Canvas canvas, @NonNull RectF at, @NonNull String says, float sp, @NonNull Typeface face, int colour) {
        if (at.width() <= 0f || says.isEmpty()) return;
        write(canvas, FittedWords.cut(measure, says, at.width(), kit.sp(sp), face, FittedWords.Cut.END), at.left, at.centerY(), sp, face, colour);
    }

    private void write(@NonNull Canvas canvas, @NonNull String says, float left, float middle, float sp, @NonNull Typeface face, int colour) {
        paint.setTypeface(face);
        paint.setTextSize(kit.sp(sp));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawText(says, left, middle - (paint.descent() + paint.ascent()) / 2f, paint);
    }

    /** Words of more than one line, laid out once for the room they have. */
    private final class Block {
        @NonNull private String text = "";
        @Nullable private Typeface face;
        @Nullable private StaticLayout laid;
        private float size;
        private int wide, most;
        private boolean middle;
        @NonNull private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        private void lay(@NonNull String says, float sp, @NonNull Typeface face, int wide, int most, boolean middle) {
            float size = kit.sp(sp);
            if (laid != null && text.equals(says) && this.face == face && this.size == size && this.wide == wide && this.most == most && this.middle == middle) return;
            text = says;
            this.face = face;
            this.size = size;
            this.wide = wide;
            this.most = most;
            this.middle = middle;
            ink.setTypeface(face);
            ink.setTextSize(size);
            Paint.FontMetrics own = ink.getFontMetrics();
            laid = StaticLayout.Builder.obtain(says, 0, says.length(), ink, Math.max(1, wide)).setIncludePad(false).setMaxLines(most)
                .setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(size * LEAD - (own.descent - own.ascent), 1f)
                .setAlignment(middle ? Layout.Alignment.ALIGN_CENTER : Layout.Alignment.ALIGN_NORMAL).build();
        }

        int linesOf(@NonNull String says, float sp, @NonNull Typeface face, float wide, int most) {
            if (wide <= 0f) return most;
            // With an ellipsis it is as many as it may be; more than that is all the same.
            lay(says, sp, face, (int) wide, most, most != ANY);
            return laid == null ? 1 : laid.getLineCount();
        }

        void draw(@NonNull Canvas canvas, @NonNull RectF at, @NonNull String says, float sp, @NonNull Typeface face, int colour, int lines, boolean middle) {
            if (at.isEmpty() || says.isEmpty()) return;
            lay(says, sp, face, (int) at.width(), lines, middle);
            if (laid == null) return;
            ink.setColor(colour);
            int saved = canvas.save();
            canvas.translate(at.left, at.top + (at.height() - laid.getHeight()) / 2f);
            laid.draw(canvas);
            canvas.restoreToCount(saved);
        }
    }
}
