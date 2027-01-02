package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.assistant.agent.tools.SavedOutput;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongFunction;
import java.util.function.LongPredicate;

/**
 * What the Assistant keeps on the phone, by kind and by chat: how much it is, and its removal. Beside the store each
 * kind is a folder with a folder for each chat, named by its id; whatever else lies there is not the Assistant's and
 * is neither counted nor removed. No link is followed.
 */
@WorkerThread
public final class AssistantStorage {
    public enum Kind {
        /** What was made in the chats' own folders. The user's: it goes only when they say so. */
        FILES,
        /** The chats themselves, with what the tools printed and what the files they changed were before. */
        CHATS,
        /** Copies of the pictures in a chat. They go with it, as {@link #OUTPUT} does. */
        PICTURES,
        /** The whole of outputs too long for the model. */
        OUTPUT
    }

    /** How much there is in some folders. */
    public static final class Tally {
        private static final int NAMES = 5;

        public int files;
        public long bytes;
        /** Whether all of it was counted in the time there was. */
        public boolean whole = true;
        /** The largest, from their chat's folder on, the largest first. */
        @NonNull public final List<String> largest = new ArrayList<>();
        private final List<Long> sizes = new ArrayList<>();

        private void add(String name, long size) {
            files++;
            bytes += size;
            int at = sizes.size();
            while (at > 0 && sizes.get(at - 1) < size) at--;
            if (at >= NAMES) return;
            sizes.add(at, size);
            largest.add(at, name);
            if (sizes.size() <= NAMES) return;
            sizes.remove(NAMES);
            largest.remove(NAMES);
        }
    }

    /** What one chat has of a kind. */
    public static final class Item {
        public final long chatId;
        /** Empty for a chat without a name yet; null for one that is deleted. */
        @Nullable public final String title;
        public final long bytes;
        /** How many files; 0 for a chat itself. */
        public final int files;
        @NonNull public final List<String> largest;
        /** The chat writes an answer now. */
        public final boolean works;

        private Item(long chatId, @Nullable String title, long bytes, int files, @NonNull List<String> largest, boolean works) {
            this.chatId = chatId;
            this.title = title;
            this.bytes = bytes;
            this.files = files;
            this.largest = largest;
            this.works = works;
        }
    }

    /** All of it, each kind's chats with the largest first. */
    public static final class Kept {
        private final Map<Kind, List<Item>> items = new EnumMap<>(Kind.class);
        /** What is installed and saved in the sandbox, and whether a chat works in it now. */
        public long sandboxBytes;
        public boolean sandboxWorks;
        /** What pages keep in the Assistant's own browser, its sign-ins with it. */
        public long webBytes;
        /** What the tools printed takes most of the chats' room. */
        public boolean mostlyTools;

        @NonNull
        public List<Item> of(@NonNull Kind kind) {
            List<Item> of = items.get(kind);
            return of == null ? Collections.emptyList() : of;
        }

        public long bytes(@NonNull Kind kind) {
            long bytes = 0;
            for (Item each : of(kind)) bytes += each.bytes;
            return bytes;
        }

        public long bytes() {
            long bytes = sandboxBytes + webBytes;
            for (Kind each : Kind.values()) bytes += bytes(each);
            return bytes;
        }
    }

    private final AssistantChatStore store;
    private final File home;
    private final Map<Kind, File> roots = new EnumMap<>(Kind.class);
    private final LongPredicate works;
    private final File sandbox;
    private final File web;
    /** Closes its pages and deletes it. */
    @Nullable private volatile Runnable webDeletes;
    @Nullable private final File earlier;
    @Nullable private volatile OtherAgents.Git git;
    @Nullable private volatile AttachedCopies attached;

    /** {@code earlier}: where {@code EarlierFiles} keeps its own; {@code works}: whether the chat of that id writes an answer now. */
    AssistantStorage(@NonNull AssistantChatStore store, @NonNull File home, @Nullable File pictures, @Nullable File earlier, @NonNull LongPredicate works) {
        this.earlier = earlier;
        this.store = store;
        this.home = home;
        this.works = works;
        sandbox = AssistantSandbox.folder(home);
        web = AssistantWeb.folder(home);
        roots.put(Kind.FILES, new File(home, AssistantChatStore.CHATS_BEFORE));
        roots.put(Kind.OUTPUT, new File(home, ".assistant/output"));
        if (pictures != null) roots.put(Kind.PICTURES, pictures);
    }

    /** What tells a project that an agent's copy of it was deleted. */
    void setGit(@NonNull OtherAgents.Git git) {
        this.git = git;
    }

    /** What was sent with a question is in the chat's folder too, and was not made there. */
    void setAttached(@NonNull AttachedCopies copies) {
        attached = copies;
    }

    void setWeb(@NonNull Runnable deletes) {
        webDeletes = deletes;
    }

    void deleteWeb() {
        Runnable deletes = webDeletes;
        if (deletes != null) deletes.run();
    }

    @NonNull
    public Kept read() {
        Map<Long, String> titles = new HashMap<>();
        for (AssistantChat chat : store.allChats()) titles.put(chat.id, chat.title);
        Kept kept = new Kept();
        for (Kind kind : roots.keySet()) {
            List<Item> items = new ArrayList<>();
            for (long chat : folders(kind)) {
                Tally tally = count(kind, Collections.singleton(chat), Long.MAX_VALUE);
                if (tally.files == 0) continue;
                items.add(new Item(chat, titles.get(chat), tally.bytes, tally.files, tally.largest, works.test(chat)));
            }
            put(kept, kind, items);
        }
        List<Item> chats = new ArrayList<>();
        Map<Long, long[]> sizes = store.sizes();
        long all = 0, tools = 0;
        for (Map.Entry<Long, String> chat : titles.entrySet()) {
            long[] size = sizes.getOrDefault(chat.getKey(), new long[2]);
            Tally before = new Tally();
            if (earlier != null) count(before, new File(earlier, String.valueOf(chat.getKey())).toPath(), Long.MAX_VALUE);
            all += size[0];
            tools += size[1];
            chats.add(new Item(chat.getKey(), chat.getValue(), size[0] + before.bytes, 0, Collections.emptyList(), works.test(chat.getKey())));
        }
        put(kept, Kind.CHATS, chats);
        kept.mostlyTools = tools > all / 2;
        Tally tally = new Tally();
        count(tally, sandbox.toPath(), Long.MAX_VALUE);
        kept.sandboxBytes = tally.bytes;
        Tally pages = new Tally();
        count(pages, web.toPath(), Long.MAX_VALUE);
        kept.webBytes = pages.bytes;
        for (long chat : titles.keySet()) kept.sandboxWorks |= works.test(chat) && store.inSandbox(chat);
        return kept;
    }

    private static void put(Kept kept, Kind kind, List<Item> items) {
        items.sort(Comparator.<Item>comparingLong(each -> each.bytes).reversed().thenComparing(each -> -each.chatId));
        kept.items.put(kind, items);
    }

    /**
     * What was made in {@code chats} and by the agents they started, null for all there ever were; counted for {@code mostMs} at
     * most. Copies of what the user sent there are not: they go with their chat.
     */
    @NonNull
    public Tally files(@Nullable Collection<Long> chats, long mostMs) {
        AttachedCopies attached = this.attached;
        return count(Kind.FILES, chats == null ? folders(Kind.FILES) : store.withAgents(chats), mostMs,
            chat -> attached == null ? Collections.emptySet() : attached.unchanged(chat));
    }

    @NonNull
    private Tally count(Kind kind, Collection<Long> chats, long mostMs) {
        return count(kind, chats, mostMs, chat -> Collections.emptySet());
    }

    /** {@code but}: those of a chat's files that are left out. */
    @NonNull
    private Tally count(Kind kind, Collection<Long> chats, long mostMs, LongFunction<Set<File>> but) {
        Tally tally = new Tally();
        long until = mostMs == Long.MAX_VALUE ? Long.MAX_VALUE : System.nanoTime() / 1_000_000L + mostMs;
        for (long chat : chats) {
            count(tally, folder(kind, chat).toPath(), until, but.apply(chat));
            if (!tally.whole) break;
        }
        return tally;
    }

    private static void count(Tally tally, Path folder, long until) {
        count(tally, folder, until, Collections.emptySet());
    }

    /** Adds what is in {@code folder} but for {@code out}, until that time. */
    private static void count(Tally tally, Path folder, long until, Set<File> out) {
        walk(folder, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (out.contains(file.toFile())) return FileVisitResult.CONTINUE;
                tally.add(folder.relativize(file).toString(), attributes.size());
                if (until == Long.MAX_VALUE || System.nanoTime() / 1_000_000L < until) return FileVisitResult.CONTINUE;
                tally.whole = false;
                return FileVisitResult.TERMINATE;
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException e) {
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Removes the sandbox, with what was installed and saved in it; not while a chat works there. */
    void deleteSandbox() {
        for (AssistantChat chat : store.allChats()) if (works.test(chat.id) && store.inSandbox(chat.id)) return;
        AssistantSandbox.delete(sandbox);
    }

    /**
     * Removes what the chat has of {@code kind}, but never a chat itself: that is the engine's. Of a chat at work
     * nothing goes: its answer may have begun after the user was asked.
     */
    public void delete(@NonNull Kind kind, long chatId) {
        File root = roots.get(kind);
        boolean there = store.chat(chatId) != null;
        if (root == null || there && works.test(chatId)) return;
        String name = String.valueOf(chatId);
        // A command left running goes on, and keeps the file it writes.
        if (kind == Kind.OUTPUT) SavedOutput.trim(root, 0, Long.MAX_VALUE, each -> !each.equals(name));
        // Its terminal may stand in the folder of a chat that is still there.
        else if (kind == Kind.FILES) clearFiles(folder(kind, chatId), there);
        else clear(new File(root, name), there);
    }

    /** Removes what was made in a chat that is being deleted. */
    void deleteFiles(long chatId) {
        clearFiles(folder(Kind.FILES, chatId), false);
    }

    private void clearFiles(File folder, boolean keepFolder) {
        OtherAgents.Git git = this.git;
        AgentCopies copies = new AgentCopies(folder);
        clear(folder, keepFolder);
        if (git != null) copies.forget(git);
    }

    /** Removes what is left of chats that are no more. Ids are not given twice: one begun meanwhile keeps its own. */
    void clearGone(@NonNull Kind kind) {
        for (long chat : folders(kind)) if (store.chat(chat) == null) delete(kind, chat);
        if (kind != Kind.CHATS) return;
        for (long chat : folders(earlier)) if (store.chat(chat) == null) clear(new File(earlier, String.valueOf(chat)), false);
    }

    private List<Long> folders(Kind kind) {
        List<Long> out = folders(roots.get(kind));
        // Of what is in the user's home, only what was made for a chat.
        if (kind == Kind.FILES) {
            java.util.Set<Long> in = store.inHome();
            out.removeAll(in);
            for (long chat : folders(new File(home, AssistantChatStore.CHATS))) if (in.contains(chat)) out.add(chat);
        }
        return out;
    }

    private File folder(Kind kind, long chat) {
        return kind == Kind.FILES ? store.folder(home, chat) : new File(roots.get(kind), String.valueOf(chat));
    }

    private static List<Long> folders(@Nullable File root) {
        List<Long> out = new ArrayList<>();
        String[] names = root == null ? null : root.list();
        if (names != null) for (String name : names) {
            // As the app writes an id, and no other way.
            if (name.matches("[1-9][0-9]{0,17}")) out.add(Long.parseLong(name));
        }
        return out;
    }

    static void clear(File folder, boolean keepFolder) {
        Path top = folder.toPath();
        walk(top, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                // Some tools write-protect what they download; it is still the user's to delete.
                //noinspection ResultOfMethodCallIgnored
                directory.toFile().setWritable(true);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                return remove(file);
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException e) {
                // A folder that cannot be read is made so, once.
                File shut = file.toFile();
                if (Files.isDirectory(file, java.nio.file.LinkOption.NOFOLLOW_LINKS) && !shut.canRead()
                    && shut.setReadable(true) && shut.setExecutable(true)) clear(shut, false);
                return remove(file);
            }

            @Override public FileVisitResult postVisitDirectory(Path directory, IOException e) {
                return keepFolder && directory.equals(top) ? FileVisitResult.CONTINUE : remove(directory);
            }

            private FileVisitResult remove(Path path) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // What will not go is still counted, and can be tried again.
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void walk(Path top, SimpleFileVisitor<Path> visitor) {
        try {
            // A link is a file here: what it leads to is not the chat's.
            if (Files.exists(top, java.nio.file.LinkOption.NOFOLLOW_LINKS)) Files.walkFileTree(top, visitor);
        } catch (IOException ignored) {
            // As far as it can be read.
        }
    }
}
