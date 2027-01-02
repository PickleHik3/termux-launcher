package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.models.LauncherToolRegistry;
import com.termux.app.models.LauncherToolRegistry.ToolMetadata;

import java.util.Arrays;
import java.util.List;

/** The Assistant's own tools, for its place in the {@link LauncherToolRegistry}. */
public final class AssistantTools {

    private AssistantTools() {}

    @NonNull
    public static List<ToolMetadata> tools() {
        return Arrays.asList(
            tool(LauncherToolRegistry.TOOL_ASSISTANT_CALL,
                "Call the Assistant over what is in front: its text field takes the Dock, and it sees the panes on the screen.",
                R.string.tool_assistant_call, R.string.tool_desc_assistant_call),
            tool(LauncherToolRegistry.TOOL_ASSISTANT_CHATS,
                "Show the Assistant's chats.",
                R.string.tool_assistant_chats, R.string.tool_desc_assistant_chats),
            tool(LauncherToolRegistry.TOOL_ASSISTANT_NEW_CHAT,
                "Start a new chat with the Assistant.",
                R.string.tool_assistant_new_chat, R.string.tool_desc_assistant_new_chat),
            tool(LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL,
                "Give the Assistant's chat a terminal, a picture or a folder to work in.",
                R.string.tool_assistant_share_terminal, R.string.tool_desc_assistant_share_terminal),
            tool(LauncherToolRegistry.TOOL_ASSISTANT_MODEL,
                "Choose the Assistant's model.",
                R.string.tool_assistant_model, R.string.tool_desc_assistant_model));
    }

    /** A tool of the palette's places, with nothing to ask and nothing at stake. */
    private static ToolMetadata tool(@NonNull String name, @NonNull String description, @StringRes int title,
                                     @StringRes int help) {
        return new ToolMetadata(name, description, LauncherToolRegistry.schemaEmpty(),
            LauncherToolRegistry.ToolRisk.LOW, false, LauncherToolRegistry.ToolExecutor.TERMINAL,
            LauncherToolRegistry.CATEGORY_WALL, title, help, null);
    }
}
