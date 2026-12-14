package com.termux.app.assistant;

import com.termux.shared.termux.TermuxConstants;

/**
 * The Assistant's way in from outside the launcher's own views: an intent the activity answers
 * by opening the AI page ({@link com.termux.app.wall.AiPagePlace#open}).
 */
public final class AssistantEntry {

    /**
     * Intent action for the launcher activity: open the Assistant page, adding it first when the
     * wall has none. Sent to the launcher with an explicit component, so no manifest filter.
     */
    public static final String ACTION_OPEN_ASSISTANT =
        TermuxConstants.TERMUX_PACKAGE_NAME + ".app.open_assistant";

    private AssistantEntry() {}
}
