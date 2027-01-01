package com.termux.app.assistant;

/**
 * How tall the chat stands in the Dock, pure: as tall as what there is to read. The places over the Dock get what is left
 * and their terminals are sized anew each time, so while an answer is written it grows a few lines at once from where it
 * began, and it goes down only when the answer is over.
 */
final class AssistantDockFit {
    private int stands;

    int stands() {
        return stands;
    }

    /** {@code wanted}: what there is to read; {@code most}: the room for it; {@code step}: so much more at once, px. */
    int next(int wanted, int most, int step, boolean written) {
        int next = Math.max(0, wanted);
        if (written && step > 0 && stands > 0) next = next <= stands ? stands : stands + (next - stands + step - 1) / step * step;
        stands = Math.max(0, Math.min(next, most));
        return stands;
    }

    /** Another chat is shown, or none was yet. */
    void startOver() {
        stands = 0;
    }
}
