package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/** In-memory ports for {@link Conversation}: a chat store, an engine that records what it is told, and a queue executor. */
final class ConversationFakes {
    private ConversationFakes() {
    }

    /** Runs work only when told to, in the order it came: a load that lands later than the page moved on. */
    static final class Queue implements Executor {
        final List<Runnable> work = new ArrayList<>();

        @Override public void execute(Runnable r) { work.add(r); }

        void runAll() {
            while (!work.isEmpty()) work.remove(0).run();
        }
    }

    static final class Store implements Conversation.Store {
        final Map<Long, AssistantChat> chats = new LinkedHashMap<>();
        final Map<Long, List<AssistantMessage>> messages = new LinkedHashMap<>();
        long nextId = 1;
        long nextMessage = 100;
        long now = 1000;
        boolean refuseCreate;
        /** The chat that cannot be deleted, as with no room left; 0 for none. */
        long stuck;
        /** How often a chat's messages were read. */
        int reads;
        /** The chat of an agent, and the one that started it. */
        final Map<Long, Long> startedBy = new LinkedHashMap<>();

        long add(String title) {
            long id = nextId++;
            chats.put(id, new AssistantChat(id, title, now, now++));
            messages.put(id, new ArrayList<>());
            return id;
        }

        long append(long chatId, String role, String text, String state) {
            AssistantMessage m = new AssistantMessage(nextMessage++, chatId, role, text, state, null, now++);
            messages.get(chatId).add(m);
            return m.id;
        }

        @Override public long createChat(long nowMs) { return refuseCreate ? -1L : add(""); }

        @Nullable @Override public AssistantChat chat(long id) { return chats.get(id); }

        @NonNull @Override public List<AssistantChat> listChats(@Nullable String query) {
            List<AssistantChat> all = new ArrayList<>(chats.values());
            Collections.reverse(all);
            return all;
        }

        @NonNull @Override public List<AssistantChat> latestChats(int n) {
            List<AssistantChat> all = listChats(null);
            return new ArrayList<>(all.subList(0, Math.min(n, all.size())));
        }

        @NonNull @Override public List<AssistantMessage> messages(long chatId) {
            reads++;
            List<AssistantMessage> m = messages.get(chatId);
            return m == null ? Collections.<AssistantMessage>emptyList() : new ArrayList<>(m);
        }

        @Override public void deleteChat(long chatId) {
            if (chatId == stuck) throw new IllegalStateException("no room");
            chats.remove(chatId);
            messages.remove(chatId);
            startedBy.remove(chatId);
        }

        @NonNull @Override public java.util.Set<Long> withAgents(@NonNull java.util.Collection<Long> of) {
            java.util.Set<Long> all = new java.util.LinkedHashSet<>(of);
            for (Map.Entry<Long, Long> each : startedBy.entrySet()) if (of.contains(each.getValue())) all.add(each.getKey());
            return all;
        }
    }

    static final class Runner implements Conversation.Runner {
        final List<String> calls = new ArrayList<>();
        final List<AssistantEngine.Listener> listeners = new ArrayList<>();
        boolean accept = true;
        boolean generating;
        long generatingChat = -1L;
        long generatingMessage;
        AssistantJob job;
        boolean ready = true;
        /** The chats deleted for good, each with whether its files went too. */
        final List<String> gone = new ArrayList<>();

        @Override public void chatDeleted(long chatId, boolean files) {
            gone.add(chatId + (files ? " with files" : ""));
        }

        void answering(long chat, long message) {
            generating = true;
            generatingChat = chat;
            generatingMessage = message;
        }

        /** A second chat being answered; -1 for none. */
        long alsoChat = -1L, alsoMessage;
        AssistantJob alsoJob;

        void alsoAnswering(long chat, long message, AssistantJob job) {
            alsoChat = chat;
            alsoMessage = message;
            alsoJob = job;
        }

        Conversation.Waits waits = Conversation.Waits.FOR_MODEL;
        /** What agents' answers broke off with, by their chat. */
        Map<Long, Conversation.Work> offWork = new HashMap<>();

        @NonNull @Override public Map<Long, Conversation.Work> offWork(long parent) { return new HashMap<>(offWork); }

        void ends() {
            generating = false;
            generatingChat = -1L;
            generatingMessage = 0L;
        }

        void emitChats() {
            for (AssistantEngine.Listener l : new ArrayList<>(listeners)) l.onChatsChanged();
        }

        void emitMessage(long chat, long message) {
            for (AssistantEngine.Listener l : new ArrayList<>(listeners)) l.onMessageChanged(chat, message);
        }

        void emitRejected(long chat, String text) {
            for (AssistantEngine.Listener l : new ArrayList<>(listeners)) l.onSendRejected(chat, text);
        }

        void emitHandled(long chat, String text) {
            for (AssistantEngine.Listener l : new ArrayList<>(listeners)) l.onHandled(chat, text);
        }

        private static String shown(@NonNull List<File> images) {
            StringBuilder out = new StringBuilder();
            for (File image : images) out.append(" +").append(image.getName());
            return out.toString();
        }

        @Override public boolean send(long chatId, @NonNull String text, @NonNull List<File> images) {
            calls.add("send " + chatId + " " + text + shown(images));
            return accept;
        }

        /** The folders of the user's that chats work in. */
        final Map<Long, String> folders = new HashMap<>();
        boolean refusesFolders;

        @Nullable @Override public String folder(long chatId) { return folders.get(chatId); }

        /** The coding agents that answer in chats of their own. */
        final Map<Long, StartedAgent> agents = new HashMap<>();

        @Nullable @Override public StartedAgent agentOf(long chatId) { return agents.get(chatId); }

        /** Where agents' chats are made; null makes none. */
        @Nullable Store store;

        @Override public long beginWith(@NonNull AgentPick pick, @Nullable String folder) {
            calls.add("begin " + pick.kind.program + " " + folder);
            if (store == null || folder != null && refusesFolders) return -1L;
            long id = store.add("");
            agents.put(id, new StartedAgent(id, pick.kind, "", pick.model, pick.effort, null, 0L));
            if (folder != null) folders.put(id, folder);
            return id;
        }

        @Override public void setAgentPick(long chatId, @NonNull AgentPick pick) {
            agents.put(chatId, agents.get(chatId).with(pick));
        }

        final java.util.Set<Long> inSandbox = new java.util.HashSet<>();
        boolean sandboxRefused;

        @Override public boolean inSandbox(long chatId) { return inSandbox.contains(chatId); }

        @Override public boolean setInSandbox(long chatId, boolean in) {
            calls.add("sandbox " + chatId + " " + in);
            if (sandboxRefused) return false;
            if (in) inSandbox.add(chatId);
            else inSandbox.remove(chatId);
            return true;
        }

        @Override public boolean setFolder(long chatId, @Nullable String path) {
            if (refusesFolders) return false;
            calls.add("folder " + chatId + " " + path);
            if (path == null) folders.remove(chatId);
            else folders.put(chatId, path);
            return true;
        }

        @Override public boolean send(long chatId, @NonNull String text) {
            calls.add("send " + chatId + " " + text);
            return accept;
        }

        @Override public boolean hold(long chatId, @NonNull String text) {
            calls.add("hold " + chatId + " " + text);
            return accept;
        }

        /** The answer being written takes what is sent into it. */
        boolean steers;
        final List<AssistantEngine.Sent> queue = new ArrayList<>();
        final Map<Long, List<AssistantEngine.Steered>> steered = new HashMap<>();

        /** Its model gets the oldest that waits. */
        void delivers() {
            steered.computeIfAbsent(generatingMessage, id -> new ArrayList<>()).add(new AssistantEngine.Steered(queue.remove(0).text, 0, 0, Collections.emptyList()));
            for (AssistantEngine.Listener l : new ArrayList<>(listeners)) l.onQueueChanged(generatingChat);
        }

        @Override public boolean steer(long chatId, @NonNull String text, @NonNull List<File> images) {
            if (!steers || !isGenerating(chatId)) return false;
            calls.add("steer " + chatId + " " + text + shown(images));
            queue.add(new AssistantEngine.Sent(text, images));
            for (AssistantEngine.Listener l : new ArrayList<>(listeners)) l.onQueueChanged(chatId);
            return true;
        }

        @NonNull @Override public List<AssistantEngine.Sent> queued(long chatId) { return new ArrayList<>(queue); }

        @Override public AssistantEngine.Sent takeBack(long chatId, @NonNull String text) {
            AssistantEngine.Sent gone = null;
            for (AssistantEngine.Sent each : queue) if (each.text.equals(text)) gone = each;
            queue.remove(gone);
            if (gone != null) for (AssistantEngine.Listener l : new ArrayList<>(listeners)) l.onQueueChanged(chatId);
            return gone;
        }

        @NonNull @Override public List<AssistantEngine.Sent> takeAllBack(long chatId) {
            List<AssistantEngine.Sent> gone = new ArrayList<>(queue);
            queue.clear();
            return gone;
        }

        @NonNull @Override public Map<Long, List<AssistantEngine.Steered>> steeredIn(long chatId) { return new HashMap<>(steered); }

        @Override public boolean retry(long messageId) {
            calls.add("retry " + messageId);
            return true;
        }

        @Override public void stop(long chatId) {
            calls.add("stop " + chatId);
            generating = false;
        }

        @Override public void setAside(@NonNull java.util.Collection<Long> chats, boolean aside) { }

        @Override public void setModelReady(boolean r) {
            ready = r;
            calls.add("ready " + r);
        }

        @Override public void addListener(@NonNull AssistantEngine.Listener l) { if (!listeners.contains(l)) listeners.add(l); }

        @Override public void removeListener(@NonNull AssistantEngine.Listener l) { listeners.remove(l); }

        @NonNull @Override public List<Long> generatingChats() {
            List<Long> chats = new ArrayList<>();
            if (generating) chats.add(generatingChat);
            if (alsoChat > 0) chats.add(alsoChat);
            return chats;
        }

        @Override public boolean isGenerating(long chatId) { return generating && generatingChat == chatId || alsoChat == chatId; }

        /** Chats whose answer has ended, and nobody has heard how. */
        final java.util.Set<Long> ending = new java.util.HashSet<>();

        @Override public boolean isEnding(long chatId) { return ending.contains(chatId); }

        @Nullable @Override public Conversation.Live live(long chatId) {
            if (!isGenerating(chatId)) return null;
            boolean also = chatId == alsoChat;
            return new Conversation.Live(also ? alsoMessage : generatingMessage, "", "", AssistantEngine.AnswerPhase.NONE, 0L,
                also ? alsoJob : job, null, agents.get(chatId));
        }

        @Override public long generatingMessageId(long chatId) { return !isGenerating(chatId) ? 0L : chatId == alsoChat ? alsoMessage : generatingMessage; }

        @NonNull @Override public Conversation.Waits waits(long messageId) { return waits; }

    }

    /** How the answers of {@code runner} stand now, its question open. */
    static AssistantAnswers answers(@NonNull Runner runner) {
        return answers(runner, new AssistantApprovals());
    }

    @NonNull
    static AssistantAnswers answers(@NonNull Runner runner, @NonNull AssistantApprovals word) {
        if (runner.job != null && runner.job.asks()) word.open(runner.generatingMessage, runner.job.steps.size());
        AssistantAnswers answers = new AssistantAnswers(() -> runner, word, System::currentTimeMillis);
        answers.onChatsChanged();
        return answers;
    }

    static final class Memory implements Conversation.Memory {
        long saved = -1L;

        @Override public long load() { return saved; }

        @Override public void save(long chatId) {
            saved = chatId;
        }
    }

    /** Records what {@link Conversation} tells the page. */
    static class Observer implements Conversation.Observer {
        final List<Conversation.Change> changes = new ArrayList<>();
        final List<String> sent = new ArrayList<>();
        Conversation.ChatList list;

        @Override public void onChanged(@NonNull Conversation.Change change) { changes.add(change); }


        @Override public void onChatList(@NonNull Conversation.ChatList l) { list = l; }

        @Override public void onSent(@NonNull String text, @NonNull List<File> images, boolean accepted) { sent.add((accepted ? "ok " : "refused ") + text); }

        int foldersRefused;

        @Override public void onFolderRefused() { foldersRefused++; }
    }

    /** Whether the engine answers any chat. */
    static boolean answers(@NonNull AssistantEngine engine) {
        return !engine.generatingChats().isEmpty();
    }

    static void stopAll(@NonNull AssistantEngine engine) {
        for (long chat : engine.generatingChats()) engine.stop(chat);
    }

    /** The message being written, when only one is; 0 for none. */
    static long writing(@NonNull AssistantEngine engine) {
        return answers(engine) ? engine.generatingMessageId(engine.generatingChats().get(0)) : 0L;
    }

    @NonNull
    static AssistantEngine.AnswerPhase phase(@NonNull AssistantEngine engine) {
        return answers(engine) ? engine.live(engine.generatingChats().get(0)).phase : AssistantEngine.AnswerPhase.NONE;
    }
}
