package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The Assistant's sign where a bar leads to its page: in Home's pages pill, and before a Workspace's windows. It says how
 * the Assistant's job goes, as its widget does ({@link DockAssistantDrawer}). Under the pill's thumb it keeps the ink that
 * reads on the accent, and its shape alone says it.
 */
final class AssistantMark {

    @NonNull private final BarDrawKit kit;
    @NonNull private final BarSign sign;
    @NonNull private final RectF at = new RectF();
    @NonNull private DockAssistant value = DockAssistant.REST;
    private boolean asItIs;

    AssistantMark(@NonNull BarDrawKit kit, @NonNull BarSign sign) {
        this.kit = kit;
        this.sign = sign;
    }

    /** Whether the mark is to be drawn again for it. */
    boolean set(@NonNull DockAssistant next) {
        boolean another = next.sign() != value.sign() || next.marksWaiting() != value.marksWaiting()
            || (next.ask != null && next.ask.loses) != (value.ask != null && value.ask.loses);
        value = next;
        // Held still, it asks for nothing: that it may move again is heard with the job's next step.
        boolean held = sign.isStill();
        sign.read();
        return sign.stands() && (another || held && !sign.isStill());
    }

    boolean setVisible(boolean visible) {
        return sign.setVisible(visible);
    }

    void release() {
        sign.release();
    }

    /** {@code live}: the bar is drawn where it stands; {@code alone}: {@link BarSign#beginDraw}; {@code idle}: as with nothing going on, for the editor. */
    void beginDraw(boolean live, boolean alone, boolean idle) {
        asItIs = !idle;
        if (live) sign.beginDraw(alone);
    }

    void endDraw(boolean live, long now) {
        if (live) sign.endDraw(now);
    }

    /**
     * In the middle of {@code cell}, {@code size} px: in {@code idle} with nothing going on, {@code cover} of the way to
     * {@code onAccent}, {@code shown} of it. False: the still icon is to be drawn.
     */
    boolean draw(@NonNull Canvas canvas, @NonNull RectF cell, float size, int idle, int onAccent, float cover, float shown, long now) {
        if (!asItIs || size <= 0f) return false;
        int dot = BarSign.dot(kit, value);
        if (!sign.show(value.sign(), ink(BarSign.colour(kit, value, idle), onAccent, cover, shown),
            dot == 0 ? 0 : ink(dot, onAccent, cover, shown), now)) return false;
        // On whole pixels, as the icons beside it.
        int side = Math.round(size), left = Math.round(cell.centerX() - side / 2f), top = Math.round(cell.centerY() - side / 2f);
        at.set(left, top, left + side, top + side);
        sign.draw(canvas, at, now);
        return true;
    }

    static int ink(int idle, int onAccent, float cover, float shown) {
        int ink = PillThumb.blend(idle, onAccent, cover);
        return ColorUtils.setAlphaComponent(ink, Math.round((ink >>> 24) * shown));
    }
}
