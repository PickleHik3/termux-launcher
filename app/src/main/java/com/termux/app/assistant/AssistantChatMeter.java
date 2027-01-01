package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.usage.ContextUsage;
import com.termux.app.assistant.usage.UsageTotals;

import java.text.NumberFormat;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * How full the open chat is and what it cost, for the ring at the model's name and the model card. Read off
 * the main thread, once for however many asked meanwhile; on main it is only looked at.
 */
final class AssistantChatMeter {

    /** What is read of a chat. {@link AssistantEngine} in the app; any thread but main. */
    interface Source {
        @Nullable ContextUsage context(long chatId);

        @NonNull UsageTotals spent(long chatId);
    }

    /** A chat as last read. */
    static final class Reading {
        @NonNull final ContextUsage context;
        @NonNull final UsageTotals spent;

        Reading(@NonNull ContextUsage context, @NonNull UsageTotals spent) {
            this.context = context;
            this.spent = spent;
        }
    }

    private final Source source;
    private final Executor io, main;
    private final Runnable changed;
    @Nullable private Reading reading;
    /** The chat the page shows, and the model it goes to: another of either is read anew. */
    private long chatId = -1L;
    @Nullable private String modelId;
    private boolean reads, again;

    /** {@code changed} runs on main when {@link #reading} says something else. */
    AssistantChatMeter(@NonNull Source source, @NonNull Executor io, @NonNull Executor main, @NonNull Runnable changed) {
        this.source = source;
        this.io = io;
        this.main = main;
        this.changed = changed;
    }

    /** The open chat's; null while it is not known. */
    @Nullable
    Reading reading() {
        return reading;
    }

    /** The page shows this chat, with this model. */
    void show(long chatId, @Nullable String modelId) {
        if (chatId == this.chatId && Objects.equals(modelId, this.modelId)) return;
        boolean other = chatId != this.chatId;
        this.chatId = chatId;
        this.modelId = modelId;
        // Another chat's numbers are wrong at once; another model's are close until they are read.
        if (other && reading != null) {
            reading = null;
            changed.run();
        }
        read();
    }

    /** The answer the page shows being written, 0 for none, and its chat. */
    private long writing, writingIn;

    /** The page shows that answer {@code messageId} of {@code chatId} is being written, 0 for none: the last count of one can come before its end is stored. */
    void writes(long chatId, long messageId) {
        boolean ended = writing != 0L && writingIn == chatId && writing != messageId;
        writing = messageId;
        writingIn = chatId;
        if (ended) stale(chatId);
    }

    /** Something of {@code chatId} was counted, summed up or answered. */
    void stale(long chatId) {
        if (chatId == this.chatId) read();
    }

    private void read() {
        if (reads) {
            again = true;
            return;
        }
        long id = chatId;
        reads = true;
        again = false;
        io.execute(() -> {
            Reading read = null;
            try {
                ContextUsage context = source.context(id);
                if (context != null && context.windowTokens > 0) read = new Reading(context, source.spent(id));
            } catch (RuntimeException e) {
                // A chat deleted meanwhile has no numbers.
            }
            Reading now = read;
            main.execute(() -> {
                reads = false;
                if (id == chatId) {
                    reading = now;
                    changed.run();
                }
                if (again || id != chatId) read();
            });
        });
    }

    // ------------------------------------------------------------------------------- in words

    /** "812", "124k" or "1.2M". */
    @NonNull
    static String tokens(long tokens, @NonNull Locale locale) {
        NumberFormat number = NumberFormat.getInstance(locale);
        number.setMaximumFractionDigits(tokens >= 1_000_000L ? 1 : 0);
        if (tokens < 1000L) return number.format(tokens);
        // What rounds to a thousand of them is a million.
        if (tokens < 999_500L) return number.format(Math.round(tokens / 1000d)) + "k";
        number.setMaximumFractionDigits(1);
        return number.format(tokens / 1_000_000d) + "M";
    }

    /** What it cost, "$0.42"; null when nobody knows the price of any of it. */
    @Nullable
    static String cost(@NonNull UsageTotals spent, @NonNull Locale locale) {
        if (!spent.hasCost()) return null;
        NumberFormat money = NumberFormat.getCurrencyInstance(locale);
        money.setCurrency(Currency.getInstance("USD"));
        money.setMinimumFractionDigits(2);
        money.setMaximumFractionDigits(2);
        return spent.cost > 0d && spent.cost < 0.01d ? "< " + money.format(0.01d) : money.format(spent.cost);
    }
}
