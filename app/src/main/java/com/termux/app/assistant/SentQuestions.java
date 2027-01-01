package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentSteer;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * What the user sends into one answer while it is made. Each question is here from {@link #add} until exactly one of
 * these has it: the answer's model ({@link #next}, then {@link #kept}, unless it failed before a word to it: {@link #askNext}), the user again ({@link #takeBack}, or handed
 * back when a picture of it cannot be read), an extension that dealt with it, or the chat as a held question
 * ({@link #end}). It stands in the store all that time, so that a process that ends loses none.
 *
 * <p>Any thread may call. {@link #next}, {@link #kept}, {@link #askAgain} and {@link #end} are the answer's own.
 */
final class SentQuestions {
    /** The chat the answer is in, as its questions need it. Told of what became of them on the caller's thread. */
    interface Chat {
        /** The chat's own copies of {@code files}; null when one cannot be read. */
        @Nullable List<AgentImage> copies(@NonNull List<File> files);

        /** What the extensions make of a question; null where none look at it. May take long. */
        @Nullable Heard hear(@NonNull String text);

        /** What the model is told in the place of {@code text}; null for the text itself. */
        @Nullable String expand(@NonNull String text);

        /** The answer was stopped: what an extension said of a question since may be cut short. */
        boolean stopped();

        /** A picture of it cannot be read: it is the user's again. */
        void rejected(@NonNull String text, @NonNull List<File> files);

        /** An extension dealt with it. */
        void handled(@NonNull String text);

        /** The model has it, in message {@code messageId}. */
        void given(long messageId, @NonNull String text);

        /** It is a held question now, answered as message {@code waiting}. */
        void held(long waiting);

        /** What waits is not what it was. */
        void changed();
    }

    /** What the extensions made of a question. */
    static final class Heard {
        /** They dealt with it: there is nothing to ask. */
        final boolean handled;
        @NonNull final String text;

        Heard(boolean handled, @NonNull String text) {
            this.handled = handled;
            this.text = text;
        }
    }

    private static final class Question {
        /** As sent, or what the extensions made of it once {@link #heard}; written under {@link #disk}. */
        @NonNull volatile String text;
        volatile boolean heard;
        @NonNull final List<File> files;
        /** The chat's copies of {@link #files}; null until made. Written under {@link #disk}, as {@link #row}. */
        @Nullable volatile List<AgentImage> images;
        /** Its row in the store; 0 while it has none. */
        long row;

        Question(@NonNull String text, @NonNull List<File> files) {
            this.text = text;
            this.files = files;
        }

        @Nullable String imagesJson() {
            List<AgentImage> images = this.images;
            return images == null || images.isEmpty() ? null : AgentImage.toJson(images).toString();
        }

        @NonNull AssistantEngine.Sent sent() {
            List<AgentImage> copied = images;
            if (copied == null) return new AssistantEngine.Sent(text, files);
            List<File> out = new ArrayList<>();
            for (AgentImage image : copied) out.add(new File(image.path));
            return new AssistantEngine.Sent(text, out);
        }
    }

    private final AssistantChatStore store;
    private final long chatId;
    private final Chat chat;
    /** Does what can wait of the work on the disk, in order. */
    private final Executor later;
    private final LongSupplier clock;

    /** Those its model does not have, oldest first. Guarded by itself, as {@link #open}. */
    private final List<Question> waiting = new ArrayList<>();
    /** One can still be sent. */
    private boolean open;
    /** Those the model is being given, in order; under {@link #disk}. */
    private final ArrayDeque<Question> given = new ArrayDeque<>();
    /** Held while the store's copy changes, so that none is written there after it has left. Taken before {@link #waiting}. */
    private final Object disk = new Object();

    SentQuestions(@NonNull AssistantChatStore store, long chatId, boolean open, @NonNull Chat chat, @NonNull Executor later,
                  @NonNull LongSupplier clock) {
        this.store = store;
        this.chatId = chatId;
        this.open = open;
        this.chat = chat;
        this.later = later;
        this.clock = clock;
    }

    /** Takes a question in; false when the answer takes none, or none any more. */
    boolean add(@NonNull String text, @NonNull List<File> files) {
        Question question = new Question(text, new ArrayList<>(files));
        synchronized (waiting) {
            if (!open) return false;
            waiting.add(question);
        }
        later.execute(() -> {
            synchronized (disk) {
                synchronized (waiting) {
                    if (!waiting.contains(question)) return;
                }
                if (copied(question)) store(question);
            }
        });
        chat.changed();
        return true;
    }

    /** The answer turned out to be of a kind that takes no question. What waits stays for its {@link #end}. */
    void close() {
        synchronized (waiting) {
            open = false;
        }
    }

    boolean isEmpty() {
        synchronized (waiting) {
            return waiting.isEmpty();
        }
    }

    /** What its model does not have, oldest first. */
    @NonNull
    List<AssistantEngine.Sent> waiting() {
        List<AssistantEngine.Sent> out = new ArrayList<>();
        synchronized (waiting) {
            for (Question each : waiting) out.add(each.sent());
        }
        return out;
    }

    /** Gives the user back the newest that says {@code text}; null when its model has it, or there is none. */
    @Nullable
    AssistantEngine.Sent takeBack(@NonNull String text) {
        List<AssistantEngine.Sent> taken = takeBack(each -> each.text.equals(text), true);
        return taken.isEmpty() ? null : taken.get(0);
    }

    /** Gives the user back all its model does not have, oldest first. */
    @NonNull
    List<AssistantEngine.Sent> takeAllBack() {
        return takeBack(each -> true, false);
    }

    @NonNull
    private List<AssistantEngine.Sent> takeBack(@NonNull Predicate<Question> which, boolean newest) {
        List<Question> gone = new ArrayList<>();
        synchronized (waiting) {
            for (Question each : waiting) if (which.test(each)) gone.add(each);
            if (newest && gone.size() > 1) gone.subList(0, gone.size() - 1).clear();
            waiting.removeAll(gone);
        }
        List<AssistantEngine.Sent> out = new ArrayList<>();
        if (gone.isEmpty()) return out;
        for (Question each : gone) out.add(each.sent());
        later.execute(() -> {
            synchronized (disk) {
                for (Question each : gone) store.removeSteer(each.row);
            }
        });
        chat.changed();
        return out;
    }

    /**
     * What the model gets before its next request. Each is shown to the extensions first, and waits on while they look:
     * an answer that ends meanwhile holds it for later. Each is to be {@link #kept} in this order.
     */
    @NonNull
    List<AgentSteer> next() {
        List<AgentSteer> out = new ArrayList<>();
        List<Question> taken = heard();
        if (taken.isEmpty()) return out;
        synchronized (disk) {
            for (Question each : taken) {
                if (!copied(each)) continue;
                given.add(each);
                String expanded = chat.expand(each.text);
                out.add(new AgentSteer(expanded == null ? each.text : expanded, each.text, each.images));
            }
        }
        return out;
    }

    /** Takes out what waits, once the extensions have seen it. */
    @NonNull
    private List<Question> heard() {
        List<Question> now;
        synchronized (waiting) {
            now = new ArrayList<>(waiting);
        }
        List<Question> taken = new ArrayList<>();
        for (Question each : now) {
            String typed = each.text;
            Heard heard = each.heard ? null : chat.hear(typed);
            if (heard != null && heard.handled) {
                if (!takeOut(each)) continue;
                synchronized (disk) {
                    store.removeSteer(each.row);
                }
                chat.handled(typed);
                chat.changed();
                continue;
            }
            if (heard != null) {
                // They may have been cut short: they have not seen this one.
                if (chat.stopped()) break;
                synchronized (disk) {
                    each.text = heard.text;
                    each.heard = true;
                    if (each.row > 0) store.passedSteer(each.row, each.text);
                }
            }
            if (takeOut(each)) taken.add(each);
        }
        return taken;
    }

    private boolean takeOut(@NonNull Question question) {
        synchronized (waiting) {
            return waiting.remove(question);
        }
    }

    /** The model has the next of those {@link #next} gave: it stands in message {@code messageId} as {@code step}. */
    void kept(long messageId, @NonNull JSONObject step) {
        synchronized (disk) {
            Question question = given.poll();
            store.deliverSteer(question == null ? 0L : question.row, chatId, messageId, step.toString());
        }
        chat.given(messageId, step.optString("content"));
        chat.changed();
    }

    /** Whether {@code step}, kept with an answer, is a question sent into it. What an extension added is none of the user's. */
    static boolean isOne(@NonNull JSONObject step) {
        return AssistantMessage.ROLE_USER.equals(step.optString("role")) && !step.has("_tai_custom");
    }

    /** The questions among {@code steps}, what an answer kept; null for none. */
    @NonNull
    static List<JSONObject> among(@Nullable List<String> steps) {
        List<JSONObject> out = new ArrayList<>();
        if (steps == null) return out;
        for (String json : steps) {
            try {
                JSONObject step = new JSONObject(json);
                if (isOne(step)) out.add(step);
            } catch (JSONException ignored) {
                // A step that cannot be read is none.
            }
        }
        return out;
    }

    /** The answer {@code messageId} is made anew and forgets its steps: what it was asked in them is asked again of the new one. */
    void askAgain(long messageId) {
        List<Question> again = new ArrayList<>();
        synchronized (disk) {
            for (JSONObject step : among(store.agentSteps(chatId).get(messageId))) {
                Question question = kept(step);
                store(question);
                again.add(question);
            }
            synchronized (waiting) {
                // They were asked before what waits now.
                waiting.addAll(0, again);
            }
        }
    }

    /**
     * The answer {@code messageId} failed, and said nothing to {@code steps}, questions it kept: they leave it and wait
     * again, so that its {@link #end} has them asked next. Each only once: a held question is no part of the next answer.
     */
    void askNext(long messageId, @NonNull List<String> steps) {
        List<Question> again = new ArrayList<>();
        synchronized (disk) {
            for (String json : steps) {
                try {
                    Question question = kept(new JSONObject(json));
                    question.row = store.takeSteerBack(chatId, messageId, json, question.text, question.imagesJson(), clock.getAsLong());
                    if (question.row > 0) again.add(question);
                } catch (JSONException e) {
                    // A step that cannot be read stays where it is.
                }
            }
            synchronized (waiting) {
                waiting.addAll(0, again);
            }
        }
    }

    /** The question an answer kept as {@code step}. */
    @NonNull
    private static Question kept(@NonNull JSONObject step) {
        Question question = new Question(step.optString("content"), new ArrayList<>());
        question.images = AgentImage.read(step.optJSONArray("_tai_images"));
        // The extensions have seen it.
        question.heard = true;
        return question;
    }

    /** The answer takes nothing more: what its model did not get becomes held questions, in order. Their waiting answers. */
    @NonNull
    List<Long> end() {
        List<Long> out = new ArrayList<>();
        List<Question> left;
        synchronized (waiting) {
            open = false;
            left = new ArrayList<>(waiting);
            waiting.clear();
        }
        if (left.isEmpty()) return out;
        synchronized (disk) {
            for (Question each : left) {
                if (!copied(each)) continue;
                long held = store.holdSteer(each.row, chatId, each.text, each.imagesJson(), each.heard, clock.getAsLong());
                if (held < 0) continue;
                out.add(held);
                chat.held(held);
            }
        }
        chat.changed();
        return out;
    }

    /** Writes it down; under {@link #disk}. */
    private void store(@NonNull Question question) {
        question.row = store.addSteer(chatId, question.text, question.imagesJson(), clock.getAsLong());
        if (question.heard) store.passedSteer(question.row, question.text);
    }

    /** Has the chat keep its pictures. False, and it is the user's again, when one cannot be read. Under {@link #disk}. */
    private boolean copied(@NonNull Question question) {
        if (question.images != null) return true;
        question.images = chat.copies(question.files);
        if (question.images != null) return true;
        takeOut(question);
        chat.rejected(question.text, question.files);
        chat.changed();
        return false;
    }
}
