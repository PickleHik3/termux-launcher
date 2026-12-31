package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.extensions.AssistantExtensions;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Deletes chats for good, with all that anyone keeps of them. Whichever way the user deletes one (the chats list, a chat's
 * row or all of them in Settings), it ends in {@link #gone}: who begins to keep something of a chat lets go of it there.
 */
final class ChatRemoval {
    private static final String LOG_TAG = "AssistantRemoval";
    /** How long what was made in a chat waits for the chat's commands to die. */
    private static final long DYING_MS = 5_000L;

    /** The engine, as far as this needs it. */
    interface Chats {
        void stop(long chatId);

        void changed();
    }

    private final AnswerKit kit;
    private final AssistantChatStore store;
    private final AnswerTurns turns;
    private final Chats chats;
    /** One at a time, behind what stops a chat's commands. */
    private final Executor inLine;
    /** Side by side, for what may take a moment. */
    private final Executor aside;
    private final Executor main;
    private final LongSupplier clock;
    @Nullable private volatile AssistantStorage storage;

    ChatRemoval(@NonNull AnswerKit kit, @NonNull AnswerTurns turns, @NonNull Chats chats, @NonNull Executor inLine,
                @NonNull Executor aside, @NonNull Executor main, @NonNull LongSupplier clock) {
        this.kit = kit;
        this.store = kit.store;
        this.turns = turns;
        this.chats = chats;
        this.inLine = inLine;
        this.aside = aside;
        this.main = main;
        this.clock = clock;
    }

    void setStorage(@NonNull AssistantStorage storage) {
        this.storage = storage;
    }

    @NonNull
    AssistantStorage storage() {
        return java.util.Objects.requireNonNull(storage);
    }

    /** Deletes a chat with its answer being written; {@code files}: and what was made in it. Main thread. */
    void delete(long chatId, boolean files) {
        List<StartedAgent> its = new ArrayList<>();
        AtomicBoolean gone = new AtomicBoolean();
        // First in line, as in deleteAll.
        inLine.execute(() -> {
            its.addAll(store.agentsStartedBy(chatId));
            gone.set(onDisk(() -> {
                kit.cards.forget(store.messages(chatId));
                store.deleteChat(chatId);
                store.compact();
            }));
            chats.changed();
        });
        chats.stop(chatId);
        inLine.execute(() -> {
            if (gone.get()) main.execute(() -> {
                gone(chatId, files);
                // Again: who counts what is kept counted some of it still.
                inLine.execute(chats::changed);
                // An agent's chat is part of the one that started it.
                for (StartedAgent each : its) delete(each.chatId, files);
            });
        });
    }

    /**
     * Deletes every chat, with the answers being written; {@code files}: and what was made in the chats, those deleted
     * before too. Main thread.
     */
    void deleteAll(boolean files) {
        List<AssistantChat> all = new ArrayList<>();
        // The chats first in line: a question that waits behind an answer stopped below finds none to be asked in.
        inLine.execute(() -> {
            all.addAll(store.allChats());
            if (!onDisk(store::deleteAllChats)) all.clear();
            kit.cards.clear();
            // One that was begun meanwhile has no chat any more.
            for (long chat : turns.chats()) chats.stop(chat);
            chats.changed();
        });
        for (long chat : turns.chats()) chats.stop(chat);
        // At once, with the terminals of a chat that is not begun yet and the program the extensions run in.
        AssistantTerminal shell = kit.terminal;
        if (shell != null) shell.endAllChats();
        AssistantExtensions extensions = kit.extensions;
        if (extensions != null) extensions.allChatsDeleted();
        inLine.execute(() -> main.execute(() -> {
            for (AssistantChat chat : all) gone(chat.id, false);
            inLine.execute(() -> {
                onDisk(store::compact);
                AssistantStorage storage = this.storage;
                if (storage != null) clearGone(storage);
                chats.changed();
                if (files && storage != null) removeFiles(() -> storage.clearGone(AssistantStorage.Kind.FILES));
            });
        }));
    }

    /** The chat is not in the store any more: everybody lets go of what they keep of it. Main thread; the disk is worked on later. */
    void gone(long chatId, boolean files) {
        kit.approvals.forgetChat(chatId);
        AssistantPhone.chatDeleted(chatId);
        AssistantTerminal shell = kit.terminal;
        if (shell != null) shell.endChat(chatId);
        AssistantExtensions extensions = kit.extensions;
        if (extensions != null) extensions.chatDeleted(chatId);
        AssistantAgent agent = kit.agent;
        AgentLinks links = kit.links;
        File images = kit.images;
        AttachedCopies attached = kit.attached;
        AssistantStorage storage = this.storage;
        // In line behind what stops the chat's commands: one that still ran would write into what is being removed.
        inLine.execute(() -> {
            // First: the chat's folder goes only when it is empty.
            if (attached != null) attached.chatDeleted(chatId);
            if (agent != null) agent.chatDeleted(chatId);
            // Its agent's program and its web page take a moment to end.
            aside.execute(() -> {
                if (links != null) links.close(chatId);
                AssistantWeb.chatDeleted(chatId);
            });
            if (images != null) AssistantStorage.clear(new File(images, String.valueOf(chatId)), false);
            if (storage == null) return;
            storage.clearGone(AssistantStorage.Kind.CHATS);
            if (files) removeFiles(() -> storage.deleteFiles(chatId));
        });
    }

    /** Removes the sandbox with all that was installed and saved in it, unless a chat works in it. In line behind a deletion of chats. */
    void deleteSandbox() {
        AssistantStorage storage = this.storage;
        if (storage != null) inLine.execute(() -> removeFiles(storage::deleteSandbox));
    }

    /** Deletes the Assistant's own browser profile, and closes its pages. */
    void deleteWeb() {
        AssistantStorage storage = this.storage;
        if (storage != null) inLine.execute(() -> removeFiles(storage::deleteWeb));
    }

    /**
     * Lets go what the user does not keep any longer: the oldest of the long outputs, in chats not used for that many
     * days all but the ends of what the tools printed, and what a deleted chat left behind. Between two chats it ends
     * when {@code stopped}.
     */
    @WorkerThread
    void cleanUp(@NonNull BooleanSupplier stopped) {
        int days = store.keepDays();
        AssistantStorage storage = this.storage;
        AssistantAgent agent = kit.agent;
        if (days == 0 || storage == null) return;
        long now = clock.getAsLong(), before = now - TimeUnit.DAYS.toMillis(days);
        if (agent != null) agent.trimOutputs(turns::works, now);
        clearGone(storage);
        for (long chat : store.longSteps(before, AgentTranscript.LONG_RESULT_CHARS)) {
            if (stopped.getAsBoolean()) return;
            if (!turns.works(chat)) store.rewriteSteps(chat, before, AgentTranscript::shortened);
        }
        store.compact();
    }

    /** What goes with a chat, of chats that are no more: the app may have ended before it was all removed. */
    private static void clearGone(AssistantStorage storage) {
        storage.clearGone(AssistantStorage.Kind.PICTURES);
        storage.clearGone(AssistantStorage.Kind.OUTPUT);
        storage.clearGone(AssistantStorage.Kind.CHATS);
    }

    /** This process is the home screen's: false on a phone with no room left, which keeps what it had. */
    static boolean onDisk(@NonNull Runnable work) {
        try {
            work.run();
            return true;
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "Could not be stored: " + e.getMessage());
            return false;
        }
    }

    /** On a thread of its own: a project can be a hundred thousand files, and Stop waits for nobody. */
    private void removeFiles(Runnable work) {
        Thread thread = AssistantEngine.daemon(() -> {
            // What a command left in the background still writes stays, and can be deleted.
            turns.awaitStopped(DYING_MS);
            work.run();
            chats.changed();
        }, "assistant-files");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }
}
