package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockAssistant.Tap;

/**
 * Where the parts of the Assistant's widget stand in its cell, by the form its size holds ({@link DockItemForm}) and by
 * what it does. Pure: the drawer draws these rectangles and a tap reads them, so a button is where it is drawn. Lengths
 * are px; an empty rectangle is a part that is not there.
 */
final class DockAssistantLayout {

    /** What it shows: a question with its answers is another picture than one that is only said to wait. */
    enum Shows { REST, WORKS, WAITS, ASKS, ENDED }

    /** How wide or tall its words are, px; the drawer measures them. */
    static final class Words {
        /** A line of what it does, one of the small print, and one of what was asked. */
        float line, small, title;
        float count, time, takes, folder, model, refuse, run, always;
        /** How many lines the command takes over the answers. */
        int command = 1;
        /** And its answer, or a step of more than a line, up to what one of its sizes shows. */
        int says = MOST;
        /** What was asked is known; and there are words for a second, smaller line. */
        boolean asked, under;
    }

    /** A cell under this is the top bar's: no plate and no button. */
    static final float LOW_DP = 38f;
    static final float SIGN_DP = 23f, BUTTON_DP = 38f, GAP_DP = 6f;
    private static final float SIDE_DP = 12f, INSIDE_DP = 14f, PILL_DP = 33f, BAR_DP = 42f, ANSWER_DP = 40f;
    /** The room its words keep beside a button. */
    private static final float LEAST_WORDS_DP = 56f;
    /** Beside an answer's own words. */
    private static final float ANSWER_SIDE_DP = 9f;
    /** Over two lines of words, in a widget of half the Dock. */
    private static final float HALF_BUTTON_DP = 36f;
    static final int MOST = 3;
    private static final float ENDED_LEFT_DP = SIDE_DP + SIGN_DP + 11f;

    /** What stands under the whole of it, or under its one bar; and the round button beside the field. */
    final RectF plate = new RectF(), chats = new RectF();
    final RectF sign = new RectF(), line = new RectF(), detail = new RectF(), count = new RectF();
    /** The microphone at rest, Stop at work, else the arrow to the chat. */
    final RectF button = new RectF();
    /** What was asked, and how long ago; and what was said. */
    final RectF title = new RectF(), time = new RectF(), body = new RectF(), bodySign = new RectF();
    final RectF folder = new RectF(), model = new RectF();
    final RectF command = new RectF(), takes = new RectF(), refuse = new RectF(), run = new RectF(), always = new RectF();
    private final RectF[] all = {plate, chats, sign, line, detail, count, button, title, time, body, bodySign, folder, model, command, takes,
        refuse, run, always};
    /** Its button is an arrow, which does what the rest of the widget does. */
    private boolean opens;
    /** It has room for the step. */
    private boolean says;
    private Shows shows = Shows.REST;
    private boolean card;
    private float d;

    void place(@NonNull DockItemForm.Form form, @NonNull Shows what, @NonNull RectF cell, float density, @NonNull Words w) {
        for (RectF each : all) each.setEmpty();
        d = density;
        shows = what;
        card = form == DockItemForm.Form.ASSISTANT_CARD || form == DockItemForm.Form.ASSISTANT_FULL;
        says = card || form == DockItemForm.Form.ASSISTANT_LINE || form == DockItemForm.Form.ASSISTANT_HALF;
        opens = what == Shows.WAITS || what == Shows.ENDED && !card;
        if (cell.isEmpty()) return;
        switch (form) {
            case ASSISTANT_LINE:
                plate.set(cell);
                bar(cell, w, w.count > 0f && cell.width() > 260f * d);
                break;
            case ASSISTANT_TALL: {
                plate.set(cell);
                float words = w.line, gap = GAP_DP * d, side = Math.min(48f * d, Math.min(cell.width() - 16f * d, cell.height() - words - gap - 14f * d));
                if (side < SIGN_DP * d) {
                    // Its word has no room at this size of type: the sign has all of it.
                    square(sign, cell.centerX(), cell.centerY(), Math.min(48f * d, Math.min(cell.width(), cell.height()) - 14f * d));
                    break;
                }
                float top = cell.centerY() - (side + gap + words) / 2f;
                square(sign, cell.centerX(), top + side / 2f, side);
                line.set(cell.left + 4f * d, top + side + gap, cell.right - 4f * d, top + side + gap + words);
                break;
            }
            case ASSISTANT_HALF:
                half(cell, w);
                break;
            case ASSISTANT_CARD:
            case ASSISTANT_FULL:
                card(cell, w, form == DockItemForm.Form.ASSISTANT_FULL);
                break;
            default: {
                float side = Math.min(cell.width(), cell.height());
                square(plate, cell.centerX(), cell.centerY(), side);
                square(sign, cell.centerX(), cell.centerY(), Math.min(SIGN_DP * d, side - 4f * d));
                break;
            }
        }
    }

    /** One line: the sign, the words, how far it is, and the button. */
    private void bar(@NonNull RectF at, @NonNull Words w, boolean counts) {
        float button = Math.min(BUTTON_DP * d, at.height() - 4f * d), edge = (at.height() - button) / 2f;
        float left = at.left + SIDE_DP * d;
        sign.set(left, at.centerY() - SIGN_DP * d / 2f, left + SIGN_DP * d, at.centerY() + SIGN_DP * d / 2f);
        left = sign.right + 10f * d;
        float right = at.right - SIDE_DP * d;
        if (at.right - edge - button - GAP_DP * d - left >= LEAST_WORDS_DP * d) {
            this.button.set(at.right - edge - button, at.centerY() - button / 2f, at.right - edge, at.centerY() + button / 2f);
            right = this.button.left - GAP_DP * d;
        }
        if (counts && right - w.count - 10f * d - left >= LEAST_WORDS_DP * d) {
            count.set(right - w.count, at.top, right, at.bottom);
            right = count.left - 10f * d;
        }
        line.set(left, at.top, right, at.bottom);
    }

    private void half(@NonNull RectF cell, @NonNull Words w) {
        plate.set(cell);
        float pad = 4f * d, button = Math.min(HALF_BUTTON_DP * d, cell.height() / 2f);
        float inside = INSIDE_DP * d;
        this.button.set(cell.right - pad - button, cell.top + pad, cell.right - pad, cell.top + pad + button);
        float side = 26f * d;
        sign.set(cell.left + inside - 2f * d, this.button.centerY() - side / 2f, cell.left + inside - 2f * d + side, this.button.centerY() + side / 2f);
        float foot = cell.bottom - 6f * d, top = this.button.bottom;
        boolean two = w.under && foot - top >= w.line + w.small;
        float right = cell.right - inside;
        if (two) {
            detail.set(cell.left + inside, foot - w.small, right, foot);
            line.set(cell.left + inside, detail.top - w.line, right, detail.top);
        } else {
            // Its words stand at the foot, as many lines of them as there is room for.
            float room = foot - top, lines = shows == Shows.REST ? 1 : Math.max(1, Math.min(w.says, fit(room, w.line)));
            line.set(cell.left + inside, foot - lines * w.line, right, foot);
        }
    }

    private void card(@NonNull RectF cell, @NonNull Words w, boolean full) {
        float gap = 4f * d, inside = SIDE_DP * d;
        if (shows == Shows.ASKS) {
            asks(cell, w, full);
            return;
        }
        // Its bar at the foot; over it what fits.
        float bar = Math.min((full ? BAR_DP + 2f : BAR_DP) * d, cell.height() * .55f), foot = cell.bottom - 1f * d, top = foot - bar;
        if (shows == Shows.ENDED) gap = 3f * d;
        float over = top - gap, from = cell.top;
        if (shows == Shows.WORKS || shows == Shows.WAITS) {
            plate.set(cell.left, top, cell.right, foot);
            bar(plate, w, w.count > 0f);
            // Under the step what it runs, where both have room.
            if (w.under && w.line + w.small <= bar - 3f * d) {
                float middle = plate.centerY() - (w.line + w.small) / 2f;
                detail.set(line.left, middle + w.line, line.right, middle + w.line + w.small);
            }
            boolean two = full && over - from >= w.title + 2f * w.line + 2f * d;
            float titleFoot = two ? from + (over - from - 2f * w.line - 2f * d) : over;
            title(cell, from, titleFoot, w, inside, w.time);
            if (two) body.set(cell.left + inside, titleFoot + 1f * d, cell.right - inside, titleFoot + 1f * d + 2f * w.line);
            return;
        }
        // The Chats button and the field.
        chats.set(cell.left, top, cell.left + bar, foot);
        plate.set(chats.right + GAP_DP * d, top, cell.right, foot);
        bar(plate, w, false);
        if (shows == Shows.ENDED) {
            float words = from;
            if (full && w.asked && over - from >= w.title + w.line) {
                float room = Math.max(w.title, over - from - 2f * w.line - 1f * d);
                title(cell, from, from + room, w, inside, 0f);
                words = from + room + 1f * d;
            }
            float left = cell.left + ENDED_LEFT_DP * d;
            int lines = Math.max(1, Math.min(Math.min(w.says, full ? MOST : 2), fit(over - words, w.line)));
            float high = lines * w.line, r = SIGN_DP * d / 2f;
            // The sign stands beside the first line and may be taller than it: that much of the gap to the bar is the words'.
            float bodyTop = Math.min(Math.max((words + over - high) / 2f, words + r - w.line / 2f), top - high);
            body.set(left, bodyTop, cell.right - inside, bodyTop + high);
            float first = body.top + w.line / 2f;
            bodySign.set(cell.left + inside, first - r, cell.left + inside + 2f * r, first + r);
            bodySign.offset(0f, Math.max(0f, words - bodySign.top));
            return;
        }
        // At rest: the greeting where there is room, then where the question works and who answers it.
        float pill = Math.min(PILL_DP * d, over - from);
        if (full && over - from >= w.title + pill + 2f * d) title(cell, from, over - pill - 2f * d, w, inside, 0f);
        float pillTop = title.isEmpty() ? (from + over - pill) / 2f : over - pill;
        float room = cell.width() - 8f * d, modelWide = Math.min(w.model, room * .5f), folderWide = Math.min(w.folder, room - modelWide);
        if (w.folder > 0f) folder.set(cell.left, pillTop, cell.left + folderWide, pillTop + pill);
        if (w.model > 0f) model.set(cell.right - modelWide, pillTop, cell.right, pillTop + pill);
    }

    /** How many lines of {@code line} there is room for; a hair too little is enough. */
    private int fit(float room, float line) {
        return (int) ((room + 1f * d) / line);
    }

    private void title(@NonNull RectF cell, float top, float foot, @NonNull Words w, float inside, float timeWide) {
        float right = cell.right - inside;
        if (timeWide > 0f) {
            time.set(right - timeWide, top, right, foot);
            right = time.left - 10f * d;
        }
        title.set(cell.left + inside, top, right, foot);
    }

    /** The command, what it takes and Stop over the three answers. */
    private void asks(@NonNull RectF cell, @NonNull Words w, boolean full) {
        float gap = GAP_DP * d, answer = Math.min(ANSWER_DP * d, cell.height() * .5f), foot = cell.bottom - 1f * d, top = foot - answer;
        float over = top - 3f * d, from = cell.top, inside = SIDE_DP * d;
        float lines = w.command * w.line;
        if (full && w.asked && over - from >= w.title + Math.max(lines, BUTTON_DP * d)) {
            float titled = Math.max(w.title, over - from - Math.max(lines, BUTTON_DP * d) - 2f * d);
            title(cell, from, from + titled, w, inside, 0f);
            from += titled;
        }
        float middle = (from + over) / 2f, side = SIGN_DP * d;
        float commandTop = middle - lines / 2f, first = commandTop + w.line / 2f;
        sign.set(cell.left + inside, first - side / 2f, cell.left + inside + side, first + side / 2f);
        float button = Math.min(BUTTON_DP * d, over - from);
        this.button.set(cell.right - button, first - button / 2f, cell.right, first + button / 2f);
        // Its middle is the first line's, and it stays in the widget.
        this.button.offset(0f, Math.max(0f, cell.top - this.button.top));
        float right = this.button.left - 4f * d;
        if (w.takes > 0f) {
            takes.set(right - w.takes, first - w.line / 2f, right, first + w.line / 2f);
            right = takes.left - 10f * d;
        }
        command.set(sign.right + 10f * d, commandTop, right, commandTop + lines);
        answers(cell, w, top, foot, gap);
    }

    /** As wide as each other where the words allow it, else as each one's need. */
    private void answers(@NonNull RectF cell, @NonNull Words w, float top, float foot, float gap) {
        boolean three = w.always > 0f;
        int count = three ? 3 : 2;
        float room = cell.width() - (count - 1) * gap, side = 2f * ANSWER_SIDE_DP * d;
        float a = w.refuse + side, b = w.run + side, c = three ? w.always + side : 0f, spare = room - a - b - c;
        if (Math.max(a, Math.max(b, c)) <= room / count) {
            a = b = room / count;
            c = three ? room / count : 0f;
        } else {
            a += spare / count;
            b += spare / count;
            c += three ? spare / count : 0f;
        }
        refuse.set(cell.left, top, cell.left + a, foot);
        run.set(refuse.right + gap, top, refuse.right + gap + b, foot);
        if (three) always.set(run.right + gap, top, cell.right, foot);
    }

    /** Whether a card in {@code cell} asks a question itself: its command and its answers fit whole. */
    static boolean holds(@NonNull DockItemForm.Form form, @NonNull RectF cell, float density, @NonNull Words w) {
        if (form != DockItemForm.Form.ASSISTANT_CARD && form != DockItemForm.Form.ASSISTANT_FULL) return false;
        float answer = Math.min(ANSWER_DP * density, cell.height() * .5f);
        if (w.command * w.line > cell.height() - answer - 4f * density) return false;
        int count = w.always > 0f ? 3 : 2;
        return w.refuse + w.run + w.always + 2f * count * ANSWER_SIDE_DP * density <= cell.width() - (count - 1) * GAP_DP * density;
    }

    /** How wide its answer is in a widget of {@code cellPx}, px; {@code half}: of half the Dock. */
    static float saysRoom(boolean half, float cellPx, float density) {
        return cellPx - (half ? 2f * INSIDE_DP : ENDED_LEFT_DP + SIDE_DP) * density;
    }

    /** How wide a command may be there, px. */
    static float commandRoom(float cellPx, float density, float takesPx) {
        return cellPx - (SIDE_DP + SIGN_DP + 10f + 4f + BUTTON_DP) * density - (takesPx > 0f ? takesPx + 10f * density : 0f);
    }

    /** What a finger at ({@code x}, {@code y}) is on; each button takes the room round it that is nobody else's. */
    @NonNull
    Tap tapAt(float x, float y) {
        if (shows == Shows.ASKS) {
            if (y >= refuse.top - 2f * d) return x < (refuse.right + run.left) / 2f ? Tap.REFUSE
                : always.isEmpty() || x < (run.right + always.left) / 2f ? Tap.RUN : Tap.ALWAYS;
            return x >= button.left - 2f * d ? Tap.STOP : rest();
        }
        if (!button.isEmpty() && !opens && x >= button.left - 3f * d && Math.abs(y - button.centerY()) <= Math.max(24f * d, button.height() / 2f)) {
            return shows == Shows.WORKS ? Tap.STOP : Tap.TALK;
        }
        if (!card || shows == Shows.WORKS || shows == Shows.WAITS) return rest();
        if (y >= chats.top - 2f * d) return x < (chats.right + plate.left) / 2f ? Tap.CHATS : Tap.FIELD;
        if (shows == Shows.ENDED) return rest();
        if (!folder.isEmpty() && y >= folder.top - 4f * d && x <= folder.right) return Tap.FOLDER;
        if (!model.isEmpty() && y >= model.top - 4f * d && x >= model.left) return Tap.MODEL;
        return Tap.FIELD;
    }

    /** What a tap on no button is for. */
    @NonNull
    Tap rest() {
        return says && shows == Shows.WORKS ? Tap.JOB : Tap.ELSEWHERE;
    }

    /** Where {@code target}'s part stands; the plate for the rest. */
    @NonNull
    RectF rectOf(@NonNull Tap target) {
        switch (target) {
            case TALK:
            case STOP: return button;
            case CHATS: return chats;
            case FOLDER: return folder;
            case MODEL: return model;
            case REFUSE: return refuse;
            case RUN: return run;
            case ALWAYS: return always;
            default: return plate;
        }
    }

    private static void square(@NonNull RectF out, float cx, float cy, float side) {
        out.set(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f);
    }
}
