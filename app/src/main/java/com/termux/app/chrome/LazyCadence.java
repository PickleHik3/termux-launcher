package com.termux.app.chrome;

/**
 * How much lazy mode stretches a repeating job's interval (or cuts its rate): the one number the
 * stats sampler and the status popover's Media tab (seek ticker, bars capture) both read.
 */
public final class LazyCadence {

    /** Lazy mode makes a repeat three times rarer. */
    public static final long MULTIPLIER = 3L;

    private LazyCadence() {}
}
