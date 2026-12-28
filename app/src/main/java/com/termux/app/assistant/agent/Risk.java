package com.termux.app.assistant.agent;

/** What one call of a tool would do, from least to most: the order is compared. */
public enum Risk {
    /** Looks, changes nothing. */
    READ,
    /** Makes or changes something that can be made again. */
    CHANGE,
    /** Deletes, or overwrites what lies outside the chat's folder. */
    DESTRUCTIVE,
    /** Asked in every mode: a root action, typing in a terminal the user shared, notifications to a service. */
    ALWAYS
}
