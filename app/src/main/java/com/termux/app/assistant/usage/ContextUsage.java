package com.termux.app.assistant.usage;

/** How much of its model's window a chat takes, prompt and tools included. */
public final class ContextUsage {
    public final int usedTokens;
    public final int windowTokens;
    /** The length at which the chat's older part is summed up; 0 when it never is. */
    public final int summedUpAtTokens;
    /** Counted by the service up to its last answer; false when all of it is guessed from the text's length. */
    public final boolean measured;
    /** The model gets only what of the chat fits: nothing is summed up, and the oldest is left out in silence. */
    public final boolean onlyWhatFits;

    public ContextUsage(int usedTokens, int windowTokens, int summedUpAtTokens, boolean measured) {
        this(usedTokens, windowTokens, summedUpAtTokens, measured, false);
    }

    private ContextUsage(int usedTokens, int windowTokens, int summedUpAtTokens, boolean measured, boolean onlyWhatFits) {
        this.onlyWhatFits = onlyWhatFits;
        this.usedTokens = usedTokens;
        this.windowTokens = windowTokens;
        this.summedUpAtTokens = summedUpAtTokens;
        this.measured = measured;
    }

    /** Of a chat of {@code tokens} with a model that gets what fits: a longer one fills the window and no more. */
    public static ContextUsage ofWhatFits(int tokens, int windowTokens) {
        return new ContextUsage(Math.min(tokens, windowTokens), windowTokens, 0, false, true);
    }

    public int leftTokens() {
        return Math.max(0, windowTokens - usedTokens);
    }

    public int percent() {
        return windowTokens <= 0 ? 0 : (int) Math.min(100, Math.round(usedTokens * 100d / windowTokens));
    }
}
