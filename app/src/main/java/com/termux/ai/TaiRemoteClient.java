package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Talks to one server (OpenAI, OpenRouter, Ollama, LM Studio, llama.cpp, Anthropic) on behalf of
 * {@link TaiRemoteProvider}. Plain {@link HttpURLConnection}, no new dependencies. Bodies and answers
 * keep the OpenAI shape on this side whatever the server speaks ({@link TaiRemoteFormat}).
 *
 * <p>What it guards, all as pure static functions so they are unit-tested:
 * <ul>
 *   <li>{@link #checkUrl}: only http and https; {@code http://} only to this phone or a private
 *   LAN / Tailscale address (decision 2 of the remote-provider spec). The manifest allows
 *   cleartext so that this rule, not the platform, is the guard.</li>
 *   <li>{@link #sanitize}: the outgoing body loses {@code context_window} and every {@code _tai*}
 *   key; {@link #retryBody} decides the one retry after a 400 ({@code max_tokens} →
 *   {@code max_completion_tokens}, or without {@code response_format}).</li>
 *   <li>{@link #rateLimitWaitMs}: a 429 waits for the server's {@code Retry-After} (or a short
 *   backoff) and asks again, a few times at most; {@link #exchange} runs both retries.</li>
 *   <li>{@link #redact}: the key and any {@code Authorization} value never reach a log line.</li>
 * </ul>
 * Errors come back in {@link TaiManager#openAiError}'s shape, so callers handle a remote failure
 * exactly like a local one.
 */
public final class TaiRemoteClient {
    /** Private body flag: the caller wants JSON mode. Stripped like every other {@code _tai} key. */
    public static final String FLAG_JSON_OBJECT = "_tai_json_object";

    static final String REDACTED = "[redacted]";
    private static final String LOG_TAG = "TaiRemote";
    /** An error's marks, read from its {@code tai} object: it came from a server, not this phone. */
    public static final String REMOTE = "remote";
    /** When a refused 429 may be asked again, in epoch ms, when the server named a wait. */
    public static final String RETRY_AT_MS = "retry_at_ms";
    /** The text the model wrote for a call the server refused to parse (Groq's tool_use_failed). */
    public static final String FAILED_GENERATION = "failed_generation";
    /** Set on an error of the moment (a server's own fault, a broken connection): the same request may well be answered. */
    public static final String PASSING = "passing";
    /** The error code of a request refused because it offered tools ({@link #refusesTools}). */
    public static final String NO_TOOLS = "remote_no_tools";
    static final String PATH_CHAT = "/chat/completions";
    static final String PATH_MESSAGES = "/messages";
    static final String PATH_RESPONSES = "/responses";
    static final String PATH_TRANSCRIPTIONS = "audio/transcriptions";
    /** A service that takes no speech: its format has no such address. */
    public static final String NO_SPEECH = "remote_no_speech";
    private static final long FIND_FORMAT_TIMEOUT_MS = 10_000L;
    private static final int CONNECT_TIMEOUT_CAP_MS = 15_000;
    private static final int MAX_ERROR_BODY_CHARS = 400;
    private static final long PROBE_TIMEOUT_MS = 60_000L;
    /** Waits on a 429 per request; free plans count requests per minute, so a few is enough. */
    static final int MAX_RATE_LIMIT_RETRIES = 3;
    /** The longest wait honoured. A longer {@code Retry-After} is a daily cap: fail now, not later. */
    static final long MAX_RATE_LIMIT_WAIT_MS = 60_000L;
    /** The first wait when the server names none, doubled on each retry. */
    static final long RATE_LIMIT_BACKOFF_MS = 2_000L;
    /** Asks again after a busy server (503, 529): few, and slowly, so a full queue can drain. */
    static final int MAX_BUSY_RETRIES = 2;
    /** The first wait after a busy server that names none, doubled on the second. */
    static final long BUSY_BACKOFF_MS = 4_000L;
    /** A 2×2 solid red PNG, for the "does this model see images" probe. */
    static final String PROBE_IMAGE_DATA_URL = "data:image/png;base64,"
        + "iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAEElEQVR4nGP4z8AARAwQCgAf7gP9i18U1AAAAABJRU5ErkJggg==";

    /** An account with nothing left, whatever status that came with: no moment's trouble. */
    private static final Pattern NO_CREDIT = Pattern.compile("quota|billing|budget|balance|credit", Pattern.CASE_INSENSITIVE);

    /** Whether a refusal's code or words speak of the account and not of the moment: waiting lifts no such limit. */
    public static boolean aboutTheAccount(@NonNull String words) {
        return NO_CREDIT.matcher(words).find();
    }

    /** The outcome of {@link #checkUrl}. */
    public enum UrlVerdict {
        /** https to any host. */
        OK_ENCRYPTED,
        /** http to this phone or a private address: allowed, shown with an "unencrypted" note. */
        OK_UNENCRYPTED,
        /** Empty, unparsable, or no host. */
        MALFORMED,
        /** Not http or https ({@code file:}, {@code ftp:}, …). */
        BAD_SCHEME,
        /** http to a public host: refused, the key would cross the internet in the clear. */
        PUBLIC_HTTP;

        public boolean allowed() {
            return this == OK_ENCRYPTED || this == OK_UNENCRYPTED;
        }
    }

    /** The answer to "does this model understand images". */
    public enum ImageVerdict { IMAGES, TEXT_ONLY, UNKNOWN }

    /** {@link #listModels}'s answer. */
    public static final class ModelList {
        @NonNull public final List<String> ids;
        /** The server has no usable model list; the settings show a free-text model field. */
        public final boolean freeText;
        /** The server refused the key, or asks for one (401, 403). */
        public final boolean keyRefused;
        /** Why the list is empty, for the settings row; {@code null} when it is not. */
        @Nullable public final String error;

        ModelList(@NonNull List<String> ids, boolean freeText, boolean keyRefused, @Nullable String error) {
            this.ids = ids;
            this.freeText = freeText;
            this.keyRefused = keyRefused;
            this.error = error;
        }
    }

    /**
     * The model ids the picker's search keeps: each space-separated word of {@code query} found
     * anywhere in the id, ignoring case, so "sonnet" finds "anthropic/claude-sonnet-5-5" and
     * "qwen 32b" finds "Qwen/Qwen3-32B-Instruct". An empty query keeps them all, in order.
     */
    @NonNull
    public static List<String> matchingModelIds(@NonNull List<String> ids, @Nullable CharSequence query) {
        String[] words = query == null ? new String[0] : query.toString().trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<String> matches = new ArrayList<>();
        for (String id : ids) {
            boolean all = true;
            for (String word : words) {
                if (!word.isEmpty() && !containsIgnoreCase(id, word)) {
                    all = false;
                    break;
                }
            }
            if (all) matches.add(id);
        }
        return matches;
    }

    /** Whether {@code text} contains {@code word} ignoring case, without lowercasing the list on every keystroke. */
    private static boolean containsIgnoreCase(@NonNull String text, @NonNull String word) {
        int last = text.length() - word.length();
        for (int at = 0; at <= last; at++) {
            if (text.regionMatches(true, at, word, 0, word.length())) return true;
        }
        return false;
    }

    /** {@link #testConnection}'s answer: the round trip in ms, or the error message, status and code. */
    public static final class TestResult {
        public final boolean ok;
        @Nullable public final String error;
        /** The HTTP status of a failed answer (502 or 504 when the server was not reached), or 0. */
        public final int status;
        /** A failed answer's error code ({@code remote_unreachable}, {@code remote_timeout}, the server's), or null. */
        @Nullable public final String code;

        TestResult(boolean ok, @Nullable String error) {
            this(ok, error, 0, null);
        }

        TestResult(boolean ok, @Nullable String error, int status, @Nullable String code) {
            this.ok = ok;
            this.error = error;
            this.status = status;
            this.code = code;
        }

        /** Why it failed, in the words the page uses. */
        @NonNull
        public Failure failure() {
            if (refusesKey(status)) return Failure.BAD_KEY;
            if (status == 429 && !aboutTheAccount(code + " " + error)) return Failure.LIMIT;
            if ("remote_unreachable".equals(code) || "remote_timeout".equals(code)) return Failure.OFFLINE;
            return Failure.OTHER;
        }
    }

    /** Why a connection test failed. */
    public enum Failure {
        /** The service refused the key (401, 403). */
        BAD_KEY,
        /** The plan's limit is reached for now (429). */
        LIMIT,
        /** The service could not be reached, or did not answer in time. */
        OFFLINE,
        /** Anything else. */
        OTHER
    }

    @Nullable private final Context context;
    @NonNull private final String baseUrl;
    @Nullable private final String apiKey;
    @NonNull private final TaiRemoteFormat format;

    /** {@code context} only feeds the TAI event log; {@code null} keeps the client silent. */
    public TaiRemoteClient(@Nullable Context context, @NonNull String baseUrl, @Nullable String apiKey,
                           @NonNull TaiRemoteFormat format) {
        this.context = context == null ? null : context.getApplicationContext();
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.apiKey = apiKey == null || apiKey.trim().isEmpty() ? null : apiKey.trim();
        this.format = format;
    }

    /**
     * Which format the server speaks, told by its address or by what it answers an empty request,
     * which no model runs for. {@code null} when it cannot be told now: no answer, or a refused key.
     */
    @Nullable
    public TaiRemoteFormat findFormat() {
        TaiRemoteFormat named = TaiRemoteFormat.named(baseUrl);
        if (named != null || !checkUrl(baseUrl).allowed()) return named;
        int chat = askEmpty(TaiRemoteFormat.OPENAI);
        // OpenAI's is the one kept where a server has both, so its answer alone can settle it.
        TaiRemoteFormat found = TaiRemoteFormat.judge(chat, 0);
        return found != null || chat == 0 ? found : TaiRemoteFormat.judge(chat, askEmpty(TaiRemoteFormat.MESSAGES));
    }

    /** The status an empty request gets in {@code format}; 0 for no answer. */
    private int askEmpty(@NonNull TaiRemoteFormat format) {
        String url = chatEndpoint(baseUrl, format);
        try {
            int status = new TaiRemoteClient(context, baseUrl, apiKey, format)
                .send("POST", url, "{}", FIND_FORMAT_TIMEOUT_MS).status;
            logExchange("POST", pathOf(format) + " (which format)", status, 0L, false);
            return status;
        } catch (IOException e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- requests

    /** {@code GET {base}/models}; never throws. */
    @NonNull
    public ModelList listModels() {
        UrlVerdict verdict = checkUrl(baseUrl);
        if (!verdict.allowed()) return new ModelList(Collections.emptyList(), false, false, urlRefusal(baseUrl, verdict));
        long started = System.currentTimeMillis();
        try {
            Reply reply = send("GET", modelsEndpoint(baseUrl, format), null, 20_000L);
            logExchange("GET", "models", reply.status, System.currentTimeMillis() - started);
            if (reply.status < 200 || reply.status >= 300) {
                return new ModelList(Collections.emptyList(), modelListMissing(reply.status), refusesKey(reply.status),
                    errorMessage(reply.status, reply.body));
            }
            List<String> ids = parseModelIds(reply.body);
            return new ModelList(ids, ids.isEmpty(), false, null);
        } catch (IOException e) {
            return new ModelList(Collections.emptyList(), false, false, transportMessage(e));
        }
    }

    /**
     * One recorded phrase as text: {@code wav} goes to the service's {@code /audio/transcriptions} as
     * a form upload, the way OpenAI's API takes it. Returns {@code {"text": …}} (and the language,
     * where the service names it), or {@link #source}'s error shape; never throws for network trouble.
     * A rate limit (429) or a busy server is waited out and asked again while {@code timeoutMs} has
     * room for it, as for a chat request: a free plan allows few phrases a minute, and one that waits
     * a moment is better than a dictation that ends. {@code timeoutMs} is for the whole of it, the
     * upload included, which the connection itself gives no deadline.
     */
    @NonNull
    public JSONObject transcribe(@NonNull byte[] wav, @NonNull String model, @Nullable String language,
                                 long timeoutMs, @NonNull Cancel cancel) throws JSONException {
        return transcribe(wav, model, language, timeoutMs, cancel, cancel.sleeper());
    }

    @NonNull
    JSONObject transcribe(@NonNull byte[] wav, @NonNull String model, @Nullable String language, long timeoutMs,
                          @NonNull Cancel cancel, @NonNull Sleeper sleeper) throws JSONException {
        UrlVerdict verdict = checkUrl(baseUrl);
        if (!verdict.allowed()) return source(400, "remote_url_refused", urlRefusal(baseUrl, verdict));
        if (format != TaiRemoteFormat.OPENAI) return source(400, NO_SPEECH, "This service does not turn speech into text.");
        String boundary = "tai-" + Long.toHexString(System.nanoTime()) + Long.toHexString(Double.doubleToLongBits(Math.random()));
        byte[] form = speechForm(boundary, wav, model, language);
        long started = System.currentTimeMillis();
        for (int retries = 0; ; retries++) {
            long left = timeoutMs - (System.currentTimeMillis() - started);
            if (cancel.isCancelled()) return cancelledSource();
            if (left <= 0) return transportError(new SocketTimeoutException());
            Reply reply;
            long asked = System.currentTimeMillis();
            AtomicBoolean late = new AtomicBoolean();
            try {
                reply = upload(boundary, form, left, cancel, late);
            } catch (IOException e) {
                if (cancel.isCancelled()) return cancelledSource();
                return transportError(late.get() ? new SocketTimeoutException() : e);
            }
            logExchange("POST", "audio/transcriptions", reply.status, System.currentTimeMillis() - asked);
            if (reply.status >= 200 && reply.status < 300) return speechText(reply.body);
            long now = System.currentTimeMillis();
            long wait = rateLimitWaitMs(reply.status, reply.retryAfter, reply.body, retries, timeoutMs - (now - started), now);
            if (wait < 0 || !pause(sleeper, wait, cancel)) {
                if (cancel.isCancelled()) return cancelledSource();
                return source(reply.status, errorCode(reply.status, reply.body), errorMessage(reply.status, reply.body));
            }
        }
    }

    /** One upload of the form. {@code late} is set when {@code timeoutMs} ran out and the connection was cut for it. */
    @NonNull
    private Reply upload(@NonNull String boundary, @NonNull byte[] form, long timeoutMs, @NonNull Cancel cancel,
                         @NonNull AtomicBoolean late) throws IOException {
        HttpURLConnection connection = open("POST", endpoint(baseUrl, PATH_TRANSCRIPTIONS), timeoutMs);
        // Writing has no timeout of its own, so a stalled upload would hold the dictation for as long as it stalls.
        TimerTask cut = new TimerTask() {
            @Override public void run() {
                late.set(true);
                try {
                    connection.disconnect();
                } catch (RuntimeException ignored) {
                    // A throw here would end the timer's thread, and every later deadline with it.
                }
            }
        };
        try {
            if (!cancel.attach(connection)) throw new IOException("cancelled");
            Deadlines.TIMER.schedule(cut, Math.max(1_000L, timeoutMs));
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            connection.setFixedLengthStreamingMode(form.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(form);
            }
            int status = connection.getResponseCode();
            String body = readAll(status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream());
            return new Reply(status, body, connection.getHeaderField("Retry-After"));
        } finally {
            cut.cancel();
            cancel.detach(connection);
            connection.disconnect();
        }
    }

    /** Cuts an upload that outlives its deadline. Its thread starts with the first upload, not with the client. */
    private static final class Deadlines {
        static final Timer TIMER = new Timer("tai-speech-deadline", true);
    }

    /** The form OpenAI's transcription address takes: {@code model}, {@code language} when given, and the file. */
    @NonNull
    static byte[] speechForm(@NonNull String boundary, @NonNull byte[] wav, @NonNull String model,
                             @Nullable String language) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(wav.length + 512);
        StringBuilder head = new StringBuilder();
        field(head, boundary, "model", model);
        if (language != null && !language.isEmpty()) field(head, boundary, "language", language);
        head.append("--").append(boundary).append("\r\n")
            .append("Content-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n")
            .append("Content-Type: audio/wav\r\n\r\n");
        byte[] start = head.toString().getBytes(StandardCharsets.UTF_8);
        byte[] end = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        out.write(start, 0, start.length);
        out.write(wav, 0, wav.length);
        out.write(end, 0, end.length);
        return out.toByteArray();
    }

    private static void field(@NonNull StringBuilder form, @NonNull String boundary, @NonNull String name,
                              @NonNull String value) {
        form.append("--").append(boundary).append("\r\n")
            .append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
            .append(value.replace("\r", "").replace("\n", " ")).append("\r\n");
    }

    /** The answer's text as {@code {"text": …, "language": …}}; a body that is plain text is the text. */
    @NonNull
    static JSONObject speechText(@Nullable String body) throws JSONException {
        JSONObject out = new JSONObject();
        out.put(REMOTE, true);
        String text = body == null ? "" : body.trim();
        try {
            JSONObject root = new JSONObject(text);
            out.put("text", root.optString("text", "").trim());
            String language = root.isNull("language") ? "" : root.optString("language", "");
            if (!language.isEmpty()) out.put("language", language);
        } catch (JSONException notJson) {
            out.put("text", text);
        }
        return out;
    }

    /**
     * One chat completion. Returns the server's JSON on success, or an {@link TaiManager#openAiError}
     * envelope (with {@code _statusCode}) on any failure; never throws for network trouble.
     */
    @NonNull
    public JSONObject chatCompletions(@NonNull String body, long timeoutMs) throws JSONException {
        return chatCompletions(body, timeoutMs, new Cancel());
    }

    /**
     * As {@link #chatCompletions(String, long)}, stoppable: {@link Cancel#cancel} disconnects the
     * request in flight, ends a 429 wait at once and makes the answer a {@code generation_cancelled} error.
     */
    @NonNull
    public JSONObject chatCompletions(@NonNull String body, long timeoutMs, @NonNull Cancel cancel) throws JSONException {
        if (cancel.isCancelled()) return TaiManager.openAiError(cancelledSource());
        UrlVerdict verdict = checkUrl(baseUrl);
        if (!verdict.allowed()) return TaiManager.openAiError(source(400, "remote_url_refused", urlRefusal(baseUrl, verdict)));
        JSONObject outgoing;
        try {
            outgoing = sanitize(new JSONObject(body));
        } catch (JSONException e) {
            return TaiManager.openAiError(source(400, "bad_request", "The request body is not JSON."));
        }
        outgoing.remove("stream");
        outgoing = translated(format, outgoing);
        long started = System.currentTimeMillis();
        try {
            Reply reply = sendWithRetries(outgoing, timeoutMs, cancel);
            if (cancel.isCancelled()) return TaiManager.openAiError(cancelledSource());
            logExchange("POST", pathOf(format), reply.status, System.currentTimeMillis() - started);
            if (reply.status >= 200 && reply.status < 300) {
                try {
                    return parseReply(format, reply.body);
                } catch (JSONException e) {
                    return TaiManager.openAiError(source(502, "remote_bad_reply", "The server's answer was not JSON."));
                }
            }
            return TaiManager.openAiError(source(reply.status, errorCode(reply.status, reply.body),
                errorMessage(reply.status, reply.body)));
        } catch (IOException e) {
            logExchange("POST", pathOf(format), 0, System.currentTimeMillis() - started);
            if (cancel.isCancelled()) return TaiManager.openAiError(cancelledSource());
            return TaiManager.openAiError(transportError(e));
        }
    }

    /** As above, stoppable like {@link #chatCompletions(String, long, Cancel)}; a cancel ends with one error event and done. */
    public void chatCompletionsStream(@NonNull String body, long timeoutMs, @NonNull TaiManager.OpenAiStreamSink sink,
                                      @NonNull Cancel cancel) throws JSONException, IOException {
        if (cancel.isCancelled()) {
            emitError(sink, cancelledSource());
            return;
        }
        UrlVerdict verdict = checkUrl(baseUrl);
        if (!verdict.allowed()) {
            emitError(sink, source(400, "remote_url_refused", urlRefusal(baseUrl, verdict)));
            return;
        }
        JSONObject outgoing;
        try {
            outgoing = sanitize(new JSONObject(body));
        } catch (JSONException e) {
            emitError(sink, source(400, "bad_request", "The request body is not JSON."));
            return;
        }
        outgoing.put("stream", true);
        outgoing = translated(format, outgoing);
        JSONObject wanted = outgoing;
        for (String key : TUNING) if (has(outgoing, key) && REFUSED.contains(refusal(wanted, key))) outgoing = without(outgoing, key);
        long started = System.currentTimeMillis();
        boolean reached = false;
        HttpURLConnection connection = null;
        try {
            int bodyRetries = 0;
            int rateLimitRetries = 0;
            while (true) {
                connection = open("POST", chatEndpoint(baseUrl, format), timeoutMs);
                if (!cancel.attach(connection)) {
                    emitError(sink, cancelledSource());
                    return;
                }
                write(connection, outgoing.toString());
                int status = connection.getResponseCode();
                if (status >= 200 && status < 300) {
                    for (String key : TUNING) {
                        // What was refused may be one chat's thought, which says nothing of the model.
                        boolean thought = key.equals("thinking") && TaiMessagesFormat.sendsThoughts(wanted);
                        if (has(wanted, key) && !has(outgoing, key) && !thought) REFUSED.add(refusal(wanted, key));
                    }
                    break;
                }
                String retryAfter = connection.getHeaderField("Retry-After");
                String errorBody = readAll(connection.getErrorStream());
                cancel.detach(connection);
                connection.disconnect();
                connection = null;
                JSONObject retry = bodyRetries < MAX_BODY_RETRIES ? retryBody(format, outgoing, status, errorBody) : null;
                if (retry != null) {
                    outgoing = retry;
                    bodyRetries++;
                    continue;
                }
                long wait = rateLimitWaitMs(status, retryAfter, errorBody, rateLimitRetries,
                    timeoutMs - (System.currentTimeMillis() - started), System.currentTimeMillis());
                if (wait >= 0 && pause(cancel.sleeper(), wait, cancel)) {
                    rateLimitRetries++;
                    continue;
                }
                if (cancel.isCancelled()) {
                    emitError(sink, cancelledSource());
                    return;
                }
                logExchange("POST", pathOf(format) + " (stream)", status, System.currentTimeMillis() - started);
                JSONObject failed = source(status, errorCode(status, errorBody), errorMessage(status, errorBody));
                long serverWait = status == 429 ? serverWaitMs(retryAfter, errorBody, System.currentTimeMillis()) : -1L;
                if (serverWait >= 0) failed.put(RETRY_AT_MS, System.currentTimeMillis() + serverWait);
                // A full server (429, 503, 529) was asked again above.
                if (status >= 500 && status != 501 && status != 503 && status != 529) failed.put(PASSING, true);
                emitError(sink, failed);
                return;
            }
            reached = true;
            boolean[] finished = new boolean[1];
            TaiManager.OpenAiStreamSink told = new TaiManager.OpenAiStreamSink() {
                @Override public void onEvent(@NonNull JSONObject event) throws IOException {
                    finished[0] |= finishes(event);
                    sink.onEvent(event);
                }

                @Override public void onDone() throws IOException {
                    sink.onDone();
                }
            };
            SseReader reader = new SseReader();
            TaiMessagesFormat.Stream messages = format == TaiRemoteFormat.MESSAGES ? new TaiMessagesFormat.Stream() : null;
            TaiResponsesFormat.Stream responses = format == TaiRemoteFormat.RESPONSES ? new TaiResponsesFormat.Stream() : null;
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = lines.readLine()) != null) {
                    String data = reader.accept(line);
                    if (data != null && (responses != null ? deliverResponses(data, responses, apiKey, told)
                        : deliver(data, messages, told))) return;
                }
                String rest = reader.finish();
                if (rest != null && (responses != null ? deliverResponses(rest, responses, apiKey, told)
                    : deliver(rest, messages, told))) return;
            }
            if (cancel.isCancelled()) {
                emitError(sink, cancelledSource());
                return;
            }
            if (!finished[0]) throw new java.io.EOFException("the answer broke off");
            logExchange("POST", pathOf(format) + " (stream)", 200, System.currentTimeMillis() - started);
            sink.onDone();
        } catch (IOException e) {
            logExchange("POST", pathOf(format) + " (stream)", 0, System.currentTimeMillis() - started);
            JSONObject failed = cancel.isCancelled() ? cancelledSource() : transportError(e);
            if (reached && !cancel.isCancelled()) failed.put(PASSING, true);
            emitError(sink, failed);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Sends a 2×2 red PNG with "Name the colour." and judges the answer; never throws. */
    @NonNull
    public ImageVerdict probeImages(@NonNull String model) {
        if (!checkUrl(baseUrl).allowed()) return ImageVerdict.UNKNOWN;
        try {
            JSONObject image = new JSONObject().put("url", PROBE_IMAGE_DATA_URL);
            JSONArray content = new JSONArray()
                .put(new JSONObject().put("type", "text").put("text", "Name the colour of this image in one word."))
                .put(new JSONObject().put("type", "image_url").put("image_url", image));
            JSONObject body = new JSONObject()
                .put("model", model)
                .put("max_tokens", 32)
                .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", content)));
            Reply reply = sendWithRetries(translated(format, body), PROBE_TIMEOUT_MS);
            logExchange("POST", pathOf(format) + " (image probe)", reply.status, 0L);
            boolean answered = reply.status >= 200 && reply.status < 300;
            return judgeProbe(reply.status, answered ? parseReply(format, reply.body).toString() : reply.body);
        } catch (IOException | JSONException e) {
            return ImageVerdict.UNKNOWN;
        }
    }

    /** A failed {@link #testConnection} answer from the error {@link #chatCompletions} gave. */
    @NonNull
    static TestResult failedTest(@NonNull JSONObject reply) {
        JSONObject source = reply.optJSONObject("tai");
        int status = reply.optInt("_statusCode", source == null ? 0 : source.optInt("_statusCode", 0));
        String code = source != null && source.has("error") ? source.optString("error")
            : reply.has("code") ? reply.optString("code") : null;
        return new TestResult(false, reply.optString("message", "The server did not answer."),
            status, code);
    }

    /** One tiny chat call: it answered, or why not. Never throws. */
    @NonNull
    public TestResult testConnection(@NonNull String model) {
        try {
            JSONObject body = new JSONObject()
                .put("model", model)
                .put("max_tokens", 8)
                .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", "Reply with OK.")));
            JSONObject reply = chatCompletions(body.toString(), 30_000L);
            if (reply.has("choices")) return new TestResult(true, null);
            return failedTest(reply);
        } catch (JSONException e) {
            return new TestResult(false, e.getMessage());
        }
    }

    // ---------------------------------------------------------------- pure rules

    /**
     * The server's address without trailing slashes, and without the end of a whole request address
     * as services print it: {@code https://x/v1/chat/completions} → {@code https://x/v1}.
     */
    @NonNull
    public static String normalizeBaseUrl(@Nullable String url) {
        String value = trimSlashes(url);
        for (String path : new String[] {PATH_CHAT, PATH_MESSAGES, PATH_RESPONSES}) {
            int at = value.length() - path.length();
            if (at > 0 && value.regionMatches(true, at, path, 0, path.length())) return trimSlashes(value.substring(0, at));
        }
        return value;
    }

    @NonNull
    static String trimSlashes(@Nullable String url) {
        String value = url == null ? "" : url.trim();
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        return value;
    }

    /** Where a chat goes in {@code format}. A Messages address may stand with or without its {@code /v1}. */
    @NonNull
    static String chatEndpoint(@NonNull String baseUrl, @NonNull TaiRemoteFormat format) {
        return format == TaiRemoteFormat.MESSAGES ? endpoint(versioned(baseUrl), pathOf(format))
            : endpoint(baseUrl, pathOf(format));
    }

    /** Anthropic lists twenty models at a time unless asked for more. */
    @NonNull
    static String modelsEndpoint(@NonNull String baseUrl, @NonNull TaiRemoteFormat format) {
        return format == TaiRemoteFormat.MESSAGES ? endpoint(versioned(baseUrl), "models?limit=1000")
            : endpoint(baseUrl, "models");
    }

    @NonNull
    private static String versioned(@NonNull String baseUrl) {
        String value = normalizeBaseUrl(baseUrl);
        return value.endsWith("/v1") ? value : value + "/v1";
    }

    @NonNull
    private static String pathOf(@NonNull TaiRemoteFormat format) {
        switch (format) {
            case MESSAGES: return "messages";
            case RESPONSES: return "responses";
            default: return "chat/completions";
        }
    }

    /** The chat body as {@code format} takes it. */
    @NonNull
    private static JSONObject translated(@NonNull TaiRemoteFormat format, @NonNull JSONObject chat) throws JSONException {
        switch (format) {
            case MESSAGES: return TaiMessagesFormat.request(chat);
            case RESPONSES: return TaiResponsesFormat.request(chat);
            default: return chat;
        }
    }

    @NonNull
    private JSONObject parseReply(@NonNull TaiRemoteFormat format, @NonNull String body) throws JSONException {
        JSONObject reply = new JSONObject(body);
        if (format == TaiRemoteFormat.RESPONSES) {
            JSONObject failed = TaiResponsesFormat.failure(reply);
            if (failed == null) return TaiResponsesFormat.reply(reply);
            JSONObject error = failed.getJSONObject("error");
            return TaiManager.openAiError(source(error.getInt("status_code"), error.getString("code"),
                redact(error.getString("message"), apiKey)));
        }
        return format == TaiRemoteFormat.MESSAGES ? TaiMessagesFormat.reply(reply) : reply;
    }

    @NonNull
    static String endpoint(@NonNull String baseUrl, @NonNull String path) {
        return normalizeBaseUrl(baseUrl) + "/" + path;
    }

    /** The scheme/host rule (decision 2); see {@link UrlVerdict}. */
    @NonNull
    public static UrlVerdict checkUrl(@Nullable String url) {
        String value = normalizeBaseUrl(url);
        if (value.isEmpty()) return UrlVerdict.MALFORMED;
        URI uri;
        try {
            uri = new URI(value);
        } catch (Exception e) {
            return UrlVerdict.MALFORMED;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (scheme.isEmpty()) return UrlVerdict.MALFORMED;
        if (!"http".equals(scheme) && !"https".equals(scheme)) return UrlVerdict.BAD_SCHEME;
        String host = uri.getHost();
        if (host == null || host.isEmpty()) return UrlVerdict.MALFORMED;
        if ("https".equals(scheme)) return UrlVerdict.OK_ENCRYPTED;
        return isPrivateHost(host) ? UrlVerdict.OK_UNENCRYPTED : UrlVerdict.PUBLIC_HTTP;
    }

    /** True for an allowed {@code http://} address, which the settings mark "unencrypted". */
    public static boolean isUnencrypted(@Nullable String url) {
        return checkUrl(url) == UrlVerdict.OK_UNENCRYPTED;
    }

    /**
     * This phone (localhost, 127/8, ::1), a private LAN range (10/8, 172.16/12, 192.168/16),
     * Tailscale's CGNAT range (100.64/10), or an mDNS {@code *.local} name. Hostnames are not
     * resolved: a LAN machine by plain name needs its IP or https.
     */
    static boolean isPrivateHost(@NonNull String rawHost) {
        String host = rawHost.toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.equals("localhost") || host.endsWith(".localhost")) return true;
        if (host.equals("::1") || host.equals("0:0:0:0:0:0:0:1")) return true;
        if (host.endsWith(".local") && host.length() > ".local".length()) return true;
        int[] octets = ipv4(host);
        if (octets == null) return false;
        int a = octets[0], b = octets[1];
        if (a == 127 || a == 10) return true;
        if (a == 172 && b >= 16 && b <= 31) return true;
        if (a == 192 && b == 168) return true;
        return a == 100 && b >= 64 && b <= 127;
    }

    @Nullable
    private static int[] ipv4(@NonNull String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return null;
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) return null;
            for (int c = 0; c < part.length(); c++) if (!Character.isDigit(part.charAt(c))) return null;
            octets[i] = Integer.parseInt(part);
            if (octets[i] > 255) return null;
        }
        return octets;
    }

    /**
     * The body that goes on the wire: a copy without {@code context_window} or any {@code _tai*}
     * key (at any depth), and with {@code response_format: {type: json_object}} added only when
     * {@link #FLAG_JSON_OBJECT} asked for it. A {@code remote/} prefix on the model is dropped.
     */
    @NonNull
    static JSONObject sanitize(@NonNull JSONObject request) throws JSONException {
        boolean jsonMode = request.optBoolean(FLAG_JSON_OBJECT, false);
        JSONObject outgoing = (JSONObject) strip(request);
        outgoing.remove("context_window");
        String model = outgoing.optString("model", "");
        if (model.startsWith(TaiRemoteProvider.MODEL_PREFIX)) {
            outgoing.put("model", model.substring(TaiRemoteProvider.MODEL_PREFIX.length()));
        }
        if (jsonMode) outgoing.put("response_format", new JSONObject().put("type", "json_object"));
        return outgoing;
    }

    @NonNull
    private static Object strip(@NonNull Object value) throws JSONException {
        if (value instanceof JSONObject) {
            JSONObject source = (JSONObject) value;
            JSONObject copy = new JSONObject();
            Iterator<String> keys = source.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (key.startsWith("_tai")) continue;
                copy.put(key, strip(source.get(key)));
            }
            return copy;
        }
        if (value instanceof JSONArray) {
            JSONArray source = (JSONArray) value;
            JSONArray copy = new JSONArray();
            for (int i = 0; i < source.length(); i++) copy.put(strip(source.get(i)));
            return copy;
        }
        return value;
    }

    /**
     * The one retry a refused body may earn, or {@code null}: a server that names {@code max_tokens}
     * gets the same value as {@code max_completion_tokens} (OpenAI's reasoning models); one that
     * objects to {@code response_format}, {@code temperature} or {@code reasoning_effort} gets the
     * body without it; one that misses {@code reasoning_content} gets it ({@link #withThoughts}). Some servers answer a field they do not know with 422.
     */
    @Nullable
    private static JSONObject retryBody(@NonNull TaiRemoteFormat format, @NonNull JSONObject sent, int status,
                                        @Nullable String errorBody) throws JSONException {
        switch (format) {
            case MESSAGES: return TaiMessagesFormat.retryBody(sent, status, errorBody);
            case RESPONSES: return TaiResponsesFormat.retryBody(sent, status, errorBody);
            default: return retryBody(sent, status, errorBody);
        }
    }

    @Nullable
    static JSONObject retryBody(@NonNull JSONObject sent, int status, @Nullable String errorBody) throws JSONException {
        if (status != 400 && status != 422) return null;
        String error = errorBody == null ? "" : errorBody.toLowerCase(Locale.ROOT);
        if (sent.has("max_tokens") && error.contains("max_tokens")) {
            JSONObject retry = new JSONObject(sent.toString());
            retry.put("max_completion_tokens", retry.remove("max_tokens"));
            return retry;
        }
        if (sent.has("response_format")
            && (error.contains("response_format") || error.contains("json_object") || error.contains("json mode"))) {
            return without(sent, "response_format");
        }
        if (error.contains("reasoning_content")) {
            JSONObject retry = withThoughts(sent);
            if (retry != null) return retry;
        }
        if (sent.has("temperature") && error.contains("temperature")) return without(sent, "temperature");
        if (sent.has("reasoning_effort") && (error.contains("reasoning_effort") || error.contains("reasoning effort")
            || error.contains("reasoning.effort") || error.contains("thinking"))) return without(sent, "reasoning_effort");
        return null;
    }

    /**
     * {@code sent} with an empty thought where an answer in it has none, as pi sends it, or {@code null}
     * when none is missing: DeepSeek and Kimi want one in each, also in those another model gave.
     */
    @Nullable
    private static JSONObject withThoughts(@NonNull JSONObject sent) throws JSONException {
        JSONObject retry = new JSONObject(sent.toString());
        JSONArray messages = retry.optJSONArray("messages");
        boolean added = false;
        for (int i = 0; messages != null && i < messages.length(); i++) {
            JSONObject message = messages.optJSONObject(i);
            if (message == null || !"assistant".equals(message.optString("role")) || message.has("reasoning_content")) continue;
            message.put("reasoning_content", "");
            added = true;
        }
        return added ? retry : null;
    }

    /** What an answer goes on without when a service does not take it. */
    private static final String[] TUNING = {"temperature", "reasoning_effort", "output_config", "thinking",
        "top_p", "reasoning.summary", "reasoning", "include"};
    /**
     * The values of those a service would not take from a model and then answered without, until the process
     * ends: an agent asks once a step, and each would be refused first. As few as the user tries out. One may
     * be refused only beside the other, a temperature while the model thinks say, so both are kept with it.
     */
    private static final Set<String> REFUSED = ConcurrentHashMap.newKeySet();

    @NonNull
    private String refusal(@NonNull JSONObject body, @NonNull String key) {
        StringBuilder all = new StringBuilder(baseUrl).append(' ').append(body.optString("model")).append(' ').append(key);
        for (String each : TUNING) all.append(' ').append(body.opt(each));
        return all.toString();
    }

    /** Whether {@code body} has {@code key}; a dot names a key inside an object, as {@code reasoning.summary}. */
    private static boolean has(@NonNull JSONObject body, @NonNull String key) {
        int dot = key.indexOf('.');
        if (dot < 0) return body.has(key);
        JSONObject outer = body.optJSONObject(key.substring(0, dot));
        return outer != null && outer.has(key.substring(dot + 1));
    }

    /** A copy of {@code sent} without {@code key}, named as in {@link #has}. */
    @NonNull
    private static JSONObject without(@NonNull JSONObject sent, @NonNull String key) throws JSONException {
        JSONObject retry = new JSONObject(sent.toString());
        int dot = key.indexOf('.');
        if (dot < 0) retry.remove(key);
        else retry.getJSONObject(key.substring(0, dot)).remove(key.substring(dot + 1));
        return retry;
    }

    /** Whether {@code chunk} says why the answer ended: without one, a stream that stops was cut off. */
    private static boolean finishes(@NonNull JSONObject chunk) {
        JSONArray choices = chunk.optJSONArray("choices");
        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
        return choice != null && !choice.isNull("finish_reason");
    }

    /**
     * How long to wait before asking again after {@code status}, or {@code -1} for no retry: a 429
     * earns one at most {@link #MAX_RATE_LIMIT_RETRIES} times, a busy server (503, 529) at most
     * {@link #MAX_BUSY_RETRIES} times. The wait is the server's {@code Retry-After} (seconds or a
     * date), else Gemini's {@code retryDelay} in the body, else none for an account with nothing left
     * ({@link #aboutTheAccount}), else a doubling backoff. A wait over
     * {@link #MAX_RATE_LIMIT_WAIT_MS}, or over what is left of the caller's {@code budgetMs} (what is
     * left of its timeout since the request began), is no retry: the caller hears the error now.
     */
    static long rateLimitWaitMs(int status, @Nullable String retryAfter, @Nullable String body, int retriesSoFar,
                                long budgetMs, long nowMs) {
        boolean busy = status == 503 || status == 529;
        if (status != 429 && !busy) return -1L;
        if (retriesSoFar >= (busy ? MAX_BUSY_RETRIES : MAX_RATE_LIMIT_RETRIES)) return -1L;
        long wait = serverWaitMs(retryAfter, body, nowMs);
        if (wait < 0 && !busy && body != null && aboutTheAccount(body)) return -1L;
        if (wait < 0) wait = (busy ? BUSY_BACKOFF_MS : RATE_LIMIT_BACKOFF_MS) << retriesSoFar;
        if (wait > MAX_RATE_LIMIT_WAIT_MS || wait > budgetMs) return -1L;
        return wait;
    }

    /** The wait the server named, in its {@code Retry-After} or Gemini's body; {@code -1} when none. */
    static long serverWaitMs(@Nullable String retryAfter, @Nullable String body, long nowMs) {
        long wait = parseRetryAfterMs(retryAfter, nowMs);
        return wait >= 0 ? wait : parseRetryDelayMs(body);
    }

    /** {@code Retry-After} as delay-seconds or an HTTP date; {@code -1} when absent or unreadable. */
    static long parseRetryAfterMs(@Nullable String value, long nowMs) {
        if (value == null || value.trim().isEmpty()) return -1L;
        String text = value.trim();
        try {
            double seconds = Double.parseDouble(text);
            return seconds < 0 || Double.isNaN(seconds) ? -1L : (long) Math.ceil(seconds * 1000d);
        } catch (NumberFormatException ignored) {
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            return Math.max(0L, format.parse(text).getTime() - nowMs);
        } catch (ParseException | RuntimeException ignored) {
            return -1L;
        }
    }

    /** Gemini names its wait in the body ({@code "retryDelay": "17s"}); {@code -1} when it does not. */
    static long parseRetryDelayMs(@Nullable String body) {
        if (body == null) return -1L;
        Matcher matcher = RETRY_DELAY.matcher(body);
        if (!matcher.find()) return -1L;
        try {
            return (long) Math.ceil(Double.parseDouble(matcher.group(1)) * 1000d);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static final Pattern RETRY_DELAY = Pattern.compile("\"retryDelay\"\\s*:\\s*\"(\\d+(?:\\.\\d+)?)s\"");

    /**
     * {@code data[].id} from an OpenAI {@code /models} reply; {@code models[].id|name} is also
     * read for servers that answer in Ollama's shape. Order kept, duplicates and blanks dropped.
     */
    @NonNull
    static List<String> parseModelIds(@Nullable String body) {
        Set<String> ids = new LinkedHashSet<>();
        if (body == null) return new ArrayList<>();
        try {
            Object parsed = new org.json.JSONTokener(body.trim()).nextValue();
            JSONArray entries = null;
            if (parsed instanceof JSONObject) {
                JSONObject root = (JSONObject) parsed;
                entries = root.optJSONArray("data");
                if (entries == null) entries = root.optJSONArray("models");
            } else if (parsed instanceof JSONArray) {
                entries = (JSONArray) parsed;
            }
            if (entries == null) return new ArrayList<>();
            for (int i = 0; i < entries.length(); i++) {
                Object entry = entries.opt(i);
                String id = null;
                if (entry instanceof JSONObject) {
                    JSONObject model = (JSONObject) entry;
                    id = model.optString("id", model.optString("name", ""));
                } else if (entry instanceof String) {
                    id = (String) entry;
                }
                if (id != null && !id.trim().isEmpty()) ids.add(id.trim());
            }
        } catch (JSONException | ClassCastException e) {
            return new ArrayList<>();
        }
        return new ArrayList<>(ids);
    }

    static boolean refusesKey(int status) {
        return status == 401 || status == 403;
    }

    /** A missing or locked model list means "type the model id" rather than "broken". */
    static boolean modelListMissing(int status) {
        return refusesKey(status) || status == 404 || status == 405 || status == 501;
    }

    /** Judges the image probe's reply; see {@link #probeImages}. */
    @NonNull
    static ImageVerdict judgeProbe(int status, @Nullable String body) {
        String text = body == null ? "" : body.toLowerCase(Locale.ROOT);
        boolean mentionsImages = text.contains("image") || text.contains("vision") || text.contains("multimodal")
            || text.contains("multi-modal");
        if (status < 200 || status >= 300) {
            if (status == 400 || status == 415 || status == 422 || mentionsImages) return ImageVerdict.TEXT_ONLY;
            return ImageVerdict.UNKNOWN;
        }
        String answer = replyText(body).toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        if (answer.contains("can't see") || answer.contains("cannot see") || answer.contains("unable to see")
            || answer.contains("can't view") || answer.contains("cannot view") || answer.contains("no image")
            || answer.contains("don't see") || answer.contains("do not see")) {
            return ImageVerdict.TEXT_ONLY;
        }
        if (RED.matcher(answer).find()) return ImageVerdict.IMAGES;
        // Accepted the image and named some colour: it reads images, perhaps poorly.
        return answer.trim().isEmpty() ? ImageVerdict.UNKNOWN : ImageVerdict.IMAGES;
    }

    private static final Pattern RED = Pattern.compile("\\bred\\b");

    /** {@code choices[0].message.content}, as a string or an array of text parts. */
    @NonNull
    static String replyText(@Nullable String body) {
        if (body == null) return "";
        try {
            JSONObject root = new JSONObject(body);
            JSONArray choices = root.optJSONArray("choices");
            if (choices == null || choices.length() == 0) return "";
            JSONObject message = choices.getJSONObject(0).optJSONObject("message");
            if (message == null) return "";
            Object content = message.opt("content");
            if (content instanceof String) return (String) content;
            if (content instanceof JSONArray) {
                StringBuilder text = new StringBuilder();
                JSONArray parts = (JSONArray) content;
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject part = parts.optJSONObject(i);
                    if (part != null) text.append(part.optString("text", ""));
                }
                return text.toString();
            }
        } catch (JSONException ignored) {
        }
        return "";
    }

    /**
     * Server-sent events, line by line: {@code data:} lines collect until a blank line ends the
     * event, which {@link #accept} then returns. Comments ({@code :}) and other fields are skipped.
     */
    static final class SseReader {
        static final String DONE = "[DONE]";
        private final StringBuilder data = new StringBuilder();
        private boolean hasData;

        /** Feeds one line; returns a complete event's data, or {@code null} while one is open. */
        @Nullable
        String accept(@NonNull String line) {
            if (line.isEmpty()) return finish();
            if (line.startsWith(":")) return null;
            if (!line.startsWith("data:")) return null;
            String value = line.substring(5);
            if (value.startsWith(" ")) value = value.substring(1);
            if (hasData) data.append('\n');
            data.append(value);
            hasData = true;
            return null;
        }

        /** The open event's data at end of stream, if any. */
        @Nullable
        String finish() {
            if (!hasData) return null;
            String event = data.toString();
            data.setLength(0);
            hasData = false;
            return event;
        }
    }

    /**
     * Hands one SSE event to the sink. Returns true when the stream is over: {@code [DONE]} (after
     * {@code onDone}) or an error chunk (after the error event and {@code onDone}). {@code messages}
     * reads the events of a Messages stream; {@code null} means OpenAI's chunks.
     */
    static boolean deliver(@NonNull String data, @Nullable TaiMessagesFormat.Stream messages,
                           @NonNull TaiManager.OpenAiStreamSink sink) throws IOException, JSONException {
        String trimmed = data.trim();
        if (trimmed.isEmpty()) return false;
        if (SseReader.DONE.equals(trimmed)) {
            sink.onDone();
            return true;
        }
        JSONObject chunk;
        try {
            chunk = new JSONObject(trimmed);
        } catch (JSONException e) {
            return false; // A keep-alive or a server's own debug line; not ours to forward.
        }
        if (chunk.has("error") && !chunk.has("choices")) {
            JSONObject error = chunk.optJSONObject("error");
            String message = error == null ? chunk.optString("error") : error.optString("message", "Remote model error");
            String code = error == null ? "remote_error" : error.optString("code", "");
            if ((code.isEmpty() || "null".equals(code)) && error != null) code = error.optString("type", "");
            int unnamed = messages == null ? 502 : TaiMessagesFormat.errorStatus(code);
            JSONObject failed = source(error == null ? 502 : error.optInt("status_code", unnamed),
                code.isEmpty() || "null".equals(code) ? "remote_error" : code, message);
            // Groq refuses a call it cannot parse and sends back what the model wrote: the caller
            // may still read the call from it.
            String generated = error == null ? "" : error.optString(FAILED_GENERATION, "");
            if (!generated.isEmpty()) failed.put(FAILED_GENERATION, generated);
            int status = failed.optInt("_statusCode");
            if ((status >= 500 || status == 429) && !aboutTheAccount(code + " " + message)) failed.put(PASSING, true);
            emitError(sink, failed);
            return true;
        }
        if (messages != null) {
            if (TaiMessagesFormat.Stream.ends(chunk)) {
                sink.onDone();
                return true;
            }
            chunk = messages.accept(chunk);
        }
        if (chunk != null) sink.onEvent(chunk);
        return false;
    }

    /**
     * As {@link #deliver}, for the events of a Responses stream, which ends with its own last event.
     * An error's words are cleared of the key.
     */
    static boolean deliverResponses(@NonNull String data, @NonNull TaiResponsesFormat.Stream stream,
                                    @Nullable String apiKey, @NonNull TaiManager.OpenAiStreamSink sink)
        throws IOException, JSONException {
        JSONObject event;
        try {
            event = new JSONObject(data.trim());
        } catch (JSONException e) {
            return deliver(data, null, sink); // [DONE], a keep-alive.
        }
        // A server or a proxy of its own may send a bare error.
        if (!event.has("type")) return deliver(redact(data, apiKey), null, sink);
        JSONObject chunk = stream.accept(event);
        if (chunk == null) return false;
        if (chunk.has("error")) return deliver(redact(chunk.toString(), apiKey), null, sink);
        sink.onEvent(chunk);
        if (!TaiResponsesFormat.Stream.ends(event)) return false;
        sink.onDone();
        return true;
    }

    /**
     * Removes {@code secrets} and every {@code Authorization}/{@code x-api-key}/{@code Bearer} value from a line
     * bound for a log, the event log or the diagnostics file.
     */
    @NonNull
    public static String redact(@Nullable String text, @Nullable String... secrets) {
        if (text == null) return "";
        String redacted = text;
        if (secrets != null) {
            for (String secret : secrets) {
                if (secret != null && secret.trim().length() >= 4) redacted = redacted.replace(secret.trim(), REDACTED);
            }
        }
        redacted = AUTHORIZATION.matcher(redacted).replaceAll("$1" + REDACTED);
        redacted = BEARER.matcher(redacted).replaceAll("Bearer " + REDACTED);
        return redacted;
    }

    private static final Pattern AUTHORIZATION =
        Pattern.compile("(?i)(\"?(?:authorization|x-api-key)\"?\\s*[:=]\\s*\"?)(?:bearer\\s+)?[^\\s\",}]+");
    private static final Pattern BEARER = Pattern.compile("(?i)bearer\\s+(?!\\[redacted\\])[A-Za-z0-9._~+/=:-]+");

    /** The line {@link #logExchange} writes: method, host and path, status, time; never a header. */
    @NonNull
    static String formatLogLine(@NonNull String method, @NonNull String baseUrl, @NonNull String path, int status,
                                long ms, @Nullable String apiKey) {
        String host;
        try {
            host = new URI(normalizeBaseUrl(baseUrl)).getHost();
        } catch (Exception e) {
            host = null;
        }
        String line = method + " " + (host == null ? "?" : host) + " " + path + " -> "
            + (status <= 0 ? "no answer" : String.valueOf(status)) + (ms > 0 ? " in " + ms + " ms" : "");
        return redact(line, apiKey);
    }

    // ---------------------------------------------------------------- transport

    /**
     * One for each key {@link #retryBody} takes out or renames, so these are all there are. A Responses
     * body has more that could be refused, but no model or server refuses more than these at once.
     */
    private static final int MAX_BODY_RETRIES = 4;

    static final class Reply {
        final int status;
        @NonNull final String body;
        /** The {@code Retry-After} header, when the server sent one. */
        @Nullable final String retryAfter;

        Reply(int status, @NonNull String body, @Nullable String retryAfter) {
            this.status = status;
            this.body = body;
            this.retryAfter = retryAfter;
        }
    }

    /** One POST of a body; the seam {@link #exchange} retries through. */
    interface Transport {
        @NonNull Reply post(@NonNull String body) throws IOException;
    }

    /** The wait between a 429 and the next try; tests pass one that does not sleep. */
    interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    @NonNull
    private Reply sendWithRetries(@NonNull JSONObject outgoing, long timeoutMs) throws IOException, JSONException {
        return sendWithRetries(outgoing, timeoutMs, new Cancel());
    }

    @NonNull
    private Reply sendWithRetries(@NonNull JSONObject outgoing, long timeoutMs, @NonNull Cancel cancel) throws IOException, JSONException {
        String url = chatEndpoint(baseUrl, format);
        return exchange(outgoing, timeoutMs, body -> send("POST", url, body, timeoutMs, cancel), cancel.sleeper(),
            System::currentTimeMillis, cancel, format);
    }

    /**
     * Sends {@code outgoing} and retries what may be retried: a 400 that names a field
     * ({@link #retryBody}) with the fixed body, a 429 after its wait ({@link #rateLimitWaitMs}).
     * The whole exchange, posts and waits alike, is bounded by {@code timeoutMs} from its start: a wait
     * that would end past that deadline is not taken. A wait ends at once on {@link Thread#interrupt()},
     * and the request is then abandoned with the last reply; the caller owns the thread, so a cancel
     * reaches it only if the caller interrupts. Returns the last reply.
     */
    @NonNull
    static Reply exchange(@NonNull JSONObject outgoing, long timeoutMs, @NonNull Transport transport,
                          @NonNull Sleeper sleeper) throws IOException, JSONException {
        return exchange(outgoing, timeoutMs, transport, sleeper, System::currentTimeMillis);
    }

    @NonNull
    static Reply exchange(@NonNull JSONObject outgoing, long timeoutMs, @NonNull Transport transport,
                          @NonNull Sleeper sleeper, @NonNull LongSupplier clock) throws IOException, JSONException {
        return exchange(outgoing, timeoutMs, transport, sleeper, clock, null, TaiRemoteFormat.OPENAI);
    }

    /** As above; a wait that ends because {@code cancel} was cancelled leaves the thread's interrupt flag alone. */
    @NonNull
    static Reply exchange(@NonNull JSONObject outgoing, long timeoutMs, @NonNull Transport transport,
                          @NonNull Sleeper sleeper, @NonNull LongSupplier clock, @Nullable Cancel cancel,
                          @NonNull TaiRemoteFormat format)
        throws IOException, JSONException {
        long started = clock.getAsLong();
        JSONObject body = outgoing;
        Reply reply = transport.post(body.toString());
        int bodyRetries = 0;
        int rateLimitRetries = 0;
        while (true) {
            JSONObject retry = bodyRetries < MAX_BODY_RETRIES ? retryBody(format, body, reply.status, reply.body) : null;
            if (retry != null) {
                body = retry;
                bodyRetries++;
            } else {
                long wait = rateLimitWaitMs(reply.status, reply.retryAfter, reply.body, rateLimitRetries,
                    timeoutMs - (clock.getAsLong() - started), System.currentTimeMillis());
                if (wait < 0 || !pause(sleeper, wait, cancel)) return reply;
                rateLimitRetries++;
            }
            reply = transport.post(body.toString());
        }
    }

    /** False when the wait was interrupted: the request is being abandoned, so do not ask again. */
    private static boolean pause(@NonNull Sleeper sleeper, long ms, @Nullable Cancel cancel) {
        try {
            sleeper.sleep(ms);
            return true;
        } catch (InterruptedException e) {
            if (cancel == null || !cancel.isCancelled()) Thread.currentThread().interrupt();
            return false;
        }
    }

    @NonNull
    private Reply send(@NonNull String method, @NonNull String url, @Nullable String body, long timeoutMs) throws IOException {
        return send(method, url, body, timeoutMs, new Cancel());
    }

    @NonNull
    private Reply send(@NonNull String method, @NonNull String url, @Nullable String body, long timeoutMs,
                       @NonNull Cancel cancel) throws IOException {
        HttpURLConnection connection = open(method, url, timeoutMs);
        try {
            if (!cancel.attach(connection)) throw new IOException("cancelled");
            if (body != null) write(connection, body);
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            return new Reply(status, readAll(stream), connection.getHeaderField("Retry-After"));
        } finally {
            cancel.detach(connection);
            connection.disconnect();
        }
    }

    @NonNull
    private HttpURLConnection open(@NonNull String method, @NonNull String url, long timeoutMs) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        int timeout = (int) Math.max(1_000L, Math.min(Integer.MAX_VALUE, timeoutMs));
        connection.setConnectTimeout(Math.min(timeout, CONNECT_TIMEOUT_CAP_MS));
        connection.setReadTimeout(timeout);
        connection.setRequestMethod(method);
        connection.setInstanceFollowRedirects(false); // A redirect could carry the key elsewhere.
        connection.setRequestProperty("Accept", "application/json, text/event-stream");
        if (format == TaiRemoteFormat.MESSAGES) {
            connection.setRequestProperty("anthropic-version", TaiMessagesFormat.VERSION);
            if (apiKey != null) connection.setRequestProperty("x-api-key", apiKey);
        } else if (apiKey != null) {
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);
        }
        return connection;
    }

    private static void write(@NonNull HttpURLConnection connection, @NonNull String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        if (TaiMessagesFormat.bindsThoughts(body)) connection.setRequestProperty("anthropic-beta", TaiMessagesFormat.BETA);
        connection.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream output = connection.getOutputStream()) {
            output.write(bytes);
        }
    }

    @NonNull
    private static String readAll(@Nullable InputStream stream) throws IOException {
        if (stream == null) return "";
        try (InputStream input = stream) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) != -1) buffer.write(chunk, 0, read);
            return buffer.toString(StandardCharsets.UTF_8.name());
        }
    }

    // ---------------------------------------------------------------- cancelling

    /**
     * Stops one remote request from another thread. {@link #cancel} disconnects the connection in
     * flight and wakes a 429 wait; the request then ends as a {@code generation_cancelled} error.
     * One token per request; a cancelled token stays cancelled.
     */
    public static final class Cancel {
        private final Object lock = new Object();
        private boolean cancelled;
        @Nullable private HttpURLConnection live;
        private final Sleeper sleeper = this::sleep;

        public void cancel() {
            HttpURLConnection connection;
            synchronized (lock) {
                if (cancelled) return;
                cancelled = true;
                connection = live;
                live = null;
                lock.notifyAll();
            }
            if (connection != null) connection.disconnect();
        }

        public boolean isCancelled() {
            synchronized (lock) {
                return cancelled;
            }
        }

        /** Registers the connection to disconnect on cancel; {@code false} (and disconnected) when already cancelled. */
        boolean attach(@NonNull HttpURLConnection connection) {
            synchronized (lock) {
                if (!cancelled) {
                    live = connection;
                    return true;
                }
            }
            connection.disconnect();
            return false;
        }

        void detach(@NonNull HttpURLConnection connection) {
            synchronized (lock) {
                if (live == connection) live = null;
            }
        }

        /** A wait that ends at once, by {@link InterruptedException}, when cancelled. */
        @NonNull
        Sleeper sleeper() {
            return sleeper;
        }

        private void sleep(long ms) throws InterruptedException {
            long deadline = System.nanoTime() + ms * 1_000_000L;
            synchronized (lock) {
                while (!cancelled) {
                    long left = (deadline - System.nanoTime()) / 1_000_000L;
                    if (left <= 0) return;
                    lock.wait(left);
                }
            }
            throw new InterruptedException("cancelled");
        }
    }

    /** What a cancelled request ends with, shaped as the runtime's own cancel ({@link InProcessTaiRuntimeLink#cancelledWhileWaiting}). */
    @NonNull
    static JSONObject cancelledSource() throws JSONException {
        return source(499, "generation_cancelled", "The generation was cancelled.");
    }

    // ---------------------------------------------------------------- errors and logs

    private static void emitError(@NonNull TaiManager.OpenAiStreamSink sink, @NonNull JSONObject source)
        throws JSONException, IOException {
        sink.onEvent(TaiManager.openAiError(source));
        sink.onDone();
    }

    @NonNull
    static JSONObject source(int status, @NonNull String code, @NonNull String message) throws JSONException {
        JSONObject data = new JSONObject();
        data.put("ok", false);
        data.put("error", code);
        data.put("message", message);
        data.put("_statusCode", status);
        data.put(REMOTE, true);
        return data;
    }

    @NonNull
    private JSONObject transportError(@NonNull IOException e) throws JSONException {
        boolean timeout = e instanceof SocketTimeoutException;
        return source(timeout ? 504 : 502, timeout ? "remote_timeout" : "remote_unreachable", transportMessage(e));
    }

    @NonNull
    private String transportMessage(@NonNull IOException e) {
        String host;
        try {
            host = new URI(baseUrl).getHost();
        } catch (Exception ignored) {
            host = baseUrl;
        }
        if (e instanceof SocketTimeoutException) return redact(host + " did not answer in time.", apiKey);
        String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return redact("Could not reach " + host + ": " + detail, apiKey);
    }

    /** The server's own error message when it sent one, else a short generic one per status. */
    @NonNull
    String errorMessage(int status, @Nullable String body) {
        String message = null;
        try {
            JSONObject root = new JSONObject(body == null ? "" : body);
            JSONObject error = root.optJSONObject("error");
            if (error != null) message = error.optString("message", null);
            else if (root.has("error")) message = root.optString("error");
            else if (root.has("message")) message = root.optString("message");
        } catch (JSONException ignored) {
        }
        if (message == null || message.trim().isEmpty()) {
            if (status == 401 || status == 403) message = "The server refused the API key.";
            else if (status == 404) message = "The server has no such address or model.";
            else if (status == 429) message = "The server is rate limiting requests; try again shortly.";
            else if (body != null && !body.trim().isEmpty()) message = body.trim();
            else message = "The server answered " + status + ".";
        }
        if (message.length() > MAX_ERROR_BODY_CHARS) message = message.substring(0, MAX_ERROR_BODY_CHARS) + "…";
        return redact(message, apiKey);
    }

    /**
     * Whether a server refused a request because this model, or the server as it was started, takes no
     * tools: OpenRouter's 404 "No endpoints found that support tool use", Ollama's 400 "... does not
     * support tools", Groq's 400 "tool calling is not supported with this model", Google's 400
     * "Function calling is not enabled for models/...", llama.cpp's 500 "tools param requires --jinja
     * flag". A call the model wrote badly ({@link #FAILED_GENERATION}) is no such refusal.
     */
    static boolean refusesTools(int status, @Nullable String body) {
        if (body == null || status < 400 || status == 401 || status == 403 || status == 429) return false;
        String text = body.toLowerCase(Locale.ROOT);
        return !text.contains(FAILED_GENERATION) && TOOLS_REFUSED.matcher(text).find();
    }

    private static final Pattern TOOLS_REFUSED = Pattern.compile(
        "support tool use|(?:not|n['’]t) support (?:\\w+ ){0,2}(?:tools?|function)\\b|(?:tools?|tool calling|function calling)\\W{0,3} (?:is|are) not (?:supported|enabled)"
            + "|tools param requires|tool choice requires");

    @NonNull
    static String errorCode(int status, @Nullable String body) {
        if (refusesTools(status, body)) return NO_TOOLS;
        try {
            JSONObject error = new JSONObject(body == null ? "" : body).optJSONObject("error");
            if (error != null) {
                Object code = error.opt("code");
                if (code != null && code != JSONObject.NULL && !String.valueOf(code).isEmpty()) return String.valueOf(code);
                String type = error.optString("type", "");
                // Anthropic names a model it does not have only in the message: "model: claude-…".
                if ("not_found_error".equals(type) && error.optString("message", "").startsWith("model:")) {
                    return "model_not_found";
                }
                if (!type.isEmpty()) return type;
            }
        } catch (JSONException ignored) {
        }
        return "remote_http_" + status;
    }

    @NonNull
    static String urlRefusal(@NonNull String url, @NonNull UrlVerdict verdict) {
        switch (verdict) {
            case BAD_SCHEME:
                return "Only http and https addresses are allowed.";
            case PUBLIC_HTTP:
                return "Unencrypted http is only allowed for this phone and private network addresses; use https.";
            case MALFORMED:
                return url.isEmpty() ? "No server address is set." : "The server address is not a valid URL.";
            default:
                return "";
        }
    }

    private void logExchange(@NonNull String method, @NonNull String path, int status, long ms) {
        logExchange(method, path, status, ms, true);
    }

    /** {@code asked} false: a refusal is an answer here, not an error worth the event log. */
    private void logExchange(@NonNull String method, @NonNull String path, int status, long ms, boolean asked) {
        String line = formatLogLine(method, baseUrl, path, status, ms, apiKey);
        try {
            android.util.Log.i(LOG_TAG, line);
        } catch (RuntimeException ignored) {
            // JVM unit tests: android.util.Log is a stub.
        }
        if (asked && context != null && (status <= 0 || status >= 400)) {
            TaiEventLog.log(context, TaiEventLog.API_ERROR, null, "remote", null, 0, ms, 0L, line);
        }
    }
}
