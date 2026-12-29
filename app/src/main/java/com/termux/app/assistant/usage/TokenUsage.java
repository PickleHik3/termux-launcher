package com.termux.app.assistant.usage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

/** The tokens of one request, in the parts a service prices apart: none is counted in two of them. */
public final class TokenUsage {
    /** Read in full, at the full price. */
    public final int input;
    /** Read from what the service had kept, which is cheaper. */
    public final int cacheRead;
    /** Read in full and kept for the next request. */
    public final int cacheWrite;
    /** Written, what the model thought among it. */
    public final int output;
    /** The part of {@link #output} that is thinking; 0 where the service does not tell. */
    public final int reasoning;
    /** The service did not say: these are guessed from the text's length. */
    public final boolean estimated;
    /** What the service itself says the request cost, in dollars; null where it does not. */
    @Nullable public final Double reportedCost;

    public TokenUsage(int input, int cacheRead, int cacheWrite, int output, int reasoning, boolean estimated, @Nullable Double reportedCost) {
        this.input = Math.max(0, input);
        this.cacheRead = Math.max(0, cacheRead);
        this.cacheWrite = Math.max(0, cacheWrite);
        this.output = Math.max(0, output);
        this.reasoning = Math.max(0, Math.min(reasoning, this.output));
        this.estimated = estimated;
        this.reportedCost = reportedCost;
    }

    @NonNull
    public static TokenUsage estimated(int input, int output) {
        return new TokenUsage(input, 0, 0, output, 0, true, null);
    }

    /** All that went in. */
    public int prompt() {
        return input + cacheRead + cacheWrite;
    }

    /** All of it: the room it took in the window. */
    public int total() {
        return prompt() + output;
    }

    /**
     * What a chat completion's {@code usage} says; null when it says nothing. {@code prompt_tokens} holds the kept part
     * too, which OpenAI, OpenRouter and most name in {@code prompt_tokens_details} and DeepSeek beside it.
     */
    @Nullable
    public static TokenUsage read(@Nullable JSONObject usage) {
        if (usage == null) return null;
        int prompt = usage.optInt("prompt_tokens", 0);
        int output = usage.optInt("completion_tokens", 0);
        if (prompt <= 0 && output <= 0) return null;
        JSONObject of = usage.optJSONObject("prompt_tokens_details");
        int read = of == null ? 0 : of.optInt("cached_tokens", 0);
        if (read == 0) read = usage.optInt("prompt_cache_hit_tokens", 0);
        read = Math.min(Math.max(0, read), prompt);
        int write = Math.min(Math.max(0, of == null ? 0 : of.optInt("cache_write_tokens", 0)), prompt - read);
        JSONObject wrote = usage.optJSONObject("completion_tokens_details");
        int reasoning = wrote == null ? 0 : wrote.optInt("reasoning_tokens", 0);
        // Some count the thinking beside the answer: then only the total holds all three.
        if (reasoning > 0 && usage.optInt("total_tokens", 0) == prompt + output + reasoning) output += reasoning;
        double cost = usage.optDouble("cost", Double.NaN);
        return new TokenUsage(prompt - read - write, read, write, output, reasoning, false, Double.isNaN(cost) || cost < 0 ? null : cost);
    }
}
