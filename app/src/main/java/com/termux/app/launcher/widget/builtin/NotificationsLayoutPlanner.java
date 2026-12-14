package com.termux.app.launcher.widget.builtin;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.NotificationsWidgetData.Group;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Box;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Ink;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Measure;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Part;
import com.termux.app.launcher.widget.builtin.WidgetTokens.Role;

import java.util.ArrayList;
import java.util.List;

/**
 * The Notifications widget's layout plan: design N1, the icon-led list. A span of two rows or
 * more (and whatever room a taller resize gives) draws a header, "Messages" with a count pill and
 * a Clear button, then as many whole rows as fit under it; a one-row span draws one row and no
 * header; a 1×1 draws a glance, legible and never scaled: a bell with the count and the top
 * sender's name. Android-free.
 *
 * <p>A row is the app's icon in a tile (with a count badge on its corner where the conversation
 * has more than one unread), the sender with the time at its right, and under them the text, two
 * lines at most. Rows are cut whole: a later row is kept or left out, and only the first row
 * gives way (its second line, then its sender, then its padding) so a short card still shows
 * something. A row can be swiped: {@link #swipeTravel} and {@link #swipeRelease} are its numbers.</p>
 *
 * <p>Part ids: {@code header.title}, {@code header.pill} (where the pill sits, drawn by the view)
 * with {@code header.count}, {@code clear} with {@code clear.touch}; per row {@code r.N.box}
 * (where a tap opens the notification and a swipe starts), {@code r.N.icon} and
 * {@code r.N.badge} (their boxes, drawn by the view) with {@code r.N.count},
 * {@code r.N.sender}, {@code r.N.time}, {@code r.N.body}, and the swipe's {@code r.N.reply} and
 * {@code r.N.dismiss} marks; {@code glyph}, {@code header.count}, {@code title.0} for the glance;
 * {@code glyph}, {@code message.N}, {@code hint} for a notice. Every {@code r.} part is drawn by
 * the view's row, which moves as one in a swipe, not by the plan view.</p>
 */
final class NotificationsLayoutPlanner {
    private NotificationsLayoutPlanner() { }

    /** The kind declares it ({@link BuiltinWidgetKind#maxSpan}); past it the widget only gains room. */
    static final BuiltinWidgetSpan MAX_SPAN = BuiltinWidgetKind.NOTIFICATIONS.maxSpan;

    /** The bell of a notice and of an icon that cannot be drawn. */
    static final String GLYPH_BELL = WidgetIcons.BELL;

    /** The prefix of every part a row draws. */
    static final String ROW = "r.";

    private static final float ICON_GLANCE_DP = 24f;
    private static final float NOTICE_GLYPH_DP = 24f;
    private static final float GAP_S = WidgetTokens.GAP_TIGHT_DP;
    private static final float GAP_M = WidgetTokens.GAP_DP;

    // ----- the design's numbers, in dp and sp -------------------------------------------------

    /** The card's padding: 10 above, 8 at the sides and below. */
    static final float PAD_TOP_DP = 10f;
    static final float PAD_SIDE_DP = 8f;
    static final float PAD_BOTTOM_DP = 8f;
    /** Between the header and the first row, and between rows. */
    static final float ROW_GAP_DP = 2f;

    static final float HEADER_DP = 28f;
    static final float HEADER_SIDE_DP = 6f;
    static final float HEADER_GAP_DP = 6f;
    static final float PILL_DP = 18f;
    static final float PILL_PAD_DP = 5f;
    /** The share of the accent the count pill is tinted with. */
    static final float PILL_TINT = 0.24f;
    /** The title keeps at least this much room, or the pill goes. */
    private static final float TITLE_MIN_DP = 56f;
    /** The Clear button draws small and touches this tall. */
    static final float CLEAR_TOUCH_DP = WidgetTokens.TOUCH_TARGET_DP;
    private static final float CLEAR_PAD_DP = 6f;

    static final float ROW_PAD_V_DP = 7f;
    static final float ROW_PAD_H_DP = 6f;
    static final float ICON_GAP_DP = 9f;
    static final float TILE_DP = 28f;
    static final float TILE_TOP_DP = 2f;
    static final float TILE_RADIUS_DP = 9f;
    /** The badge sits this far past the tile's top and end. */
    private static final float BADGE_UP_DP = 6f;
    private static final float BADGE_OUT_DP = 7f;
    static final float BADGE_DP = 17f;
    private static final float BADGE_PAD_DP = 4f;
    /** The ring round the badge, in the card's colour. */
    static final float BADGE_RING_DP = 1.5f;
    private static final float TIME_GAP_DP = 6f;
    /** The narrowest a column of text beside a tile is kept at, or the tile goes. */
    private static final float TEXT_COLUMN_MIN_DP = 72f;
    static final int BODY_LINES = 2;

    static final float TITLE_SP = 14f;
    static final float COUNT_SP = 11f;
    static final float CLEAR_SP = 12f;
    static final float SENDER_SP = 14f;
    static final float TIME_SP = 11f;
    static final float BODY_SP = 12.5f;
    static final float BODY_LINE_DP = 16f;
    /** The design's 10 sp; the text floor lifts it to 11. */
    static final float BADGE_SP = 10f;
    /** The time and the text, as a share of the card's ink. */
    static final float TIME_INK = 0.62f;
    static final float BODY_INK = 0.80f;

    // ----- the swipe --------------------------------------------------------------------------

    /** The row's travel at which its action is armed: the design draws a row slid this far. */
    static final float SWIPE_ARM_DP = 50f;
    /** The farthest a row travels, past the arm, however far the finger goes. */
    static final float SWIPE_MAX_DP = 84f;
    /** Past the arm the row follows the finger at this share. */
    private static final float SWIPE_RESIST = 0.35f;
    /** A row whose action is not offered gives this far and springs back. */
    static final float SWIPE_GIVE_DP = 12f;
    private static final float SWIPE_GIVE_SHARE = 0.25f;
    /** The ground a swiped row slides on, and the action area's mark, inset from its end. */
    static final float SWIPE_RADIUS_DP = 14f;
    static final float SWIPE_MARK_DP = 18f;
    static final float SWIPE_MARK_INSET_DP = 16f;
    /** How long the release settles in, in ms. */
    static final long SWIPE_SETTLE_MS = 180L;

    /** What a released swipe does. */
    enum SwipeAction { NONE, REPLY, DISMISS }

    /**
     * How far a row sits, in dp, for a finger that has dragged {@code dragDp} toward the layout's
     * end (negative toward its start). The row follows the finger to the arm, then at a fraction,
     * to {@link #SWIPE_MAX_DP}; where the end is not offered ({@code replyOffered} false) it only
     * gives {@link #SWIPE_GIVE_DP}.
     */
    static float swipeTravel(float dragDp, boolean replyOffered) {
        float side = Math.signum(dragDp);
        float far = Math.abs(dragDp);
        if (side > 0 && !replyOffered) return Math.min(far * SWIPE_GIVE_SHARE, SWIPE_GIVE_DP);
        float travel = far <= SWIPE_ARM_DP ? far
            : Math.min(SWIPE_MAX_DP, SWIPE_ARM_DP + (far - SWIPE_ARM_DP) * SWIPE_RESIST);
        return side * travel;
    }

    /** What letting go at {@code dragDp} does: Reply past the arm toward the end, Dismiss toward the start. */
    @NonNull static SwipeAction swipeRelease(float dragDp, boolean replyOffered) {
        if (Math.abs(dragDp) < SWIPE_ARM_DP) return SwipeAction.NONE;
        if (dragDp > 0) return replyOffered ? SwipeAction.REPLY : SwipeAction.NONE;
        return SwipeAction.DISMISS;
    }

    /** The shortest a row can be: its padding round the tile, whatever the text. */
    private static final float ROW_MIN_DP = 2f * ROW_PAD_V_DP + TILE_TOP_DP + TILE_DP;
    /** The ratio the ink on an accent must reach against it. */
    private static final double INK_CONTRAST = 4.5;
    /** The dark ink on a light accent is the accent at this share of its brightness. */
    private static final float DARK_INK_SHARE = 0.15f;

    /**
     * The most rows a card {@code heightDp} tall can show, whatever their text: what icons are
     * loaded for. At least one.
     */
    static int maxRows(float heightDp) {
        float room = heightDp - PAD_TOP_DP - PAD_BOTTOM_DP + ROW_GAP_DP;
        return Math.max(1, (int) Math.floor(room / (ROW_MIN_DP + ROW_GAP_DP)));
    }

    /**
     * The ink to draw on {@code accent}: {@code preferred} (the scheme's on-colour) where it
     * reads, else the better of white and the accent darkened, so it is dark on a light accent
     * and light on a dark one.
     */
    static int inkOn(int accent, int preferred) {
        if (contrast(preferred, accent) >= INK_CONTRAST) return preferred;
        int dark = 0xFF000000
            | Math.round(((accent >> 16) & 0xFF) * DARK_INK_SHARE) << 16
            | Math.round(((accent >> 8) & 0xFF) * DARK_INK_SHARE) << 8
            | Math.round((accent & 0xFF) * DARK_INK_SHARE);
        int light = 0xFFFFFFFF;
        return contrast(dark, accent) >= contrast(light, accent) ? dark : light;
    }

    /** WCAG contrast ratio of two opaque colours. */
    static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * linear((color >> 16) & 0xFF) + 0.7152 * linear((color >> 8) & 0xFF)
            + 0.0722 * linear(color & 0xFF);
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** The words the plan shows, from the app's strings; a test passes English ones. */
    interface Words {
        /** "Messages", over a list that starts with people. */
        @NonNull String headerMessages();
        /** "Notifications", over a list with no message in it. */
        @NonNull String headerNotifications();
        /** "Clear". */
        @NonNull String clear();
        /** A count as shown: "3", "99+". */
        @NonNull String count(int count);
        /** How long ago a notification came, short: "2m". */
        @NonNull String time(@NonNull NotificationsWidgetData.Item item);
    }

    /** What a card with nothing to list says: a bell, a message, and perhaps a hint under it. */
    static final class Notice {
        @NonNull final String message;
        @NonNull final String hint;

        Notice(@NonNull String message, @NonNull String hint) {
            this.message = message; this.hint = hint;
        }
    }

    /**
     * The plan for {@code span} in a {@code widthDp}×{@code heightDp} card at {@code fontScale}.
     * {@code notice} is drawn when it is not null or {@code groups} is empty; {@code canClear}
     * offers Clear on a span of two rows or more.
     */
    @NonNull static WidgetLayoutPlan plan(@NonNull BuiltinWidgetSpan span, float widthDp,
                                          float heightDp, float fontScale,
                                          @NonNull List<Group> groups, @Nullable Notice notice,
                                          boolean canClear, @NonNull Words words,
                                          @NonNull Measure measure) {
        Box card = new Box(0f, 0f, widthDp, heightDp);
        Box inner;
        Builder b = new Builder(span, fontScale, words, measure);
        if (notice != null || groups.isEmpty()) {
            inner = WidgetLayoutPlan.insetBox(widthDp, heightDp, WidgetTokens.insetDp(span));
            b.notice(inner, notice == null ? new Notice("", "") : notice);
        } else if (span == BuiltinWidgetSpan.ONE_BY_ONE) {
            inner = WidgetLayoutPlan.insetBox(widthDp, heightDp, WidgetTokens.insetDp(span));
            b.glance(inner, groups);
        } else {
            inner = new Box(PAD_SIDE_DP, PAD_TOP_DP, widthDp - 2f * PAD_SIDE_DP,
                heightDp - PAD_TOP_DP - PAD_BOTTOM_DP);
            b.list(inner, groups, span.isTall(), canClear && span.isTall());
        }
        // The whole card opens the history; a row opens its notification.
        b.parts.add(Part.touch("touch", card));
        return new WidgetLayoutPlan(BuiltinWidgetKind.NOTIFICATIONS, span, MAX_SPAN, fontScale,
            card, inner, b.parts);
    }

    private static final class Builder {
        @NonNull final BuiltinWidgetSpan span;
        final float fontScale;
        @NonNull final Words words;
        @NonNull final Measure measure;
        final List<Part> parts = new ArrayList<>();
        /** The glance's and the notice's type against the roles' own sizes. */
        final float fit = 1f;
        /** The list's top edge: a badge that would poke past it, in a row cut short, is left out. */
        float areaTop;

        Builder(@NonNull BuiltinWidgetSpan span, float fontScale, @NonNull Words words,
                @NonNull Measure measure) {
            this.span = span; this.fontScale = fontScale; this.words = words; this.measure = measure;
        }

        float size(@NonNull Role role) {
            return Math.max(WidgetTokens.TEXT_FLOOR_SP, role.sp * fit) * fontScale;
        }

        /** A design size in sp, at the font scale, never under the floor. */
        float sp(float designSp) {
            return Math.max(WidgetTokens.TEXT_FLOOR_SP, designSp * fontScale);
        }

        float line(@NonNull Role role) { return WidgetTokens.lineDp(size(role)); }

        float width(@NonNull String text, @NonNull Role role, boolean numeric) {
            return measure.widthDp(text, role, numeric, size(role));
        }

        float width(@NonNull String text, @NonNull Role role, boolean numeric, float sizeDp) {
            return measure.widthDp(text, role, numeric, sizeDp);
        }

        // ----- the list ---------------------------------------------------------------------

        /** One row's numbers, settled before its parts are laid. */
        private final class RowShape {
            final Group group;
            boolean icon, sender;
            int lines;
            float padV = ROW_PAD_V_DP;
            String body = "";
            float textLeft, textWidth;
            final float left, width;

            RowShape(@NonNull Group g, float left, float width) {
                this.group = g; this.left = left; this.width = width;
                icon = width - 2f * ROW_PAD_H_DP - TILE_DP - ICON_GAP_DP >= TEXT_COLUMN_MIN_DP;
                textLeft = left + ROW_PAD_H_DP + (icon ? TILE_DP + ICON_GAP_DP : 0f);
                textWidth = left + width - ROW_PAD_H_DP - textLeft;
                sender = true;
                rewrap(BODY_LINES);
            }

            float senderLine() { return WidgetTokens.lineDp(sp(SENDER_SP)); }

            float bodyLine() { return BODY_LINE_DP * fontScale; }

            /** The body in at most {@code max} lines; with no sender it carries the name. */
            void rewrap(int max) {
                String text = group.newest.text;
                body = sender ? text : text.isEmpty() ? group.newest.who
                    : group.newest.who + ": " + text;
                if (body.isEmpty()) { lines = 0; return; }
                lines = Math.max(1, WidgetLayoutPlan.wrap(body, textWidth, max, measure, Role.BODY,
                    sp(BODY_SP)).size());
            }

            float content() {
                return (sender ? senderLine() : 0f) + lines * bodyLine();
            }

            float height() {
                return 2f * padV + Math.max(icon ? TILE_TOP_DP + TILE_DP : 0f, content());
            }
        }

        /**
         * The list in {@code area}: the header where the span is tall and it fits with a row
         * under it, then rows from the top; a one-row span is its row centred.
         */
        void list(@NonNull Box area, @NonNull List<Group> groups, boolean tall, boolean canClear) {
            areaTop = area.top;
            float y = area.top;
            RowShape first = new RowShape(groups.get(0), area.left, area.width);
            if (tall) {
                float headerH = Math.max(HEADER_DP, WidgetTokens.lineDp(sp(TITLE_SP)));
                float block = headerH + ROW_GAP_DP;
                // The header stays where it and a first row, cut to a line, both fit.
                RowShape probe = new RowShape(groups.get(0), area.left, area.width);
                probe.rewrap(1);
                if (block + probe.height() <= area.height + WidgetLayoutPlan.EPSILON) {
                    header(area, headerH, groups, canClear);
                    y += block;
                }
            }
            float avail = area.bottom() - y;
            fit(first, avail);
            if (!tall) y += Math.max(0f, (avail - first.height()) / 2f);
            row(0, first, y);
            y += first.height();
            for (int i = 1; tall && i < groups.size(); i++) {
                RowShape shape = new RowShape(groups.get(i), area.left, area.width);
                if (y + ROW_GAP_DP + shape.height() > area.bottom() + WidgetLayoutPlan.EPSILON) break;
                y += ROW_GAP_DP;
                row(i, shape, y);
                y += shape.height();
            }
        }

        /** Cuts the first row to {@code avail}: its second line, then its sender, then its padding. */
        void fit(@NonNull RowShape row, float avail) {
            while (row.height() > avail + WidgetLayoutPlan.EPSILON) {
                if (row.lines > 1) row.rewrap(row.lines - 1);
                else if (row.sender) { row.sender = false; row.rewrap(1); }
                else break;
            }
            if (row.height() > avail + WidgetLayoutPlan.EPSILON) {
                float tile = row.icon ? TILE_TOP_DP + TILE_DP : 0f;
                row.padV = Math.max(0f, Math.min(ROW_PAD_V_DP,
                    (avail - Math.max(tile, row.content())) / 2f));
            }
        }

        void row(int n, @NonNull RowShape r, float top) {
            Group g = r.group;
            String id = ROW + n + ".";
            float height = r.height();
            Box box = new Box(r.left, top, r.width, height);
            parts.add(Part.touch(id + "box", box));
            float tileTop = top + r.padV + TILE_TOP_DP;
            float tileLeft = r.left + ROW_PAD_H_DP;
            if (r.icon) {
                parts.add(Part.touch(id + "icon", new Box(tileLeft, tileTop, TILE_DP, TILE_DP)));
                if (g.count > 1) {
                    badge(id, words.count(g.count), tileLeft + TILE_DP + BADGE_OUT_DP,
                        tileTop - BADGE_UP_DP);
                }
            }
            float y = top + r.padV;
            if (r.sender) {
                String time = words.time(g.newest);
                float timeSize = sp(TIME_SP);
                float timeLine = WidgetTokens.lineDp(timeSize);
                float timeW = Math.min(width(time, Role.BODY, true, timeSize),
                    Math.max(0f, r.textWidth / 2f));
                float lineH = r.senderLine();
                float senderSize = sp(SENDER_SP);
                String who = g.newest.who;
                float room = Math.max(0f, r.textWidth - timeW - TIME_GAP_DP);
                float senderW = Math.min(width(who, Role.TITLE, false, senderSize), room);
                parts.add(Part.text(id + "sender", new Box(r.textLeft, y, senderW, lineH), who,
                    Role.TITLE, false, senderSize, Ink.STRONG));
                parts.add(Part.text(id + "time", new Box(r.textLeft + r.textWidth - timeW,
                    y + (lineH - timeLine) / 2f, timeW, timeLine), time, Role.BODY, true, timeSize,
                    Ink.SOFT));
                y += lineH;
            }
            if (r.lines > 0) {
                parts.add(Part.text(id + "body", new Box(r.textLeft, y, r.textWidth,
                    r.lines * r.bodyLine()), r.body, Role.BODY, false, sp(BODY_SP), Ink.SOFT));
            }
            // The swipe's marks, at the row's ends; the view draws them under the sliding row.
            float markTop = top + (height - SWIPE_MARK_DP) / 2f;
            parts.add(Part.touch(id + "reply", new Box(
                r.left + r.width - SWIPE_MARK_INSET_DP - SWIPE_MARK_DP, markTop, SWIPE_MARK_DP,
                SWIPE_MARK_DP)));
            parts.add(Part.touch(id + "dismiss", new Box(r.left + SWIPE_MARK_INSET_DP, markTop,
                SWIPE_MARK_DP, SWIPE_MARK_DP)));
        }

        /** A count badge on a tile's corner: at least {@link #BADGE_DP} square, wide for its number. */
        void badge(@NonNull String id, @NonNull String count, float right, float top) {
            float size = sp(BADGE_SP);
            float numberLine = WidgetTokens.lineDp(size);
            float h = Math.max(BADGE_DP, numberLine);
            if (top < areaTop - WidgetLayoutPlan.EPSILON) return;
            float numberW = width(count, Role.LABEL_FORCED, true, size);
            float w = Math.max(h, numberW + 2f * BADGE_PAD_DP);
            parts.add(Part.touch(id + "badge", new Box(right - w, top, w, h)));
            parts.add(Part.text(id + "count", new Box(right - (w + numberW) / 2f,
                top + (h - numberLine) / 2f, numberW, numberLine), count, Role.LABEL_FORCED, true,
                size, Ink.STRONG));
        }

        /** The header: title and count pill at the start, Clear at the end. */
        void header(@NonNull Box area, float headerH, @NonNull List<Group> groups,
                    boolean canClear) {
            int total = 0;
            for (Group g : groups) total += g.count;
            String word = groups.get(0).person() ? words.headerMessages()
                : words.headerNotifications();
            float left = area.left + HEADER_SIDE_DP;
            float right = area.right() - HEADER_SIDE_DP;
            float titleSize = sp(TITLE_SP);
            float titleLine = WidgetTokens.lineDp(titleSize);
            float centre = area.top + headerH / 2f;
            float clearLeft = right;
            if (canClear) {
                String clear = words.clear();
                float size = sp(CLEAR_SP);
                float w = Math.min(width(clear, Role.LABEL, false, size), area.width / 2f);
                float line = WidgetTokens.lineDp(size);
                clearLeft = right - w;
                parts.add(Part.text("clear", new Box(clearLeft, centre - line / 2f, w, line), clear,
                    Role.LABEL, false, size, Ink.MOON));
                float touchW = Math.max(w + 2f * CLEAR_PAD_DP, CLEAR_TOUCH_DP);
                parts.add(Part.touch("clear.touch", new Box(area.right() - touchW,
                    Math.max(0f, centre - CLEAR_TOUCH_DP / 2f), touchW, CLEAR_TOUCH_DP)));
            }
            float room = Math.max(0f, clearLeft - (canClear ? HEADER_GAP_DP : 0f) - left);
            String count = total > 0 ? words.count(total) : "";
            float pillSize = sp(COUNT_SP);
            float pillLine = WidgetTokens.lineDp(pillSize);
            float pillH = Math.max(PILL_DP, pillLine);
            float numberW = count.isEmpty() ? 0f : width(count, Role.LABEL_FORCED, true, pillSize);
            float pillW = Math.max(pillH, numberW + 2f * PILL_PAD_DP);
            float wordW = width(word, Role.TITLE, false, titleSize);
            float withPill = room - pillW - HEADER_GAP_DP;
            boolean pill = !count.isEmpty() && Math.min(wordW, withPill) >= Math.min(wordW, TITLE_MIN_DP);
            float titleW = Math.min(wordW, Math.max(0f, pill ? withPill : room));
            parts.add(Part.text("header.title", new Box(left, centre - titleLine / 2f, titleW,
                titleLine), word, Role.TITLE, false, titleSize, Ink.STRONG));
            if (pill) {
                float pillLeft = left + titleW + HEADER_GAP_DP;
                parts.add(Part.touch("header.pill", new Box(pillLeft, centre - pillH / 2f, pillW,
                    pillH)));
                parts.add(Part.text("header.count", new Box(pillLeft + (pillW - numberW) / 2f,
                    centre - pillLine / 2f, numberW, pillLine), count, Role.LABEL_FORCED, true,
                    pillSize, Ink.MOON));
            }
        }

        // ----- 1×1 ------------------------------------------------------------------------

        /**
         * A bell with the count beside it, over the top sender's name; the name goes first where
         * the card is short, then the bell shrinks to what is left.
         */
        void glance(@NonNull Box inner, @NonNull List<Group> groups) {
            int total = 0;
            for (Group g : groups) total += g.count;
            String count = words.count(total);
            Role countRole = line(Role.TITLE) <= inner.height ? Role.TITLE : Role.LABEL_FORCED;
            Group top = groups.get(0);
            String name = top.person() ? top.newest.who : top.newest.app;
            float rowH = Math.min(Math.max(ICON_GLANCE_DP, line(countRole)), inner.height);
            float nameH = line(Role.LABEL);
            boolean showName = rowH + GAP_S + nameH <= inner.height + WidgetLayoutPlan.EPSILON;
            float height = rowH + (showName ? GAP_S + nameH : 0f);
            float y = inner.top + (inner.height - height) / 2f;
            float countFull = width(count, countRole, true);
            float bell = Math.min(Math.min(ICON_GLANCE_DP, rowH),
                Math.max(0f, inner.width - GAP_S - countFull));
            float countW = Math.min(countFull, Math.max(0f, inner.width - bell - GAP_S));
            float rowW = bell + GAP_S + countW;
            float x = inner.left + (inner.width - rowW) / 2f;
            parts.add(Part.glyph("glyph", new Box(x, y + (rowH - bell) / 2f, bell, bell), GLYPH_BELL,
                Ink.STRONG));
            parts.add(Part.text("header.count", new Box(x + bell + GAP_S,
                y + (rowH - line(countRole)) / 2f, countW, line(countRole)), count, countRole, true,
                size(countRole), Ink.STRONG));
            if (showName) {
                float w = Math.min(width(name, Role.LABEL, false), inner.width);
                parts.add(Part.text("title.0", new Box(inner.centerX() - w / 2f, y + rowH + GAP_S, w,
                    nameH), name, Role.LABEL, false, size(Role.LABEL), Ink.SOFT));
            }
        }

        // ----- notice ---------------------------------------------------------------------

        /** One element of the notice's stack; the lowest rank goes first when it is short. */
        private static final class El {
            final int rank; final float gap, height; boolean kept = true; float top;
            El(int rank, float gap, float height) { this.rank = rank; this.gap = gap; this.height = height; }
        }

        void notice(@NonNull Box inner, @NonNull Notice n) {
            boolean compact = WidgetTokens.isCompact(span);
            Role role = Role.BODY;
            if (line(role) > inner.height) role = Role.LABEL_FORCED;
            List<String> lines = WidgetLayoutPlan.wrap(n.message, inner.width, 2, measure, role,
                size(role));
            List<El> els = new ArrayList<>();
            El glyph = new El(1, 0f, NOTICE_GLYPH_DP);
            els.add(glyph);
            List<El> lineEls = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                El el = new El(i == 0 ? Integer.MAX_VALUE : 3, i == 0 ? GAP_M : 0f, line(role));
                lineEls.add(el);
                els.add(el);
            }
            El hint = new El(2, GAP_S, line(Role.LABEL));
            boolean hasHint = !n.hint.isEmpty() && !compact;
            if (hasHint) els.add(hint);
            while (total(els) > inner.height + WidgetLayoutPlan.EPSILON) {
                El weakest = null;
                for (El el : els) {
                    if (el.kept && el.rank != Integer.MAX_VALUE && (weakest == null || el.rank < weakest.rank)) {
                        weakest = el;
                    }
                }
                if (weakest == null) break;
                weakest.kept = false;
            }
            float y = inner.top + (inner.height - total(els)) / 2f;
            boolean first = true;
            for (El el : els) {
                if (!el.kept) continue;
                if (!first) y += el.gap;
                el.top = y;
                y += el.height;
                first = false;
            }
            float cx = inner.centerX();
            if (glyph.kept) {
                parts.add(Part.glyph("glyph", new Box(cx - NOTICE_GLYPH_DP / 2f, glyph.top,
                    NOTICE_GLYPH_DP, NOTICE_GLYPH_DP), GLYPH_BELL, Ink.SOFT));
            }
            int last = 0;
            for (int i = 0; i < lineEls.size(); i++) if (lineEls.get(i).kept) last = i;
            for (int i = 0; i < lineEls.size() && lineEls.get(i).kept; i++) {
                String text = lines.get(i);
                if (i == last) {
                    StringBuilder rest = new StringBuilder(text);
                    for (int j = last + 1; j < lines.size(); j++) rest.append(' ').append(lines.get(j));
                    text = rest.toString();
                }
                float w = Math.min(width(text, role, false), inner.width);
                parts.add(Part.text("message." + i, new Box(cx - w / 2f, lineEls.get(i).top, w,
                    line(role)), text, role, false, size(role), Ink.STRONG));
            }
            if (hasHint && hint.kept) {
                float w = Math.min(width(n.hint, Role.LABEL, false), inner.width);
                parts.add(Part.text("hint", new Box(cx - w / 2f, hint.top, w, line(Role.LABEL)),
                    n.hint, Role.LABEL, false, size(Role.LABEL), Ink.SOFT));
            }
        }

        static float total(@NonNull List<El> els) {
            float sum = 0f;
            boolean first = true;
            for (El el : els) {
                if (!el.kept) continue;
                sum += el.height + (first ? 0f : el.gap);
                first = false;
            }
            return sum;
        }
    }
}
