package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

/** When the Assistant asks before a tool runs (ADR 0077 §8). */
public enum ApprovalMode {
    /** Before anything that changes something. */
    ASK,
    /** Before what deletes, or overwrites outside the chat's folder. */
    AUTO,
    /** Only before what asks in every mode. */
    FULL;

    /** Whether a call of {@code risk} waits for the user's word in this mode. */
    public boolean asks(@NonNull Risk risk) {
        switch (this) {
            case ASK:
                return risk != Risk.READ;
            case AUTO:
                return risk.compareTo(Risk.DESTRUCTIVE) >= 0;
            default:
                return risk == Risk.ALWAYS;
        }
    }
}
