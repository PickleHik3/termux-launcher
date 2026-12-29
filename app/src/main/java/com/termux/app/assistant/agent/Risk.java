package com.termux.app.assistant.agent;

/** What one call of a tool would do, from least to most: the order is compared. */
public enum Risk {
    /** Looks, changes nothing. */
    READ,
    /** Makes or changes something that can be made again. */
    CHANGE,
    /** Changes a file of the user's own, one outside the chat's folder, which stays but not as it was. */
    OVERWRITE,
    /** Loses something outside the chat's folder: deletes or moves it, or undoes work in a way hard to take back. */
    DESTRUCTIVE,
    /** Asked in every mode: a root action, typing in a terminal the user shared, notifications to a service,
     *  what the user has set for the Assistant itself, and what changes the phone beyond the app. */
    ALWAYS,
    /** Never run, and never asked about: it can erase the phone or leave it unable to start. The user is told the
     *  command, and runs it themselves if they must. */
    NEVER
}
