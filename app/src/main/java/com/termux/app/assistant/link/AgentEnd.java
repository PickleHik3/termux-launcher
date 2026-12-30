package com.termux.app.assistant.link;

import androidx.annotation.NonNull;

/** How a turn of an agent's ended. */
public final class AgentEnd {
    public enum How { DONE, STOPPED, FAILED }

    static final AgentEnd DONE = new AgentEnd(How.DONE, ""), STOPPED = new AgentEnd(How.STOPPED, "");

    @NonNull public final How how;
    /** Why it failed, in the agent's own words; "" where it gave none. */
    @NonNull public final String why;

    private AgentEnd(@NonNull How how, @NonNull String why) {
        this.how = how;
        this.why = why;
    }

    @NonNull
    static AgentEnd failed(@NonNull String why) {
        return new AgentEnd(How.FAILED, why.trim());
    }
}
