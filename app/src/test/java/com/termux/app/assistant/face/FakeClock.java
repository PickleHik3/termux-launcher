package com.termux.app.assistant.face;

import java.util.ArrayList;

/** Virtual time for the bot's tests. Frames run 16 ms after they are posted; delayed tasks run when due. */
public final class FakeClock implements FaceClock {
    long now;
    Runnable frame;
    long frameAt;
    final ArrayList<Runnable> tasks = new ArrayList<>();
    final ArrayList<Long> due = new ArrayList<>();

    @Override public long nowMs() { return now; }

    @Override public void postFrame(Runnable r) {
        frame = r;
        frameAt = now + 16;
    }

    @Override public void postDelayed(Runnable r, long delayMs) {
        tasks.add(r);
        due.add(now + delayMs);
    }

    @Override public void cancel(Runnable r) {
        if (frame == r) frame = null;
        int i = tasks.indexOf(r);
        while (i >= 0) {
            tasks.remove(i);
            due.remove(i);
            i = tasks.indexOf(r);
        }
    }

    int pending() { return (frame != null ? 1 : 0) + tasks.size(); }

    void advance(long ms) {
        long end = now + ms;
        while (true) {
            long next = Long.MAX_VALUE;
            int which = -2;
            if (frame != null) { next = frameAt; which = -1; }
            for (int i = 0; i < due.size(); i++) {
                if (due.get(i) < next) { next = due.get(i); which = i; }
            }
            if (which == -2 || next > end) break;
            now = Math.max(now, next);
            if (which == -1) {
                Runnable r = frame;
                frame = null;
                r.run();
            } else {
                Runnable r = tasks.remove(which);
                due.remove(which);
                r.run();
            }
        }
        now = end;
    }
}
