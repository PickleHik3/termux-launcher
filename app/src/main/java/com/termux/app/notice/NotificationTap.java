package com.termux.app.notice;

/**
 * The request code of every notification tap that opens an activity: one constant per tap.
 *
 * <p>Android treats two activity PendingIntents with the same request code and the same target
 * (action, data, component) as one, whatever their extras. A tap made with FLAG_UPDATE_CURRENT
 * then rewrites the extras of every other tap on its code, so a notification opens another one's
 * screen: the session notification opened Depth effects, and the sorting notification the Model
 * Centre. A tap takes its code from here, and a new tap gets a new constant.</p>
 *
 * <p>The codes are negative because the crash and plugin notifications draw theirs from a counter
 * that counts up from 0 ({@code TermuxNotificationUtils.getNextNotificationId}). A shell's
 * notification uses its tag's hash ({@code ShellNotifications}), which can be any int: it meets
 * one of these only if a tag hashes to exactly one of these few.</p>
 */
public enum NotificationTap {
    /** The terminal service's notification: the launcher as it is. */
    SESSION,
    /** A RUN_COMMAND background task's notification. */
    RUN_COMMAND,
    /** A Layered photo that finished or failed. */
    LAYERED_PHOTO,
    /** A photo shader being made: the editor in its photo flow. */
    SHADER_PHOTO_FLOW,
    /** A saved shader: the editor as the Shader list opens it. */
    SHADER_SAVED,
    /** The on-device AI benchmark's result. */
    AI_BENCH,
    /** An install finished. */
    INSTALL,
    /** Sorting apps into categories, and its result. */
    APP_SORTING,
    /** A pasted category reply. */
    CATEGORY_PASTE,
    /** The on-device AI runtime while it runs. */
    AI_RUNTIME,
    /** A model download: the Model Centre. */
    MODEL_DOWNLOAD,
    /** A model export. */
    MODEL_EXPORT,
    /** The media notification. */
    MEDIA,
    /** Category moves ready to review: Home, where the drawer offers them. */
    CATEGORY_REVIEW;

    /** This tap's request code, unlike every other tap's. */
    public int code() {
        return -1000 - ordinal();
    }
}
