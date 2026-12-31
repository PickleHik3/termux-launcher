package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiRemoteClient;
import com.termux.app.assistant.usage.UsageLedger;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What one answer asks of its model, one request after another. What comes back is told to the {@link LiveAnswer}, or kept
 * here where it is none of its words: the calls of a settings turn, and what went wrong. {@link #cancel} reaches the request
 * at hand, whichever that is by then.
 */
final class AnswerRequests {
    private static final String LOG_TAG = "AssistantEngine";

    /** Starts a request, metered as {@code purpose}. */
    interface Door {
        @NonNull ChatTransport.Call start(@NonNull String body, @NonNull FeatureRequest.Sink sink, @NonNull UsageLedger.Purpose purpose)
            throws Exception;
    }

    private final LiveAnswer live;
    private final Door door;
    /** The request at hand; null until the transport has started it. */
    @Nullable private volatile ChatTransport.Call call;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    @Nullable private volatile String errorCode;
    /** The server refused the request for the tools in it. */
    private volatile boolean toolsRefused;
    /** The reply may hold calls of a settings turn. */
    private volatile boolean readsCalls;
    /** Those it streamed, by index. Guarded by itself. */
    private final TreeMap<Integer, JSONObject> calls = new TreeMap<>();
    /** What the model wrote for a call the server refused to parse; null when none. */
    @Nullable private volatile String refusedCall;

    AnswerRequests(@NonNull LiveAnswer live, @NonNull Door door) {
        this.live = live;
        this.door = door;
    }

    /** Has the calls in a reply kept, for a settings turn. */
    void readCalls() {
        readsCalls = true;
    }

    @NonNull
    JSONArray calls() {
        JSONArray out = new JSONArray();
        synchronized (calls) {
            for (JSONObject each : calls.values()) out.put(each);
        }
        return out;
    }

    @Nullable
    String refusedCall() {
        return refusedCall;
    }

    boolean toolsRefused() {
        return toolsRefused;
    }

    /** What went wrong with the last request, as a message keeps it; null for nothing. */
    @Nullable
    String errorCode() {
        return errorCode;
    }

    /** Sends one request and waits for its end. Null when it came through; else how the answer ends with it. */
    @Nullable
    AnswerEnd ask(@NonNull String body, @NonNull UsageLedger.Purpose purpose) {
        if (live.stopped()) return AnswerEnd.STOPPED;
        // A Stop from here on cancels this request, not one before it.
        begin();
        try {
            ChatTransport.Call call = started(door.start(body, this::onEvent, purpose));
            call.await();
        } catch (Exception e) {
            if (live.stopped()) return AnswerEnd.STOPPED;
            Log.w(LOG_TAG, "Answer failed: " + e);
            String code = errorCode;
            return AnswerEnd.failed(code != null ? code
                : e instanceof IOException ? AssistantMessage.ERROR_RUNTIME_DIED : AssistantMessage.ERROR_OTHER);
        }
        String code = errorCode;
        return live.stopped() ? AnswerEnd.STOPPED : code != null ? AnswerEnd.failed(code) : null;
    }

    /** Before a request that others make. */
    interface Check {
        /** Throws when it may not be made. */
        void check() throws IOException;
    }

    /** The requests of an agent's loop: every one of them is this answer's, and its events are read here as any answer's are. */
    @NonNull
    ChatTransport ofLoop(@NonNull Check check) {
        return (body, sink) -> {
            begin();
            // A request sent again after one that came to nothing starts clean.
            live.asksAgain();
            errorCode = null;
            check.check();
            return started(door.start(body, event -> {
                onEvent(event);
                sink.onEvent(event);
            }, UsageLedger.Purpose.ANSWER));
        };
    }

    /** The requests that make a summary of the chat: its words are none of the answer's, and only Stop reaches them. */
    @NonNull
    ChatTransport ofSummary(@NonNull Check check) {
        return (body, sink) -> {
            begin();
            check.check();
            return started(door.start(body, sink, UsageLedger.Purpose.SUMMARY));
        };
    }

    /** It is no request that is at work, but something {@code stop} ends. */
    void stoppedBy(@NonNull Runnable stop) {
        started(new ChatTransport.Call() {
            @Override public void cancel() {
                stop.run();
            }

            @Override public void await() {
            }
        });
    }

    private void begin() {
        call = null;
        cancelled.set(false);
    }

    @NonNull
    private ChatTransport.Call started(@NonNull ChatTransport.Call call) {
        this.call = call;
        // A Stop that came before the request existed.
        if (live.stopped()) cancel();
        return call;
    }

    /** Ends the request at hand; a waiting one leaves the queue. */
    void cancel() {
        ChatTransport.Call call = this.call;
        if (call == null || !cancelled.compareAndSet(false, true)) return;
        try {
            call.cancel();
        } catch (Exception e) {
            Log.w(LOG_TAG, "Cancel failed: " + e.getMessage());
        }
    }

    /** The answer is made another way: what the last request came to counts for nothing. */
    void startOver() {
        toolsRefused = false;
        errorCode = null;
    }

    private void onEvent(@NonNull FeatureRequest.Event event) throws IOException {
        // The model is up and the queue is clear: load and wait time are not the answer's.
        if (event.type != FeatureRequest.Event.Type.LOADING) live.served();
        if (event.usage != null && event.usage.has("completion_tokens")) live.tokens(event.usage.optInt("completion_tokens", 0));
        switch (event.type) {
            case WAITING:
                live.waits(AssistantEngine.AnswerPhase.WAITING);
                return;
            case LOADING:
                live.waits(AssistantEngine.AnswerPhase.LOADING);
                return;
            case ERROR:
                failed(event);
                return;
            case DONE:
                return;
            default:
                break;
        }
        live.started();
        if (live.stopped()) {
            // The request may still be generating for nobody: end it, then stop reading.
            cancel();
            throw new IOException("stopped");
        }
        if (readsCalls && event.openAi != null) collect(event.openAi);
        if (!event.reasoning.isEmpty()) {
            live.firstToken();
            live.thinks(event.reasoning);
        }
        if (!event.text.isEmpty()) live.says(event.text);
    }

    private void failed(@NonNull FeatureRequest.Event event) {
        Log.w(LOG_TAG, "Answer failed: " + event.errorCode);
        JSONObject tai = event.openAi == null ? null : event.openAi.optJSONObject("tai");
        if (tai == null || !tai.optBoolean(TaiRemoteClient.REMOTE)) {
            errorCode = AssistantMessage.errorFor(event.errorCode);
            return;
        }
        String refused = tai.optString(TaiRemoteClient.FAILED_GENERATION, "");
        if (readsCalls && !refused.isEmpty()) {
            // The model's call may still be readable: the settings turn decides at the end.
            refusedCall = refused;
            return;
        }
        toolsRefused = TaiRemoteClient.NO_TOOLS.equals(event.errorCode);
        errorCode = AssistantMessage.remoteErrorFor(event.errorCode,
            tai.optInt("_statusCode", 0), tai.optLong(TaiRemoteClient.RETRY_AT_MS, 0L), tai.optString("message", ""));
    }

    private void collect(@NonNull JSONObject chunk) {
        JSONArray choices = chunk.optJSONArray("choices");
        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
        JSONObject delta = choice == null ? null : choice.optJSONObject("delta");
        JSONArray streamed = delta == null ? null : delta.optJSONArray("tool_calls");
        if (streamed == null) return;
        synchronized (calls) {
            for (int i = 0; i < streamed.length(); i++) {
                JSONObject call = streamed.optJSONObject(i);
                JSONObject function = call == null ? null : call.optJSONObject("function");
                if (function == null) continue;
                int index = call.optInt("index", i);
                JSONObject held = calls.get(index);
                try {
                    if (held == null) {
                        calls.put(index, new JSONObject(call.toString()));
                        continue;
                    }
                    JSONObject heldFunction = held.getJSONObject("function");
                    String name = function.optString("name", "");
                    if (!name.isEmpty()) heldFunction.put("name", name);
                    Object arguments = function.opt("arguments");
                    if (arguments instanceof String) {
                        heldFunction.put("arguments", heldFunction.optString("arguments", "") + arguments);
                    } else if (arguments != null) {
                        heldFunction.put("arguments", arguments);
                    }
                } catch (JSONException ignored) {
                    // A malformed chunk is not a call.
                }
            }
        }
    }
}
