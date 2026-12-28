package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/** When the Assistant asks before a tool runs (ADR 0078 §8). */
public enum ApprovalMode {
    /** Before anything that changes something. */
    ASK,
    /** Before what changes or loses a file of the user's own; what the chat made itself is its to change. */
    AUTO,
    /** Only before what loses something of the user's, and what asks in every mode. */
    FULL;

    /** The mode {@code Ask before} names ({@code SettingDeclarations.ASSISTANT_ASK_BEFORE}). */
    @NonNull
    public static ApprovalMode of(@NonNull String askBefore) {
        switch (askBefore) {
            case TERMUX_APP.ASSISTANT_ASK_EVERY_CHANGE:
                return ASK;
            case TERMUX_APP.ASSISTANT_ASK_DELETING_ONLY:
                return FULL;
            default:
                return AUTO;
        }
    }

    /** Whether a call of {@code risk} waits for the user's word in this mode. */
    public boolean asks(@NonNull Risk risk) {
        switch (this) {
            case ASK:
                return risk != Risk.READ;
            case AUTO:
                return risk.compareTo(Risk.OVERWRITE) >= 0;
            default:
                return risk.compareTo(Risk.DESTRUCTIVE) >= 0;
        }
    }
}
