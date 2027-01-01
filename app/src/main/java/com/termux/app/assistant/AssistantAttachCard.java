package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/** What the chat can be given, in a card at the Dock's Attach button: a file, one of the user's terminals, a sandbox to work in. */
final class AssistantAttachCard {
    private static final float WIDTH_DP = 210f, /** With a row that needs more words. */ WIDE_DP = 304f;

    enum Answers {
        /** The Assistant, which can use all of it. */
        ASSISTANT,
        /** A model that can use none. */
        PLAIN_MODEL,
        /** A coding agent: it is given files. */
        CODING_AGENT
    }

    interface Host {
        /** Who answers in the chat. */
        @NonNull Answers answers();

        void chooseModel(@NonNull AssistantPopupCard.Anchor at);

        void addFile();

        void addTerminal(@NonNull AssistantPopupCard.Anchor at);

        /** An answer is written in this chat, which stays where it works until that ends. */
        boolean isAnswering();

        /** Where the sandbox is for this chat; null where chats are not offered one. */
        @Nullable default Box sandbox() {
            return null;
        }

        void setSandbox(boolean in);

        /** Puts the chat in the sandbox and sets that up, on the install screen; that alone while it is on its way. */
        void setUpSandbox();
    }

    /** The sandbox, for the chat this is asked of. */
    enum Box { OUT, IN, OUT_MISSING, IN_MISSING, OUT_COMING, IN_COMING;
        boolean in() {
            return this == IN || this == IN_MISSING || this == IN_COMING;
        }
    }

    @NonNull private final AssistantPopupCard card;
    @NonNull private final Host host;

    AssistantAttachCard(@NonNull AssistantPopupCard card, @NonNull Host host) {
        this.card = card;
        this.host = host;
    }

    void show(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        String title = c.getString(R.string.assistant_add_title);
        AssistantCardList list = new AssistantCardList(c, p);
        Answers answers = host.answers();
        if (answers == Answers.PLAIN_MODEL) {
            list.row(R.drawable.ic_ms_auto_awesome, c.getString(R.string.assistant_choose_model), null, 0, () -> host.chooseModel(at));
        } else {
            list.row(R.drawable.ic_rl_file, c.getString(R.string.assistant_add_file), null, 0, () -> {
                card.dismiss();
                host.addFile();
            });
        }
        if (answers == Answers.ASSISTANT) forAssistant(c, list, at, p);
        boolean few = answers != Answers.PLAIN_MODEL && (answers != Answers.ASSISTANT || host.sandbox() == null);
        card.show(list.view, at, few ? WIDTH_DP : WIDE_DP, title, p, null);
    }

    private void forAssistant(@NonNull Context c, @NonNull AssistantCardList list, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        Box box = host.sandbox();
        boolean boxed = box != null && box.in(), answering = host.isAnswering();
        list.row(R.drawable.ic_ms_terminal, c.getString(R.string.assistant_add_terminal),
            boxed ? c.getString(R.string.assistant_add_terminal_sandbox) : null, 0, boxed ? null : () -> host.addTerminal(at));
        if (box == null) return;
        boolean missing = box == Box.OUT_MISSING || box == Box.IN_MISSING, coming = box == Box.OUT_COMING || box == Box.IN_COMING;
        list.row(R.drawable.ic_ms_deployed_code, c.getString(R.string.assistant_add_sandbox),
            answering ? c.getString(R.string.assistant_add_folder_later) : null,
            boxed ? R.drawable.ic_rl_check : 0, answering ? null : missing ? () -> aboutSandbox(c, at, p) : () -> {
                card.dismiss();
                if (coming) host.setUpSandbox();
                else host.setSandbox(!boxed);
            });
    }

    /** What it is and is not, before the first download. */
    private void aboutSandbox(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        String title = c.getString(R.string.assistant_add_sandbox);
        AssistantCardList list = new AssistantCardList(c, p).title(title).note(c.getString(R.string.assistant_sandbox_about));
        list.row(R.drawable.ic_rl_download, c.getString(R.string.assistant_sandbox_set_up), c.getString(R.string.assistant_sandbox_download), 0, () -> {
            card.dismiss();
            host.setUpSandbox();
        });
        card.show(list.view, at, WIDE_DP, title, p, null);
    }
}
