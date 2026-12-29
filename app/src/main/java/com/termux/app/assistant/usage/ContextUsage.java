package com.termux.app.assistant.usage;

/** How much of its model's window a chat takes, prompt and tools included. */
public final class ContextUsage {
    public final int usedTokens;
    public final int windowTokens;
    /** The length at which the chat's older part is summed up; 0 when it never is. */
    public final int summedUpAtTokens;
    /** Counted by the service up to its last answer; false when all of it is guessed from the text's length. */
    public final boolean measured;

    public ContextUsage(int usedTokens, int windowTokens, int summedUpAtTokens, boolean measured) {
        this.usedTokens = usedTokens;
        this.windowTokens = windowTokens;
        this.summedUpAtTokens = summedUpAtTokens;
        this.measured = measured;
    }

    public int leftTokens() {
        return Math.max(0, windowTokens - usedTokens);
    }

    public int percent() {
        return windowTokens <= 0 ? 0 : (int) Math.min(100, Math.round(usedTokens * 100d / windowTokens));
    }
}
