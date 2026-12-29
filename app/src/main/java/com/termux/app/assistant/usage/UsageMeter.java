package com.termux.app.assistant.usage;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.FeatureRequest;
import com.termux.app.assistant.ChatTransport;
import com.termux.app.assistant.ContextFitter;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Stands before a transport and writes down what each online request that got a reply took, however it ended. */
public final class UsageMeter {
    private final UsageLedger ledger;
    private final Supplier<ModelPrices> prices;
    private final LongSupplier clock;

    public UsageMeter(@NonNull UsageLedger ledger, @NonNull Supplier<ModelPrices> prices, @NonNull LongSupplier clock) {
        this.ledger = ledger;
        this.prices = prices;
        this.clock = clock;
    }

    /** {@code address}: the service's as the request is sent; the user may choose another one while it runs. */
    @NonNull
    public ChatTransport.Call start(@NonNull ChatTransport transport, @NonNull String body, @NonNull FeatureRequest.Sink sink, long chatId,
                                    long messageId, @NonNull UsageLedger.Purpose purpose, @NonNull String address, @NonNull String model,
                                    @NonNull Runnable whenAdded) throws Exception {
        Reply reply = new Reply();
        ChatTransport.Call call = transport.start(body, event -> {
            reply.take(event);
            sink.onEvent(event);
        });
        return new ChatTransport.Call() {
            @Override public void cancel() {
                call.cancel();
            }

            @Override public void await() throws Exception {
                try {
                    call.await();
                } finally {
                    TokenUsage usage = reply.usage(body);
                    if (usage != null) {
                        // An answer never fails for its bookkeeping.
                        try {
                            ledger.add(chatId, messageId, clock.getAsLong(), purpose, address, model, usage, prices.get().of(address, model));
                            whenAdded.run();
                        } catch (RuntimeException e) {
                            Log.w("UsageMeter", "Usage not kept: " + e);
                        }
                    }
                }
            }
        };
    }

    /** A picture inside a request, as the body writes it (its slash escaped). */
    private static final java.util.regex.Pattern PICTURE = java.util.regex.Pattern.compile("data:image[^\"]*+");

    private static final class Reply {
        @Nullable private TokenUsage told;
        private final StringBuilder said = new StringBuilder();

        synchronized void take(FeatureRequest.Event event) {
            // It may come more than once, each time with all so far.
            TokenUsage usage = TokenUsage.read(event.usage);
            if (usage != null) told = usage;
            if (event.type != FeatureRequest.Event.Type.TEXT) return;
            said.append(event.reasoning).append(event.text);
            JSONObject chunk = event.openAi;
            if (chunk != null && chunk.optJSONArray("choices") != null && chunk.optJSONArray("choices").optJSONObject(0) != null) {
                JSONObject delta = chunk.optJSONArray("choices").optJSONObject(0).optJSONObject("delta");
                if (delta != null && delta.has("tool_calls")) said.append(delta.opt("tool_calls"));
            }
        }

        /** What it took; guessed for a service that does not say, or an answer stopped before it could. Null for no reply. */
        @Nullable
        synchronized TokenUsage usage(String body) {
            if (told != null) return told;
            if (said.length() == 0) return null;
            int sent;
            try {
                JSONObject request = new JSONObject(body);
                // A picture's bytes are not what it counts for.
                sent = ContextFitter.estimateTokens(PICTURE.matcher(String.valueOf(request.opt("messages"))).replaceAll("picture"))
                    + (request.has("tools") ? ContextFitter.estimateTokens(String.valueOf(request.opt("tools"))) : 0);
            } catch (JSONException e) {
                sent = ContextFitter.estimateTokens(body);
            }
            return TokenUsage.estimated(sent, ContextFitter.estimateTokens(said.toString()));
        }
    }
}
