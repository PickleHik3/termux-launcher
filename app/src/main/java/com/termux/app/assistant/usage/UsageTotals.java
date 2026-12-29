package com.termux.app.assistant.usage;

/** What several requests came to. */
public final class UsageTotals {
    public final int requests;
    public final long input, cacheRead, cacheWrite, output, reasoning;
    /** What the requests with a known price cost, in dollars. */
    public final double cost;
    /** Requests nobody knows the price of: {@link #cost} is without them. */
    public final int unpriced;
    /** Requests whose tokens the service did not tell, so that they are guessed. */
    public final int estimated;

    public UsageTotals(int requests, long input, long cacheRead, long cacheWrite, long output, long reasoning, double cost, int unpriced, int estimated) {
        this.requests = requests;
        this.input = input;
        this.cacheRead = cacheRead;
        this.cacheWrite = cacheWrite;
        this.output = output;
        this.reasoning = reasoning;
        this.cost = cost;
        this.unpriced = unpriced;
        this.estimated = estimated;
    }

    public long tokens() {
        return input + cacheRead + cacheWrite + output;
    }

    /** Whether {@link #cost} says anything: not when no request has a price. */
    public boolean hasCost() {
        return requests > unpriced;
    }
}
