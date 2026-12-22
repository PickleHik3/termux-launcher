package com.termux.launcherctl;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import com.termux.ai.FeatureRequest;
import com.termux.ai.LayeredMaker;
import com.termux.ai.LayeredStore;
import com.termux.ai.LayeredTapping;
import com.termux.ai.TaiApiCompatibility;
import com.termux.ai.TaiCliFormatter;
import com.termux.ai.TaiEventLog;
import com.termux.ai.TaiManager;
import com.termux.ai.TaiSpeech;
import com.termux.ai.TaiLayeredPhoto;
import com.termux.ai.TaiSubject;
import com.termux.ai.TaiSettings;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.wallpaper.LayeredPhotoWallpaper;
import com.termux.app.launcher.LauncherAppLauncher;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Local OpenAI/Ollama-compatible inference API server exposed on localhost (or optionally LAN)
 * so any OpenAI-compatible client can talk to models hosted by TAI.
 */
public class LauncherCtlApiServer {
    private static final String LOG_TAG = "LauncherCtlApiServer";
    private static final String API_VERSION = "v1";
    private static final String LAUNCHERCTL_DIR_PATH = TermuxConstants.TERMUX_HOME_DIR_PATH + "/.launcherctl";
    private static final String TOKEN_FILE_PATH = LAUNCHERCTL_DIR_PATH + "/token";
    private static final String ENDPOINT_FILE_PATH = LAUNCHERCTL_DIR_PATH + "/endpoint";
    private static final String TAI_BIN_PATH = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/tai";
    private static final String LAUNCHERCTL_BIN_PATH = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/launcherctl";
    static final String LAN_WARNING = TaiSettings.LAN_WARNING;
    static final String HEALTH_BODY = "Ollama is running";

    private static final int MAX_REQUEST_LINE_BYTES = 4096;
    private static final int MAX_HEADER_LINE_BYTES = 4096;
    private static final int MAX_HEADER_LINES = 64;
    private static final int MAX_BODY_BYTES = 32 * 1024 * 1024;
    private static final int CLIENT_SOCKET_TIMEOUT_MS = 10_000;

    private static LauncherCtlApiServer instance;

    private final ThreadPoolExecutor clientExecutor = new ThreadPoolExecutor(
        2, 4, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(64));
    /**
     * The server's own housekeeping — the accept loop, an async start, a LAN-session expiry. A
     * cached pool rather than a single thread because the accept loop occupies its thread for the
     * whole listening lifetime and the expiry has to be able to tear that loop down.
     */
    private final ExecutorService controlExecutor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "launcherctl-control");
        thread.setDaemon(true);
        return thread;
    });
    /**
     * {@code POST /v1/panes/{id}/wait}, which may hold its connection for minutes. The request
     * pool above has two threads until 64 requests are queued, so a wait parked on one of them
     * would halve the server and two would stall it; a wait is handed to a thread of its own here
     * instead, at most {@link PaneWait#MAX_CONCURRENT} at once, and one more is refused with 429.
     */
    private final ThreadPoolExecutor paneWaitExecutor = new ThreadPoolExecutor(
        0, PaneWait.MAX_CONCURRENT, 30L, TimeUnit.SECONDS, new SynchronousQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "launcherctl-pane-wait");
            thread.setDaemon(true);
            return thread;
        });
    private final SecureRandom random = new SecureRandom();
    private final Map<String, SimpleRateLimiter> rateLimiters = new HashMap<>();

    private volatile boolean running;
    private volatile boolean starting;
    private volatile String token;
    private volatile boolean authRequired = true;
    private volatile String bindMode = TaiSettings.BIND_MODE_LOCALHOST;
    /** When the LAN exposure window ends, on {@link SystemClock#elapsedRealtime()}; 0 when not in LAN mode. */
    private volatile long lanSessionDeadlineElapsedMs;
    private volatile boolean lanSessionExpiring;
    private volatile int port;
    private ServerSocket serverSocket;
    private Future<?> acceptLoop;
    /**
     * Listeners given up and replaced in a row with no connection served between; see
     * {@link #listenAgainAfter}.
     */
    private volatile int rebindsWithoutAClient;
    static final int MAX_REBINDS_WITHOUT_A_CLIENT = 3;
    private Context appContext;

    private LauncherCtlApiServer() {
    }

    public static synchronized LauncherCtlApiServer getInstance() {
        if (instance == null) {
            instance = new LauncherCtlApiServer();
        }
        return instance;
    }

    public synchronized void start(Context context) {
        if (running) {
            starting = false;
            return;
        }

        try {
            initializeRateLimiters();
            appContext = context.getApplicationContext();
            TaiSettings settings = new TaiSettings(appContext);
            expireLanSessionIfStale(settings);
            token = settings.getOrCreateApiToken();
            String bindMode = settings.getApiBindMode();
            this.bindMode = bindMode;
            long lanStartedAt = settings.getLanSessionStartedAt();
            lanSessionDeadlineElapsedMs = TaiSettings.BIND_MODE_LAN.equals(bindMode)
                ? lanDeadlineOnElapsedClock(lanStartedAt, System.currentTimeMillis(), SystemClock.elapsedRealtime())
                : 0L;
            lanSessionExpiring = false;
            authRequired = effectiveAuthRequired(settings);
            serverSocket = createLoopbackServerSocket(settings.getApiPort(), bindMode);
            port = serverSocket.getLocalPort();
            running = true;
            installClientFiles();
            startAcceptLoop(context.getApplicationContext());
            Logger.logInfo(LOG_TAG, "LauncherCtl API listening on " + bindAddressForMode(bindMode) + ":" + port);
        } catch (Exception e) {
            running = false;
            Logger.logErrorExtended(LOG_TAG, "Failed to start LauncherCtl API server: " + e.getMessage());
            cleanupSocket();
        } finally {
            starting = false;
        }
    }

    /**
     * Carries the persisted LAN window (a wall-clock start, so it survives a restart) onto the
     * monotonic clock once at start, so a wall-clock change while listening neither stretches nor
     * cuts the window. Returns 0 when there is no window.
     */
    static long lanDeadlineOnElapsedClock(long startedAtWallMs, long nowWallMs, long nowElapsedMs) {
        if (startedAtWallMs <= 0L) return 0L;
        // A start stamped in the future (the clock moved back) earns no more than one full window.
        long remainingMs = Math.min(TaiSettings.LAN_SESSION_MAX_MS,
            startedAtWallMs + TaiSettings.LAN_SESSION_MAX_MS - nowWallMs);
        // Never 0, which means no window: an already-spent window ends at once.
        return Math.max(1L, nowElapsedMs + remainingMs);
    }

    /** Whether a window from {@link #lanDeadlineOnElapsedClock} has ended at {@code nowElapsedMs}. */
    static boolean isLanSessionOver(long deadlineElapsedMs, long nowElapsedMs) {
        return deadlineElapsedMs > 0L && nowElapsedMs > deadlineElapsedMs;
    }

    /**
     * Drops an expired LAN exposure back to loopback and burns the token it was reachable with.
     *
     * <p>Rotating matters as much as unbinding: the plaintext token may already have been captured
     * off the network, and a loopback listener that still honours it is reachable from every other
     * app on the device.
     *
     * @return true when a LAN session was expired by this call.
     */
    private boolean expireLanSessionIfStale(@NonNull TaiSettings settings) {
        if (!settings.isLanSessionExpired()) return false;
        settings.setApiBindMode(TaiSettings.BIND_MODE_LOCALHOST);
        settings.rotateApiToken(random);
        Logger.logInfo(LOG_TAG, "LAN exposure window elapsed; rebound to loopback and rotated the API token");
        return true;
    }

    /**
     * Tears the LAN listener down off the request path.
     *
     * <p>The expiry is noticed while serving a request, but a restart cannot run on the thread that
     * is answering one: {@link #stop()} joins the accept loop this handler was dispatched from.
     * Hand it to a separate thread and let the in-flight request finish with its 403.
     */
    private void beginLanSessionExpiry() {
        if (lanSessionExpiring) return;
        synchronized (this) {
            if (lanSessionExpiring) return;
            lanSessionExpiring = true;
        }
        final Context context = appContext;
        try {
            controlExecutor.execute(() -> {
                try {
                    if (context == null) return;
                    // applyEndpointSettings rebinds without tearing down the client executor, and
                    // start() runs expireLanSessionIfStale, which is what actually rotates the token.
                    applyEndpointSettings(context);
                } catch (Exception e) {
                    Logger.logErrorExtended(LOG_TAG, "Failed to expire LAN session: " + e.getMessage());
                }
            });
        } catch (RejectedExecutionException stopped) {
            lanSessionExpiring = false;
        }
    }

    /**
     * LAN bind mode always enforces the bearer token; the auth toggle only opens up loopback.
     */
    static boolean effectiveAuthRequired(@NonNull TaiSettings settings) {
        if (TaiSettings.BIND_MODE_LAN.equals(settings.getApiBindMode())) return true;
        return settings.isApiAuthRequired();
    }

    /**
     * Writes the token/endpoint files and installs the shell helpers under the Termux home.
     *
     * None of it is required to serve requests: it is discoverability for a shell that already has
     * the socket. Letting an unwritable home abort {@link #start(Context)} would close a listener
     * that had already bound successfully, so every client sees "connection refused" for a reason
     * that has nothing to do with the socket. Log and keep serving instead.
     */
    private void installClientFiles() {
        try {
            writeClientConfig();
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "LauncherCtl API is listening but its client config could not be written: " + e.getMessage());
        }
        try {
            installTaiCliScripts();
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "LauncherCtl API is listening but its shell helpers could not be installed: " + e.getMessage());
        }
    }

    public synchronized void ensureStartedAsync(Context context) {
        if (running || starting) {
            return;
        }

        starting = true;
        Context appContext = context.getApplicationContext();
        try {
            controlExecutor.execute(() -> start(appContext));
        } catch (RejectedExecutionException stopped) {
            starting = false;
        }
    }

    /**
     * Re-attempt CLI script installation after bootstrap setup is complete.
     */
    public synchronized void ensureCliScriptsInstalled() {
        try {
            installTaiCliScripts();
        } catch (Throwable t) {
            Logger.logErrorExtended(LOG_TAG, "Failed to ensure launcher CLI scripts are installed: " + t.getMessage());
        }
    }

    public synchronized void stop() {
        stopListening();
        clientExecutor.shutdownNow();
        controlExecutor.shutdownNow();
        paneWaitExecutor.shutdownNow();
    }

    /** Closes the socket and ends the accept loop; the executors stay up for a restart. */
    private void stopListening() {
        running = false;
        starting = false;
        cleanupSocket();
        if (acceptLoop != null) {
            acceptLoop.cancel(true);
            acceptLoop = null;
        }
    }

    public synchronized JSONObject applyEndpointSettings(Context context) throws JSONException {
        Context nextContext = context.getApplicationContext();
        stopListening();
        start(nextContext);
        return buildEndpointSettings(nextContext, true);
    }

    public synchronized JSONObject rotateAuthTokenFromSettings(Context context) throws JSONException {
        return rotateAuthToken(context.getApplicationContext(), true);
    }

    public synchronized JSONObject randomizeApiPortFromSettings(Context context) throws JSONException {
        Context appContext = context.getApplicationContext();
        new TaiSettings(appContext).randomizeApiPort(random);
        return applyEndpointSettings(appContext);
    }

    public synchronized JSONObject endpointSettings(Context context) throws JSONException {
        Context resolvedContext = appContext != null ? appContext : context.getApplicationContext();
        if (token == null || token.isEmpty()) {
            token = new TaiSettings(resolvedContext).getOrCreateApiToken();
            if (running) {
                try {
                    writeClientConfig();
                } catch (IOException ignored) {
                }
            }
        }
        return buildEndpointSettings(resolvedContext, true);
    }

    private void startAcceptLoop(Context context) {
        // The loop owns the socket it was started for: the field is guarded by this object's lock,
        // which the loop does not hold, and a restart puts a new socket there that is not this loop's.
        final ServerSocket socket = serverSocket;
        acceptLoop = controlExecutor.submit(() -> {
            AcceptLoop.End end = AcceptLoop.run(socket, () -> running, client -> {
                rebindsWithoutAClient = 0;
                try {
                    clientExecutor.submit(() -> handleClient(client, context));
                } catch (RejectedExecutionException rejected) {
                    closeQuietly(client);
                }
            }, Thread::sleep, message -> Logger.logErrorExtended(LOG_TAG, message));
            if (end == AcceptLoop.End.GAVE_UP) listenAgainAfter(socket);
        });
    }

    /**
     * Binds a fresh listener in place of one {@link AcceptLoop} gave up on, unless the server has
     * stopped or already moved to another socket meanwhile. Runs as its own task: the loop that
     * gave up must have ended first, and {@link #stopListening()} cancels the loop's future.
     *
     * <p>After {@link #MAX_REBINDS_WITHOUT_A_CLIENT} listeners died in a row without serving anyone,
     * whatever kills them is still at work: the server stops instead of rebinding (and rewriting
     * the token file) forever, and {@link #ensureStartedAsync} starts it again when the launcher
     * next comes to the front.
     */
    private void listenAgainAfter(@NonNull ServerSocket deadSocket) {
        try {
            controlExecutor.execute(() -> {
                synchronized (this) {
                    if (!running || serverSocket != deadSocket || appContext == null) return;
                    stopListening();
                    if (++rebindsWithoutAClient > MAX_REBINDS_WITHOUT_A_CLIENT) {
                        rebindsWithoutAClient = 0;
                        Logger.logErrorExtended(LOG_TAG, "LauncherCtl API listeners keep failing; "
                            + "stopped until the launcher is opened again");
                        return;
                    }
                    Logger.logInfo(LOG_TAG, "Listening again on a new socket");
                    start(appContext);
                }
            });
        } catch (RejectedExecutionException stopped) {
            // stop() shut the executors down: nothing is to listen any more.
        }
    }

    private void handleClient(Socket socket, Context context) {
        String route = null;
        // A pane wait answers from its own thread, which then owns (and closes) the socket.
        boolean handedOff = false;
        try {
            BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
            OutputStream output = socket.getOutputStream();
            socket.setSoTimeout(CLIENT_SOCKET_TIMEOUT_MS);

            HttpRequest request;
            try {
                request = parseRequest(input);
            } catch (HttpParseException e) {
                writeJsonResponse(output, e.statusCode, jsonError(e.errorCode, e.getMessage()).toString());
                return;
            }
            route = request.method + " " + request.path;

            if (isLanSessionOver(lanSessionDeadlineElapsedMs, SystemClock.elapsedRealtime())) {
                beginLanSessionExpiry();
                writeResponse(output, forbiddenResponse("lan_session_expired",
                    "The LAN exposure window has ended; re-enable LAN mode and collect the new token"));
                return;
            }

            // A request that names a host we did not bind is a DNS rebinding attempt: the browser
            // resolved an attacker-controlled name to a loopback/LAN address and is now speaking to
            // us with the attacker's origin. Reject before any routing or auth work happens.
            if (!isAllowedHost(request.headers.get("host"), bindMode)) {
                writeResponse(output, forbiddenResponse("forbidden_host",
                    "Request Host is not a bound address for this server"));
                return;
            }

            // Only pages served from loopback may act as browser clients. Anything else is a remote
            // site reaching into the device, so it gets neither a CORS grant nor a route -- the
            // token cannot protect endpoints the browser attaches ambient authority to.
            String origin = request.headers.get("origin");
            if (!isAllowedOrigin(origin)) {
                writeResponse(output, forbiddenResponse("forbidden_origin",
                    "Cross-origin browser requests are not accepted"));
                return;
            }

            // CORS preflight and the health probe stay reachable without a token so local browser
            // clients and stock Ollama tooling can discover the server.
            if ("OPTIONS".equals(request.method)) {
                writeResponse(output, corsPreflightResponse(), origin);
                return;
            }
            if (isHealthPath(request)) {
                writeResponse(output, healthResponse("HEAD".equals(request.method)), origin);
                return;
            }

            if (authRequired && !isAuthorized(request.headers)) {
                writeResponse(output, request.path.startsWith("/api/")
                    ? ollamaUnauthorizedResponse() : unauthorizedResponse(), origin);
                return;
            }

            if (!allowRequest(request)) {
                SimpleRateLimiter limiter = rateLimiterFor(request);
                long retryAfter = limiter != null ? limiter.retryAfterSeconds() : 1;
                JSONObject rateLimitError = jsonError("rate_limited", "Too many requests; retry later");
                rateLimitError.put("_statusCode", 429);
                HttpResponse rateLimitResponse = request.path.startsWith("/api/")
                    ? ollamaJsonResponse(rateLimitError) : jsonResponse(rateLimitError);
                writeResponse(output, withRateLimitHeaders(rateLimitResponse, limiter, retryAfter), origin);
                return;
            }

            if (isPaneWaitRoute(request.method, request.path)) {
                handedOff = startPaneWait(context, socket, output, request, origin);
                return;
            }

            HttpResponse response = routeRequest(context, request);
            writeResponse(output, response, origin);

        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Request handling failed: " + e.getMessage());
            // Only the AI routes feed the AI event log; the line carries the path, never the body.
            if (route != null && (route.contains(" /v1/ai/") || route.contains(" /v1/chat/")
                    || route.contains(" /v1/audio/"))) {
                TaiEventLog.log(context, TaiEventLog.API_ERROR,
                    route + ": " + e.getClass().getSimpleName() + " " + e.getMessage());
            }
        } finally {
            if (!handedOff) closeQuietly(socket);
        }
    }

    /**
     * Hands {@code POST /v1/panes/{id}/wait} to {@link #paneWaitExecutor}, whose thread answers it
     * and closes the socket; true when it took the request. When every wait thread is busy the
     * caller is told so with 429 right here, and false leaves the socket to this thread.
     */
    private boolean startPaneWait(Context context, Socket socket, OutputStream output,
                                  HttpRequest request, String origin) throws IOException, JSONException {
        try {
            paneWaitExecutor.execute(() -> {
                try {
                    writeResponse(output, jsonResponse(runPaneWait(context, request)), origin);
                } catch (Exception e) {
                    Logger.logErrorExtended(LOG_TAG, "Pane wait failed: " + e.getMessage());
                } finally {
                    closeQuietly(socket);
                }
            });
            return true;
        } catch (RejectedExecutionException busy) {
            JSONObject error = jsonError("too_many_waits", PaneWait.MAX_CONCURRENT
                + " waits are already running; retry when one of them has answered");
            error.put("_statusCode", 429);
            writeResponse(output, jsonResponse(error), origin);
            return false;
        }
    }

    private static boolean isHealthPath(HttpRequest request) {
        return ("GET".equals(request.method) || "HEAD".equals(request.method)) && "/".equals(request.path);
    }

    private static HttpResponse healthResponse(boolean headOnly) {
        byte[] body = headOnly ? new byte[0] : HEALTH_BODY.getBytes(StandardCharsets.UTF_8);
        return new HttpResponse(200, "text/plain; charset=utf-8", body, null);
    }

    /**
     * Browser clients are accepted only when the page itself was served from loopback.
     *
     * <p>A {@code null} origin means the caller is not a browser (curl, an OpenAI SDK, the shell
     * helpers) and is left alone: the bearer token is the control there. A browser, by contrast,
     * attaches ambient authority to the request, so a remote page must never get a route even if
     * the token happens to be disabled or leaked. The literal {@code "null"} origin (sandboxed
     * iframe, {@code file://} document) is rejected because it cannot be attributed to loopback.
     */
    static boolean isAllowedOrigin(String origin) {
        if (origin == null) return true;
        String value = origin.trim();
        if (value.isEmpty()) return true;
        if ("null".equalsIgnoreCase(value)) return false;
        int schemeEnd = value.indexOf("://");
        if (schemeEnd < 0) return false;
        String scheme = value.substring(0, schemeEnd).toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) return false;
        return isLoopbackHost(hostWithoutPort(value.substring(schemeEnd + 3)));
    }

    /**
     * The Host header must name an address this server actually bound.
     *
     * <p>Rebinding attacks work by pointing an attacker-owned hostname at 127.0.0.1 (or the LAN
     * address) after the page has loaded, so the browser considers the attacker's site same-origin
     * with us. Requiring a literal address -- or plain {@code localhost} -- removes the hostname
     * indirection that attack depends on. Requests without a Host header are HTTP/1.0 clients that
     * cannot be browsers, so they pass.
     */
    static boolean isAllowedHost(String host, String bindMode) {
        if (host == null) return true;
        String value = hostWithoutPort(host.trim());
        if (value.isEmpty()) return true;
        if (isLoopbackHost(value)) return true;
        // A LAN listener answers on its own numeric address too; names are still refused.
        return TaiSettings.BIND_MODE_LAN.equals(bindMode) && isIpLiteral(value);
    }

    static String hostWithoutPort(@NonNull String hostHeader) {
        String value = hostHeader.trim();
        int slash = value.indexOf('/');
        if (slash >= 0) value = value.substring(0, slash);
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            return close < 0 ? value : value.substring(1, close);
        }
        int colon = value.lastIndexOf(':');
        // A bare IPv6 address has several colons and no port suffix.
        if (colon > 0 && value.indexOf(':') == colon) return value.substring(0, colon);
        return value;
    }

    private static boolean isLoopbackHost(String host) {
        if (host == null) return false;
        String value = host.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) return false;
        if ("localhost".equals(value) || "::1".equals(value) || "0:0:0:0:0:0:0:1".equals(value)) return true;
        return value.startsWith("127.") && isIpv4Literal(value);
    }

    private static boolean isIpLiteral(String host) {
        return isIpv4Literal(host) || host.indexOf(':') >= 0;
    }

    private static boolean isIpv4Literal(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) return false;
            for (int i = 0; i < part.length(); i++) {
                if (!Character.isDigit(part.charAt(i))) return false;
            }
            if (Integer.parseInt(part) > 255) return false;
        }
        return true;
    }

    static HttpResponse forbiddenResponse(String code, String message) {
        JSONObject error = new JSONObject();
        try {
            error.put("ok", false);
            error.put("error", code);
            error.put("message", message);
            withOpenAiErrorEnvelope(error, 403);
        } catch (JSONException ignored) {
        }
        return new HttpResponse(403, "application/json; charset=utf-8",
            error.toString().getBytes(StandardCharsets.UTF_8), null);
    }

    private static HttpResponse corsPreflightResponse() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Methods", "GET, POST, DELETE, HEAD, OPTIONS");
        headers.put("Access-Control-Allow-Headers", "Authorization, Content-Type, X-Api-Key, X-Tai-Output, OpenAI-Beta");
        headers.put("Access-Control-Max-Age", "86400");
        return new HttpResponse(200, "text/plain; charset=utf-8", new byte[0], headers);
    }

    private HttpResponse routeRequest(Context context, HttpRequest request) {
        try {
            if ("GET".equals(request.method) && "/api/version".equals(request.path)) {
                return ollamaJsonResponse(new JSONObject().put("version", TaiApiCompatibility.OLLAMA_VERSION));
            } else if ("GET".equals(request.method) && "/api/tags".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                return ollamaJsonResponse(TaiApiCompatibility.ollamaTags(manager.openAiModels()));
            } else if ("POST".equals(request.method) && "/api/show".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                return ollamaJsonResponse(TaiApiCompatibility.ollamaShow(manager.openAiModels(), request.body));
            } else if ("GET".equals(request.method) && "/api/ps".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                return ollamaJsonResponse(TaiApiCompatibility.ollamaPs(manager.openAiModels(), manager.getRuntimeState()));
            } else if ("POST".equals(request.method) && "/api/chat".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                JSONObject chatRequest = TaiApiCompatibility.ollamaChatRequest(request.body);
                if (chatRequest.optBoolean("stream", true)) {
                    return ndjsonResponse(output -> writeOllamaChatStream(context, chatRequest.toString(), output, false));
                }
                return ollamaJsonResponse(TaiApiCompatibility.ollamaChatFromOpenAi(chatReply(context, chatRequest.toString())));
            } else if ("POST".equals(request.method) && "/api/generate".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                JSONObject chatRequest = TaiApiCompatibility.ollamaGenerateRequest(request.body);
                if (chatRequest.optBoolean("stream", true)) {
                    return ndjsonResponse(output -> writeOllamaChatStream(context, chatRequest.toString(), output, true));
                }
                return ollamaJsonResponse(TaiApiCompatibility.ollamaGenerateFromOpenAi(chatReply(context, chatRequest.toString())));
            } else if ("POST".equals(request.method) && "/api/embed".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                JSONObject embedRequest = TaiApiCompatibility.ollamaEmbedRequest(request.body);
                return ollamaJsonResponse(TaiApiCompatibility.ollamaEmbedFromOpenAi(
                    manager.embeddings(embedRequest.toString()), embedRequest.optString("model", "")));
            } else if ("POST".equals(request.method) && "/api/embeddings".equals(request.path)) {
                return ollamaJsonResponse(legacyOllamaEmbeddings(context, request.body));
            } else if ("POST".equals(request.method) && ("/api/pull".equals(request.path)
                    || "/api/create".equals(request.path) || "/api/push".equals(request.path)
                    || "/api/copy".equals(request.path) || "/api/delete".equals(request.path))) {
                return ollamaJsonResponse(TaiApiCompatibility.ollamaError(501, "unsupported_registry_operation",
                    "Ollama registry operations do not map to LiteRT-LM/MNN packages; use the model import flow in settings."));
            } else if ("POST".equals(request.method) && "/v1/apps/launch".equals(request.path)) {
                return jsonResponse(runAppLaunch(context, request.body));
            } else if ("POST".equals(request.method) && "/v1/agents/hooks".equals(request.path)) {
                return jsonResponse(installAgentHooks());
            } else if (request.path.startsWith("/v1/panes")) {
                JSONObject refusal = panesApiRefusal(context);
                if (refusal != null) return jsonResponse(refusal);
                return openedResponse(request, runPaneRequest(request));
            } else if (("POST".equals(request.method) && "/v1/windows".equals(request.path))
                    || request.path.startsWith("/v1/windows/")) {
                JSONObject refusal = panesApiRefusal(context);
                if (refusal != null) return jsonResponse(refusal);
                if ("/v1/windows".equals(request.path)) return openedResponse(request, runWindowOpenRequest(request));
                return jsonResponse(runWindowRequest(request));
            } else if (request.path.startsWith("/v1/keyboard/")) {
                return jsonResponse(runKeyboardRequest(request));
            } else if (LauncherCtlNotificationRoutes.handles(request.method, request.path)) {
                LauncherCtlNotificationRoutes.Result result = LauncherCtlNotificationRoutes.handle(
                    context, request.method, request.path, queryParameters(request.query), request.body);
                if (result.text != null) {
                    return new HttpResponse(200, "text/plain; charset=utf-8",
                        result.text.getBytes(StandardCharsets.UTF_8), null);
                }
                return jsonResponse(result.json);
            } else if (com.termux.app.sound.SoundRoutes.handles(request.method, request.path)) {
                return jsonResponse(com.termux.app.sound.SoundRoutes.handle(context, request.path,
                    queryParameters(request.query), request.body));
            } else if (signalToolFor(request.method, request.path) != null) {
                return jsonResponse(runSignalRequest(request));
            } else if (DeviceControlRoutes.handles(request.method, request.path)) {
                JSONObject result = DeviceControlRoutes.handle(context, request.method, request.path, request.body);
                // A text answer (config list's lines) goes out as text/plain, as print-id does.
                HttpResponse text = textAnswer(result);
                return text != null ? text : jsonResponse(result);
            } else if (ActionRoutes.handles(request.method, request.path)) {
                if ("POST".equals(request.method)) return jsonResponse(ActionRoutes.run(request.body));
                if ("json".equals(queryParameters(request.query).get("format"))) {
                    return jsonResponse(ActionRoutes.listJson(context));
                }
                return new HttpResponse(200, "text/plain; charset=utf-8",
                    ActionRoutes.listText(context).getBytes(StandardCharsets.UTF_8), null);
            } else if (LinuxAppsRoutes.handles(request.method, request.path)) {
                LinuxAppsRoutes.Result linux = LinuxAppsRoutes.handle(context, request.path,
                    queryParameters(request.query).get("format"), request.body);
                return new HttpResponse(linux.status, linux.contentType,
                    linux.body.getBytes(StandardCharsets.UTF_8), null);
            } else if (DnsRoutes.handles(request.method, request.path)) {
                LinuxAppsRoutes.Result dns = DnsRoutes.handle(context, request.path);
                return new HttpResponse(dns.status, dns.contentType,
                    dns.body.getBytes(StandardCharsets.UTF_8), null);
            } else if ("GET".equals(request.method) && "/v1/x11/gpu".equals(request.path)
                    && ("lent-ready".equals(queryParameters(request.query).get("format"))
                        || "lent-check".equals(queryParameters(request.query).get("format")))) {
                // The graphics benchmark's check that lent frames look right (LinuxLentCheck). Waits
                // for the window host on this worker, never on the UI thread.
                Map<String, String> lentQuery = queryParameters(request.query);
                String lent;
                if ("lent-ready".equals(lentQuery.get("format"))) {
                    lent = com.termux.app.wayland.LinuxLentCheck.ready(context);
                } else {
                    String app = lentQuery.get("app");
                    lent = com.termux.app.wayland.LinuxLentCheck.validAppId(app)
                        ? com.termux.app.wayland.LinuxLentCheck.query(context, app) : "unavailable";
                }
                return new HttpResponse(200, "text/plain; charset=utf-8",
                    (lent + "\n").getBytes(StandardCharsets.UTF_8), null);
            } else if ("GET".equals(request.method) && "/v1/x11/gpu".equals(request.path)) {
                // Off the request thread's main-thread worries already: this is the server's own
                // worker, and the probe builds a throwaway GL context the first time.
                com.termux.app.x11.X11GpuProbe.Result gpu = com.termux.app.x11.X11GpuProbe.probe(context);
                Map<String, String> gpuQuery = queryParameters(request.query);
                String format = gpuQuery.get("format");
                if ("wayland-env".equals(format)) {
                    // What an app picked to this profile gets under Windows: the benchmark's
                    // windowed pass evals it before each test client (X11LinuxAppRunner#waylandExports).
                    com.termux.app.x11.X11GpuProbe.Profile profile =
                        com.termux.app.x11.X11GpuProbe.Profile.of(gpuQuery.get("profile"));
                    com.termux.app.x11.X11GpuProbe.Recommendation row = profile == null ? null : gpu.find(profile);
                    if (row == null) {
                        return new HttpResponse(404, "text/plain; charset=utf-8",
                            "no such graphics profile on this phone\n".getBytes(StandardCharsets.UTF_8), null);
                    }
                    String x = gpuQuery.get("x");
                    String xDisplay = x != null && x.matches("[0-9]{1,4}") ? ":" + x : null;
                    String text = com.termux.app.x11.X11LinuxAppRunner.waylandExports(row,
                        TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/"
                            + com.termux.app.wayland.WaylandAppRunner.SOCKET_NAME,
                        xDisplay, com.termux.app.wayland.MesaWaylandOverlay.check());
                    return new HttpResponse(200, "text/plain; charset=utf-8",
                        text.getBytes(StandardCharsets.UTF_8), null);
                }
                if ("env".equals(format) || "table".equals(format)) {
                    // table: the profile list termux-x11-gpu-setup benchmarks (X11GpuProbe.Result#toTable).
                    String text = "table".equals(format)
                        ? gpu.toTable(com.termux.app.x11.X11GpuProfileStore.opensInWindows(context))
                        : gpu.toEnv();
                    return new HttpResponse(200, "text/plain; charset=utf-8",
                        text.getBytes(StandardCharsets.UTF_8), null);
                }
                JSONObject json = gpu.toJson();
                new com.termux.app.x11.X11GpuProfileStore(context).putChoice(json, gpu);
                return jsonResponse(json);
            } else if ("POST".equals(request.method) && "/v1/auth/rotate".equals(request.path)) {
                return jsonResponse(rotateAuthToken(context, false));
            } else if ("GET".equals(request.method) && "/v1/ai/status".equals(request.path)) {
                return maybeTextResponse(request, "status", TaiManager.getInstance(context).status());
            } else if ("GET".equals(request.method) && "/v1/ai/runtime".equals(request.path)) {
                return maybeTextResponse(request, "runtime", TaiManager.getInstance(context).runtimeStatus());
            } else if ("POST".equals(request.method) && "/v1/ai/tier".equals(request.path)) {
                // tai runtime --tier 1|2|3|auto: the developer override of the RAM tier.
                return jsonResponse(setTierOverride(context, request.body));
            } else if ("GET".equals(request.method) && "/v1/ai/models".equals(request.path)) {
                return maybeTextResponse(request, "models", TaiManager.getInstance(context).models());
            } else if ("POST".equals(request.method) && "/v1/ai/models/import".equals(request.path)) {
                return maybeTextResponse(request, "import", TaiManager.getInstance(context).modelManagement().importModel(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/download".equals(request.path)) {
                return maybeTextResponse(request, "download", TaiManager.getInstance(context).modelManagement().downloadModel(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/download-catalog".equals(request.path)) {
                JSONObject body = request.body == null || request.body.trim().isEmpty() ? new JSONObject() : new JSONObject(request.body);
                return maybeTextResponse(request, "download", TaiManager.getInstance(context).modelManagement().downloadCatalogModel(body.optString("modelId", body.optString("model", ""))));
            } else if ("GET".equals(request.method) && "/v1/ai/models/downloads".equals(request.path)) {
                return maybeTextResponse(request, "downloads", TaiManager.getInstance(context).modelManagement().downloads());
            } else if ("POST".equals(request.method) && "/v1/ai/models/downloads/cancel".equals(request.path)) {
                return maybeTextResponse(request, "download", TaiManager.getInstance(context).modelManagement().cancelDownload(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/downloads/pause".equals(request.path)) {
                return maybeTextResponse(request, "download", TaiManager.getInstance(context).modelManagement().pauseDownload(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/downloads/resume".equals(request.path)) {
                return maybeTextResponse(request, "download", TaiManager.getInstance(context).modelManagement().resumeDownload(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/downloads/prioritize".equals(request.path)) {
                return maybeTextResponse(request, "download", TaiManager.getInstance(context).modelManagement().prioritizeDownload(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/delete".equals(request.path)) {
                return maybeTextResponse(request, "delete", TaiManager.getInstance(context).modelManagement().deleteModel(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/load".equals(request.path)) {
                return maybeTextResponse(request, "load", TaiManager.getInstance(context).loadModel(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/runtime/load".equals(request.path)) {
                return maybeTextResponse(request, "load", TaiManager.getInstance(context).loadModel(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/runtime/preflight".equals(request.path)) {
                return maybeTextResponse(request, "preflight", TaiManager.getInstance(context).preflight(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/models/unload".equals(request.path)) {
                return maybeTextResponse(request, "unload", TaiManager.getInstance(context).unloadModel());
            } else if ("POST".equals(request.method) && "/v1/ai/runtime/unload".equals(request.path)) {
                return maybeTextResponse(request, "unload", TaiManager.getInstance(context).unloadModel());
            } else if ("POST".equals(request.method) && "/v1/ai/runtime/keep-warm".equals(request.path)) {
                return maybeTextResponse(request, "keep-warm", TaiManager.getInstance(context).keepWarmRuntime(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/runtime/benchmark".equals(request.path)) {
                // LiteRT-LM's own benchmark(): tai benchmark --native, kept for comparing numbers.
                return maybeTextResponse(request, "benchmark", TaiManager.getInstance(context).benchHost().benchmark(request.body));
            } else if ("POST".equals(request.method) && "/v1/ai/benchmarks/run".equals(request.path)) {
                // Bench v1. With stream:true the harness's events go out as they happen — SSE, or
                // one plain line per phase when the CLI asks for text; otherwise the run's summary.
                TaiManager manager = TaiManager.getInstance(context);
                if (manager.isStreamRequest(request.body)) {
                    if ("text".equalsIgnoreCase(request.headers.get("x-tai-output"))) {
                        return textStreamResponse(output -> writeBenchTextStream(context, request.body, output));
                    }
                    return sseResponse(output -> writeBenchStream(context, request.body, output));
                }
                return maybeTextResponse(request, "benchmark-run", manager.benchHost().benchRunCollect(request.body));
            } else if ("GET".equals(request.method) && "/v1/ai/benchmarks".equals(request.path)) {
                return maybeTextResponse(request, "benchmarks", TaiManager.getInstance(context).benchHost().benchmarks());
            } else if ("DELETE".equals(request.method) && "/v1/ai/benchmarks".equals(request.path)) {
                return maybeTextResponse(request, "benchmarks-clear", TaiManager.getInstance(context).benchHost().clearBenchmarks(request.body));
            } else if ("DELETE".equals(request.method) && "/v1/ai/runtime/history".equals(request.path)) {
                return maybeTextResponse(request, "history-clear", TaiManager.getInstance(context).clearRuntimeHistory());
            } else if ("GET".equals(request.method) && "/v1/ai/logs".equals(request.path)) {
                int lines = TaiEventLog.DEFAULT_TAIL_LINES;
                try {
                    String requested = queryParameters(request.query).get("lines");
                    if (requested != null) lines = Math.max(1, Math.min(5000, Integer.parseInt(requested.trim())));
                } catch (NumberFormatException ignored) {
                }
                return maybeTextResponse(request, "logs", TaiManager.getInstance(context).eventLogs(lines));
            } else if ("DELETE".equals(request.method) && "/v1/ai/logs".equals(request.path)) {
                return maybeTextResponse(request, "logs-clear", TaiManager.getInstance(context).clearEventLogs());
            } else if ("POST".equals(request.method) && "/v1/ai/runtime/cancel".equals(request.path)) {
                return maybeTextResponse(request, "cancel", TaiManager.getInstance(context).cancelRuntime());
            } else if ("POST".equals(request.method) && "/v1/ai/benchmarks/skip-wait".equals(request.path)) {
                // "Skip the wait" (spec Screen 5): ends the active bench's cool-down at once.
                return maybeTextResponse(request, "skip-wait", TaiManager.getInstance(context).benchHost().skipBenchCooldown());
            } else if ("GET".equals(request.method) && "/v1/models".equals(request.path)) {
                return jsonResponse(TaiManager.getInstance(context).openAiModels());
            } else if ("GET".equals(request.method) && isModelRetrievePath(request.path)) {
                return jsonResponse(retrieveModel(context, modelIdFromRetrievePath(request.path)));
            } else if ("POST".equals(request.method) && "/v1/chat/completions".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                if (manager.isStreamRequest(request.body)) {
                    return sseResponse(output -> writeChatCompletionStream(context, request.body, output));
                }
                return jsonResponse(chatReply(context, request.body));
            } else if ("POST".equals(request.method) && "/v1/responses".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                JSONObject chatRequest = TaiApiCompatibility.responsesRequestToChat(request.body);
                if (chatRequest.optBoolean("stream", false)) {
                    return sseResponse(output -> writeResponsesStream(context, chatRequest.toString(), output));
                }
                return jsonResponse(TaiApiCompatibility.responsesFromChat(chatReply(context, chatRequest.toString())));
            } else if ("POST".equals(request.method) && "/v1/completions".equals(request.path)) {
                TaiManager manager = TaiManager.getInstance(context);
                if (manager.isStreamRequest(request.body)) {
                    return sseResponse(output -> writeCompletionStream(context, request.body, output));
                }
                return jsonResponse(completionReply(context, request.body));
            } else if ("POST".equals(request.method) && "/v1/embeddings".equals(request.path)) {
                return jsonResponse(TaiManager.getInstance(context).embeddings(request.body));
            } else if ("POST".equals(request.method) && "/v1/tokenize".equals(request.path)) {
                return jsonResponse(TaiManager.getInstance(context).tokenize(request.body));
            } else if ("POST".equals(request.method) && "/v1/audio/transcriptions".equals(request.path)) {
                return audioTranscriptions(context, request);
            } else if ("POST".equals(request.method) && "/v1/audio/speech".equals(request.path)) {
                String body = request.body == null || request.body.trim().isEmpty() ? "{}" : request.body;
                return audioSpeech(context, body, TaiSpeech.apiSpeechCharacterLimit());
            } else if ("POST".equals(request.method) && "/v1/ai/speak".equals(request.path)) {
                return aiSpeak(context, request);
            } else if ("POST".equals(request.method) && "/v1/ai/speak/stop".equals(request.path)) {
                return maybeTextResponse(request, "speak-stop", TaiManager.getInstance(context).speech().stopSpeaking());
            } else if ("POST".equals(request.method) && "/v1/ai/images/generations".equals(request.path)) {
                return imageGenerations(context, request);
            } else if ("POST".equals(request.method) && "/v1/ai/images/cancel".equals(request.path)) {
                return maybeTextResponse(request, "image-cancel", TaiManager.getInstance(context).images().cancelImage());
            } else if ("POST".equals(request.method) && "/v1/ai/subject".equals(request.path)) {
                return subjectMake(context, request);
            } else if ("POST".equals(request.method) && "/v1/ai/subject/cancel".equals(request.path)) {
                return jsonResponse(new JSONObject().put("ok", true).put("cancelled", TaiSubject.cancel()));
            } else if ("GET".equals(request.method) && "/v1/ai/layered".equals(request.path)) {
                return maybeTextResponse(request, "layered-status", TaiLayeredPhoto.status(context));
            } else if ("POST".equals(request.method) && "/v1/ai/layered/download".equals(request.path)) {
                return layeredDownload(context, request);
            } else if ("POST".equals(request.method) && "/v1/ai/layered/cancel".equals(request.path)) {
                return jsonResponse(new JSONObject().put("ok", true).put("cancelled", TaiLayeredPhoto.cancel()));
            } else if ("POST".equals(request.method) && "/v1/ai/layered/delete".equals(request.path)) {
                return maybeTextResponse(request, "layered-delete", TaiLayeredPhoto.delete(context));
            } else if ("POST".equals(request.method) && "/v1/ai/layered/make".equals(request.path)) {
                return layeredMake(context, request);
            } else if ("POST".equals(request.method) && "/v1/ai/layered/make/cancel".equals(request.path)) {
                return jsonResponse(new JSONObject().put("ok", true).put("cancelled", LayeredMaker.get(context).cancel()));
            } else if ("GET".equals(request.method) && "/v1/ai/layered/photos".equals(request.path)) {
                return maybeTextResponse(request, "layered-list", layeredPhotos(context));
            } else if ("POST".equals(request.method) && "/v1/ai/layered/remove".equals(request.path)) {
                return maybeTextResponse(request, "layered-remove", layeredRemove(context, request));
            } else if ("POST".equals(request.method) && "/v1/ai/layered/apply".equals(request.path)) {
                return maybeTextResponse(request, "layered-apply", layeredApply(context, request));
            } else if ("POST".equals(request.method) && "/v1/ai/layered/tap".equals(request.path)) {
                return maybeTextResponse(request, "layered-tap", layeredTap(context, request));
            } else if ("POST".equals(request.method) && "/v1/ai/layered/clear".equals(request.path)) {
                return maybeTextResponse(request, "layered-clear", layeredClear(context));
            }

            JSONObject notFound = jsonError("not_found", "Unknown endpoint");
            notFound.put("_statusCode", 404);
            return request.path.startsWith("/api/") ? ollamaJsonResponse(notFound) : jsonResponse(notFound);
        } catch (Exception e) {
            JSONObject error = jsonError("internal_error", e.getMessage());
            try {
                error.put("_statusCode", 500);
                if (request.path.startsWith("/api/")) return ollamaJsonResponse(error);
            } catch (JSONException ignored) {
            }
            return jsonResponse(error);
        }
    }

    static boolean isModelRetrievePath(String path) {
        return path != null && path.startsWith("/v1/models/") && path.length() > "/v1/models/".length()
            && path.indexOf('/', "/v1/models/".length()) < 0;
    }

    static String modelIdFromRetrievePath(String path) {
        return path.substring("/v1/models/".length());
    }

    /**
     * OpenAI GET /v1/models/{id}: filter the list response down to the one model object.
     */
    private JSONObject retrieveModel(Context context, String modelId) throws JSONException {
        JSONObject models = TaiManager.getInstance(context).openAiModels();
        JSONArray data = models.optJSONArray("data");
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject model = data.optJSONObject(i);
                if (model != null && modelId.equals(model.optString("id", ""))) {
                    return model;
                }
            }
        }
        JSONObject error = jsonError("model_not_found", "Model '" + modelId + "' does not exist");
        error.put("_statusCode", 404);
        return error;
    }

    /**
     * OpenAI POST /v1/audio/speech: {@code {model, input, voice, speed, response_format}} in, audio
     * out. {@code wav} (the default here; OpenAI's mp3/opus/aac/flac are refused rather than
     * answered with something else) is sent once synthesis is done, since a RIFF header carries the
     * length; {@code pcm} (24 kHz, 16-bit signed little-endian mono, OpenAI's shape) is
     * streamed sentence by sentence, so a client can start playing after the first sentence. The
     * request is checked before anything is committed to, and the model loaded first for pcm, so a
     * refusal or a model that cannot load still answers with its own status.
     */
    private HttpResponse audioSpeech(Context context, String body, int maxChars) throws JSONException {
        TaiManager manager = TaiManager.getInstance(context);
        JSONObject refusal = manager.speech().checkSpeechRequest(body, maxChars);
        if (refusal != null) return jsonResponse(refusal);
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-cache");
        headers.put("X-Tai-Sample-Rate", "24000");
        if ("pcm".equals(TaiSpeech.speechResponseFormat(body))) {
            JSONObject warm = manager.speech().ttsWarm(body);
            if (isSpeechFailure(warm)) return jsonResponse(speechFailure(warm));
            headers.put("X-Accel-Buffering", "no");
            return new HttpResponse(200, "audio/pcm", output -> {
                try {
                    manager.speech().synthesizeSpeech(body, maxChars, (pcm, sampleRate) -> {
                        output.write(pcm);
                        output.flush();
                    });
                } catch (JSONException e) {
                    throw new IOException(e.getMessage(), e);
                }
            }, headers);
        }
        // WAV needs its length up front, so the sentences are collected first — into a file under
        // cacheDir/tai-ipc rather than memory, since this is the launcher process and a long text
        // is minutes of audio — and the file then streams out behind its header.
        File dir = new File(context.getCacheDir(), TaiManager.STT_IPC_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return jsonResponse(statusError(500, "tts_output_failed", "Could not create " + dir));
        }
        File collected = new File(dir, "tts-out-" + UUID.randomUUID() + ".pcm");
        final int[] rate = {24000};
        JSONObject result;
        try (FileOutputStream sink = new FileOutputStream(collected)) {
            result = manager.speech().synthesizeSpeech(body, maxChars, (bytes, sampleRate) -> {
                rate[0] = sampleRate;
                sink.write(bytes);
            });
        } catch (IOException e) {
            deleteQuietly(collected);
            return jsonResponse(statusError(500, "tts_output_failed", "Speech could not be collected: " + e.getMessage()));
        } catch (JSONException | RuntimeException e) {
            deleteQuietly(collected);
            throw e;
        }
        if (isSpeechFailure(result)) {
            deleteQuietly(collected);
            return jsonResponse(speechFailure(result));
        }
        long dataBytes = collected.length();
        headers.put("Content-Length", Long.toString(TaiSpeech.wavHeader(0, rate[0]).length + dataBytes));
        return new HttpResponse(200, "audio/wav", output -> {
            try (InputStream in = new java.io.FileInputStream(collected)) {
                output.write(TaiSpeech.wavHeader((int) Math.min(Integer.MAX_VALUE, dataBytes), rate[0]));
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) output.write(buffer, 0, read);
            } finally {
                deleteQuietly(collected);
            }
        }, headers);
    }

    /**
     * POST /v1/ai/images/generations (OpenAI-shaped): {@code {model | model_path, prompt, size, n, steps,
     * seed, cfg_scale, image, backend, memory_mode, output, stream}} in, {@code {created, data:[{b64_json |
     * path}], tai:{...timings}}} out. The request is checked before anything is committed to, so a
     * refusal answers with its own status even when {@code stream} is set. With {@code stream} the
     * progress goes out as SSE events (or as plain {@code progress N} lines for the CLI's text mode),
     * then the final object. A generation takes seconds to minutes and the engine cannot be stopped
     * part-way; a client that goes away has its result discarded.
     */
    private HttpResponse imageGenerations(Context context, HttpRequest request) throws JSONException {
        String body = request.body == null || request.body.trim().isEmpty() ? "{}" : request.body;
        TaiManager manager = TaiManager.getInstance(context);
        JSONObject refusal = manager.images().checkImageRequest(body);
        if (refusal != null) return jsonResponse(refusal);
        boolean stream = new JSONObject(body).optBoolean("stream", false);
        if (stream && "text".equalsIgnoreCase(request.headers.get("x-tai-output"))) {
            return textStreamResponse(output -> writeImageTextStream(manager, body, output));
        }
        if (stream) return sseResponse(output -> writeImageSseStream(manager, body, output));
        try {
            return jsonResponse(manager.images().generateImage(body, percent -> { }));
        } catch (IOException e) {
            return jsonResponse(jsonError("internal_error", e.getMessage() == null ? "" : e.getMessage()));
        }
    }

    private void writeImageSseStream(TaiManager manager, String body, OutputStream output) throws IOException {
        try {
            JSONObject result = manager.images().generateImage(body, percent -> {
                try {
                    writeSseEvent(output, new JSONObject().put("type", "image_generation.progress")
                        .put("progress", percent).toString());
                } catch (JSONException e) {
                    throw new IOException(e.getMessage(), e);
                }
            });
            if (result.has("error")) {
                writeSseEvent(output, result.toString());
            } else {
                result.put("type", "image_generation.completed");
                writeSseEvent(output, result.toString());
            }
        } catch (JSONException e) {
            writeSseJsonError(output, "internal_error", e.getMessage());
        }
        writeSseEvent(output, "[DONE]");
    }

    /** The lines {@code tai image} reads: {@code progress N}, then {@code done PATH} and {@code info JSON}, or {@code error TEXT}. */
    private void writeImageTextStream(TaiManager manager, String body, OutputStream output) throws IOException {
        try {
            JSONObject result = manager.images().generateImage(body, percent -> writeTextLine(output, TaiCliFormatter.imageProgressLine(percent)));
            writeTextLine(output, result.has("error") ? TaiCliFormatter.imageErrorLine(result)
                : TaiCliFormatter.imageDoneLines(result));
        } catch (JSONException e) {
            writeTextLine(output, TaiCliFormatter.imageErrorLine(jsonError("internal_error", e.getMessage() == null ? "" : e.getMessage())));
        }
    }

    private void writeTextLine(OutputStream output, String text) throws IOException {
        output.write(text.getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    /**
     * {@code tai speak}: POST /v1/ai/speak plays the text on the phone and answers when it has been
     * heard. The body is JSON ({@code input}, {@code voice}, {@code speed}, {@code model}) or plain
     * text with those as query parameters, which is what the script sends so it never has to
     * escape the text into JSON. With {@code response_format} ({@code ?format=wav}) it returns the
     * audio instead of playing it, the same as /v1/audio/speech with {@code tai speak}'s longer
     * text limit: that is {@code tai speak --out}.
     */
    private HttpResponse aiSpeak(Context context, HttpRequest request) throws JSONException {
        JSONObject body = speakBody(request);
        if (body.has("response_format")) {
            return audioSpeech(context, body.toString(), TaiSpeech.speakCharacterLimit());
        }
        JSONObject result = TaiManager.getInstance(context).speech().speak(body.toString());
        if (isSpeechFailure(result) && "text".equalsIgnoreCase(request.headers.get("x-tai-output"))) {
            JSONObject nested = result.optJSONObject("error");
            if (nested != null) {
                JSONObject flat = new JSONObject();
                flat.put("ok", false);
                flat.put("error", nested.optString("code", "tai_error"));
                flat.put("message", nested.optString("message", ""));
                flat.put("_statusCode", result.optInt("_statusCode", 500));
                return maybeTextResponse(request, "speak", flat);
            }
        }
        return maybeTextResponse(request, "speak", isSpeechFailure(result) ? speechFailure(result) : result);
    }

    /** The speak request from a JSON body, or from a text body plus {@code voice/speed/model/format} query parameters. */
    private JSONObject speakBody(HttpRequest request) throws JSONException {
        String contentType = request.headers.get("content-type");
        String raw = request.body == null ? "" : request.body;
        boolean json = contentType == null ? raw.trim().startsWith("{") : contentType.toLowerCase(Locale.ROOT).contains("json");
        JSONObject body = json && !raw.trim().isEmpty() ? new JSONObject(raw) : new JSONObject();
        if (!json) body.put("input", raw);
        Map<String, String> query = queryParameters(request.query);
        for (String key : new String[] {"voice", "model"}) {
            String value = query.get(key);
            if (value != null && !value.trim().isEmpty()) body.put(key, value.trim());
        }
        String speed = query.get("speed");
        if (speed != null && !speed.trim().isEmpty()) {
            try {
                body.put("speed", Double.parseDouble(speed.trim()));
            } catch (NumberFormatException e) {
                body.put("speed", speed.trim());
            }
        }
        String format = query.get("format");
        if (format == null) format = query.get("response_format");
        if (format != null && !format.trim().isEmpty()) body.put("response_format", format.trim());
        return body;
    }

    /** A speech answer that is a refusal or a failure rather than a summary. */
    private static boolean isSpeechFailure(JSONObject result) {
        return result.has("error") && !result.optBoolean("ok", false);
    }

    /** A failure with a status: the runtime client's own errors carry none, and must not go out as 200. */
    private static JSONObject speechFailure(JSONObject result) throws JSONException {
        if (!result.has("_statusCode")) result.put("_statusCode", 500);
        return result;
    }

    /**
     * OpenAI POST /v1/audio/transcriptions. Multipart ({@code file}, {@code model}, {@code language},
     * {@code prompt}, {@code response_format}) is the OpenAI shape and what
     * {@code tai transcribe} sends; the upload is written under {@code cacheDir/tai-ipc} and handed
     * to the runtime process as a path, since audio never crosses the Messenger inline. A JSON body
     * with a {@code file} path is accepted too, for scripts on the phone. {@code response_format}
     * {@code text} answers the transcript as text/plain; {@code json} (the default) {@code {"text": …}}.
     */
    private HttpResponse audioTranscriptions(Context context, HttpRequest request) throws JSONException {
        JSONObject taiRequest;
        File upload = null;
        String contentType = request.headers.get("content-type");
        if (MultipartFormData.isMultipart(contentType)) {
            Map<String, MultipartFormData.Part> parts;
            try {
                parts = MultipartFormData.parse(request.bodyBytes, contentType);
            } catch (IllegalArgumentException e) {
                return jsonResponse(statusError(400, "bad_request", "Malformed multipart body: " + e.getMessage()));
            }
            MultipartFormData.Part file = parts.get("file");
            if (file == null || file.data.length == 0) {
                return jsonResponse(statusError(400, "stt_audio_missing", "Multipart field 'file' with the audio is required."));
            }
            taiRequest = new JSONObject();
            for (String field : new String[] {"model", "language", "prompt", "response_format"}) {
                MultipartFormData.Part part = parts.get(field);
                if (part != null && part.filename == null) taiRequest.put(field, part.text());
            }
            try {
                upload = writeSttUpload(context, file);
            } catch (IOException e) {
                return jsonResponse(statusError(500, "stt_upload_failed", "Could not store the upload: " + e.getMessage()));
            }
            taiRequest.put("file", upload.getAbsolutePath());
        } else {
            taiRequest = request.body == null || request.body.trim().isEmpty() ? new JSONObject() : new JSONObject(request.body);
        }
        String format = taiRequest.optString("response_format", "json").trim().toLowerCase(Locale.ROOT);
        if (!format.isEmpty() && !"json".equals(format) && !"text".equals(format) && !"verbose_json".equals(format)) {
            deleteQuietly(upload);
            return jsonResponse(statusError(400, "unsupported_response_format",
                "response_format must be json, verbose_json or text."));
        }
        JSONObject result;
        try {
            result = TaiManager.getInstance(context).speech().transcribe(taiRequest.toString());
        } finally {
            // The runtime process deletes the upload once it has read it; this covers every early exit.
            deleteQuietly(upload);
        }
        boolean failed = result.optInt("_statusCode", 200) >= 400 || result.has("error");
        if (failed) {
            JSONObject nested = result.optJSONObject("error");
            if (nested != null && "text".equalsIgnoreCase(request.headers.get("x-tai-output"))) {
                // The CLI formatter reads flat {error, message}; the runtime answers OpenAI's nested shape.
                JSONObject flat = new JSONObject();
                flat.put("ok", false);
                flat.put("error", nested.optString("code", "tai_error"));
                flat.put("message", nested.optString("message", ""));
                flat.put("_statusCode", result.optInt("_statusCode", 500));
                return maybeTextResponse(request, "transcribe", flat);
            }
            return maybeTextResponse(request, "transcribe", result);
        }
        String text = result.optString("text", "");
        if ("text".equals(format) || "text".equalsIgnoreCase(request.headers.get("x-tai-output"))) {
            return new HttpResponse(200, "text/plain; charset=utf-8", (text + "\n").getBytes(StandardCharsets.UTF_8), null);
        }
        JSONObject response = new JSONObject();
        response.put("text", text);
        if ("verbose_json".equals(format)) {
            response.put("task", "transcribe");
            response.put("language", result.optString("language", ""));
            response.put("duration", result.optDouble("duration", 0.0));
            response.put("segments", result.optJSONArray("segments") == null ? new JSONArray() : result.optJSONArray("segments"));
        }
        JSONObject tai = new JSONObject();
        for (String key : new String[] {"model", "language", com.termux.ai.WhisperLanguageDetection.RESPONSE_SOURCE,
                com.termux.ai.WhisperLanguageDetection.RESPONSE_DETECTED, com.termux.ai.WhisperLanguageDetection.RESPONSE_PROBABILITY,
                "duration", "windowSeconds", "biased", "timings", "_runtime"}) {
            if (result.has(key)) tai.put(key, result.get(key));
        }
        response.put("tai", tai);
        return jsonResponse(response);
    }

    /** Writes an uploaded audio part to {@code cacheDir/tai-ipc/stt-<id>.<ext>} for the runtime process to read. */
    private File writeSttUpload(Context context, MultipartFormData.Part file) throws IOException {
        File dir = new File(context.getCacheDir(), TaiManager.STT_IPC_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        String extension = "wav";
        if (file.filename != null) {
            int dot = file.filename.lastIndexOf('.');
            String candidate = dot >= 0 ? file.filename.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
            if (candidate.matches("[a-z0-9]{1,5}")) extension = candidate;
        }
        File out = new File(dir, "stt-" + UUID.randomUUID() + "." + extension);
        try (FileOutputStream stream = new FileOutputStream(out)) {
            stream.write(file.data);
        }
        return out;
    }

    private static void deleteQuietly(@Nullable File file) {
        if (file == null) return;
        try {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        } catch (Exception ignored) {
        }
    }

    private JSONObject statusError(int statusCode, String code, String message) throws JSONException {
        JSONObject error = jsonError(code, message);
        error.put("_statusCode", statusCode);
        return error;
    }

    /**
     * Legacy Ollama POST /api/embeddings: {model, prompt} in, {embedding: [...]} out.
     */
    private JSONObject legacyOllamaEmbeddings(Context context, String body) throws JSONException {
        JSONObject request = body == null || body.trim().isEmpty() ? new JSONObject() : new JSONObject(body);
        JSONObject openAiRequest = new JSONObject();
        openAiRequest.put("model", request.optString("model", ""));
        openAiRequest.put("input", request.opt("prompt") == null ? "" : request.opt("prompt"));
        JSONObject openAiResponse = TaiManager.getInstance(context).embeddings(openAiRequest.toString());
        if (openAiResponse.has("error")) {
            return openAiResponse;
        }
        JSONArray data = openAiResponse.optJSONArray("data");
        JSONObject first = data != null && data.length() > 0 ? data.optJSONObject(0) : null;
        JSONObject response = new JSONObject();
        response.put("embedding", first != null && first.has("embedding") ? first.opt("embedding") : new JSONArray());
        return response;
    }

    /**
     * The one non-inference route kept from the pre-strip device bridge: `launcherctl launch`
     * has years of tmux configs and shell binds behind it, so app launching stays addressable
     * from the shell while everything else that was agent/MCP-shaped remains gone.
     */
    /**
     * The pane routes, for agents and scripts that want a pane of their own to show their work in:
     * {@code GET /v1/panes}, {@code POST /v1/panes}, {@code GET /v1/panes/{id}},
     * {@code POST /v1/panes/{id}/focus|close|write|resize} and {@code GET /v1/panes/{id}/text}.
     * Each is one terminal action run on the UI thread, and the dispatcher enforces that write,
     * text, resize and close only reach panes opened through this API — the token buys a pane,
     * never the user's shells. {@code POST /v1/panes/{id}/wait} is the exception that does not
     * come through here; see {@link #startPaneWait}.
     *
     * <p>{@code isAttached()} only fails once the Activity is gone (finishing or destroyed) — every
     * pane tool is in {@link com.termux.app.terminal.TerminalActionDispatcher}'s background-safe
     * allowlist, so a stopped-but-alive terminal (the user switched apps) still answers these
     * routes. {@code activity_not_running} therefore now means the launcher is not running at all,
     * not merely that it is not on screen.
     */
    private JSONObject runPaneRequest(HttpRequest request) throws JSONException {
        String toolName = paneToolFor(request.method, request.path);
        if (toolName == null) {
            JSONObject error = jsonError("not_found", "Unknown pane endpoint");
            error.put("_statusCode", 404);
            return error;
        }
        JSONObject arguments;
        if (request.body == null || request.body.trim().isEmpty()) {
            arguments = new JSONObject();
        } else {
            try {
                arguments = new JSONObject(request.body);
            } catch (JSONException e) {
                JSONObject error = jsonError("bad_request", "Request body must be a JSON object");
                error.put("_statusCode", 400);
                return error;
            }
        }
        String id = paneIdFrom(request.path);
        if (id != null) arguments.put("id", id);
        for (Map.Entry<String, String> parameter : queryParameters(request.query).entrySet()) {
            if (!arguments.has(parameter.getKey())) {
                arguments.put(parameter.getKey(), parameter.getValue());
            }
        }
        com.termux.app.terminal.TerminalActionDispatcher dispatcher =
            com.termux.app.terminal.TerminalActionDispatcher.getInstance();
        if (!dispatcher.isAttached()) {
            JSONObject error = jsonError("activity_not_running",
                "The launcher is not running right now, so panes cannot be driven");
            error.put("_statusCode", 409);
            return error;
        }
        return dispatcher.execute(toolName, arguments);
    }

    /** The 403 every pane and window route answers while the setting is off; null while it is on. */
    @Nullable
    private JSONObject panesApiRefusal(Context context) throws JSONException {
        if (TermuxAppSharedPreferences.build(context).isAgentPanesEnabled()) return null;
        JSONObject error = jsonError("panes_api_disabled",
            "Programs may not control panes: Let programs and agents control panes is off in Settings");
        error.put("_statusCode", 403);
        return error;
    }

    /**
     * A pane or window route's answer. An open whose body asked {@code "print":"id"} and worked is
     * answered with the new pane's id alone, as one line of text, so {@code launcherctl … --print-id}
     * and a plain {@code curl} get it without parsing JSON; anything else, refusals included, is the
     * usual JSON.
     */
    private HttpResponse openedResponse(HttpRequest request, JSONObject result) {
        boolean open = "POST".equals(request.method)
            && ("/v1/panes".equals(request.path) || "/v1/windows".equals(request.path));
        if (open && result.optBoolean("ok", false) && "id".equals(printField(request.body))) {
            String id = openedPaneId(result);
            if (id != null) {
                return new HttpResponse(result.optInt("_statusCode", 200), "text/plain; charset=utf-8",
                    (id + "\n").getBytes(StandardCharsets.UTF_8), null);
            }
        }
        return jsonResponse(result);
    }

    /** The body's {@code print} field, or null when there is none or the body is not JSON. */
    @Nullable
    static String printField(@Nullable String body) {
        if (body == null || body.trim().isEmpty()) return null;
        try {
            Object print = new JSONObject(body).opt("print");
            return print instanceof String ? (String) print : null;
        } catch (JSONException e) {
            return null;
        }
    }

    /** The new pane's id in a pane or window open's answer: {@code pane.id}, or the window's {@code pane}. */
    @Nullable
    static String openedPaneId(@NonNull JSONObject result) {
        JSONObject pane = result.optJSONObject("pane");
        String id = pane != null ? pane.optString("id", "") : result.optString("pane", "");
        return id.isEmpty() ? null : id;
    }

    /**
     * {@code POST /v1/panes/{id}/wait} on a {@link #paneWaitExecutor} thread: the same gate and
     * the same {@code activity_not_running} answer as the other pane routes, then {@link PaneWait},
     * reading the pane through the dispatcher one poll at a time.
     */
    private JSONObject runPaneWait(Context context, HttpRequest request) throws JSONException {
        JSONObject refusal = panesApiRefusal(context);
        if (refusal != null) return refusal;
        JSONObject body;
        try {
            body = request.body == null || request.body.trim().isEmpty()
                ? new JSONObject() : new JSONObject(request.body);
        } catch (JSONException e) {
            JSONObject error = jsonError("bad_request", "Request body must be a JSON object");
            error.put("_statusCode", 400);
            return error;
        }
        JSONObject[] invalid = new JSONObject[1];
        PaneWait wait = PaneWait.parse(paneIdFrom(request.path), body, invalid);
        if (wait == null) return invalid[0];
        com.termux.app.terminal.TerminalActionDispatcher dispatcher =
            com.termux.app.terminal.TerminalActionDispatcher.getInstance();
        if (!dispatcher.isAttached()) {
            JSONObject error = jsonError("activity_not_running",
                "The launcher is not running right now, so panes cannot be driven");
            error.put("_statusCode", 409);
            return error;
        }
        return wait.run(arguments -> dispatcher.execute(
            com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_READ, arguments),
            PaneWait.SYSTEM_CLOCK);
    }

    /**
     * {@code POST /v1/windows}: a whole new window (not a split), for the same shell-driven
     * callers as the pane routes above — {@code launcherctl window open}, or an agent that wants a
     * full-size window of its own rather than a pane sharing the current one. Runs through
     * {@link com.termux.app.terminal.TerminalActionDispatcher#TOOL_WINDOW_OPEN}, which is in the
     * same background-safe allowlist as {@code pane.open}, and registers the opened pane with the
     * same ownership the pane routes use, so {@code /v1/panes/{id}/write|read|close} reach it too.
     */
    private JSONObject runWindowOpenRequest(HttpRequest request) throws JSONException {
        JSONObject arguments;
        if (request.body == null || request.body.trim().isEmpty()) {
            arguments = new JSONObject();
        } else {
            try {
                arguments = new JSONObject(request.body);
            } catch (JSONException e) {
                JSONObject error = jsonError("bad_request", "Request body must be a JSON object");
                error.put("_statusCode", 400);
                return error;
            }
        }
        com.termux.app.terminal.TerminalActionDispatcher dispatcher =
            com.termux.app.terminal.TerminalActionDispatcher.getInstance();
        if (!dispatcher.isAttached()) {
            JSONObject error = jsonError("activity_not_running",
                "The launcher is not running right now, so a window cannot be opened");
            error.put("_statusCode", 409);
            return error;
        }
        return dispatcher.execute(
            com.termux.app.terminal.TerminalActionDispatcher.TOOL_WINDOW_OPEN, arguments);
    }

    /**
     * {@code POST /v1/windows/{id}/focus|close}: bring up a window of the current session, or close
     * one this API opened, by the window id {@code GET /v1/panes} lists (or the id of a pane in
     * it). Background-safe like the pane routes; the dispatcher enforces that close only reaches
     * windows whose every pane was opened through this API.
     */
    private JSONObject runWindowRequest(HttpRequest request) throws JSONException {
        String toolName = windowToolFor(request.method, request.path);
        if (toolName == null) {
            JSONObject error = jsonError("not_found", "Unknown window endpoint");
            error.put("_statusCode", 404);
            return error;
        }
        JSONObject arguments = new JSONObject();
        arguments.put("id", paneIdFrom(request.path));
        com.termux.app.terminal.TerminalActionDispatcher dispatcher =
            com.termux.app.terminal.TerminalActionDispatcher.getInstance();
        if (!dispatcher.isAttached()) {
            JSONObject error = jsonError("activity_not_running",
                "The launcher is not running right now, so windows cannot be driven");
            error.put("_statusCode", 409);
            return error;
        }
        return dispatcher.execute(toolName, arguments);
    }

    /**
     * Set up the hooks and plugin that report a pane's agent status and conversation id: Claude
     * Code's settings, Codex's hooks file and an OpenCode plugin.
     * Only ever reached from {@code launcherctl agent install-hooks} — nothing installs hooks on its
     * own, since the files are the user's.
     */
    private JSONObject installAgentHooks() throws JSONException {
        JSONObject result = ClaudeHooksInstaller.installAll(
            new java.io.File(TermuxConstants.TERMUX_HOME_DIR_PATH),
            TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/launcherctl", null);
        // A file that could not be changed is reported with the others, so the rest still land.
        if (!result.optBoolean("ok")) result.put("_statusCode", 409);
        return result;
    }

    /**
     * The on-screen keyboard, for a script that knows when a text field took focus — an input
     * method on the Linux display, say; see {@code docs/en/X11_Display.md}. A {@code focus} source
     * is a signal the Display place's own policy reads and can ignore, a {@code manual} source is
     * the user asking. Both put a keyboard on a screen, so neither is background-safe: a stopped
     * launcher answers 409.
     */
    private JSONObject runKeyboardRequest(HttpRequest request) throws JSONException {
        String toolName = keyboardToolFor(request.method, request.path);
        if (toolName == null) {
            JSONObject error = jsonError("not_found", "Unknown keyboard endpoint");
            error.put("_statusCode", 404);
            return error;
        }
        JSONObject arguments;
        if (request.body == null || request.body.trim().isEmpty()) {
            arguments = new JSONObject();
        } else {
            try {
                arguments = new JSONObject(request.body);
            } catch (JSONException e) {
                JSONObject error = jsonError("bad_request", "Request body must be a JSON object");
                error.put("_statusCode", 400);
                return error;
            }
        }
        for (Map.Entry<String, String> parameter : queryParameters(request.query).entrySet()) {
            if (!arguments.has(parameter.getKey())) {
                arguments.put(parameter.getKey(), parameter.getValue());
            }
        }
        com.termux.app.terminal.TerminalActionDispatcher dispatcher =
            com.termux.app.terminal.TerminalActionDispatcher.getInstance();
        if (!dispatcher.isAttached()) {
            JSONObject error = jsonError("activity_not_running",
                "The launcher is not running right now, so there is no keyboard to move");
            error.put("_statusCode", 409);
            return error;
        }
        return dispatcher.execute(toolName, arguments);
    }

    /**
     * The signal routes: {@code POST /v1/notify}, {@code POST /v1/progress}, {@code POST} and
     * {@code GET /v1/clipboard}. Each is the local-API way in to the one {@code ShellSignals}
     * method the matching escape sequence (OSC 99, OSC 9;4, OSC 52) already runs, for a process
     * that has no terminal to write an escape into — a coding agent's tool runner, say. No pane
     * id is needed: the body's optional {@code pane} attributes the signal to a specific pane,
     * and without one it goes to the current pane. Background-safe like the pane routes, so
     * {@code activity_not_running} again means the launcher is not running at all; the clipboard
     * routes answer with their own codes when the launcher is merely off screen.
     */
    private JSONObject runSignalRequest(HttpRequest request) throws JSONException {
        String toolName = signalToolFor(request.method, request.path);
        if (toolName == null) {
            JSONObject error = jsonError("not_found", "Unknown endpoint");
            error.put("_statusCode", 404);
            return error;
        }
        JSONObject arguments;
        if (request.body == null || request.body.trim().isEmpty()) {
            arguments = new JSONObject();
        } else {
            try {
                arguments = new JSONObject(request.body);
            } catch (JSONException e) {
                JSONObject error = jsonError("bad_request", "Request body must be a JSON object");
                error.put("_statusCode", 400);
                return error;
            }
        }
        for (Map.Entry<String, String> parameter : queryParameters(request.query).entrySet()) {
            if (!arguments.has(parameter.getKey())) {
                arguments.put(parameter.getKey(), parameter.getValue());
            }
        }
        com.termux.app.terminal.TerminalActionDispatcher dispatcher =
            com.termux.app.terminal.TerminalActionDispatcher.getInstance();
        if (!dispatcher.isAttached()) {
            JSONObject error = jsonError("activity_not_running",
                "The launcher is not running right now, so there is nobody to signal");
            error.put("_statusCode", 409);
            return error;
        }
        return dispatcher.execute(toolName, arguments);
    }

    /** The terminal action a signal route maps to, or null for anything else. */
    @Nullable
    static String signalToolFor(@NonNull String method, @NonNull String path) {
        switch (path) {
            case "/v1/notify":
                return "POST".equals(method) ? com.termux.app.terminal.TerminalActionDispatcher.TOOL_SHELL_NOTIFY : null;
            case "/v1/progress":
                return "POST".equals(method) ? com.termux.app.terminal.TerminalActionDispatcher.TOOL_SHELL_PROGRESS : null;
            case "/v1/clipboard":
                if ("POST".equals(method)) return com.termux.app.terminal.TerminalActionDispatcher.TOOL_CLIPBOARD_WRITE;
                if ("GET".equals(method)) return com.termux.app.terminal.TerminalActionDispatcher.TOOL_CLIPBOARD_READ;
                return null;
            default:
                return null;
        }
    }

    /** The terminal action a keyboard route maps to, or null for anything else. */
    @Nullable
    static String keyboardToolFor(@NonNull String method, @NonNull String path) {
        if (!"POST".equals(method)) return null;
        if ("/v1/keyboard/show".equals(path)) {
            return com.termux.launcherctl.LauncherToolRegistry.TOOL_KEYBOARD_SHOW;
        }
        if ("/v1/keyboard/hide".equals(path)) {
            return com.termux.launcherctl.LauncherToolRegistry.TOOL_KEYBOARD_HIDE;
        }
        return null;
    }

    /** The terminal action a pane route maps to, or null for a path that is not a pane route. */
    @Nullable
    static String paneToolFor(@NonNull String method, @NonNull String path) {
        if ("/v1/panes".equals(path)) {
            if ("GET".equals(method)) return com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_LIST;
            if ("POST".equals(method)) return com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_OPEN;
            return null;
        }
        String[] parts = path.split("/");
        // "", "v1", "panes", "<id>": the pane itself, read-only like the list.
        if (parts.length == 4 && "panes".equals(parts[2]) && !parts[3].isEmpty()) {
            return "GET".equals(method) ? com.termux.app.terminal.TerminalActionDispatcher.TOOL_PANE_INFO : null;
        }
        // "", "v1", "panes", "<id>", "<action>"
        if (parts.length != 5 || parts[3].isEmpty()) return null;
        switch (parts[4]) {
            case "focus":
                return "POST".equals(method) ? com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_FOCUS : null;
            case "close":
                return "POST".equals(method) ? com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_CLOSE : null;
            case "write":
                return "POST".equals(method) ? com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_WRITE : null;
            case "text":
                return "GET".equals(method) ? com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_READ : null;
            case "agent":
                return "POST".equals(method) ? com.termux.app.terminal.TerminalActionDispatcher.TOOL_AGENT_STATUS : null;
            case "agent-session":
                return "POST".equals(method) ? com.termux.app.terminal.TerminalActionDispatcher.TOOL_AGENT_SESSION : null;
            case "resize":
                return "POST".equals(method) ? com.termux.app.terminal.TerminalActionDispatcher.TOOL_PANE_SET_SIZE : null;
            case "text-field":
                return "POST".equals(method) ? com.termux.app.terminal.TerminalActionDispatcher.TOOL_PANE_TEXT_FIELD : null;
            default:
                return null;
        }
    }

    /** The terminal action a {@code /v1/windows/{id}/…} route maps to, or null for any other path. */
    @Nullable
    static String windowToolFor(@NonNull String method, @NonNull String path) {
        if (!"POST".equals(method)) return null;
        String[] parts = path.split("/");
        // "", "v1", "windows", "<id>", "<action>"
        if (parts.length != 5 || !"windows".equals(parts[2]) || parts[3].isEmpty()) return null;
        switch (parts[4]) {
            case "focus": return com.termux.app.terminal.TerminalActionDispatcher.TOOL_WINDOW_FOCUS;
            case "close": return com.termux.app.terminal.TerminalActionDispatcher.TOOL_WINDOW_CLOSE_BY_ID;
            default: return null;
        }
    }

    /**
     * {@code POST /v1/panes/{id}/wait}, which {@link #handleClient} hands to a wait thread of its
     * own instead of routing it; no dispatcher tool stands behind it, so it is not in
     * {@link #paneToolFor}.
     */
    static boolean isPaneWaitRoute(@NonNull String method, @NonNull String path) {
        if (!"POST".equals(method) || !path.startsWith("/v1/panes/")) return false;
        String[] parts = path.split("/");
        return parts.length == 5 && !parts[3].isEmpty() && "wait".equals(parts[4]);
    }

    /** The id in {@code /v1/panes/{id}[/action]} or {@code /v1/windows/{id}/action}, or null. */
    @Nullable
    static String paneIdFrom(@NonNull String path) {
        String[] parts = path.split("/");
        if (parts.length == 4 && "panes".equals(parts[2]) && !parts[3].isEmpty()) return parts[3];
        return parts.length == 5 && !parts[3].isEmpty() ? parts[3] : null;
    }

    /** Rate-limit key for a request; pane and window routes share one bucket per action across ids. */
    @NonNull
    static String rateLimitKey(@NonNull String method, @NonNull String path) {
        String prefix = path.startsWith("/v1/panes/") ? "/v1/panes/"
            : path.startsWith("/v1/windows/") ? "/v1/windows/" : null;
        String id = prefix == null ? null : paneIdFrom(path);
        if (id != null) path = prefix + "*" + path.substring(prefix.length() + id.length());
        return method + ":" + path;
    }

    @NonNull
    static Map<String, String> queryParameters(@Nullable String query) {
        Map<String, String> parameters = new HashMap<>();
        if (query == null || query.isEmpty()) return parameters;
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) continue;
            int equals = pair.indexOf('=');
            String key = equals < 0 ? pair : pair.substring(0, equals);
            String value = equals < 0 ? "" : pair.substring(equals + 1);
            try {
                parameters.put(java.net.URLDecoder.decode(key, "UTF-8"),
                    java.net.URLDecoder.decode(value, "UTF-8"));
            } catch (java.io.UnsupportedEncodingException | IllegalArgumentException ignored) {
            }
        }
        return parameters;
    }

    private JSONObject runAppLaunch(Context context, String body) throws JSONException {
        JSONObject request = body != null && !body.isEmpty() ? new JSONObject(body) : new JSONObject();
        String query = request.optString("query", "").trim();
        if (query.isEmpty()) {
            JSONObject error = jsonError("bad_request", "Missing app query");
            error.put("_statusCode", 400);
            return error;
        }

        // A Linux app installed from a pane a moment ago is found: the catalogue re-lists the
        // desktop files first when they changed.
        List<LauncherAppEntry> apps = LauncherAppDataProvider.getInstance(context)
            .getAllAppsWithCurrentLinuxAppsBlocking();
        AppLaunchMatch match = resolveLaunchMatch(apps, query);
        if (match.entry == null) {
            JSONObject error = jsonError(match.errorCode, match.message);
            error.put("_statusCode", match.statusCode);
            error.put("query", query);
            if (match.candidates.length() > 0) {
                error.put("candidates", match.candidates);
            }
            return error;
        }

        boolean launched = LauncherAppLauncher.launchEntry(context, match.entry);
        if (!launched) {
            JSONObject error = jsonError("launch_failed", "Failed to start matched app");
            error.put("_statusCode", 500);
            error.put("query", query);
            error.put("label", match.entry.label);
            error.put("packageName", match.entry.appRef.packageName);
            error.put("activityName", match.entry.appRef.activityName);
            error.put("stableId", match.entry.appRef.stableId());
            error.put("userId", match.entry.appRef.userId);
            error.put("clonedProfile", match.entry.appRef.clonedProfile);
            return error;
        }

        JSONObject data = new JSONObject();
        data.put("ok", true);
        data.put("query", query);
        data.put("label", match.entry.label);
        data.put("packageName", match.entry.appRef.packageName);
        data.put("activityName", match.entry.appRef.activityName);
        data.put("stableId", match.entry.appRef.stableId());
        data.put("userId", match.entry.appRef.userId);
        data.put("clonedProfile", match.entry.appRef.clonedProfile);
        return data;
    }

    static AppLaunchMatch resolveLaunchMatch(List<LauncherAppEntry> apps, String query) throws JSONException {
        String trimmed = query == null ? "" : query.trim();
        String lowerQuery = trimmed.toLowerCase(Locale.US);
        String normalizedQuery = normalizeLookupValue(trimmed);
        if (lowerQuery.isEmpty()) {
            return AppLaunchMatch.error(400, "bad_request", "Missing app query");
        }

        List<AppSearchCandidate> matches = new ArrayList<>();
        for (LauncherAppEntry entry : apps) {
            int tier = matchTier(entry, lowerQuery, normalizedQuery);
            if (tier >= 0) {
                matches.add(new AppSearchCandidate(entry, tier));
            }
        }

        if (matches.isEmpty()) {
            return AppLaunchMatch.error(404, "not_found", "No launcher app matched query");
        }

        Collections.sort(matches, new Comparator<AppSearchCandidate>() {
            @Override
            public int compare(AppSearchCandidate a, AppSearchCandidate b) {
                if (a.tier != b.tier) return Integer.compare(a.tier, b.tier);
                int labelCompare = a.entry.label.compareToIgnoreCase(b.entry.label);
                if (labelCompare != 0) return labelCompare;
                return a.entry.appRef.packageName.compareToIgnoreCase(b.entry.appRef.packageName);
            }
        });

        AppSearchCandidate best = matches.get(0);
        List<AppSearchCandidate> bestTierMatches = new ArrayList<>();
        for (AppSearchCandidate candidate : matches) {
            if (candidate.tier != best.tier) break;
            bestTierMatches.add(candidate);
        }

        if (bestTierMatches.size() == 1) {
            return AppLaunchMatch.success(best.entry);
        }

        JSONArray candidates = new JSONArray();
        for (int i = 0; i < bestTierMatches.size() && i < 8; i++) {
            LauncherAppEntry entry = bestTierMatches.get(i).entry;
            JSONObject item = new JSONObject();
            item.put("label", entry.label);
            item.put("packageName", entry.appRef.packageName);
            item.put("activityName", entry.appRef.activityName);
            item.put("stableId", entry.appRef.stableId());
            item.put("userId", entry.appRef.userId);
            item.put("clonedProfile", entry.appRef.clonedProfile);
            candidates.put(item);
        }
        return AppLaunchMatch.error(409, "ambiguous", "Multiple launcher apps matched query", candidates);
    }

    private static int matchTier(LauncherAppEntry entry, String lowerQuery, String normalizedQuery) {
        String label = entry.label == null ? "" : entry.label;
        String labelLower = label.toLowerCase(Locale.US);
        String labelNormalized = normalizeLookupValue(label);
        String packageName = entry.appRef.packageName.toLowerCase(Locale.US);
        String activityName = entry.appRef.activityName.toLowerCase(Locale.US);
        String stableId = entry.appRef.stableId().toLowerCase(Locale.US);

        if (packageName.equals(lowerQuery) || activityName.equals(lowerQuery) || stableId.equals(lowerQuery)) {
            return 0;
        }
        if (labelLower.equals(lowerQuery) || (!normalizedQuery.isEmpty() && labelNormalized.equals(normalizedQuery))) {
            return 1;
        }
        if (packageName.startsWith(lowerQuery) || activityName.startsWith(lowerQuery)) {
            return 2;
        }
        if (labelLower.startsWith(lowerQuery) || (!normalizedQuery.isEmpty() && labelNormalized.startsWith(normalizedQuery))) {
            return 3;
        }
        if (!normalizedQuery.isEmpty()) {
            String[] words = labelNormalized.split(" ");
            for (String word : words) {
                if (word.startsWith(normalizedQuery)) {
                    return 4;
                }
            }
        }
        if (packageName.contains(lowerQuery) || activityName.contains(lowerQuery)) {
            return 5;
        }
        if (labelLower.contains(lowerQuery) || (!normalizedQuery.isEmpty() && labelNormalized.contains(normalizedQuery))) {
            return 6;
        }
        return -1;
    }

    private static String normalizeLookupValue(String value) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder normalized = new StringBuilder(value.length());
        boolean previousWasSpace = true;
        for (int i = 0; i < value.length(); i++) {
            char c = Character.toLowerCase(value.charAt(i));
            if (Character.isLetterOrDigit(c)) {
                normalized.append(c);
                previousWasSpace = false;
            } else if (!previousWasSpace) {
                normalized.append(' ');
                previousWasSpace = true;
            }
        }
        int length = normalized.length();
        if (length > 0 && normalized.charAt(length - 1) == ' ') {
            normalized.setLength(length - 1);
        }
        return normalized.toString();
    }

    private JSONObject rotateAuthToken(Context context, boolean includeToken) throws JSONException {
        token = new TaiSettings(context).rotateApiToken(random);
        try {
            writeClientConfig();
        } catch (IOException e) {
            JSONObject error = jsonError("rotate_failed", "Failed to persist rotated token: " + e.getMessage());
            error.put("_statusCode", 500);
            return error;
        }
        JSONObject data = new JSONObject();
        data.put("ok", true);
        data.put("rotated", true);
        data.put("endpoint", buildEndpointSettings(context, includeToken));
        return data;
    }

    private boolean isAuthorized(Map<String, String> headers) {
        return isAuthorized(token, headers);
    }

    static boolean isAuthorized(String expectedToken, Map<String, String> headers) {
        if (expectedToken == null || expectedToken.isEmpty()) return false;
        if (headers == null) return false;
        String value = headers.get("authorization");
        if (value != null) {
            String prefix = "Bearer ";
            if (value.startsWith(prefix)) {
                return secureEquals(expectedToken, value.substring(prefix.length()).trim());
            }
        }
        String apiKey = headers.get("x-api-key");
        if (apiKey != null) {
            return secureEquals(expectedToken, apiKey.trim());
        }
        return false;
    }

    private boolean allowRequest(HttpRequest request) {
        SimpleRateLimiter limiter = rateLimiterFor(request);
        return limiter == null || limiter.allow();
    }

    private SimpleRateLimiter rateLimiterFor(HttpRequest request) {
        return rateLimiters.get(rateLimitKey(request.method, request.path));
    }

    private static HttpResponse withRateLimitHeaders(HttpResponse response, SimpleRateLimiter limiter, long retryAfterSeconds) {
        Map<String, String> headers = response.headers != null ? new HashMap<>(response.headers) : new HashMap<>();
        headers.put("Retry-After", Long.toString(retryAfterSeconds));
        if (limiter != null) {
            headers.put("RateLimit-Limit", Integer.toString(limiter.maxRequests));
            headers.put("RateLimit-Remaining", "0");
            headers.put("RateLimit-Reset", Long.toString(retryAfterSeconds));
        }
        return new HttpResponse(response.statusCode, response.contentType, response.body, headers);
    }

    private HttpRequest parseRequest(InputStream input) throws IOException, HttpParseException {
        String requestLine = readLine(input, MAX_REQUEST_LINE_BYTES);
        if (requestLine == null || requestLine.isEmpty()) {
            throw new HttpParseException(400, "bad_request", "Missing request line");
        }

        String[] lineParts = requestLine.split(" ");
        if (lineParts.length < 2) {
            throw new HttpParseException(400, "bad_request", "Malformed request line");
        }

        HttpRequest request = new HttpRequest();
        request.method = lineParts[0].trim();
        request.target = lineParts[1].trim();
        int queryStart = request.target.indexOf('?');
        request.path = requestPathFromTarget(request.target);
        request.query = queryStart < 0 ? "" : request.target.substring(queryStart + 1);
        request.headers = new HashMap<>();

        int headerCount = 0;
        String line;
        while ((line = readLine(input, MAX_HEADER_LINE_BYTES)) != null) {
            if (line.isEmpty()) break;
            headerCount++;
            if (headerCount > MAX_HEADER_LINES) {
                throw new HttpParseException(400, "bad_request", "Too many headers");
            }
            int index = line.indexOf(':');
            if (index <= 0) continue;
            String key = line.substring(0, index).trim().toLowerCase();
            String value = line.substring(index + 1).trim();
            request.headers.put(key, value);
        }

        int contentLength = 0;
        try {
            String value = request.headers.get("content-length");
            if (value != null) contentLength = Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
        }

        if (contentLength < 0) {
            throw new HttpParseException(400, "bad_request", "Invalid content length");
        }
        if (contentLength > MAX_BODY_BYTES) {
            throw new HttpParseException(413, "payload_too_large", "Request body too large");
        }

        if (contentLength > 0) {
            byte[] bodyBytes = readBytes(input, contentLength);
            if (bodyBytes.length != contentLength) {
                throw new HttpParseException(400, "bad_request", "Incomplete request body");
            }
            request.bodyBytes = bodyBytes;
            request.body = new String(bodyBytes, StandardCharsets.UTF_8);
        } else {
            request.body = "";
        }

        return request;
    }

    static String requestPathFromTarget(@NonNull String target) {
        int queryStart = target.indexOf('?');
        return queryStart < 0 ? target : target.substring(0, queryStart);
    }

    private String readLine(InputStream input, int maxBytes) throws IOException, HttpParseException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int prev = -1;
        while (true) {
            int b = input.read();
            if (b == -1) break;
            if (b == '\n') break;
            if (prev == '\r') {
                buffer.write('\r');
            }
            if (b != '\r') {
                buffer.write(b);
            }
            if (buffer.size() > maxBytes) {
                throw new HttpParseException(413, "payload_too_large", "Header line too large");
            }
            prev = b;
        }
        if (buffer.size() == 0 && prev == -1) return null;
        return buffer.toString(StandardCharsets.UTF_8.name()).trim();
    }

    private byte[] readBytes(InputStream input, int length) throws IOException {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = input.read(data, offset, length - offset);
            if (read < 0) break;
            offset += read;
        }
        if (offset == length) return data;
        byte[] trimmed = new byte[offset];
        System.arraycopy(data, 0, trimmed, 0, offset);
        return trimmed;
    }

    private void writeJsonResponse(OutputStream output, int statusCode, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        writeResponse(output, new HttpResponse(statusCode, "application/json; charset=utf-8", bytes, null));
    }

    static void writeResponse(OutputStream output, HttpResponse response) throws IOException {
        writeResponse(output, response, null);
    }

    /**
     * @param allowedOrigin the request Origin when it passed {@link #isAllowedOrigin(String)}, which
     *                      is echoed back as the CORS grant. {@code null} (a non-browser caller)
     *                      emits no CORS header at all, so a wildcard grant never escapes to a
     *                      remote page.
     */
    static void writeResponse(OutputStream output, HttpResponse response, String allowedOrigin) throws IOException {
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        byte[] bytes = response.body;
        writer.write("HTTP/1.1 " + response.statusCode + " " + statusMessage(response.statusCode) + "\r\n");
        writer.write("Content-Type: " + response.contentType + "\r\n");
        writer.write("Connection: close\r\n");
        writer.write("Vary: Origin\r\n");
        if (allowedOrigin != null && !allowedOrigin.trim().isEmpty()) {
            writer.write("Access-Control-Allow-Origin: " + allowedOrigin.trim() + "\r\n");
            writer.write("Access-Control-Allow-Credentials: true\r\n");
        }
        if (response.bodyWriter == null) {
            writer.write("Content-Length: " + bytes.length + "\r\n");
        }
        if (response.headers != null) {
            for (Map.Entry<String, String> entry : response.headers.entrySet()) {
                writer.write(entry.getKey() + ": " + entry.getValue() + "\r\n");
            }
        }
        writer.write("\r\n");
        writer.flush();
        if (response.bodyWriter != null) {
            response.bodyWriter.write(output);
            output.flush();
            return;
        }
        output.write(bytes);
        output.flush();
    }

    private static String statusMessage(int code) {
        switch (code) {
            case 200: return "OK";
            case 409: return "Conflict";
            case 501: return "Not Implemented";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 413: return "Payload Too Large";
            case 429: return "Too Many Requests";
            case 499: return "Client Closed Request";
            default: return "Internal Server Error";
        }
    }

    private JSONObject jsonError(String code, String message) {
        JSONObject error = new JSONObject();
        try {
            error.put("ok", false);
            error.put("error", code);
            error.put("message", message == null ? "" : message);
            withOpenAiErrorEnvelope(error);
        } catch (JSONException ignored) {
        }
        return error;
    }

    static HttpResponse unauthorizedResponse() {
        JSONObject error = new JSONObject();
        try {
            error.put("ok", false);
            error.put("error", "unauthorized");
            error.put("message", "Missing or invalid token");
            withOpenAiErrorEnvelope(error, 401);
        } catch (JSONException ignored) {
        }
        return new HttpResponse(401, "application/json; charset=utf-8", error.toString().getBytes(StandardCharsets.UTF_8), null);
    }

    static HttpResponse ollamaUnauthorizedResponse() {
        JSONObject error = new JSONObject();
        try {
            error.put("error", "Missing or invalid token");
            error.put("_statusCode", 401);
            return ollamaJsonResponse(error);
        } catch (JSONException e) {
            return new HttpResponse(401, "application/json; charset=utf-8",
                "{\"error\":\"Missing or invalid token\"}".getBytes(StandardCharsets.UTF_8), null);
        }
    }

    /**
     * Adds the OpenAI SDK error object while retaining the legacy flat envelope under {@code tai}
     * and as top-level compatibility aliases. A JSON key cannot simultaneously be a string and an
     * object, so the former flat {@code error} value is also exposed as {@code code/error_code}.
     */
    @NonNull
    static JSONObject withOpenAiErrorEnvelope(@NonNull JSONObject response) throws JSONException {
        return withOpenAiErrorEnvelope(response, response.optInt("_statusCode", 400));
    }

    @NonNull
    static JSONObject withOpenAiErrorEnvelope(@NonNull JSONObject response, int statusCode) throws JSONException {
        Object existing = response.opt("error");
        if (existing instanceof JSONObject) {
            JSONObject nested = (JSONObject) existing;
            String message = response.optString("message", nested.optString("message", "Request failed"));
            String code = nested.optString("code", response.optString("code", "api_error"));
            response.put("ok", response.optBoolean("ok", false));
            response.put("message", message);
            response.put("code", code);
            response.put("error_code", code);
            nested.put("type", openAiErrorType(statusCode));
            return response;
        }

        String code = existing == null || JSONObject.NULL.equals(existing)
            ? response.optString("code", "api_error") : String.valueOf(existing);
        String message = response.optString("message", "Request failed");
        JSONObject legacy = new JSONObject(response.toString());
        JSONObject nested = new JSONObject();
        nested.put("message", message);
        nested.put("type", openAiErrorType(statusCode));
        nested.put("code", code);
        response.put("ok", false);
        response.put("message", message);
        response.put("code", code);
        response.put("error_code", code);
        response.put("error", nested);
        if (!response.has("tai")) response.put("tai", legacy);
        return response;
    }

    private static String openAiErrorType(int statusCode) {
        if (statusCode == 401) return "authentication_error";
        if (statusCode == 403) return "permission_error";
        if (statusCode == 429) return "rate_limit_error";
        if (statusCode >= 500) return "api_error";
        return "invalid_request_error";
    }

    private void initializeRateLimiters() {
        rateLimiters.clear();
        rateLimiters.put("POST:/v1/apps/launch", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/auth/rotate", new SimpleRateLimiter(5, 60_000));
        rateLimiters.put("GET:/v1/panes", new SimpleRateLimiter(240, 60_000));
        rateLimiters.put("POST:/v1/panes", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/windows", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/panes/*/focus", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/panes/*/close", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/panes/*/resize", new SimpleRateLimiter(120, 60_000));
        // A page reports every field the user touches.
        rateLimiters.put("POST:/v1/panes/*/text-field", new SimpleRateLimiter(240, 60_000));
        rateLimiters.put("POST:/v1/windows/*/focus", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/windows/*/close", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/panes/*/write", new SimpleRateLimiter(240, 60_000));
        rateLimiters.put("GET:/v1/panes/*/text", new SimpleRateLimiter(240, 60_000));
        rateLimiters.put("GET:/v1/panes/*", new SimpleRateLimiter(240, 60_000));
        // Each wait is one request however long it holds; the threads behind them are capped
        // separately (PaneWait.MAX_CONCURRENT).
        rateLimiters.put("POST:/v1/panes/*/wait", new SimpleRateLimiter(240, 60_000));
        // Agent hooks fire on every prompt, tool approval and turn end, so the ceiling is high; the
        // hooks installer is a one-off and stays low.
        rateLimiters.put("POST:/v1/panes/*/agent", new SimpleRateLimiter(600, 60_000));
        rateLimiters.put("POST:/v1/agents/hooks", new SimpleRateLimiter(10, 60_000));
        // A focus script calls these once per field the user touches.
        rateLimiters.put("POST:/v1/keyboard/show", new SimpleRateLimiter(240, 60_000));
        rateLimiters.put("POST:/v1/keyboard/hide", new SimpleRateLimiter(240, 60_000));
        // A progress ring is updated as often as a build prints a percentage, so it sits with
        // the agent hooks; a notification a second is already more than a shade can show, and
        // the clipboard is a thing a person copies, not a channel.
        rateLimiters.put("POST:/v1/notify", new SimpleRateLimiter(60, 60_000));
        // Notification history reads: an agent may query a few times while it works; clearing is
        // a deliberate act.
        rateLimiters.put("GET:/v1/notifications", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("GET:/v1/notifications/apps", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("GET:/v1/notifications/active", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/notifications/clear", new SimpleRateLimiter(10, 60_000));
        rateLimiters.put("POST:/v1/progress", new SimpleRateLimiter(600, 60_000));
        rateLimiters.put("POST:/v1/clipboard", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("GET:/v1/clipboard", new SimpleRateLimiter(60, 60_000));
        // Device routes: a motor, an LED and a mixer are things a script pokes now and then, not
        // a channel; battery is a cheap sticky read a status loop may poll.
        rateLimiters.put("POST:/v1/vibrate", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/torch", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/battery", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/look", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/config", new SimpleRateLimiter(60, 60_000));
        // An agent walking the launcher's screens runs a few of these a second at most.
        rateLimiters.put("GET:/v1/actions", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/actions/run", new SimpleRateLimiter(240, 60_000));
        rateLimiters.put("GET:/v1/linux-apps", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/linux-apps/open", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/dns", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/dns/sync", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/motion-log", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/motion-log/clear", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/motion-log/places", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/motion-log/go", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("GET:/v1/volume", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/volume", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/toast", new SimpleRateLimiter(60, 60_000));
        // A wallpaper set makes system_server re-encode the picture, which takes seconds and
        // memory; a script changes it now and then, so the limit is tight.
        rateLimiters.put("POST:/v1/wallpaper", new SimpleRateLimiter(6, 60_000));
        rateLimiters.put("GET:/v1/wallpaper", new SimpleRateLimiter(30, 60_000));
        // A developer switch flipped by hand to compare two looks.
        rateLimiters.put("GET:/v1/pagebar-glass", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/pagebar-glass", new SimpleRateLimiter(30, 60_000));
        // Root system actions: a script flips a toggle now and then; a restart is rarer still.
        rateLimiters.put("POST:/v1/root/lock", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/root/reboot", new SimpleRateLimiter(3, 60_000));
        rateLimiters.put("POST:/v1/root/wifi", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/root/data", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/root/airplane", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/root/dnd", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/ai/status", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("GET:/v1/ai/runtime", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/ai/tier", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/ai/models", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/ai/models/import", new SimpleRateLimiter(20, 60_000));
        rateLimiters.put("POST:/v1/ai/models/download", new SimpleRateLimiter(20, 60_000));
        rateLimiters.put("POST:/v1/ai/models/download-catalog", new SimpleRateLimiter(20, 60_000));
        rateLimiters.put("POST:/v1/ai/models/downloads/cancel", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/ai/models/downloads/pause", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/ai/models/downloads/resume", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/ai/models/downloads/prioritize", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/ai/models/downloads", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/ai/models/delete", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/ai/models/load", new SimpleRateLimiter(20, 60_000));
        rateLimiters.put("POST:/v1/ai/models/unload", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/runtime/load", new SimpleRateLimiter(20, 60_000));
        rateLimiters.put("POST:/v1/ai/runtime/preflight", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/runtime/unload", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/runtime/keep-warm", new SimpleRateLimiter(60, 60_000));
        // A benchmark run does real generation for minutes; a request budget generous callers never
        // hit is still a guard against a runaway script hammering it.
        rateLimiters.put("POST:/v1/ai/runtime/benchmark", new SimpleRateLimiter(6, 60_000));
        rateLimiters.put("POST:/v1/ai/benchmarks/run", new SimpleRateLimiter(6, 60_000));
        rateLimiters.put("GET:/v1/ai/benchmarks", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("DELETE:/v1/ai/benchmarks", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("GET:/v1/ai/logs", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("DELETE:/v1/ai/logs", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("DELETE:/v1/ai/runtime/history", new SimpleRateLimiter(30, 60_000));
        rateLimiters.put("POST:/v1/ai/runtime/cancel", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/benchmarks/skip-wait", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("GET:/v1/models", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/chat/completions", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/responses", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/completions", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/embeddings", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/tokenize", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/audio/speech", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/speak", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/speak/stop", new SimpleRateLimiter(120, 60_000));
        // An image takes seconds to minutes and holds the GPU; a dozen a minute is far past what one phone can make.
        rateLimiters.put("POST:/v1/ai/images/generations", new SimpleRateLimiter(12, 60_000));
        rateLimiters.put("POST:/v1/ai/images/cancel", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/subject", new SimpleRateLimiter(12, 60_000));
        rateLimiters.put("POST:/v1/ai/subject/cancel", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("GET:/v1/ai/layered", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/download", new SimpleRateLimiter(12, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/cancel", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/delete", new SimpleRateLimiter(12, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/make", new SimpleRateLimiter(12, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/make/cancel", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("GET:/v1/ai/layered/photos", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/remove", new SimpleRateLimiter(12, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/apply", new SimpleRateLimiter(6, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/clear", new SimpleRateLimiter(6, 60_000));
        rateLimiters.put("POST:/v1/ai/layered/tap", new SimpleRateLimiter(30, 60_000));
        // Voice input sends one request per spoken phrase; a fast talker is a few per second.
        rateLimiters.put("POST:/v1/audio/transcriptions", new SimpleRateLimiter(240, 60_000));
        rateLimiters.put("GET:/api/version", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("GET:/api/tags", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/api/show", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("GET:/api/ps", new SimpleRateLimiter(120, 60_000));
        rateLimiters.put("POST:/api/chat", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/api/generate", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/api/embed", new SimpleRateLimiter(60, 60_000));
        rateLimiters.put("POST:/api/embeddings", new SimpleRateLimiter(60, 60_000));
    }

    private void writeClientConfig() throws IOException {
        if (token == null || token.isEmpty()) {
            Context context = appContext;
            if (context != null) token = new TaiSettings(context).getOrCreateApiToken();
            if (token == null || token.isEmpty()) token = TaiSettings.generateApiToken(random);
        }
        File launcherctlDir = new File(LAUNCHERCTL_DIR_PATH);
        if (!launcherctlDir.exists() && !launcherctlDir.mkdirs()) {
            throw new IOException("Failed to create launcherctl dir: " + LAUNCHERCTL_DIR_PATH);
        }
        writeTextFile(TOKEN_FILE_PATH, token + "\n");
        TaiSettings settings = appContext != null ? new TaiSettings(appContext) : null;
        StringBuilder endpoint = new StringBuilder();
        endpoint.append(localhostBaseUrl(port)).append("\n");
        if (settings != null && TaiSettings.BIND_MODE_LAN.equals(settings.getApiBindMode())) {
            endpoint.append(lanBaseUrl(port)).append("\n");
        }
        writeTextFile(ENDPOINT_FILE_PATH, endpoint.toString());
    }

    static ServerSocket createLoopbackServerSocket(int preferredPort, String bindMode) throws IOException {
        IOException preferredPortFailure = null;
        if (preferredPort > 0) {
            try {
                return bindApiAddress(preferredPort, bindMode);
            } catch (IOException e) {
                preferredPortFailure = e;
                Logger.logWarn(LOG_TAG, "Preferred LauncherCtl API port " + preferredPort + " unavailable; falling back to an ephemeral port: " + e.getMessage());
            }
        }
        try {
            return bindApiAddress(0, bindMode);
        } catch (IOException e) {
            if (preferredPortFailure != null) e.addSuppressed(preferredPortFailure);
            throw e;
        }
    }

    private static ServerSocket bindApiAddress(int requestedPort, String bindMode) throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(InetAddress.getByName(bindAddressForMode(bindMode)), requestedPort), 16);
        return socket;
    }

    static String bindAddressForMode(String bindMode) {
        return TaiSettings.BIND_MODE_LAN.equals(TaiSettings.normalizeApiBindMode(bindMode)) ? "0.0.0.0" : "127.0.0.1";
    }

    private JSONObject buildEndpointSettings(Context context, boolean includeToken) throws JSONException {
        TaiSettings settings = new TaiSettings(context);
        JSONObject data = new JSONObject();
        int configuredPort = settings.getApiPort();
        int activePort = port > 0 ? port : configuredPort;
        String bindMode = settings.getApiBindMode();
        String baseUrl = localhostBaseUrl(activePort);
        data.put("configuredPort", configuredPort);
        data.put("activePort", activePort);
        data.put("bindMode", bindMode);
        data.put("baseUrl", baseUrl);
        data.put("openAiBaseUrl", baseUrl + "/v1");
        data.put("ollamaBaseUrl", baseUrl);
        data.put("authRequired", effectiveAuthRequired(settings));
        data.put("authRequiredPreference", settings.isApiAuthRequired());
        data.put("tokenRequired", effectiveAuthRequired(settings));
        if (TaiSettings.BIND_MODE_LAN.equals(bindMode)) {
            data.put("baseUrlLan", lanBaseUrl(activePort));
            data.put("lanWarning", LAN_WARNING);
        }
        data.put("endpointFile", ENDPOINT_FILE_PATH);
        data.put("tokenFile", TOKEN_FILE_PATH);
        data.put("running", running);
        data.put("usingConfiguredPort", activePort == configuredPort);
        data.put("tokenConfigured", TaiSettings.isValidApiToken(settings.getOrCreateApiToken()));
        JSONArray supportedEndpoints = new JSONArray();
        supportedEndpoints.put("/v1/models");
        supportedEndpoints.put("/v1/models/{id}");
        supportedEndpoints.put("/v1/chat/completions");
        supportedEndpoints.put("/v1/responses");
        supportedEndpoints.put("/v1/completions");
        supportedEndpoints.put("/v1/embeddings");
        supportedEndpoints.put("/v1/tokenize");
        supportedEndpoints.put("/v1/audio/speech");
        supportedEndpoints.put("/v1/audio/transcriptions");
        supportedEndpoints.put("/v1/ai/images/generations");
        supportedEndpoints.put("/v1/apps/launch");
        supportedEndpoints.put("/api/version");
        supportedEndpoints.put("/api/tags");
        supportedEndpoints.put("/api/show");
        supportedEndpoints.put("/api/chat");
        supportedEndpoints.put("/api/generate");
        supportedEndpoints.put("/api/ps");
        supportedEndpoints.put("/api/embed");
        supportedEndpoints.put("/api/embeddings");
        data.put("supportedEndpoints", supportedEndpoints);
        data.put("embeddingsNote", "Embeddings support is model-capability dependent; check /v1/models _capabilities for text_embeddings.");
        data.put("audioOutputNote", "/v1/audio/speech speaks with the installed voice model (KittenTTS nano, on the CPU in :tai_runtime): input (up to 4096 characters), voice (Bruno, Hugo, Jasper, Rosie or an OpenAI voice name), speed (0.5-2.0), response_format wav (whole file) or pcm (24 kHz 16-bit mono, streamed per sentence).");
        data.put("audioInputNote", "/v1/audio/transcriptions runs the installed speech model (Parakeet or Whisper ACFT, the one voice input uses) on the CPU; multipart file (WAV or raw PCM16 16 kHz mono), model, language, prompt, response_format json|text.");
        data.put("imageGenerationNote", "/v1/ai/images/generations makes one image per request with an MNN diffusion model (Stable Diffusion 1.5 and Taiyi at 512x512, Sana at 256-2048 in multiples of 32): model or model_path, prompt, size, steps, seed, cfg_scale (Sana), image (Sana edit), backend opencl|cpu, memory_mode 0|1|2, output (a .png path) or b64_json, stream for progress events. The engine cannot stop mid-run; /v1/ai/images/cancel discards the result.");
        data.put("modelFormatNote", "On-device AI supports LiteRT-LM and MNN model packages only; GGUF/raw weights are not supported by this APK.");
        if (includeToken) {
            data.put("token", settings.getOrCreateApiToken());
        }
        return data;
    }

    static String localhostBaseUrl(int activePort) {
        return "http://127.0.0.1:" + activePort;
    }

    static String lanBaseUrl(int activePort) {
        return "http://" + lanAddressHost() + ":" + activePort;
    }

    private static String lanAddressHost() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (!networkInterface.isUp() || networkInterface.isLoopback()) continue;
                Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address.isLoopbackAddress() || address.isAnyLocalAddress()) continue;
                    String host = address.getHostAddress();
                    if (host != null && host.indexOf(':') < 0) {
                        return host;
                    }
                }
            }
        } catch (SocketException ignored) {
        }
        return "0.0.0.0";
    }

    /** The {@code tai} CLI script; resources/bin/tai is its twin and TaiCliScriptTest keeps them in step. */
    static String taiCliScript(String binPrefixDir) {
        return
            "#!" + binPrefixDir + "/sh\n" +
            "set -eu\n" +
            "print_help() {\n" +
            "  cat <<'EOF'\n" +
            "On-device AI - local multi-backend model host\n" +
            "\n" +
            "Usage:\n" +
            "  tai --json <command>\n" +
            "  tai status\n" +
            "  tai runtime [--clear-history]\n" +
            "  tai logs [--lines N] [--clear]\n" +
            "  tai models\n" +
            "  tai import <path> [model-id]\n" +
            "  tai download <model-id> <https-url> --accept-terms\n" +
            "  tai downloads\n" +
            "  tai download-pause <model-id>\n" +
            "  tai download-resume <model-id>\n" +
            "  tai download-now <model-id>\n" +
            "  tai download-cancel <model-id>\n" +
            "  tai delete <model-id>\n" +
            "  tai preflight [model] [--auto|--cpu|--gpu]\n" +
            "  tai load [model] [--auto|--cpu|--gpu] [--fresh]\n" +
            "  tai unload\n" +
            "  tai keep-warm [model] [--minutes N] [--auto|--cpu|--gpu]\n" +
            "  tai cancel\n" +
            "  tai benchmark [model...] [--preset quick|standard] [--cpu|--gpu] [--compare] [--eagle] [--force]\n" +
            "  tai benchmark --results | --clear [model] | --skip-wait\n" +
            "  tai benchmark --native [model] [--gpu|--cpu] [--prefill N] [--decode N] [--runs N] [--force]\n" +
            "  tai transcribe <file.wav> [--model id] [--language xx] [--prompt \"words\"]\n" +
            "  tai speak [--voice Bruno|Hugo|Jasper|Rosie] [--speed N] [--out file.wav] [text]\n" +
            "  agent | tai speak [--whole|--stream]\n" +
            "  tai speak --stop\n" +
            "  tai image \"prompt\" [--model ID | --model-dir DIR] [--type sd15|taiyi|sana] [--out FILE.png] [--steps N]\n" +
            "             [--seed N] [--size WxH] [--cfg X] [--image IN.png] [--cpu] [--memory-mode 0|1|2]\n" +
            "  tai image --stop\n" +
            "  tai subject --image PHOTO --out MASK.png [--model ormbg|u2net|sam2-encoder] [--accelerator cpu|gpu|auto]\n" +
            "  tai subject --image PHOTO --model sam2-encoder [--accelerator cpu|gpu|auto]\n" +
            "  tai subject ... [--floor-mb N]   (for measuring: lowers the free-memory floor for this run)\n" +
            "  tai subject --stop\n" +
            "  tai layered [status]\n" +
            "  tai layered download\n" +
            "  tai layered cancel\n" +
            "  tai layered delete\n" +
            "  tai layered make --image PHOTO [--level 0-1] [--id ID]\n" +
            "  tai layered make --stop\n" +
            "  tai layered list\n" +
            "  tai layered remove ID\n" +
            "  tai layered tap ID X Y [--remove] [--out MASK.png] [--remake cpu|gpu]\n" +
            "  tai layered apply ID\n" +
            "  tai layered clear\n" +
            "  tai doctor\n" +
            "\n" +
            "On-device AI is authenticated through ~/.launcherctl and runs native AI in the isolated :tai_runtime process.\n" +
            "LiteRT-LM and MNN load in :tai_runtime after ABI/API/library/model/memory preflight.\n" +
            "MNN models route through the bundled MNN backend when supported by the installed APK.\n" +
            "GGUF/raw weight files are not supported by this APK.\n" +
            "Auto tries the GPU first and the CPU after a recorded GPU failure. Every load is sized to the memory\n" +
            "free at that moment: the context window shrinks to fit (down to 4096 tokens), and a load that\n" +
            "cannot fit is refused rather than started.\n" +
            "--fresh on tai load throws away the model's MNN mmap weight cache before loading, so it is\n" +
            "rebuilt from scratch instead of reused; use it if a loaded MNN model starts giving degenerate\n" +
            "replies (repeated characters, whatever the sampling settings).\n" +
            "tai benchmark runs bench v2 on each model, timed the same way for LiteRT-LM and MNN: a cold\n" +
            "load, then three tests that stand for real use. Chat asks an everyday question and times the\n" +
            "first token (starts replying in X s) and the writing speed (N tok/s over up to 320 tokens).\n" +
            "Long input pastes a build log of about 2000 tokens and asks for a two-sentence answer; the wait\n" +
            "for the first token is how long the phone takes to read a long page, and the process's peak\n" +
            "memory is sampled meanwhile. Sanity asks three questions with known answers and only shows\n" +
            "when one fails (Broken). Each model gets a one-word verdict: Smooth, Usable or Slow, from those\n" +
            "three figures. Quick runs each test once, standard twice (the median is kept), on the processor\n" +
            "an automatic load would pick; --compare runs the CPU and the GPU where the model supports\n" +
            "both. Each load goes through the usual preflight and memory budget, and a refusal skips that entry with\n" +
            "the reason. Results are kept in files/tai/benchmarks.json: --results prints the leaderboard,\n" +
            "--clear removes them (for one model when named). Chat requests are refused while a benchmark\n" +
            "runs; tai cancel stops it, keeping the phases that finished. A run refuses to start below 30%\n" +
            "battery (unless charging) or above LIGHT thermal status; while running, battery below 15% (and\n" +
            "not charging) or SEVERE+ thermal stops it, and MODERATE thermal pauses it until it recovers.\n" +
            "--force skips the start check only. A later model waits out a cool-down against the run's\n" +
            "starting thermal reading before it loads; --skip-wait ends that wait at once and marks the\n" +
            "next result \"warm start\". --native runs LiteRT-LM's own benchmark() instead (256 prefill/256\n" +
            "decode tokens, 3 runs; LiteRT-LM models only), the call Google AI Edge Gallery's Benchmark\n" +
            "screen uses, for comparing numbers with it.\n" +
            "tai transcribe runs the speech model voice input uses (Keyboard settings > Voice input > Speech\n" +
            "model) on a WAV file (16 kHz mono PCM16 preferred; other rates are resampled) or raw PCM16\n" +
            "16 kHz mono, on the CPU in :tai_runtime, never queued behind a chat generation. --prompt\n" +
            "gives Whisper a vocabulary line to bias towards (Parakeet has no prompt); --language forces\n" +
            "an ISO 639-1 code on multilingual Whisper models (the -en models always decode English,\n" +
            "Parakeet detects the language itself).\n" +
            "tai speak reads text aloud on the phone with the voice model (Model centre > Speech > Voice\n" +
            "output): the text from the command line or stdin, the voice and speed from the options or\n" +
            "On-device AI settings. Speech starts after the first sentence; Ctrl-C or tai speak --stop stops it.\n" +
            "--out file.wav saves the audio instead of playing it.\n" +
            "agent | tai speak speaks piped text sentence by sentence as the lines arrive (colour codes and\n" +
            "markdown marks are dropped); --whole collects everything first, --stream forces streaming.\n" +
            "tai image makes a picture from a text prompt with an MNN diffusion model (Stable Diffusion 1.5, Taiyi,\n" +
            "Sana), on the GPU through OpenCL unless --cpu. --model names an installed image model; --model-dir points at\n" +
            "a model folder directly (it needs tokenizer.mtok for Stable Diffusion/Taiyi; Taiyi must be said with --type).\n" +
            "The PNG is saved to --out (default ./tai-image-<time>.png). Stable Diffusion and Taiyi make 512x512 only;\n" +
            "Sana takes --size in multiples of 32 (256-2048), --cfg guidance and --image to edit a picture. The first\n" +
            "load on a phone tunes the GPU kernels and is slow; later loads reuse the cache. --memory-mode 1 is fastest\n" +
            "and keeps the model loaded, 2 balances, 0 saves memory; left out, the fastest mode that fits is used.\n" +
            "A run cannot be stopped part-way: Ctrl-C or tai image --stop throws the result away when it finishes.\n" +
            "OpenAI-compatible endpoints (default bind mode is localhost):\n" +
            "  /v1/models\n" +
            "  /v1/chat/completions\n" +
            "  /v1/completions\n" +
            "  /v1/embeddings\n" +
            "  /v1/tokenize\n" +
            "  /v1/audio/transcriptions\n" +
            "  /v1/audio/speech\n" +
            "  /v1/ai/images/generations\n" +
            "Ollama-compatible endpoints: /api/tags /api/chat /api/generate /api/embed /api/embeddings /api/show /api/ps /api/version\n" +
            "\n" +
            "Point OpenAI-compatible terminal tools at this host, e.g.:\n" +
            "  export OPENAI_BASE_URL=http://127.0.0.1:<port>/v1\n" +
            "  export OPENAI_API_KEY=<your-token>\n" +
            "The actual token is stored at ~/.launcherctl/token (do not echo it into shell history).\n" +
            "If token authentication is disabled in settings, any placeholder API key works on localhost.\n" +
            "\n" +
            "Security notes:\n" +
            "  LAN mode (opt-in via settings) exposes the API to your local network and always requires the token.\n" +
            "  /v1/embeddings is model-capability dependent. Not all models support embeddings.\n" +
            "  /v1/embeddings accepts input_type (\"query\" or \"document\", default \"document\"), an\n" +
            "  optional document title, dimensions (Matryoshka truncation) and encoding_format (\"float\"\n" +
            "  or \"base64\"). Each returned item reports tokens and truncated. /v1/tokenize returns\n" +
            "  {tokens: n} for {model, input} using the same tokenizer, with no task prefix applied.\n" +
            "  /v1/audio/speech speaks with the installed voice model: input, voice, speed, response_format wav|pcm.\n" +
            "  /v1/ai/images/generations makes an image: model or model_path, prompt, size, steps, seed, output, stream.\n" +
            "  Check /v1/models for capability metadata (for example, _backend and _capabilities per model).\n" +
            "\n" +
            "Use tai --json <command> for raw API JSON.\n" +
            "EOF\n" +
            "}\n" +
            "LAUNCHERCTL_DIR=\"$HOME/.launcherctl\"\n" +
            "TOKEN_FILE=\"$LAUNCHERCTL_DIR/token\"\n" +
            "ENDPOINT_FILE=\"$LAUNCHERCTL_DIR/endpoint\"\n" +
            "if [ ! -r \"$TOKEN_FILE\" ] || [ ! -r \"$ENDPOINT_FILE\" ]; then\n" +
            "  echo \"tai: missing $TOKEN_FILE or $ENDPOINT_FILE; start Trmx Launcher first\" >&2\n" +
            "  exit 1\n" +
            "fi\n" +
            "TOKEN=$(cat \"$TOKEN_FILE\")\n" +
            "BASE=$(sed -n '1p' \"$ENDPOINT_FILE\")\n" +
            "CURL_COMMON=\"--fail-with-body -sS --connect-timeout 2 --max-time 180\"\n" +
            "json_escape() { printf '%s' \"$1\" | sed 's/\\\\/\\\\\\\\/g; s/\"/\\\\\"/g'; }\n" +
            "post_json() {\n" +
            "  path=\"$1\"\n" +
            "  data=\"$2\"\n" +
            "  if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "    curl $CURL_COMMON -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" -H \"X-TAI-Output: text\" --data \"$data\" \"$BASE$path\"\n" +
            "  else\n" +
            "    curl $CURL_COMMON -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" --data \"$data\" \"$BASE$path\"\n" +
            "  fi\n" +
            "}\n" +
            "get_json() {\n" +
            "  path=\"$1\"\n" +
            "  if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "    curl $CURL_COMMON -H \"Authorization: Bearer $TOKEN\" -H \"X-TAI-Output: text\" \"$BASE$path\"\n" +
            "  else\n" +
            "    curl $CURL_COMMON -H \"Authorization: Bearer $TOKEN\" \"$BASE$path\"\n" +
            "  fi\n" +
            "}\n" +
            // A benchmark run does real generation for minutes across up to 10 runs; CURL_COMMON's
            // --max-time 180 is sized for status/load calls, not this one.
            "CURL_LONG=\"--fail-with-body -sS --connect-timeout 2 --max-time 1200\"\n" +
            "post_json_long() {\n" +
            "  path=\"$1\"\n" +
            "  data=\"$2\"\n" +
            "  if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "    curl $CURL_LONG -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" -H \"X-TAI-Output: text\" --data \"$data\" \"$BASE$path\"\n" +
            "  else\n" +
            "    curl $CURL_LONG -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" --data \"$data\" \"$BASE$path\"\n" +
            "  fi\n" +
            "}\n" +
            "OUTPUT_MODE=text\n" +
            "case \"${1:-}\" in\n" +
            "  --json|-j)\n" +
            "    OUTPUT_MODE=json\n" +
            "    shift || true\n" +
            "    ;;\n" +
            "esac\n" +
            "cmd=\"${1:-status}\"\n" +
            "shift || true\n" +
            "case \"$cmd\" in\n" +
            "  -h|--help|help)\n" +
            "    print_help\n" +
            "    ;;\n" +
            "  status)\n" +
            "    get_json /v1/ai/status\n" +
            "    ;;\n" +
            "  runtime)\n" +
            "    case \"${1:-}\" in\n" +
            "      --clear-history)\n" +
            "        if [ \"$OUTPUT_MODE\" = \"text\" ]; then set -- -H \"X-TAI-Output: text\"; else set --; fi\n" +
            "        curl $CURL_COMMON -X DELETE -H \"Authorization: Bearer $TOKEN\" \"$@\" \"$BASE/v1/ai/runtime/history\"\n" +
            "        exit $?\n" +
            "        ;;\n" +
            "      '') get_json /v1/ai/runtime ;;\n" +
            "      *) echo \"usage: tai runtime [--clear-history]\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  logs)\n" +
            "    lines=''; clear=''\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --lines) shift; [ \"$#\" -gt 0 ] || { echo \"usage: tai logs [--lines N] [--clear]\" >&2; exit 2; }; lines=\"$1\" ;;\n" +
            "        --clear) clear=1 ;;\n" +
            "        *) echo \"usage: tai logs [--lines N] [--clear]\" >&2; exit 2 ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    case \"$lines\" in *[!0-9]*) echo \"tai logs: --lines needs a number\" >&2; exit 2 ;; esac\n" +
            "    if [ -n \"$clear\" ]; then\n" +
            "      if [ \"$OUTPUT_MODE\" = \"text\" ]; then set -- -H \"X-TAI-Output: text\"; else set --; fi\n" +
            "      curl $CURL_COMMON -X DELETE -H \"Authorization: Bearer $TOKEN\" \"$@\" \"$BASE/v1/ai/logs\"\n" +
            "      exit $?\n" +
            "    fi\n" +
            "    get_json \"/v1/ai/logs?lines=${lines:-100}\"\n" +
            "    ;;\n" +
            "  models)\n" +
            "    get_json /v1/ai/models\n" +
            "    ;;\n" +
            "  import)\n" +
            "    [ \"$#\" -gt 0 ] || { echo \"usage: tai import <path> [model-id]\" >&2; exit 2; }\n" +
            "    path=$(json_escape \"$1\")\n" +
            "    model=\"${2:-}\"\n" +
            "    if [ -n \"$model\" ]; then model=$(json_escape \"$model\"); post_json /v1/ai/models/import \"{\\\"path\\\":\\\"$path\\\",\\\"modelId\\\":\\\"$model\\\"}\"; else post_json /v1/ai/models/import \"{\\\"path\\\":\\\"$path\\\"}\"; fi\n" +
            "    ;;\n" +
            "  download)\n" +
            "    [ \"$#\" -ge 3 ] || { echo \"usage: tai download <model-id> <https-url> --accept-terms\" >&2; exit 2; }\n" +
            "    model=$(json_escape \"$1\")\n" +
            "    url=$(json_escape \"$2\")\n" +
            "    [ \"${3:-}\" = \"--accept-terms\" ] || { echo \"tai download: pass --accept-terms after reviewing the provider license/terms\" >&2; exit 2; }\n" +
            "    post_json /v1/ai/models/download \"{\\\"modelId\\\":\\\"$model\\\",\\\"url\\\":\\\"$url\\\",\\\"acceptedTerms\\\":true}\"\n" +
            "    ;;\n" +
            "  downloads)\n" +
            "    get_json /v1/ai/models/downloads\n" +
            "    ;;\n" +
            "  download-cancel)\n" +
            "    [ \"$#\" -gt 0 ] || { echo \"usage: tai download-cancel <model-id>\" >&2; exit 2; }\n" +
            "    model=$(json_escape \"$1\")\n" +
            "    post_json /v1/ai/models/downloads/cancel \"{\\\"modelId\\\":\\\"$model\\\"}\"\n" +
            "    ;;\n" +
            "  download-pause)\n" +
            "    [ \"$#\" -gt 0 ] || { echo \"usage: tai download-pause <model-id>\" >&2; exit 2; }\n" +
            "    model=$(json_escape \"$1\")\n" +
            "    post_json /v1/ai/models/downloads/pause \"{\\\"modelId\\\":\\\"$model\\\"}\"\n" +
            "    ;;\n" +
            "  download-resume)\n" +
            "    [ \"$#\" -gt 0 ] || { echo \"usage: tai download-resume <model-id>\" >&2; exit 2; }\n" +
            "    model=$(json_escape \"$1\")\n" +
            "    post_json /v1/ai/models/downloads/resume \"{\\\"modelId\\\":\\\"$model\\\"}\"\n" +
            "    ;;\n" +
            "  download-now)\n" +
            "    [ \"$#\" -gt 0 ] || { echo \"usage: tai download-now <model-id>\" >&2; exit 2; }\n" +
            "    model=$(json_escape \"$1\")\n" +
            "    post_json /v1/ai/models/downloads/prioritize \"{\\\"modelId\\\":\\\"$model\\\"}\"\n" +
            "    ;;\n" +
            "  delete)\n" +
            "    [ \"$#\" -gt 0 ] || { echo \"usage: tai delete <model-id>\" >&2; exit 2; }\n" +
            "    model=$(json_escape \"$1\")\n" +
            "    post_json /v1/ai/models/delete \"{\\\"modelId\\\":\\\"$model\\\",\\\"confirm\\\":true}\"\n" +
            "    ;;\n" +
            "  preflight)\n" +
            "    model=\"\"\n" +
            "    accelerator=\"\"\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --auto) accelerator=auto ;;\n" +
            "        --cpu) accelerator=cpu ;;\n" +
            "        --gpu) accelerator=gpu ;;\n" +
            "        --*) echo \"usage: tai preflight [model] [--auto|--cpu|--gpu]\" >&2; exit 2 ;;\n" +
            "        *) [ -z \"$model\" ] || { echo \"usage: tai preflight [model] [--auto|--cpu|--gpu]\" >&2; exit 2; }; model=\"$1\" ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    accel_json=\"\"\n" +
            "    if [ -n \"$accelerator\" ]; then accel_json=\",\\\"accelerator\\\":\\\"$accelerator\\\"\"; fi\n" +
            "    if [ -n \"$model\" ]; then model_escaped=$(json_escape \"$model\"); post_json /v1/ai/runtime/preflight \"{\\\"model\\\":\\\"$model_escaped\\\"$accel_json}\"; elif [ -n \"$accelerator\" ]; then post_json /v1/ai/runtime/preflight \"{\\\"accelerator\\\":\\\"$accelerator\\\"}\"; else post_json /v1/ai/runtime/preflight '{}'; fi\n" +
            "    ;;\n" +
            "  load)\n" +
            "    model=\"\"\n" +
            "    accelerator=\"\"\n" +
            "    fresh=\"\"\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --auto) accelerator=auto ;;\n" +
            "        --cpu) accelerator=cpu ;;\n" +
            "        --gpu) accelerator=gpu ;;\n" +
            "        --fresh) fresh=1 ;;\n" +
            "        --*) echo \"usage: tai load [model] [--auto|--cpu|--gpu] [--fresh]\" >&2; exit 2 ;;\n" +
            "        *) [ -z \"$model\" ] || { echo \"usage: tai load [model] [--auto|--cpu|--gpu] [--fresh]\" >&2; exit 2; }; model=\"$1\" ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    body=\"{}\"\n" +
            "    sep=\"\"\n" +
            "    if [ -n \"$model\" ]; then model_escaped=$(json_escape \"$model\"); body=\"{\\\"model\\\":\\\"$model_escaped\\\"\"; sep=\",\"; fi\n" +
            "    if [ -n \"$accelerator\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"accelerator\\\":\\\"$accelerator\\\"\"; sep=\",\"; fi\n" +
            "    if [ -n \"$fresh\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body${sep}\\\"clearCache\\\":true\"; sep=\",\"; fi\n" +
            "    [ \"$body\" = \"{}\" ] || body=\"$body}\"\n" +
            "    post_json /v1/ai/runtime/load \"$body\"\n" +
            "    ;;\n" +
            "  unload)\n" +
            "    post_json /v1/ai/runtime/unload '{}'\n" +
            "    ;;\n" +
            "  keep-warm)\n" +
            "    model=\"\"\n" +
            "    minutes=\"\"\n" +
            "    accelerator=\"\"\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --minutes) shift; [ \"$#\" -gt 0 ] || { echo \"usage: tai keep-warm [model] [--minutes N] [--auto|--cpu|--gpu]\" >&2; exit 2; }; minutes=\"$1\" ;;\n" +
            "        --auto) accelerator=auto ;;\n" +
            "        --cpu) accelerator=cpu ;;\n" +
            "        --gpu) accelerator=gpu ;;\n" +
            "        --*) echo \"usage: tai keep-warm [model] [--minutes N] [--auto|--cpu|--gpu]\" >&2; exit 2 ;;\n" +
            "        *) [ -z \"$model\" ] || { echo \"usage: tai keep-warm [model] [--minutes N] [--auto|--cpu|--gpu]\" >&2; exit 2; }; model=\"$1\" ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    body=\"{}\"\n" +
            "    sep=\"\"\n" +
            "    if [ -n \"$model\" ]; then model_escaped=$(json_escape \"$model\"); body=\"{\\\"model\\\":\\\"$model_escaped\\\"\"; sep=\",\"; fi\n" +
            "    if [ -n \"$minutes\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"minutes\\\":$minutes\"; sep=\",\"; fi\n" +
            "    if [ -n \"$accelerator\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"accelerator\\\":\\\"$accelerator\\\"\"; sep=\",\"; fi\n" +
            "    [ \"$body\" = \"{}\" ] || body=\"$body}\"\n" +
            "    post_json /v1/ai/runtime/keep-warm \"$body\"\n" +
            "    ;;\n" +
            "  cancel)\n" +
            "    post_json /v1/ai/runtime/cancel '{}'\n" +
            "    ;;\n" +
            "  benchmark)\n" +
            "    usage_benchmark() { echo \"usage: tai benchmark [model...] [--preset quick|standard] [--cpu|--gpu] [--compare] [--eagle] [--force] | --results | --clear [model] | --skip-wait | --native [model] [--gpu|--cpu] [--prefill N] [--decode N] [--runs N] [--force]\" >&2; exit 2; }\n" +
            "    if [ \"${1:-}\" = \"--native\" ]; then\n" +
            "      # The old path: LiteRT-LM's own benchmark(), kept so its numbers can be set against bench v2's.\n" +
            "      shift\n" +
            "      model=\"\"\n" +
            "      accelerator=\"\"\n" +
            "      prefill=\"\"\n" +
            "      decode=\"\"\n" +
            "      runs=\"\"\n" +
            "      force=\"\"\n" +
            "      while [ \"$#\" -gt 0 ]; do\n" +
            "        case \"$1\" in\n" +
            "          --gpu) accelerator=gpu ;;\n" +
            "          --cpu) accelerator=cpu ;;\n" +
            "          --prefill) shift; [ \"$#\" -gt 0 ] || usage_benchmark; prefill=\"$1\" ;;\n" +
            "          --decode) shift; [ \"$#\" -gt 0 ] || usage_benchmark; decode=\"$1\" ;;\n" +
            "          --runs) shift; [ \"$#\" -gt 0 ] || usage_benchmark; runs=\"$1\" ;;\n" +
            "          --force) force=true ;;\n" +
            "          --*) usage_benchmark ;;\n" +
            "          *) [ -z \"$model\" ] || usage_benchmark; model=\"$1\" ;;\n" +
            "        esac\n" +
            "        shift\n" +
            "      done\n" +
            "      body=\"{}\"\n" +
            "      sep=\"\"\n" +
            "      if [ -n \"$model\" ]; then model_escaped=$(json_escape \"$model\"); body=\"{\\\"model\\\":\\\"$model_escaped\\\"\"; sep=\",\"; fi\n" +
            "      if [ -n \"$accelerator\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"accelerator\\\":\\\"$accelerator\\\"\"; sep=\",\"; fi\n" +
            "      if [ -n \"$prefill\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"prefillTokens\\\":$prefill\"; sep=\",\"; fi\n" +
            "      if [ -n \"$decode\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"decodeTokens\\\":$decode\"; sep=\",\"; fi\n" +
            "      if [ -n \"$runs\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"runs\\\":$runs\"; sep=\",\"; fi\n" +
            "      if [ -n \"$force\" ]; then [ \"$body\" = \"{}\" ] && { body=\"{\"; sep=\"\"; }; body=\"$body$sep\\\"force\\\":true\"; sep=\",\"; fi\n" +
            "      [ \"$body\" = \"{}\" ] || body=\"$body}\"\n" +
            "      post_json_long /v1/ai/runtime/benchmark \"$body\"\n" +
            "      exit $?\n" +
            "    fi\n" +
            "    models=\"\"\n" +
            "    first_model=\"\"\n" +
            "    preset=\"\"\n" +
            "    processors=\"\"\n" +
            "    compare=\"\"\n" +
            "    eagle=\"\"\n" +
            "    force=\"\"\n" +
            "    results=\"\"\n" +
            "    clear=\"\"\n" +
            "    skip_wait=\"\"\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --preset) shift; [ \"$#\" -gt 0 ] || usage_benchmark; preset=\"$1\" ;;\n" +
            "        --quick|--standard) preset=\"${1#--}\" ;;\n" +
            "        --cpu) processors=\"$processors,\\\"cpu\\\"\" ;;\n" +
            "        --gpu) processors=\"$processors,\\\"gpu\\\"\" ;;\n" +
            "        --compare) compare=true ;;\n" +
            "        --eagle) eagle=true ;;\n" +
            "        --force) force=true ;;\n" +
            "        --results) results=true ;;\n" +
            "        --clear) clear=true ;;\n" +
            "        --skip-wait) skip_wait=true ;;\n" +
            "        --*) usage_benchmark ;;\n" +
            "        *) model_escaped=$(json_escape \"$1\"); [ -n \"$first_model\" ] || first_model=\"$model_escaped\"; models=\"$models,\\\"$model_escaped\\\"\" ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    case \"$preset\" in ''|quick|standard) ;; *) usage_benchmark ;; esac\n" +
            "    if [ -n \"$results\" ]; then\n" +
            "      get_json /v1/ai/benchmarks\n" +
            "      exit $?\n" +
            "    fi\n" +
            "    if [ -n \"$clear\" ]; then\n" +
            "      if [ -n \"$first_model\" ]; then body=\"{\\\"modelId\\\":\\\"$first_model\\\"}\"; else body='{}'; fi\n" +
            "      if [ \"$OUTPUT_MODE\" = \"text\" ]; then set -- -H \"X-TAI-Output: text\"; else set --; fi\n" +
            "      curl $CURL_COMMON -X DELETE -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" \"$@\" --data \"$body\" \"$BASE/v1/ai/benchmarks\"\n" +
            "      exit $?\n" +
            "    fi\n" +
            "    if [ -n \"$skip_wait\" ]; then\n" +
            "      post_json /v1/ai/benchmarks/skip-wait '{}'\n" +
            "      exit $?\n" +
            "    fi\n" +
            "    body=\"{\\\"preset\\\":\\\"${preset:-standard}\\\"\"\n" +
            "    [ -z \"$models\" ] || body=\"$body,\\\"models\\\":[${models#,}]\"\n" +
            "    [ -z \"$processors\" ] || body=\"$body,\\\"processors\\\":[${processors#,}]\"\n" +
            "    [ -z \"$compare\" ] || body=\"$body,\\\"compare\\\":true\"\n" +
            "    [ -z \"$eagle\" ] || body=\"$body,\\\"eagle\\\":true\"\n" +
            "    [ -z \"$force\" ] || body=\"$body,\\\"force\\\":true\"\n" +
            "    # A standard run over several models can take a good while; the stream keeps the\n" +
            "    # connection alive with a line per phase. Ctrl-C stops the runtime too, not just this command.\n" +
            "    CURL_BENCH=\"--fail-with-body -sS --connect-timeout 2 --max-time 14400\"\n" +
            "    trap 'post_json /v1/ai/runtime/cancel \"{}\" >/dev/null 2>&1; exit 130' INT TERM\n" +
            "    if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "      body=\"$body,\\\"stream\\\":true}\"\n" +
            "      set -- -N -H \"X-TAI-Output: text\"\n" +
            "    else\n" +
            "      body=\"$body}\"\n" +
            "      set --\n" +
            "    fi\n" +
            "    if curl $CURL_BENCH -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" \"$@\" --data \"$body\" \"$BASE/v1/ai/benchmarks/run\"; then rc=0; else rc=$?; fi\n" +
            "    trap - INT TERM\n" +
            "    exit \"$rc\"\n" +
            "    ;;\n" +
            "  transcribe)\n" +
            "    file=\"\"\n" +
            "    model=\"\"\n" +
            "    language=\"\"\n" +
            "    prompt=\"\"\n" +
            "    usage_transcribe() { echo \"usage: tai transcribe <file.wav> [--model id] [--language xx] [--prompt words]\" >&2; exit 2; }\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --model) shift; [ \"$#\" -gt 0 ] || usage_transcribe; model=\"$1\" ;;\n" +
            "        --language) shift; [ \"$#\" -gt 0 ] || usage_transcribe; language=\"$1\" ;;\n" +
            "        --prompt) shift; [ \"$#\" -gt 0 ] || usage_transcribe; prompt=\"$1\" ;;\n" +
            "        --*) usage_transcribe ;;\n" +
            "        *) [ -z \"$file\" ] || usage_transcribe; file=\"$1\" ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    [ -n \"$file\" ] || usage_transcribe\n" +
            "    [ -r \"$file\" ] || { echo \"tai transcribe: cannot read $file\" >&2; exit 1; }\n" +
            // The audio goes up as multipart/form-data, the OpenAI shape, so the same route serves
            // curl, OpenAI clients and this script; text mode asks for the bare transcript.
            "    set -- -F \"file=@$file\"\n" +
            "    [ -z \"$model\" ] || set -- \"$@\" -F \"model=$model\"\n" +
            "    [ -z \"$language\" ] || set -- \"$@\" -F \"language=$language\"\n" +
            "    [ -z \"$prompt\" ] || set -- \"$@\" -F \"prompt=$prompt\"\n" +
            "    if [ \"$OUTPUT_MODE\" = \"text\" ]; then set -- \"$@\" -F \"response_format=text\" -H \"X-TAI-Output: text\"; fi\n" +
            "    curl $CURL_COMMON -X POST -H \"Authorization: Bearer $TOKEN\" \"$@\" \"$BASE/v1/audio/transcriptions\"\n" +
            "    ;;\n" +
            "  speak)\n" +
            "    voice=\"\"\n" +
            "    speed=\"\"\n" +
            "    model=\"\"\n" +
            "    out=\"\"\n" +
            "    stream=0\n" +
            "    whole=0\n" +
            "    usage_speak() { echo \"usage: tai speak [--voice Bruno|Hugo|Jasper|Rosie] [--speed N] [--out file.wav] [--whole|--stream] [text...]  (reads stdin when no text is given and speaks piped lines as they arrive; tai speak --stop stops)\" >&2; exit 2; }\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --voice) shift; [ \"$#\" -gt 0 ] || usage_speak; voice=\"$1\" ;;\n" +
            "        --speed) shift; [ \"$#\" -gt 0 ] || usage_speak; speed=\"$1\" ;;\n" +
            "        --model) shift; [ \"$#\" -gt 0 ] || usage_speak; model=\"$1\" ;;\n" +
            "        --out|-o) shift; [ \"$#\" -gt 0 ] || usage_speak; out=\"$1\" ;;\n" +
            "        --stream) stream=1 ;;\n" +
            "        --whole) whole=1 ;;\n" +
            "        --stop) post_json /v1/ai/speak/stop '{}'; exit $? ;;\n" +
            "        --) shift; break ;;\n" +
            "        -*) usage_speak ;;\n" +
            "        *) break ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    case \"$voice$model\" in *[!A-Za-z0-9._-]*) echo \"tai speak: voice and model are plain names\" >&2; exit 2 ;; esac\n" +
            "    case \"$speed\" in *[!0-9.]*) echo \"tai speak: --speed takes a number such as 1.2\" >&2; exit 2 ;; esac\n" +
            "    # The text goes up as a plain-text body, so it never has to be escaped into JSON; the options\n" +
            "    # ride as query parameters.\n" +
            "    query=\"\"\n" +
            "    add_query() { if [ -z \"$query\" ]; then query=\"?$1\"; else query=\"$query&$1\"; fi; }\n" +
            "    [ -z \"$voice\" ] || add_query \"voice=$voice\"\n" +
            "    [ -z \"$speed\" ] || add_query \"speed=$speed\"\n" +
            "    [ -z \"$model\" ] || add_query \"model=$model\"\n" +
            "    [ -z \"$out\" ] || add_query \"format=wav\"\n" +
            "    CURL_SPEAK=\"--fail-with-body -sS --connect-timeout 2 --max-time 3600\"\n" +
            "    # Piped input is spoken as it arrives; --whole collects it first, --out needs the whole text.\n" +
            "    if [ \"$stream\" = \"1\" ]; then\n" +
            "      { [ \"$whole\" = \"0\" ] && [ -z \"$out\" ] && [ \"$#\" -eq 0 ]; } || usage_speak\n" +
            "    elif [ \"$whole\" = \"0\" ] && [ -z \"$out\" ] && [ \"$#\" -eq 0 ] && [ ! -t 0 ]; then\n" +
            "      stream=1\n" +
            "    fi\n" +
            "    if [ \"$stream\" = \"1\" ]; then\n" +
            "      # One line in, sentences out: drop colour codes and carriage returns, drop markdown marks that\n" +
            "      # would be read aloud, collapse spaces, then break after . ! ? (and closing quotes or brackets).\n" +
            "      speak_sed='s/\\r//g\n" +
            "s/\\x1b\\][^\\x07]*(\\x07|\\x1b\\\\)//g\n" +
            "s/\\x1b\\[[0-9;:?<>=! ]*[A-Za-z@]//g\n" +
            "s/\\x1b.//g\n" +
            "s/\\*\\*//g\n" +
            "s/__//g\n" +
            "s/`//g\n" +
            "s/[[:space:]]+/ /g\n" +
            "s/^ //\n" +
            "s/ $//\n" +
            "s/^#+ +//\n" +
            "s/^[-*+>] +//\n" +
            "s/^([0-9]+)[.)] +/\\1, /\n" +
            "s/([.!?][]\\x22\\x27)]*) /\\1\\n/g'\n" +
            "      trap 'post_json /v1/ai/speak/stop \"{}\" >/dev/null 2>&1; exit 130' INT TERM\n" +
            "      if [ \"$OUTPUT_MODE\" = \"text\" ]; then set -- -H \"X-TAI-Output: text\"; else set --; fi\n" +
            "      while IFS= read -r line || [ -n \"$line\" ]; do\n" +
            "        parts=$(printf '%s\\n' \"$line\" | sed -E -e \"$speak_sed\") || parts=\"\"\n" +
            "        while IFS= read -r sentence || [ -n \"$sentence\" ]; do\n" +
            "          case \"$sentence\" in *[[:alnum:]]*) ;; *) continue ;; esac\n" +
            "          # Each request returns once its sentence has been heard, which keeps the order.\n" +
            "          if body=$(printf '%s' \"$sentence\" | curl $CURL_SPEAK -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: text/plain; charset=utf-8\" \"$@\" --data-binary @- \"$BASE/v1/ai/speak$query\"); then\n" +
            "            :\n" +
            "          else\n" +
            "            rc=$?\n" +
            "            printf '%s\\n' \"$body\" >&2\n" +
            "            trap - INT TERM\n" +
            "            exit \"$rc\"\n" +
            "          fi\n" +
            "        done <<SPEAK_EOF\n" +
            "$parts\n" +
            "SPEAK_EOF\n" +
            "      done\n" +
            "      trap - INT TERM\n" +
            "      exit 0\n" +
            "    fi\n" +
            "    tmp=$(mktemp \"${TMPDIR:-$HOME}/tai-speak.XXXXXX\") || exit 1\n" +
            "    if [ \"$#\" -gt 0 ]; then printf '%s' \"$*\" > \"$tmp\"; else cat > \"$tmp\"; fi\n" +
            "    [ -s \"$tmp\" ] || { rm -f \"$tmp\"; usage_speak; }\n" +
            "    if [ -n \"$out\" ]; then\n" +
            "      if curl $CURL_SPEAK -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: text/plain; charset=utf-8\" --data-binary \"@$tmp\" -o \"$out.part\" \"$BASE/v1/ai/speak$query\"; then\n" +
            "        mv -f \"$out.part\" \"$out\"\n" +
            "        rm -f \"$tmp\"\n" +
            "        [ \"$OUTPUT_MODE\" = \"json\" ] && printf '{\"ok\":true,\"file\":\"%s\"}\\n' \"$out\" || echo \"Saved $out\"\n" +
            "        exit 0\n" +
            "      fi\n" +
            "      rc=$?\n" +
            "      cat \"$out.part\" >&2 2>/dev/null || true\n" +
            "      echo >&2\n" +
            "      rm -f \"$out.part\" \"$tmp\"\n" +
            "      exit \"$rc\"\n" +
            "    fi\n" +
            "    # Ctrl-C stops the voice too, not just this command.\n" +
            "    trap 'post_json /v1/ai/speak/stop \"{}\" >/dev/null 2>&1; rm -f \"$tmp\"; exit 130' INT TERM\n" +
            "    if [ \"$OUTPUT_MODE\" = \"text\" ]; then set -- -H \"X-TAI-Output: text\"; else set --; fi\n" +
            "    if curl $CURL_SPEAK -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: text/plain; charset=utf-8\" \"$@\" --data-binary \"@$tmp\" \"$BASE/v1/ai/speak$query\"; then rc=0; else rc=$?; fi\n" +
            "    trap - INT TERM\n" +
            "    rm -f \"$tmp\"\n" +
            "    exit \"$rc\"\n" +
            "    ;;\n" +
            "  image)\n" +
            "    model=\"\"\n" +
            "    model_dir=\"\"\n" +
            "    model_type=\"\"\n" +
            "    out=\"\"\n" +
            "    steps=\"\"\n" +
            "    seed=\"\"\n" +
            "    size=\"\"\n" +
            "    cfg=\"\"\n" +
            "    input=\"\"\n" +
            "    backend=\"\"\n" +
            "    memory_mode=\"\"\n" +
            "    usage_image() { echo \"usage: tai image \\\"prompt\\\" [--model ID | --model-dir DIR] [--type sd15|taiyi|sana] [--out FILE.png] [--steps N] [--seed N] [--size WxH] [--cfg X] [--image IN.png] [--cpu] [--memory-mode 0|1|2]  (reads the prompt from stdin when none is given; tai image --stop cancels)\" >&2; exit 2; }\n" +
            "    abs_path() { case \"$1\" in /*) printf '%s' \"$1\" ;; *) printf '%s/%s' \"$(pwd)\" \"$1\" ;; esac; }\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --model) shift; [ \"$#\" -gt 0 ] || usage_image; model=\"$1\" ;;\n" +
            "        --model-dir) shift; [ \"$#\" -gt 0 ] || usage_image; model_dir=$(abs_path \"$1\") ;;\n" +
            "        --type) shift; [ \"$#\" -gt 0 ] || usage_image; model_type=\"$1\" ;;\n" +
            "        --out|-o) shift; [ \"$#\" -gt 0 ] || usage_image; out=$(abs_path \"$1\") ;;\n" +
            "        --steps) shift; [ \"$#\" -gt 0 ] || usage_image; steps=\"$1\" ;;\n" +
            "        --seed) shift; [ \"$#\" -gt 0 ] || usage_image; seed=\"$1\" ;;\n" +
            "        --size) shift; [ \"$#\" -gt 0 ] || usage_image; size=\"$1\" ;;\n" +
            "        --cfg) shift; [ \"$#\" -gt 0 ] || usage_image; cfg=\"$1\" ;;\n" +
            "        --image) shift; [ \"$#\" -gt 0 ] || usage_image; input=$(abs_path \"$1\") ;;\n" +
            "        --cpu) backend=cpu ;;\n" +
            "        --memory-mode) shift; [ \"$#\" -gt 0 ] || usage_image; memory_mode=\"$1\" ;;\n" +
            "        --stop) post_json /v1/ai/images/cancel '{}'; exit $? ;;\n" +
            "        --) shift; break ;;\n" +
            "        -*) usage_image ;;\n" +
            "        *) break ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    case \"$steps$seed$memory_mode\" in *[!0-9-]*) echo \"tai image: --steps, --seed and --memory-mode take whole numbers\" >&2; exit 2 ;; esac\n" +
            "    case \"$cfg\" in *[!0-9.]*) echo \"tai image: --cfg takes a number such as 4.5\" >&2; exit 2 ;; esac\n" +
            "    case \"$size\" in ''|[0-9]*x[0-9]*) ;; *) echo \"tai image: --size looks like 512x512\" >&2; exit 2 ;; esac\n" +
            "    case \"$model_type\" in ''|sd15|taiyi|sana) ;; *) echo \"tai image: --type is sd15, taiyi or sana\" >&2; exit 2 ;; esac\n" +
            "    case \"$memory_mode\" in ''|0|1|2) ;; *) echo \"tai image: --memory-mode is 0, 1 or 2\" >&2; exit 2 ;; esac\n" +
            "    if [ \"$#\" -gt 0 ]; then prompt=\"$*\"; else prompt=$(cat); fi\n" +
            "    prompt=$(printf '%s' \"$prompt\" | tr '\\n\\t' '  ')\n" +
            "    [ -n \"$prompt\" ] || usage_image\n" +
            "    [ -z \"$model\" ] || [ -z \"$model_dir\" ] || { echo \"tai image: give --model or --model-dir, not both\" >&2; exit 2; }\n" +
            "    [ -n \"$model$model_dir\" ] || { echo \"tai image: name a model with --model ID, or a folder with --model-dir DIR\" >&2; exit 2; }\n" +
            "    [ -n \"$out\" ] || out=\"$(pwd)/tai-image-$(date +%Y%m%d-%H%M%S).png\"\n" +
            "    body=\"{\\\"prompt\\\":\\\"$(json_escape \"$prompt\")\\\",\\\"output\\\":\\\"$(json_escape \"$out\")\\\"\"\n" +
            "    [ -z \"$model\" ] || body=\"$body,\\\"model\\\":\\\"$(json_escape \"$model\")\\\"\"\n" +
            "    [ -z \"$model_dir\" ] || body=\"$body,\\\"model_path\\\":\\\"$(json_escape \"$model_dir\")\\\"\"\n" +
            "    [ -z \"$model_type\" ] || body=\"$body,\\\"model_type\\\":\\\"$model_type\\\"\"\n" +
            "    [ -z \"$steps\" ] || body=\"$body,\\\"steps\\\":$steps\"\n" +
            "    [ -z \"$seed\" ] || body=\"$body,\\\"seed\\\":$seed\"\n" +
            "    [ -z \"$size\" ] || body=\"$body,\\\"size\\\":\\\"$size\\\"\"\n" +
            "    [ -z \"$cfg\" ] || body=\"$body,\\\"cfg_scale\\\":$cfg\"\n" +
            "    [ -z \"$input\" ] || body=\"$body,\\\"image\\\":\\\"$(json_escape \"$input\")\\\"\"\n" +
            "    [ -z \"$backend\" ] || body=\"$body,\\\"backend\\\":\\\"$backend\\\"\"\n" +
            "    [ -z \"$memory_mode\" ] || body=\"$body,\\\"memory_mode\\\":$memory_mode\"\n" +
            "    # A run lasts from seconds to minutes (the first OpenCL load tunes its kernels). The engine cannot\n" +
            "    # stop mid-run: Ctrl-C asks the runtime to discard the result and this command leaves at once.\n" +
            "    CURL_IMAGE=\"--fail-with-body -sS --connect-timeout 2 --max-time 7200\"\n" +
            "    trap 'post_json /v1/ai/images/cancel \"{}\" >/dev/null 2>&1; exit 130' INT TERM\n" +
            "    if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "      marker=$(mktemp \"${TMPDIR:-$HOME}/tai-image.XXXXXX\") || exit 1\n" +
            "      body=\"$body,\\\"stream\\\":true}\"\n" +
            "      curl $CURL_IMAGE -N -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" -H \"X-TAI-Output: text\" --data \"$body\" \"$BASE/v1/ai/images/generations\" 2>&1 | while IFS= read -r line; do\n" +
            "        case \"$line\" in\n" +
            "          \"progress \"*) printf '\\rGenerating... %s%%' \"${line#progress }\" >&2 ;;\n" +
            "          \"done \"*) printf '\\n' >&2; printf 'Saved %s\\n' \"${line#done }\"; echo ok > \"$marker\" ;;\n" +
            "          \"info \"*) ;;\n" +
            "          \"error \"*) printf '\\n' >&2; echo \"tai image: ${line#error }\" >&2 ;;\n" +
            "          *) [ -z \"$line\" ] || echo \"tai image: $line\" >&2 ;;\n" +
            "        esac\n" +
            "      done\n" +
            "      if [ -s \"$marker\" ]; then rc=0; else rc=1; fi\n" +
            "      rm -f \"$marker\"\n" +
            "    else\n" +
            "      body=\"$body}\"\n" +
            "      if curl $CURL_IMAGE -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" --data \"$body\" \"$BASE/v1/ai/images/generations\"; then rc=0; else rc=$?; fi\n" +
            "    fi\n" +
            "    trap - INT TERM\n" +
            "    exit \"$rc\"\n" +
            "    ;;\n" +
            "  subject)\n" +
            "    photo=\"\"\n" +
            "    out=\"\"\n" +
            "    accel=\"\"\n" +
            "    model=\"\"\n" +
            "    floor=\"\"\n" +
            "    usage_subject() { echo \"usage: tai subject --image PHOTO --out MASK.png [--model ormbg|u2net|sam2-encoder] [--accelerator cpu|gpu|auto]  (downloads the model first when it is missing; without --model the phone chooses; --out is not needed for sam2-encoder; tai subject --stop cancels)\" >&2; exit 2; }\n" +
            "    abs_path() { case \"$1\" in /*) printf '%s' \"$1\" ;; *) printf '%s/%s' \"$(pwd)\" \"$1\" ;; esac; }\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --image) shift; [ \"$#\" -gt 0 ] || usage_subject; photo=$(abs_path \"$1\") ;;\n" +
            "        --out|-o) shift; [ \"$#\" -gt 0 ] || usage_subject; out=$(abs_path \"$1\") ;;\n" +
            "        --accelerator) shift; [ \"$#\" -gt 0 ] || usage_subject; accel=\"$1\" ;;\n" +
            "        --model) shift; [ \"$#\" -gt 0 ] || usage_subject; model=\"$1\" ;;\n" +
            "        --floor-mb) shift; [ \"$#\" -gt 0 ] || usage_subject; floor=\"$1\" ;;\n" +
            "        --cpu) accel=cpu ;;\n" +
            "        --gpu) accel=gpu ;;\n" +
            "        --auto) accel=auto ;;\n" +
            "        --stop) post_json /v1/ai/subject/cancel '{}'; exit $? ;;\n" +
            "        *) usage_subject ;;\n" +
            "      esac\n" +
            "      shift\n" +
            "    done\n" +
            "    case \"$accel\" in \"\"|cpu|gpu|auto) ;; *) echo \"tai subject: --accelerator is cpu, gpu or auto\" >&2; exit 2 ;; esac\n" +
            "    case \"$model\" in \"\"|ormbg|u2net|sam2-encoder) ;; *) echo \"tai subject: --model is ormbg, u2net or sam2-encoder\" >&2; exit 2 ;; esac\n" +
            "    { [ -n \"$photo\" ] && { [ -n \"$out\" ] || [ \"$model\" = \"sam2-encoder\" ]; }; } || usage_subject\n" +
            "    [ -f \"$photo\" ] || { echo \"tai subject: no such photo: $photo\" >&2; exit 2; }\n" +
            "    body=\"{\\\"photo\\\":\\\"$(json_escape \"$photo\")\\\"\"\n" +
            "    [ -z \"$accel\" ] || body=\"$body,\\\"accelerator\\\":\\\"$accel\\\"\"\n" +
            "    [ -z \"$out\" ] || body=\"$body,\\\"output\\\":\\\"$(json_escape \"$out\")\\\"\"\n" +
            "    [ -z \"$model\" ] || body=\"$body,\\\"model\\\":\\\"$model\\\"\"\n" +
            "    [ -z \"$floor\" ] || body=\"$body,\\\"floorMb\\\":\\\"$(json_escape \"$floor\")\\\"\"\n" +
            "    # The first run downloads the model (on mobile data too); a run lasts seconds to minutes. Ctrl-C\n" +
            "    # asks the runtime to stop the download or the run and this command leaves at once.\n" +
            "    CURL_SUBJECT=\"--fail-with-body -sS --connect-timeout 2 --max-time 7200\"\n" +
            "    trap 'post_json /v1/ai/subject/cancel \"{}\" >/dev/null 2>&1; exit 130' INT TERM\n" +
            "    if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "      marker=$(mktemp \"${TMPDIR:-$HOME}/tai-subject.XXXXXX\") || exit 1\n" +
            "      body=\"$body,\\\"stream\\\":true}\"\n" +
            "      curl $CURL_SUBJECT -N -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" -H \"X-TAI-Output: text\" --data \"$body\" \"$BASE/v1/ai/subject\" 2>&1 | while IFS= read -r line; do\n" +
            "        case \"$line\" in\n" +
            "          \"download \"*) printf '\\rDownloading the subject model... %s%%' \"${line#download }\" >&2 ;;\n" +
            "          \"stage \"*) rest=\"${line#stage }\"; printf '\\r%s... %s%%   ' \"${rest% *}\" \"${rest##* }\" >&2 ;;\n" +
            "          \"done \"*) printf '\\n' >&2; printf 'Saved %s\\n' \"${line#done }\"; echo ok > \"$marker\" ;;\n" +
            "          \"timed \"*) printf '\\n' >&2; echo \"Timing only: no mask was written\"; echo ok > \"$marker\" ;;\n" +
            "          \"measure \"*) echo \"${line#measure }\" ;;\n" +
            "          \"error \"*) printf '\\n' >&2; echo \"tai subject: ${line#error }\" >&2 ;;\n" +
            "          *) [ -z \"$line\" ] || echo \"tai subject: $line\" >&2 ;;\n" +
            "        esac\n" +
            "      done\n" +
            "      if [ -s \"$marker\" ]; then rc=0; else rc=1; fi\n" +
            "      rm -f \"$marker\"\n" +
            "    else\n" +
            "      body=\"$body}\"\n" +
            "      if resp=$(curl $CURL_SUBJECT -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" --data \"$body\" \"$BASE/v1/ai/subject\"); then rc=0; else rc=$?; fi\n" +
            "      printf '%s\\n' \"$resp\"\n" +
            "      if [ \"$rc\" -eq 0 ]; then case \"$resp\" in *'\"ok\":true'*) ;; *) rc=1 ;; esac; fi\n" +
            "    fi\n" +
            "    trap - INT TERM\n" +
            "    exit \"$rc\"\n" +
            "    ;;\n" +
            "  layered)\n" +
            "    sub=\"${1:-status}\"\n" +
            "    [ \"$#\" -eq 0 ] || shift\n" +
            "    usage_layered() { echo \"usage: tai layered [status|download|cancel|delete|list|remove ID|apply ID|clear|tap ID X Y [--remove] [--out MASK.png] [--remake cpu|gpu]|make --image PHOTO [--level 0-1] [--id ID]|make --stop]  (download fetches the whole set of models a Layered photo needs, mobile data allowed; delete removes the subject and tap-to-choose models, not the depth model; make turns a photo into a Layered photo and prints its id and folder, --id retries a failed make; list shows the made ones, remove deletes one, apply makes one the wallpaper, clear draws the plain photo again; tap runs one tap of choosing what is in front, X and Y from 0 to 1, and prints its scores and times without saving it, --out writes its mask)\" >&2; exit 2; }\n" +
            "    case \"$sub\" in make|remove|apply|tap) ;; *) [ \"$#\" -eq 0 ] || usage_layered ;; esac\n" +
            "    case \"$sub\" in\n" +
            "      status) get_json /v1/ai/layered ;;\n" +
            "      cancel) post_json /v1/ai/layered/cancel '{}' ;;\n" +
            "      delete) post_json /v1/ai/layered/delete '{}' ;;\n" +
            "      list) get_json /v1/ai/layered/photos ;;\n" +
            "      clear) post_json /v1/ai/layered/clear '{}' ;;\n" +
            "      apply)\n" +
            "        [ \"$#\" -eq 1 ] || usage_layered\n" +
            "        post_json /v1/ai/layered/apply \"{\\\"id\\\":\\\"$(json_escape \"$1\")\\\"}\"\n" +
            "        ;;\n" +
            "      tap)\n" +
            "        [ \"$#\" -ge 3 ] || usage_layered\n" +
            "        tap_id=\"$1\"; tap_x=\"$2\"; tap_y=\"$3\"; shift 3\n" +
            "        tap_add=true\n" +
            "        tap_out=\"\"\n" +
            "        tap_remake=\"\"\n" +
            "        while [ \"$#\" -gt 0 ]; do\n" +
            "          case \"$1\" in\n" +
            "            --remove) tap_add=false ;;\n" +
            "            --out) shift; [ \"$#\" -gt 0 ] || usage_layered; case \"$1\" in /*) tap_out=\"$1\" ;; *) tap_out=\"$(pwd)/$1\" ;; esac ;;\n" +
            "            --remake) shift; [ \"$#\" -gt 0 ] || usage_layered; case \"$1\" in cpu|gpu) tap_remake=\"$1\" ;; *) usage_layered ;; esac ;;\n" +
            "            *) usage_layered ;;\n" +
            "          esac\n" +
            "          shift\n" +
            "        done\n" +
            "        for tap_v in \"$tap_x\" \"$tap_y\"; do\n" +
            "          case \"$tap_v\" in *[!0-9.]*|\"\") echo \"tai layered: X and Y are numbers from 0 to 1 across the photo\" >&2; exit 2 ;; esac\n" +
            "          case \"$tap_v\" in [01]|0.[0-9]*|1.0*) ;; *) echo \"tai layered: X and Y are numbers from 0 to 1 across the photo\" >&2; exit 2 ;; esac\n" +
            "        done\n" +
            "        body=\"{\\\"id\\\":\\\"$(json_escape \"$tap_id\")\\\",\\\"x\\\":$tap_x,\\\"y\\\":$tap_y,\\\"add\\\":$tap_add\"\n" +
            "        [ -z \"$tap_out\" ] || body=\"$body,\\\"out\\\":\\\"$(json_escape \"$tap_out\")\\\"\"\n" +
            "        [ -z \"$tap_remake\" ] || body=\"$body,\\\"remake\\\":\\\"$tap_remake\\\"\"\n" +
            "        post_json_long /v1/ai/layered/tap \"$body}\"\n" +
            "        ;;\n" +
            "      remove)\n" +
            "        [ \"$#\" -eq 1 ] || usage_layered\n" +
            "        post_json /v1/ai/layered/remove \"{\\\"id\\\":\\\"$(json_escape \"$1\")\\\"}\"\n" +
            "        ;;\n" +
            "      make)\n" +
            "        photo=\"\"\n" +
            "        level=\"\"\n" +
            "        retry=\"\"\n" +
            "        while [ \"$#\" -gt 0 ]; do\n" +
            "          case \"$1\" in\n" +
            "            --image) shift; [ \"$#\" -gt 0 ] || usage_layered; case \"$1\" in /*) photo=\"$1\" ;; *) photo=\"$(pwd)/$1\" ;; esac ;;\n" +
            "            --level) shift; [ \"$#\" -gt 0 ] || usage_layered; level=\"$1\" ;;\n" +
            "            --id) shift; [ \"$#\" -gt 0 ] || usage_layered; retry=\"$1\" ;;\n" +
            "            --stop) post_json /v1/ai/layered/make/cancel '{}'; exit $? ;;\n" +
            "            *) usage_layered ;;\n" +
            "          esac\n" +
            "          shift\n" +
            "        done\n" +
            "        { [ -n \"$photo\" ] || [ -n \"$retry\" ]; } || usage_layered\n" +
            "        [ -z \"$photo\" ] || [ -f \"$photo\" ] || { echo \"tai layered: no such photo: $photo\" >&2; exit 2; }\n" +
            "        case \"$level\" in \"\"|[01]|0.[0-9]*|1.0*) ;; *) echo \"tai layered: --level is a number from 0 to 1\" >&2; exit 2 ;; esac\n" +
            "        body=\"{\\\"photo\\\":\\\"$(json_escape \"$photo\")\\\"\"\n" +
            "        [ -z \"$level\" ] || body=\"$body,\\\"level\\\":$level\"\n" +
            "        [ -z \"$retry\" ] || body=\"$body,\\\"id\\\":\\\"$(json_escape \"$retry\")\\\"\"\n" +
            "        # A make lasts from seconds to minutes (and the first one downloads the models, mobile data allowed).\n" +
            "        # Ctrl-C asks the app to stop it and this command leaves at once.\n" +
            "        CURL_MAKE=\"--fail-with-body -sS --connect-timeout 2 --max-time 7200\"\n" +
            "        trap 'post_json /v1/ai/layered/make/cancel \"{}\" >/dev/null 2>&1; exit 130' INT TERM\n" +
            "        if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "          marker=$(mktemp \"${TMPDIR:-$HOME}/tai-layered.XXXXXX\") || exit 1\n" +
            "          body=\"$body,\\\"stream\\\":true}\"\n" +
            "          curl $CURL_MAKE -N -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" -H \"X-TAI-Output: text\" --data \"$body\" \"$BASE/v1/ai/layered/make\" 2>&1 | while IFS= read -r line; do\n" +
            "            case \"$line\" in\n" +
            "              \"step \"*) rest=\"${line#step }\"; name=\"${rest%% *}\"; rest=\"${rest#* }\"; printf '\\r%s... %s%%   ' \"$name\" \"${rest%% *}\" >&2 ;;\n" +
            "              \"done \"*) printf '\\n' >&2; rest=\"${line#done }\"; echo \"Layered photo ${rest%% *}\"; echo \"Folder ${rest#* }\"; echo ok > \"$marker\" ;;\n" +
            "              \"measure \"*) echo \"${line#measure }\" ;;\n" +
            "              \"cancelled\"*) printf '\\n' >&2; echo \"Cancelled.\" >&2 ;;\n" +
            "              \"error \"*) printf '\\n' >&2; echo \"tai layered: ${line#error }\" >&2 ;;\n" +
            "              *) [ -z \"$line\" ] || echo \"tai layered: $line\" >&2 ;;\n" +
            "            esac\n" +
            "          done\n" +
            "          if [ -s \"$marker\" ]; then rc=0; else rc=1; fi\n" +
            "          rm -f \"$marker\"\n" +
            "        else\n" +
            "          body=\"$body}\"\n" +
            "          if resp=$(curl $CURL_MAKE -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" --data \"$body\" \"$BASE/v1/ai/layered/make\"); then rc=0; else rc=$?; fi\n" +
            "          printf '%s\\n' \"$resp\"\n" +
            "          if [ \"$rc\" -eq 0 ]; then case \"$resp\" in *'\"ok\":true'*) ;; *) rc=1 ;; esac; fi\n" +
            "        fi\n" +
            "        trap - INT TERM\n" +
            "        exit \"$rc\"\n" +
            "        ;;\n" +
            "      download)\n" +
            "        # A set is a few hundred MB: the run lasts minutes. Ctrl-C asks the app to stop the download.\n" +
            "        CURL_LAYERED=\"--fail-with-body -sS --connect-timeout 2 --max-time 7200\"\n" +
            "        trap 'post_json /v1/ai/layered/cancel \"{}\" >/dev/null 2>&1; exit 130' INT TERM\n" +
            "        if [ \"$OUTPUT_MODE\" = \"text\" ]; then\n" +
            "          marker=$(mktemp \"${TMPDIR:-$HOME}/tai-layered.XXXXXX\") || exit 1\n" +
            "          curl $CURL_LAYERED -N -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" -H \"X-TAI-Output: text\" --data '{\"allowMetered\":true,\"stream\":true}' \"$BASE/v1/ai/layered/download\" 2>&1 | while IFS= read -r line; do\n" +
            "            case \"$line\" in\n" +
            "              \"size \"*) printf 'Downloading %s MB...\\n' \"${line#size }\" >&2 ;;\n" +
            "              \"download \"*) printf '\\r%s%%   ' \"${line#download }\" >&2 ;;\n" +
            "              \"done\"*) printf '\\n' >&2; echo \"Layered photo models are on this phone.\"; echo ok > \"$marker\" ;;\n" +
            "              \"cancelled\"*) printf '\\n' >&2; echo \"Cancelled.\" >&2 ;;\n" +
            "              \"error \"*) printf '\\n' >&2; echo \"tai layered: ${line#error }\" >&2 ;;\n" +
            "              *) [ -z \"$line\" ] || echo \"tai layered: $line\" >&2 ;;\n" +
            "            esac\n" +
            "          done\n" +
            "          if [ -s \"$marker\" ]; then rc=0; else rc=1; fi\n" +
            "          rm -f \"$marker\"\n" +
            "        else\n" +
            "          if resp=$(curl $CURL_LAYERED -X POST -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" --data '{\"allowMetered\":true}' \"$BASE/v1/ai/layered/download\"); then rc=0; else rc=$?; fi\n" +
            "          printf '%s\\n' \"$resp\"\n" +
            "          if [ \"$rc\" -eq 0 ]; then case \"$resp\" in *'\"ok\":true'*) ;; *) rc=1 ;; esac; fi\n" +
            "        fi\n" +
            "        trap - INT TERM\n" +
            "        exit \"$rc\"\n" +
            "        ;;\n" +
            "      *) usage_layered ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  doctor)\n" +
            "    get_json /v1/ai/runtime\n" +
            "    ;;\n" +
            "  *)\n" +
            "    echo \"tai: unknown command: $cmd\" >&2\n" +
            "    print_help >&2\n" +
            "    exit 2\n" +
            "    ;;\n" +
            "esac\n";
    }

    private void installTaiCliScripts() {
        File loginBinary = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/login");
        if (!loginBinary.exists()) {
            Logger.logInfo(LOG_TAG, "Skipping TAI CLI install until bootstrap is initialized.");
            return;
        }

        String taiScript = taiCliScript(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        String launcherctlScript = launcherctlCliScript(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);

        try {
            writeExecutableTextFile(TAI_BIN_PATH, taiScript);
            writeExecutableTextFile(LAUNCHERCTL_BIN_PATH, launcherctlScript);
            deleteLegacyHelperScripts();
        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to install TAI cli: " + e.getMessage());
        }
    }

    /**
     * The {@code launcherctl} script: the shell companion. {@code launcherctl launch} for tmux
     * configs and shell binds, and {@code launcherctl pane …} / {@code window …} so a process in
     * a shell (an agent, a build, a script) can open a pane of its own, show its work in it and
     * drive it, plus the signals and device groups. Everything else was stripped with the
     * agent/MCP endpoints and stays gone. Each group answers {@code launcherctl <group> --help};
     * pane wait's limits are {@link PaneWait}'s own numbers, so the script and the server can
     * never disagree on them.
     */
    static String launcherctlCliScript(String binPrefixDir) {
        return
            "#!" + binPrefixDir + "/sh\n" +
            "set -eu\n" +
            "print_help() {\n" +
            "  cat <<'EOF'\n" +
            "launcherctl - Trmx Launcher shell companion\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl launch <app name, package, or activity>\n" +
            "  launcherctl action list [--json] | run ID [NAME=VALUE...]\n" +
            "  launcherctl pane open [--cwd DIR] [--title NAME] [--tag TAG] [--no-focus] [--print-id]\n" +
            "                        [--from ID] [--direction right|left|down|up]\n" +
            "                        [--size 0.1-0.9 | --columns N | --rows N] [--] [CMD ARGS...]\n" +
            "  launcherctl pane current | get <id> | list\n" +
            "  launcherctl pane focus <id>\n" +
            "  launcherctl pane resize <id> --size 0.1-0.9 | --columns N | --rows N\n" +
            "  launcherctl pane write <id> [--enter] <text> | launcherctl pane write <id> [--enter] < file\n" +
            "  launcherctl pane read <id> [--lines N]\n" +
            "  launcherctl pane wait <id> (--match TEXT | --regex RE) [--timeout MS] [--lines N]\n" +
            "  launcherctl pane close <id>\n" +
            "  launcherctl window open [--cwd DIR] [--title NAME] [--no-focus] [--print-id] [--] CMD ARGS...\n" +
            "  launcherctl window list\n" +
            "  launcherctl window focus <id>\n" +
            "  launcherctl window close <id>\n" +
            "  launcherctl agent working|blocked|idle|clear [--agent NAME] [--pane ID]\n" +
            "  launcherctl agent session --agent NAME [--id ID]\n" +
            "  launcherctl agent install-hooks\n" +
            "  launcherctl notify [--title T] [--id ID] [--urgency low|normal|critical] [--pane ID] <body> | ... < file\n" +
            "  launcherctl notify --close ID [--pane ID]\n" +
            "  launcherctl progress <0-100|clear|error [PCT]|indeterminate|paused [PCT]> [--pane ID]\n" +
            "  launcherctl clipboard copy [<text>] | launcherctl clipboard copy < file\n" +
            "  launcherctl clipboard paste\n" +
            "  launcherctl notifications [--app PKG|LABEL] [--since 7d|ISO] [--until 1d|ISO] [--query TEXT] [--limit N] [--json]\n" +
            "  launcherctl notifications apps|active [--json]\n" +
            "  launcherctl notifications clear [--app PKG|LABEL]\n" +
            "  launcherctl keyboard show|hide [--source manual|focus] [--hold]\n" +
            "  launcherctl vibrate [-d MS] [--force]\n" +
            "  launcherctl torch on|off\n" +
            "  launcherctl battery\n" +
            "  launcherctl motion-log dump|clear|places|go PLACE\n" +
            "  launcherctl look get|set|reset ...\n" +
            "  launcherctl config get ID | set ID VALUE | list [--json] | export | apply FILE\n" +
            "  launcherctl layout get <kind> | set <kind> FILE\n" +
            "  launcherctl volume [STREAM VALUE]\n" +
            "  launcherctl toast [--short] <text>\n" +
            "  launcherctl wallpaper set FILE [--home|--lock|--both]\n" +
            "  launcherctl wallpaper get\n" +
            "  launcherctl x11 gpu [--env|--table|--wayland-env PROFILE [XDISPLAY]|--lent-ready|--lent-check [APPID]]\n" +
            "  launcherctl linux-apps [--json]\n" +
            "  launcherctl linux-app open ID\n" +
            "  launcherctl dns [sync]\n" +
            "  launcherctl media player|gone|seeked|streams ...   (the launcher's media helper)\n" +
            "\n" +
            "Each group explains its commands and flags: launcherctl <group> --help, for launch, action, pane,\n" +
            "window, agent, notify, progress, clipboard, notifications, keyboard, vibrate, torch,\n" +
            "battery, motion-log, look, config, layout, volume, toast, wallpaper, x11, linux-apps,\n" +
            "linux-app, dns and media.\n" +
            "\n" +
            "Examples:\n" +
            "  launcherctl launch whatsapp\n" +
            "  launcherctl pane current                 # this pane: its window, size and place\n" +
            "  id=$(launcherctl pane open --print-id --title tests --no-focus)\n" +
            "  launcherctl pane write \"$id\" --enter 'make test'\n" +
            "  launcherctl pane wait \"$id\" --regex 'passed|failed' --timeout 120000\n" +
            "  launcherctl pane read \"$id\" --lines 40\n" +
            "  launcherctl pane close \"$id\"\n" +
            "  launcherctl pane open --no-focus -- htop   # a new pane next to the focused one\n" +
            "  id=$(launcherctl window open --print-id --title tlstore --no-focus -- tlstore)\n" +
            "  launcherctl notify --title Build '42 tests passed'   # the phone's notification shade\n" +
            "  launcherctl progress 42; launcherctl progress clear  # the ring on this window's chip\n" +
            "  git diff | launcherctl clipboard copy               # onto the Android clipboard\n" +
            "  launcherctl keyboard show --source focus   # a text field took focus\n" +
            "  launcherctl keyboard hide --hold            # keep it down until this asks again\n" +
            "\n" +
            "Output is JSON unless a flag asks for something else. When the launcher refuses a\n" +
            "command, its JSON answer (with an error code such as not_owned or pane_not_found) is\n" +
            "printed and the exit status is 1; a mistake in the command line itself exits 2.\n" +
            "For local AI, use: tai --help\n" +
            "EOF\n" +
            "}\n" +
            "# group_help GROUP: one group's commands, flags and what they do; false for an unknown group.\n" +
            "group_help() {\n" +
            "  case \"$1\" in\n" +
            "    launch) cat <<'EOF'\n" +
            "launcherctl launch - open an app\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl launch <app name, package, or activity>\n" +
            "\n" +
            "Opens an Android app, matched by name, package or activity; exact matches rank first.\n" +
            "A Linux app from the drawer opens on the Linux display.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    action) cat <<'EOF'\n" +
            "launcherctl action - run the command palette's actions\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl action list [--json]\n" +
            "  launcherctl action run ID [NAME=VALUE...]\n" +
            "\n" +
            "list prints one line per action, tab separated: its id, its name in the palette, and\n" +
            "NAME= for each value it takes. run does what picking it in the palette does, so it goes to\n" +
            "a place or opens a screen without a swipe. The launcher must be on screen.\n" +
            "Some answer needs_user: closing, pasting, copying, sharing, dictation and a restart are for\n" +
            "the person at the screen; for a new pane or window use pane open or window open.\n" +
            "\n" +
            "  launcherctl action run wall.widgets            # Home\n" +
            "  launcherctl action run app.open_app_drawer\n" +
            "  launcherctl action run workspace.go.2\n" +
            "EOF\n" +
            "      ;;\n" +
            "    pane) cat <<'EOF'\n" +
            "launcherctl pane - open, inspect, drive, wait on and close panes\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl pane open [options] [--] [CMD ARGS...]\n" +
            "  launcherctl pane current\n" +
            "  launcherctl pane get <id>\n" +
            "  launcherctl pane list\n" +
            "  launcherctl pane focus <id>\n" +
            "  launcherctl pane resize <id> --size 0.1-0.9 | --columns N | --rows N\n" +
            "  launcherctl pane write <id> [--enter] <text>       (no text: reads stdin)\n" +
            "  launcherctl pane read <id> [--lines N]\n" +
            "  launcherctl pane wait <id> (--match TEXT | --regex RE) [--timeout MS] [--lines N]\n" +
            "  launcherctl pane close <id>\n" +
            "\n" +
            "pane open splits a pane and prints the new one. CMD runs there in your login shell,\n" +
            "which stays when CMD ends.\n" +
            "  --cwd DIR              start in DIR (default: the directory this command runs in)\n" +
            "  --title NAME           name the pane\n" +
            "  --tag TAG              a label kept with the pane, shown by list and get\n" +
            "  --no-focus             leave the focus where it is\n" +
            "  --print-id             print only the new pane's id, one line, instead of JSON\n" +
            "  --from ID              accepted and ignored: the focused pane is the one that splits\n" +
            "  --direction SIDE       accepted and ignored: the desktop places the new pane itself\n" +
            "  --size 0.1-0.9         accepted and ignored, like --split, --columns and --rows\n" +
            "  --columns N, --rows N  accepted and ignored, like --size\n" +
            "\n" +
            "pane current prints the pane this runs in ($TERMUX_LAUNCHER_PANE) the way pane get\n" +
            "prints any pane of the current session: which window holds it, whether it floats,\n" +
            "its size in columns and rows, its place in cells, whether it has the focus, and its\n" +
            "window and that window's layout. pane list prints every window and pane of the\n" +
            "current session, and features: what this launcher's pane commands can do.\n" +
            "\n" +
            "write, read, wait, resize and close only work on panes opened through pane open or\n" +
            "window open; current, get, list and focus work on every pane. write types the text;\n" +
            "--enter presses Enter after it. read prints the last N lines (default 60, at most 500).\n" +
            "Auto tile sizes the panes: pane resize is accepted and answers no_split.\n" +
            "\n" +
            "pane wait returns as soon as one of the pane's last N lines (default 60) contains\n" +
            "TEXT, or matches the regular expression RE (Java syntax), and output already there\n" +
            "counts. It prints that line as .text. It gives up after --timeout milliseconds\n" +
            "(default " + PaneWait.DEFAULT_TIMEOUT_MS + ", at most " + PaneWait.MAX_TIMEOUT_MS + ") with the error timeout, or with\n" +
            "pane_not_running when the pane's shell ends first; both exit 1. A timeout does not\n" +
            "mean the command did not run: read the pane before running it again.\n" +
            "\n" +
            "JSON paths: .pane.id, .pane.window, .pane.floating, .pane.columns, .pane.rows,\n" +
            ".pane.geometry (left, top, columns, rows), .pane.focused, .window, .layout; for list\n" +
            ".windows[].panes[] and .features. With jq installed:\n" +
            "  launcherctl pane current | jq .pane.geometry\n" +
            "EOF\n" +
            "      ;;\n" +
            "    window) cat <<'EOF'\n" +
            "launcherctl window - open, list, focus and close windows\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl window open [--cwd DIR] [--title NAME] [--no-focus] [--print-id] [--] CMD ARGS...\n" +
            "  launcherctl window list\n" +
            "  launcherctl window focus <id>\n" +
            "  launcherctl window close <id>\n" +
            "\n" +
            "A window is a whole new full-size window with its own chip, not a pane sharing the\n" +
            "one on screen. window open runs CMD in one, and needs a command:\n" +
            "  --cwd DIR      start in DIR (default: the directory this command runs in)\n" +
            "  --title NAME   name the window's chip\n" +
            "  --no-focus     leave the current window up front; the new one runs behind it\n" +
            "  --print-id     print only the new window's pane id, one line, instead of JSON\n" +
            "The window closes when CMD exits. Its JSON has .pane (the new pane's id, which the\n" +
            "pane commands take) and .windowId (the id window focus and close take).\n" +
            "\n" +
            "window list prints the same JSON as pane list. window focus takes a window id from\n" +
            "the list, or the id of any pane in it, and works on any window; window close only on\n" +
            "one opened here.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    agent) cat <<'EOF'\n" +
            "launcherctl agent - say what the AI coding agent in this pane is doing\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl agent working|blocked|idle|clear [--agent NAME] [--pane ID]\n" +
            "  launcherctl agent session --agent NAME [--id ID]\n" +
            "  launcherctl agent install-hooks\n" +
            "\n" +
            "The state shows on the window chips and in the sessions browser, so a pane that needs\n" +
            "an answer is visible from anywhere. It is reported for $TERMUX_LAUNCHER_PANE unless\n" +
            "--pane says otherwise; --agent names the agent; clear hands the pane back to the\n" +
            "screen's own reading. session --agent NAME [--id ID] says which conversation the agent\n" +
            "is in (read from a hook's JSON on stdin when --id is missing), so a saved session can\n" +
            "resume it. install-hooks wires Claude Code (~/.claude/settings.json), Codex\n" +
            "(~/.codex/hooks.json) and OpenCode (a plugin file), leaving every hook already there\n" +
            "alone. Codex asks you to trust its new hook once: open Codex and run /hooks.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    notify) cat <<'EOF'\n" +
            "launcherctl notify - a notification in the phone's shade\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl notify [--title T] [--id ID] [--urgency low|normal|critical] [--pane ID] <body>\n" +
            "  launcherctl notify [options] < file      (no body: reads stdin)\n" +
            "  launcherctl notify --close ID [--pane ID]\n" +
            "\n" +
            "Does what the OSC 99 escape does, for a process with no terminal to write it into.\n" +
            "A later notify with the same --id replaces it; --close takes it down. It goes to\n" +
            "$TERMUX_LAUNCHER_PANE when that is set, to --pane when given, else to the current pane.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    progress) cat <<'EOF'\n" +
            "launcherctl progress - the progress ring on this window's chip\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl progress <0-100|clear|error [PCT]|indeterminate|paused [PCT]> [--pane ID]\n" +
            "\n" +
            "Does what the OSC 9;4 escape does. clear takes the ring away; error and paused keep the\n" +
            "last percentage unless given one. It goes to $TERMUX_LAUNCHER_PANE when that is set, to\n" +
            "--pane when given, else to the current pane.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    clipboard) cat <<'EOF'\n" +
            "launcherctl clipboard - the Android clipboard\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl clipboard copy [<text>]      (no text: reads stdin)\n" +
            "  launcherctl clipboard paste\n" +
            "\n" +
            "copy does what the OSC 52 escape does. paste is only answered while the launcher is on\n" +
            "screen and Let programs read the clipboard is on (Settings > Workspace >\n" +
            "Clipboard & compatibility).\n" +
            "EOF\n" +
            "      ;;\n" +
            "    notifications) cat <<'EOF'\n" +
            "launcherctl notifications - the history of other apps' notifications\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl notifications [--app PKG|LABEL] [--since 7d|ISO] [--until 1d|ISO] [--query TEXT] [--limit N] [--json]\n" +
            "  launcherctl notifications apps|active [--json]\n" +
            "  launcherctl notifications clear [--app PKG|LABEL]\n" +
            "\n" +
            "Reads the history of the apps the user enabled in the launcher's settings (none by\n" +
            "default): newest first, one line per message as `time · app · title — text`, or JSON\n" +
            "with --json. --since and --until take 90m, 12h, 7d, 2w or an ISO date; --app takes a\n" +
            "package or part of the app's name. apps lists the recorded apps, active what is in the\n" +
            "shade now. One-time codes are masked at write time unless that is switched off in\n" +
            "settings.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    keyboard) cat <<'EOF'\n" +
            "launcherctl keyboard - show or hide the on-screen keyboard\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl keyboard show|hide [--source manual|focus] [--hold]\n" +
            "\n" +
            "--source focus says a text field took or lost focus, which the launcher may weigh\n" +
            "against its own rules; manual (the default) is the user asking. hide --hold keeps the\n" +
            "keyboard down until this same shell shows it again or ends.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    vibrate) cat <<'EOF'\n" +
            "launcherctl vibrate - vibrate the phone\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl vibrate [-d MS] [--force]\n" +
            "\n" +
            "Vibrates for MS milliseconds, 1000 by default and at most 10 seconds. Silent mode and\n" +
            "the vibration setting apply unless --force is given.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    torch) cat <<'EOF'\n" +
            "launcherctl torch - the camera flash\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl torch on|off\n" +
            "EOF\n" +
            "      ;;\n" +
            "    battery) cat <<'EOF'\n" +
            "launcherctl battery - the battery state\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl battery\n" +
            "\n" +
            "Prints health, percentage, plugged, status, temperature (°C) and current\n" +
            "(microamperes) as JSON, as termux-battery-status does.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    pagebar-glass) cat <<'EOF'\n" +
            "launcherctl pagebar-glass - how Home's page bar draws its glass (developer)\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl pagebar-glass\n" +
            "  launcherctl pagebar-glass concave|well\n" +
            "\n" +
            "Without a style, prints the one in use. concave sinks the glass into the page: the\n" +
            "wallpaper is drawn in toward the bar's middle (with Fancier Glass on), dark along the\n" +
            "top edge and light along the bottom. well draws the shaded well instead. The bar\n" +
            "changes at once.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    motion-log) cat <<'EOF'\n" +
            "launcherctl motion-log - the motion log\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl motion-log dump\n" +
            "  launcherctl motion-log clear\n" +
            "  launcherctl motion-log places\n" +
            "  launcherctl motion-log go home:N|workspace:N\n" +
            "\n" +
            "With Settings > System > Diagnostics > Motion log on, the launcher notes page\n" +
            "changes and resizes, one line each with its uptime in milliseconds. dump prints the\n" +
            "last 2,000 lines, then a --- counters --- line and the counter table (every hold and\n" +
            "guard with its count, first and last time and last detail, kept past the 2,000);\n" +
            "clear empties both. places lists the Home pages and Workspaces with their panes and\n" +
            "the one in front; go moves to one, as a test harness sets up a crossing.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    look) cat <<'EOF'\n" +
            "launcherctl look - the glass look\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl look get PROPERTY [--element E]\n" +
            "  launcherctl look set PROPERTY VALUE [--element E]\n" +
            "  launcherctl look reset [PROPERTY] [--element E]\n" +
            "\n" +
            "Without --element a value is Global's: blur opacity tint colour corners depth edge\n" +
            "grain rim vibrancy margin.\n" +
            "Elements: status, dock and keyboard each own an opacity and a blur (a blur brings its\n" +
            "grain); background is the Terminal's Background: opacity, blur and dim.\n" +
            "Values: a number; blur takes a stop 0-7 or a size such as 12dp (the Terminal's blur is\n" +
            "a size in dp); colour takes primary, secondary or tertiary; rim takes off, hairline or\n" +
            "bright; corners takes dp or auto.\n" +
            "get prints the value and whether it is the element's own or Global's; reset puts an\n" +
            "element back on Global (the Terminal's Background back to its shipped numbers).\n" +
            "\n" +
            "Examples:\n" +
            "  launcherctl look set opacity 60 --element dock\n" +
            "  launcherctl look get opacity --element dock\n" +
            "  launcherctl look reset --element dock\n" +
            "  launcherctl look set dim 30 --element background\n" +
            "EOF\n" +
            "      ;;\n" +
            "    config) cat <<'EOF'\n" +
            "launcherctl config - the launcher's settings\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl config get ID\n" +
            "  launcherctl config set ID VALUE\n" +
            "  launcherctl config list [--json]\n" +
            "  launcherctl config export\n" +
            "  launcherctl config apply FILE\n" +
            "\n" +
            "list prints every setting as ID = VALUE; with --json, each one's kind, range or\n" +
            "choices, default and current value. set changes the screen the way the Settings\n" +
            "row does, at once while the launcher is open, else when it next opens. A value\n" +
            "outside a setting's range is refused with the range, and nothing changes.\n" +
            "\n" +
            "export prints the setup as a file of ID = VALUE lines (# starts a comment). apply\n" +
            "checks every line of FILE first and changes nothing when any is wrong, naming each\n" +
            "bad line (line 12: look.dock.opacity is 0-100); FILE - reads standard input.\n" +
            "\n" +
            "Examples:\n" +
            "  launcherctl config set terminal.contrast harder\n" +
            "  launcherctl config get terminal.scrollback\n" +
            "  launcherctl config set theme.mode dark\n" +
            "EOF\n" +
            "      ;;\n" +
            "    layout) cat <<'EOF'\n" +
            "launcherctl layout - where things sit on each kind of page\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl layout get <kind>\n" +
            "  launcherctl layout set <kind> FILE\n" +
            "\n" +
            "<kind> is home, terminal, terminal_minimal, or sizes (the sizes every kind shares);\n" +
            "display is the Terminal's. get prints the layout as JSON. set replaces the whole\n" +
            "layout with FILE: a field left out goes back to its default, so start from get. A\n" +
            "file with a value the launcher cannot use is refused with the field named, and\n" +
            "nothing changes.\n" +
            "\n" +
            "Examples:\n" +
            "  launcherctl layout get home > home.json\n" +
            "  launcherctl layout set home home.json\n" +
            "EOF\n" +
            "      ;;\n" +
            "    volume) cat <<'EOF'\n" +
            "launcherctl volume - stream volumes\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl volume [STREAM VALUE]\n" +
            "\n" +
            "With no arguments, lists every stream with its volume and maximum. With a stream\n" +
            "(alarm, music, notification, ring, system or call) and a whole number, sets it.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    toast) cat <<'EOF'\n" +
            "launcherctl toast - a short message on screen\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl toast [--short] <text>       (no text: reads stdin)\n" +
            "\n" +
            "Long by default; --short for a brief one.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    wallpaper) cat <<'EOF'\n" +
            "launcherctl wallpaper - the wallpaper\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl wallpaper set FILE [--home|--lock|--both]\n" +
            "  launcherctl wallpaper get\n" +
            "\n" +
            "set makes a picture the wallpaper on the home screen, the lock screen or both (the\n" +
            "default); get reports what is set now.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    x11) cat <<'EOF'\n" +
            "launcherctl x11 - Linux apps on the display\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl x11 gpu [--env|--table|--wayland-env PROFILE [XDISPLAY]|--lent-ready|--lent-check [APPID]]\n" +
            "\n" +
            "gpu says which graphics profile fits this phone and whether its packages are\n" +
            "installed, and which one you picked; --env prints the exports instead, ready to\n" +
            "eval; --table prints the profile list the graphics benchmark tries;\n" +
            "--wayland-env prints the exports an app picked to PROFILE gets when Linux apps\n" +
            "open in Windows (XDISPLAY: the number of the X server windows share, if any).\n" +
            "--lent-ready prints \"ready\" when the benchmark can check, on this phone, that\n" +
            "frames lent to Linux apps look right (else sdk, switch-off or no-program).\n" +
            "--lent-check asks the window host about the newest window of APPID (default\n" +
            "tl-gl-check) and prints one line: posts=N lent=M pattern=ok|bad:WHY, or\n" +
            "window=none, or unavailable. Waits a few seconds at most.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    linux-apps) cat <<'EOF'\n" +
            "launcherctl linux-apps - the Linux apps the app drawer lists\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl linux-apps [--json]\n" +
            "\n" +
            "Prints one line per app, tab separated: id, name and source (termux, or the\n" +
            "container's name), with a fourth column desktop for a whole desktop. --json prints\n" +
            "the same as JSON. The id is what launcherctl linux-app open takes.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    linux-app) cat <<'EOF'\n" +
            "launcherctl linux-app - open a Linux app as a tap in the app drawer would\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl linux-app open ID\n" +
            "\n" +
            "open starts the app with that id (see launcherctl linux-apps) on the display the user\n" +
            "chose; an app that is already open comes forward. It prints opened ID once the launch\n" +
            "is handed over and does not wait for a window; it exits 1 with a reason when the id is\n" +
            "unknown or Linux apps are unavailable.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    dns) cat <<'EOF'\n" +
            "launcherctl dns - the DNS servers Linux programs follow\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl dns\n" +
            "  launcherctl dns sync\n" +
            "\n" +
            "Linux programs read their DNS servers and search domains from a file the launcher keeps\n" +
            "in step with Android's active network. dns shows the network it follows and the file;\n" +
            "sync reads the active network again now and updates the file. With a private DNS host\n" +
            "set in Android, the file holds 1.1.1.1 and 8.8.8.8 instead.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    media) cat <<'EOF'\n" +
            "launcherctl media - what Linux media players are doing, for the media notification\n" +
            "\n" +
            "Usage:\n" +
            "  launcherctl media player NAME [PID] < REPLY\n" +
            "  launcherctl media gone NAME\n" +
            "  launcherctl media seeked NAME MICROSECONDS\n" +
            "  launcherctl media streams COUNT\n" +
            "\n" +
            "The launcher's own media helper reports through these; you do not need them. NAME is\n" +
            "an MPRIS bus name (org.mpris.MediaPlayer2.*); REPLY is what dbus-send --print-reply\n" +
            "printed for the player's Properties.GetAll. streams is how many sound streams are\n" +
            "playing through the launcher's sound server.\n" +
            "EOF\n" +
            "      ;;\n" +
            "    *) return 1 ;;\n" +
            "  esac\n" +
            "}\n" +
            "LAUNCHERCTL_DIR=\"$HOME/.launcherctl\"\n" +
            "TOKEN_FILE=\"$LAUNCHERCTL_DIR/token\"\n" +
            "ENDPOINT_FILE=\"$LAUNCHERCTL_DIR/endpoint\"\n" +
            "need_server() {\n" +
            "  if [ ! -r \"$TOKEN_FILE\" ] || [ ! -r \"$ENDPOINT_FILE\" ]; then\n" +
            "    echo \"launcherctl: missing $TOKEN_FILE or $ENDPOINT_FILE; start Trmx Launcher first\" >&2\n" +
            "    exit 1\n" +
            "  fi\n" +
            "  TOKEN=$(cat \"$TOKEN_FILE\")\n" +
            "  BASE=$(sed -n '1p' \"$ENDPOINT_FILE\")\n" +
            "}\n" +
            "# JSON string literal (with quotes) from stdin; handles backslash, quote, tab, newline.\n" +
            "json_str() {\n" +
            "  printf '\"'\n" +
            "  sed 's/\\\\/\\\\\\\\/g; s/\"/\\\\\"/g; s/\\t/\\\\t/g; s/\\r/\\\\r/g' | sed ':a;N;$!ba;s/\\n/\\\\n/g' | tr -d '\\n'\n" +
            "  printf '\"'\n" +
            "}\n" +
            "# Seconds curl gives one call; pane wait raises it past the wait it asks for.\n" +
            "API_MAX_TIME=15\n" +
            "# pane wait's default and ceiling in milliseconds, the same numbers the launcher enforces.\n" +
            "WAIT_DEFAULT_MS=" + PaneWait.DEFAULT_TIMEOUT_MS + "\n" +
            "WAIT_MAX_MS=" + PaneWait.MAX_TIMEOUT_MS + "\n" +
            "api() {\n" +
            "  # api METHOD PATH [BODY]: prints the JSON body, exits 1 on an HTTP error so the\n" +
            "  # error code in that body (not_owned, pane_not_found, ...) is never swallowed.\n" +
            "  need_server\n" +
            "  if [ \"$#\" -ge 3 ]; then\n" +
            "    # On stdin: a long text does not fit in one argument.\n" +
            "    out=$(printf '%s' \"$3\" | curl -sS --connect-timeout 2 --max-time \"$API_MAX_TIME\" -X \"$1\" -w '\\n%{http_code}' \\\n" +
            "      -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" \\\n" +
            "      --data-binary @- \"$BASE$2\")\n" +
            "  else\n" +
            "    out=$(curl -sS --connect-timeout 2 --max-time \"$API_MAX_TIME\" -X \"$1\" -w '\\n%{http_code}' \\\n" +
            "      -H \"Authorization: Bearer $TOKEN\" \"$BASE$2\")\n" +
            "  fi\n" +
            "  code=$(printf '%s\\n' \"$out\" | tail -n 1)\n" +
            "  printf '%s\\n' \"$out\" | sed '$d'\n" +
            "  [ \"$code\" -lt 400 ] 2>/dev/null\n" +
            "}\n" +
            "# api_print METHOD PATH BODY: api, printed through a variable so a one-line text answer\n" +
            "# (--print-id) comes out as exactly that line; exits 1 on an error, like api.\n" +
            "api_print() {\n" +
            "  if out=$(api \"$@\"); then\n" +
            "    printf '%s\\n' \"$out\"\n" +
            "  else\n" +
            "    [ -z \"$out\" ] || printf '%s\\n' \"$out\"\n" +
            "    exit 1\n" +
            "  fi\n" +
            "}\n" +
            "# need_value COUNT FLAG: a usage error unless FLAG, with COUNT arguments left from it on,\n" +
            "# has a value after it.\n" +
            "need_value() {\n" +
            "  [ \"$1\" -ge 2 ] || { echo \"launcherctl: $2 needs a value\" >&2; exit 2; }\n" +
            "}\n" +
            "# need_id USAGE ID: a usage error unless ID looks like a pane or window id, so a missing or\n" +
            "# mangled one can never reach the launcher as some other request.\n" +
            "need_id() {\n" +
            "  case \"$2\" in\n" +
            "    ''|-*|*[!A-Za-z0-9_.-]*) echo \"$1\" >&2; exit 2 ;;\n" +
            "  esac\n" +
            "}\n" +
            "# no_zeros N: N without leading zeros (0 stays 0), so the shell never reads it as octal.\n" +
            "no_zeros() {\n" +
            "  n=\"${1#\"${1%%[!0]*}\"}\"\n" +
            "  printf '%s' \"${n:-0}\"\n" +
            "}\n" +
            "agent_cmd() {\n" +
            "  sub=\"${1:-}\"\n" +
            "  [ -n \"$sub\" ] && shift || { echo \"usage: launcherctl agent <working|blocked|idle|clear|session|install-hooks> [--agent NAME] [--pane ID]\" >&2; exit 2; }\n" +
            "  if [ \"$sub\" = install-hooks ]; then\n" +
            "    out=$(api POST /v1/agents/hooks '{}'); rc=$?\n" +
            "    printf '%s\\n' \"$out\"\n" +
            "    case \"$out\" in *'run /hooks'*) echo \"Codex asks you to trust the new hook once: open Codex and run /hooks.\" ;; esac\n" +
            "    return $rc\n" +
            "  fi\n" +
            "  if [ \"$sub\" = session ]; then\n" +
            "    # A hook: silent on stdout (Claude adds a SessionStart hook's output to the\n" +
            "    # conversation) and never an error, so an agent outside the launcher is not nagged.\n" +
            "    name= id= pane=\"${TERMUX_LAUNCHER_PANE:-}\"\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --agent) name=\"${2:-}\"; shift 2 ;;\n" +
            "        --id) id=\"${2:-}\"; shift 2 ;;\n" +
            "        --pane) pane=\"${2:-}\"; shift 2 ;;\n" +
            "        *) shift ;;\n" +
            "      esac\n" +
            "    done\n" +
            "    [ -n \"$pane\" ] || return 0\n" +
            "    if [ -z \"$id\" ] && [ ! -t 0 ]; then\n" +
            "      id=$(cat | tr -d '\\n' | sed -n 's/.*\"session_id\"[[:space:]]*:[[:space:]]*\"\\([^\"]*\\)\".*/\\1/p')\n" +
            "    fi\n" +
            "    [ -n \"$name\" ] && [ -n \"$id\" ] || return 0\n" +
            "    api POST \"/v1/panes/$pane/agent-session\" \"{\\\"agent\\\":$(printf '%s' \"$name\" | json_str),\\\"session_id\\\":$(printf '%s' \"$id\" | json_str)}\" >/dev/null 2>&1\n" +
            "    return 0\n" +
            "  fi\n" +
            "  case \"$sub\" in\n" +
            "    working|blocked|idle|clear) ;;\n" +
            "    *) echo \"launcherctl agent: unknown state: $sub\" >&2; exit 2 ;;\n" +
            "  esac\n" +
            "  name=\n" +
            "  pane=\"${TERMUX_LAUNCHER_PANE:-}\"\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      --agent) name=\"${2:-}\"; shift 2 ;;\n" +
            "      --pane) pane=\"${2:-}\"; shift 2 ;;\n" +
            "      *) echo \"launcherctl agent: unknown option $1\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  if [ -z \"$pane\" ]; then\n" +
            "    echo \"launcherctl agent: no pane to report for; TERMUX_LAUNCHER_PANE is unset, pass --pane\" >&2\n" +
            "    exit 1\n" +
            "  fi\n" +
            "  body=\"{\\\"state\\\":$(printf '%s' \"$sub\" | json_str)\"\n" +
            "  if [ -n \"$name\" ]; then body=\"$body,\\\"agent\\\":$(printf '%s' \"$name\" | json_str)\"; fi\n" +
            "  api POST \"/v1/panes/$pane/agent\" \"$body}\"\n" +
            "}\n" +
            "pane_cmd() {\n" +
            "  sub=\"${1:-}\"\n" +
            "  [ -n \"$sub\" ] && shift || { group_help pane >&2; exit 2; }\n" +
            "  case \"${1:-}\" in -h|--help) group_help pane; exit 0 ;; esac\n" +
            "  case \"$sub\" in\n" +
            "    open)\n" +
            "      # Without --cwd the pane starts where this command runs, as a split in tmux or kitty\n" +
            "      # does; the launcher's own default is the home directory.\n" +
            "      cwd=\"${PWD:-}\" title= tag= focus=true from= direction= size= columns= rows= print=\n" +
            "      while [ \"$#\" -gt 0 ]; do\n" +
            "        case \"$1\" in\n" +
            "          --cwd) need_value \"$#\" \"$1\"; cwd=\"$2\"; shift 2 ;;\n" +
            "          --title) need_value \"$#\" \"$1\"; title=\"$2\"; shift 2 ;;\n" +
            "          --tag) need_value \"$#\" \"$1\"; tag=\"$2\"; shift 2 ;;\n" +
            "          --no-focus) focus=false; shift ;;\n" +
            "          --print-id) print=id; shift ;;\n" +
            "          --from) need_value \"$#\" \"$1\"; from=\"$2\"; shift 2 ;;\n" +
            "          --direction|--split) need_value \"$#\" \"$1\"; direction=\"$2\"; shift 2 ;;\n" +
            "          --size) need_value \"$#\" \"$1\"; size=\"$2\"; shift 2 ;;\n" +
            "          --columns) need_value \"$#\" \"$1\"; columns=\"$2\"; shift 2 ;;\n" +
            "          --rows) need_value \"$#\" \"$1\"; rows=\"$2\"; shift 2 ;;\n" +
            "          --) shift; break ;;\n" +
            "          -*) echo \"launcherctl pane open: unknown option $1\" >&2; exit 2 ;;\n" +
            "          *) break ;;\n" +
            "        esac\n" +
            "      done\n" +
            "      body=\"{\\\"focus\\\":$focus\"\n" +
            "      [ -n \"$cwd\" ] && body=\"$body,\\\"cwd\\\":$(printf '%s' \"$cwd\" | json_str)\"\n" +
            "      [ -n \"$title\" ] && body=\"$body,\\\"title\\\":$(printf '%s' \"$title\" | json_str)\"\n" +
            "      [ -n \"$tag\" ] && body=\"$body,\\\"tag\\\":$(printf '%s' \"$tag\" | json_str)\"\n" +
            "      # The launcher answers with the new pane's id alone, as text, instead of the JSON.\n" +
            "      [ -n \"$print\" ] && body=\"$body,\\\"print\\\":\\\"id\\\"\"\n" +
            "      # Numbers go as strings: the server parses them, so a typo is a clear 400, not bad JSON.\n" +
            "      [ -n \"$direction\" ] && body=\"$body,\\\"direction\\\":$(printf '%s' \"$direction\" | json_str)\"\n" +
            "      [ -n \"$size\" ] && body=\"$body,\\\"size\\\":$(printf '%s' \"$size\" | json_str)\"\n" +
            "      [ -n \"$columns\" ] && body=\"$body,\\\"columns\\\":$(printf '%s' \"$columns\" | json_str)\"\n" +
            "      [ -n \"$rows\" ] && body=\"$body,\\\"rows\\\":$(printf '%s' \"$rows\" | json_str)\"\n" +
            "      if [ \"$#\" -gt 0 ]; then\n" +
            "        argv=\n" +
            "        for a in \"$@\"; do\n" +
            "          argv=\"$argv${argv:+,}$(printf '%s' \"$a\" | json_str)\"\n" +
            "        done\n" +
            "        body=\"$body,\\\"command\\\":[$argv]\"\n" +
            "      fi\n" +
            "      if [ -n \"$from\" ]; then\n" +
            "        api_print POST /v1/panes \"$body,\\\"from\\\":$(printf '%s' \"$from\" | json_str)}\"\n" +
            "        return\n" +
            "      fi\n" +
            "      # Without --from the new pane splits the pane this runs in. When that pane cannot be\n" +
            "      # split (another session's, or a floating one) nothing was opened, so ask again for\n" +
            "      # the focused pane, as before --from existed.\n" +
            "      if [ -n \"${TERMUX_LAUNCHER_PANE:-}\" ]; then\n" +
            "        if out=$(api POST /v1/panes \"$body,\\\"from\\\":$(printf '%s' \"$TERMUX_LAUNCHER_PANE\" | json_str)}\"); then\n" +
            "          printf '%s\\n' \"$out\"\n" +
            "          return\n" +
            "        fi\n" +
            "        case \"$out\" in\n" +
            "          *'\"pane_not_found\"'*|*'\"pane_not_tiled\"'*) ;;\n" +
            "          *) printf '%s\\n' \"$out\"; exit 1 ;;\n" +
            "        esac\n" +
            "      fi\n" +
            "      api_print POST /v1/panes \"$body}\"\n" +
            "      ;;\n" +
            "    current)\n" +
            "      if [ -z \"${TERMUX_LAUNCHER_PANE:-}\" ]; then\n" +
            "        echo \"launcherctl pane current: this shell is not in a launcher pane (TERMUX_LAUNCHER_PANE is unset); use pane get <id>\" >&2\n" +
            "        exit 2\n" +
            "      fi\n" +
            "      api GET \"/v1/panes/$TERMUX_LAUNCHER_PANE\"\n" +
            "      ;;\n" +
            "    get)\n" +
            "      need_id \"usage: launcherctl pane get <id>\" \"${1:-}\"\n" +
            "      api GET \"/v1/panes/$1\"\n" +
            "      ;;\n" +
            "    list|ls)\n" +
            "      api GET /v1/panes\n" +
            "      ;;\n" +
            "    focus|close)\n" +
            "      need_id \"usage: launcherctl pane $sub <id>\" \"${1:-}\"\n" +
            "      api POST \"/v1/panes/$1/$sub\" '{}'\n" +
            "      ;;\n" +
            "    resize)\n" +
            "      usage='usage: launcherctl pane resize <id> --size 0.1-0.9 | --columns N | --rows N'\n" +
            "      [ \"$#\" -ge 3 ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "      need_id \"$usage\" \"$1\"\n" +
            "      id=\"$1\"; shift\n" +
            "      case \"$1\" in\n" +
            "        --size|--columns|--rows) key=\"${1#--}\" ;;\n" +
            "        *) echo \"$usage\" >&2; exit 2 ;;\n" +
            "      esac\n" +
            "      api POST \"/v1/panes/$id/resize\" \"{\\\"$key\\\":$(printf '%s' \"$2\" | json_str)}\"\n" +
            "      ;;\n" +
            "    write)\n" +
            "      need_id \"usage: launcherctl pane write <id> [--enter] <text>\" \"${1:-}\"\n" +
            "      id=\"$1\"; shift\n" +
            "      enter=false\n" +
            "      if [ \"${1:-}\" = \"--enter\" ]; then enter=true; shift; fi\n" +
            "      if [ \"$#\" -gt 0 ]; then text=$(printf '%s' \"$*\" | json_str); else text=$(json_str); fi\n" +
            "      api POST \"/v1/panes/$id/write\" \"{\\\"text\\\":$text,\\\"enter\\\":$enter}\"\n" +
            "      ;;\n" +
            "    read)\n" +
            "      usage='usage: launcherctl pane read <id> [--lines N]'\n" +
            "      need_id \"$usage\" \"${1:-}\"\n" +
            "      id=\"$1\"; shift\n" +
            "      lines=60\n" +
            "      if [ \"${1:-}\" = \"--lines\" ]; then need_value \"$#\" \"$1\"; lines=\"$2\"; shift 2; fi\n" +
            "      case \"$lines\" in ''|*[!0-9]*) echo \"$usage\" >&2; exit 2 ;; esac\n" +
            "      api GET \"/v1/panes/$id/text?lines=$lines\"\n" +
            "      ;;\n" +
            "    wait)\n" +
            "      usage='usage: launcherctl pane wait <id> (--match TEXT | --regex RE) [--timeout MS] [--lines N]'\n" +
            "      need_id \"$usage\" \"${1:-}\"\n" +
            "      id=\"$1\"; shift\n" +
            "      key= pattern= timeout=\"$WAIT_DEFAULT_MS\" lines=\n" +
            "      while [ \"$#\" -gt 0 ]; do\n" +
            "        case \"$1\" in\n" +
            "          --match|--regex)\n" +
            "            need_value \"$#\" \"$1\"\n" +
            "            [ -z \"$key\" ] || { echo \"launcherctl pane wait: give --match or --regex, not both\" >&2; exit 2; }\n" +
            "            key=\"${1#--}\"; pattern=\"$2\"; shift 2 ;;\n" +
            "          --timeout) need_value \"$#\" \"$1\"; timeout=\"$2\"; shift 2 ;;\n" +
            "          --lines) need_value \"$#\" \"$1\"; lines=\"$2\"; shift 2 ;;\n" +
            "          *) echo \"launcherctl pane wait: unknown option $1\" >&2; echo \"$usage\" >&2; exit 2 ;;\n" +
            "        esac\n" +
            "      done\n" +
            "      [ -n \"$key\" ] && [ -n \"$pattern\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "      case \"$timeout\" in\n" +
            "        ''|*[!0-9]*) echo \"launcherctl pane wait: --timeout is milliseconds, 0 to $WAIT_MAX_MS\" >&2; exit 2 ;;\n" +
            "      esac\n" +
            "      timeout=$(no_zeros \"$timeout\")\n" +
            "      if [ \"${#timeout}\" -gt 9 ] || [ \"$timeout\" -gt \"$WAIT_MAX_MS\" ]; then\n" +
            "        echo \"launcherctl pane wait: --timeout is milliseconds, 0 to $WAIT_MAX_MS\" >&2\n" +
            "        exit 2\n" +
            "      fi\n" +
            "      body=\"{\\\"$key\\\":$(printf '%s' \"$pattern\" | json_str),\\\"timeout_ms\\\":$timeout\"\n" +
            "      if [ -n \"$lines\" ]; then\n" +
            "        case \"$lines\" in ''|*[!0-9]*) echo \"launcherctl pane wait: --lines is a whole number\" >&2; exit 2 ;; esac\n" +
            "        body=\"$body,\\\"lines\\\":$(printf '%s' \"$lines\" | json_str)\"\n" +
            "      fi\n" +
            "      # The answer only comes when the wait is over, so curl has to outlast it.\n" +
            "      API_MAX_TIME=$((timeout / 1000 + 15))\n" +
            "      api POST \"/v1/panes/$id/wait\" \"$body}\"\n" +
            "      ;;\n" +
            "    *)\n" +
            "      echo \"launcherctl pane: unknown command: $sub\" >&2\n" +
            "      group_help pane >&2\n" +
            "      exit 2\n" +
            "      ;;\n" +
            "  esac\n" +
            "}\n" +
            "window_cmd() {\n" +
            "  sub=\"${1:-}\"\n" +
            "  usage='usage: launcherctl window open [--cwd DIR] [--title NAME] [--no-focus] [--print-id] [--] CMD ARGS... | list | focus <id> | close <id>'\n" +
            "  [ -n \"$sub\" ] && shift || { group_help window >&2; exit 2; }\n" +
            "  case \"${1:-}\" in -h|--help) group_help window; exit 0 ;; esac\n" +
            "  case \"$sub\" in\n" +
            "    list|ls)\n" +
            "      api GET /v1/panes\n" +
            "      ;;\n" +
            "    focus|close)\n" +
            "      need_id \"usage: launcherctl window $sub <id>\" \"${1:-}\"\n" +
            "      api POST \"/v1/windows/$1/$sub\" '{}'\n" +
            "      ;;\n" +
            "    open)\n" +
            "      # Without --cwd the window starts where this command runs, as for pane open.\n" +
            "      title= focus=true cwd=\"${PWD:-}\" print=\n" +
            "      while [ \"$#\" -gt 0 ]; do\n" +
            "        case \"$1\" in\n" +
            "          --cwd) need_value \"$#\" \"$1\"; cwd=\"$2\"; shift 2 ;;\n" +
            "          --title) need_value \"$#\" \"$1\"; title=\"$2\"; shift 2 ;;\n" +
            "          --no-focus) focus=false; shift ;;\n" +
            "          --print-id) print=id; shift ;;\n" +
            "          --) shift; break ;;\n" +
            "          -*) echo \"launcherctl window open: unknown option $1\" >&2; exit 2 ;;\n" +
            "          *) break ;;\n" +
            "        esac\n" +
            "      done\n" +
            "      [ \"$#\" -gt 0 ] || { echo \"launcherctl window open: a command to run is required\" >&2; echo \"$usage\" >&2; exit 2; }\n" +
            "      argv=\n" +
            "      for a in \"$@\"; do\n" +
            "        argv=\"$argv${argv:+,}$(printf '%s' \"$a\" | json_str)\"\n" +
            "      done\n" +
            "      body=\"{\\\"focus\\\":$focus,\\\"command\\\":[$argv]\"\n" +
            "      [ -n \"$title\" ] && body=\"$body,\\\"title\\\":$(printf '%s' \"$title\" | json_str)\"\n" +
            "      [ -n \"$cwd\" ] && body=\"$body,\\\"cwd\\\":$(printf '%s' \"$cwd\" | json_str)\"\n" +
            "      [ -n \"$print\" ] && body=\"$body,\\\"print\\\":\\\"id\\\"\"\n" +
            "      api_print POST /v1/windows \"$body}\"\n" +
            "      ;;\n" +
            "    *)\n" +
            "      echo \"launcherctl window: unknown command: $sub\" >&2\n" +
            "      group_help window >&2\n" +
            "      exit 2\n" +
            "      ;;\n" +
            "  esac\n" +
            "}\n" +
            "notify_cmd() {\n" +
            "  usage='usage: launcherctl notify [--title T] [--id ID] [--urgency low|normal|critical] [--pane ID] <body>'\n" +
            "  title= id= urgency= close= pane=\"${TERMUX_LAUNCHER_PANE:-}\"\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      --close) close=\"${2:-}\"; [ -n \"$close\" ] || { echo \"$usage\" >&2; exit 2; }; shift 2 ;;\n" +
            "      --title) title=\"${2:-}\"; shift 2 ;;\n" +
            "      --id) id=\"${2:-}\"; shift 2 ;;\n" +
            "      --urgency) urgency=\"${2:-}\"; shift 2 ;;\n" +
            "      --pane) pane=\"${2:-}\"; shift 2 ;;\n" +
            "      --) shift; break ;;\n" +
            "      -*) echo \"launcherctl notify: unknown option $1\" >&2; exit 2 ;;\n" +
            "      *) break ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  case \"$urgency\" in\n" +
            "    ''|low|normal|critical) ;;\n" +
            "    *) echo \"launcherctl notify: --urgency must be low, normal or critical\" >&2; exit 2 ;;\n" +
            "  esac\n" +
            "  if [ -n \"$close\" ]; then\n" +
            "    req=\"{\\\"close\\\":$(printf '%s' \"$close\" | json_str)\"\n" +
            "    [ -n \"$pane\" ] && req=\"$req,\\\"pane\\\":$(printf '%s' \"$pane\" | json_str)\"\n" +
            "    api POST /v1/notify \"$req}\"\n" +
            "    return\n" +
            "  fi\n" +
            "  # The body is the arguments, or stdin when there are none (a file, a pipe).\n" +
            "  if [ \"$#\" -gt 0 ]; then body=$(printf '%s' \"$*\" | json_str); else body=$(json_str); fi\n" +
            "  if [ \"$body\" = '\"\"' ] && [ -z \"$title\" ]; then echo \"$usage\" >&2; exit 2; fi\n" +
            "  req=\"{\\\"body\\\":$body\"\n" +
            "  [ -n \"$title\" ] && req=\"$req,\\\"title\\\":$(printf '%s' \"$title\" | json_str)\"\n" +
            "  [ -n \"$id\" ] && req=\"$req,\\\"id\\\":$(printf '%s' \"$id\" | json_str)\"\n" +
            "  [ -n \"$urgency\" ] && req=\"$req,\\\"urgency\\\":\\\"$urgency\\\"\"\n" +
            "  [ -n \"$pane\" ] && req=\"$req,\\\"pane\\\":$(printf '%s' \"$pane\" | json_str)\"\n" +
            "  api POST /v1/notify \"$req}\"\n" +
            "}\n" +
            "progress_cmd() {\n" +
            "  usage='usage: launcherctl progress <0-100|clear|error [PCT]|indeterminate|paused [PCT]> [--pane ID]'\n" +
            "  arg=\"${1:-}\"\n" +
            "  [ -n \"$arg\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "  shift\n" +
            "  pane=\"${TERMUX_LAUNCHER_PANE:-}\" state= pct=\n" +
            "  case \"$arg\" in\n" +
            "    clear|indeterminate) state=\"$arg\" ;;\n" +
            "    error|paused)\n" +
            "      state=\"$arg\"\n" +
            "      # An optional percentage may follow; without one the ring keeps its last value.\n" +
            "      case \"${1:-}\" in ''|-*) ;; *) pct=\"$1\"; shift ;; esac\n" +
            "      ;;\n" +
            "    *[!0-9]*) echo \"$usage\" >&2; exit 2 ;;\n" +
            "    *) state=normal; pct=\"$arg\" ;;\n" +
            "  esac\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      --pane) pane=\"${2:-}\"; shift 2 ;;\n" +
            "      *) echo \"launcherctl progress: unknown option $1\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  if [ -n \"$pct\" ]; then\n" +
            "    case \"$pct\" in *[!0-9]*) echo \"launcherctl progress: percent must be 0-100, got: $pct\" >&2; exit 2 ;; esac\n" +
            "    [ \"$pct\" -le 100 ] || { echo \"launcherctl progress: percent must be 0-100, got: $pct\" >&2; exit 2; }\n" +
            "  fi\n" +
            "  req=\"{\\\"state\\\":\\\"$state\\\"\"\n" +
            "  [ -n \"$pct\" ] && req=\"$req,\\\"percent\\\":$pct\"\n" +
            "  [ -n \"$pane\" ] && req=\"$req,\\\"pane\\\":$(printf '%s' \"$pane\" | json_str)\"\n" +
            "  api POST /v1/progress \"$req}\"\n" +
            "}\n" +
            "clipboard_cmd() {\n" +
            "  usage='usage: launcherctl clipboard copy [<text>] | launcherctl clipboard paste'\n" +
            "  sub=\"${1:-}\"\n" +
            "  [ -n \"$sub\" ] && shift || { echo \"$usage\" >&2; exit 2; }\n" +
            "  case \"$sub\" in\n" +
            "    copy)\n" +
            "      if [ \"$#\" -gt 0 ]; then text=$(printf '%s' \"$*\" | json_str); else text=$(json_str); fi\n" +
            "      api POST /v1/clipboard \"{\\\"text\\\":$text}\"\n" +
            "      ;;\n" +
            "    paste)\n" +
            "      api GET /v1/clipboard\n" +
            "      ;;\n" +
            "    *) echo \"$usage\" >&2; exit 2 ;;\n" +
            "  esac\n" +
            "}\n" +
            "# Percent-encodes every byte, so any app name or search text is safe in a query string.\n" +
            "urlenc() {\n" +
            "  printf '%s' \"$1\" | od -An -tx1 | tr -d '\\n' | sed 's/ /%/g'\n" +
            "}\n" +
            "notifications_cmd() {\n" +
            "  usage='usage: launcherctl notifications [--app PKG|LABEL] [--since 7d|ISO] [--until 1d|ISO] [--query TEXT] [--limit N] [--json] | apps | active | clear [--app PKG|LABEL]'\n" +
            "  what=list\n" +
            "  case \"${1:-}\" in apps|active|clear) what=\"$1\"; shift ;; esac\n" +
            "  app= since= upto= query= limit= json=false\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      --app) [ \"$#\" -ge 2 ] || { echo \"$usage\" >&2; exit 2; }; app=\"$2\"; shift 2 ;;\n" +
            "      --since) [ \"$#\" -ge 2 ] || { echo \"$usage\" >&2; exit 2; }; since=\"$2\"; shift 2 ;;\n" +
            "      --until) [ \"$#\" -ge 2 ] || { echo \"$usage\" >&2; exit 2; }; upto=\"$2\"; shift 2 ;;\n" +
            "      --query) [ \"$#\" -ge 2 ] || { echo \"$usage\" >&2; exit 2; }; query=\"$2\"; shift 2 ;;\n" +
            "      --limit) [ \"$#\" -ge 2 ] || { echo \"$usage\" >&2; exit 2; }; limit=\"$2\"; shift 2 ;;\n" +
            "      --json) json=true; shift ;;\n" +
            "      *) echo \"launcherctl notifications: unknown option $1\" >&2; echo \"$usage\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  if [ \"$what\" = clear ]; then\n" +
            "    if [ -n \"$app\" ]; then api POST /v1/notifications/clear \"{\\\"app\\\":$(printf '%s' \"$app\" | json_str)}\"; else api POST /v1/notifications/clear '{}'; fi\n" +
            "    return\n" +
            "  fi\n" +
            "  case \"$what\" in list) path=/v1/notifications ;; *) path=\"/v1/notifications/$what\" ;; esac\n" +
            "  qs=\n" +
            "  [ \"$json\" = true ] || qs=\"format=text\"\n" +
            "  [ -z \"$app\" ] || qs=\"$qs${qs:+&}app=$(urlenc \"$app\")\"\n" +
            "  [ -z \"$since\" ] || qs=\"$qs${qs:+&}since=$(urlenc \"$since\")\"\n" +
            "  [ -z \"$upto\" ] || qs=\"$qs${qs:+&}until=$(urlenc \"$upto\")\"\n" +
            "  [ -z \"$query\" ] || qs=\"$qs${qs:+&}query=$(urlenc \"$query\")\"\n" +
            "  [ -z \"$limit\" ] || qs=\"$qs${qs:+&}limit=$(urlenc \"$limit\")\"\n" +
            "  api GET \"$path${qs:+?$qs}\"\n" +
            "}\n" +
            "vibrate_cmd() {\n" +
            "  usage='usage: launcherctl vibrate [-d MS] [--force]'\n" +
            "  ms=1000 force=false\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      -d|--duration_ms) ms=\"${2:-}\"; shift 2 || true ;;\n" +
            "      -f|--force) force=true; shift ;;\n" +
            "      *) echo \"$usage\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  case \"$ms\" in ''|*[!0-9]*) echo \"launcherctl vibrate: duration must be milliseconds, got: $ms\" >&2; exit 2 ;; esac\n" +
            "  api POST /v1/vibrate \"{\\\"duration_ms\\\":$ms,\\\"force\\\":$force}\"\n" +
            "}\n" +
            "torch_cmd() {\n" +
            "  case \"${1:-}\" in\n" +
            "    on) api POST /v1/torch '{\"on\":true}' ;;\n" +
            "    off) api POST /v1/torch '{\"on\":false}' ;;\n" +
            "    *) echo 'usage: launcherctl torch on|off' >&2; exit 2 ;;\n" +
            "  esac\n" +
            "}\n" +
            "layout_cmd() {\n" +
            "  sub=\"${1:-}\"; kind=\"${2:-}\"\n" +
            "  case \"$sub\" in\n" +
            "    get)\n" +
            "      [ -n \"$kind\" ] || { echo \"usage: launcherctl layout get <home|terminal|terminal_minimal|display|sizes>\" >&2; exit 2; }\n" +
            "      api POST /v1/layout \"{\\\"op\\\":\\\"get\\\",\\\"kind\\\":\\\"$kind\\\"}\"\n" +
            "      ;;\n" +
            "    set)\n" +
            "      file=\"${3:-}\"\n" +
            "      [ -n \"$kind\" ] && [ -n \"$file\" ] || { echo \"usage: launcherctl layout set <kind> FILE\" >&2; exit 2; }\n" +
            "      [ -r \"$file\" ] || { echo \"launcherctl layout: cannot read $file\" >&2; exit 2; }\n" +
            "      api POST /v1/layout \"{\\\"op\\\":\\\"set\\\",\\\"kind\\\":\\\"$kind\\\",\\\"layout\\\":$(cat \"$file\")}\"\n" +
            "      ;;\n" +
            "    *)\n" +
            "      echo \"usage: launcherctl layout get <kind> | layout set <kind> FILE\" >&2; exit 2\n" +
            "      ;;\n" +
            "  esac\n" +
            "}\n" +
            "config_cmd() {\n" +
            "  usage='usage: launcherctl config get ID | set ID VALUE | list [--json] | export | apply FILE'\n" +
            "  case \"${1:-}\" in\n" +
            "    get)\n" +
            "      [ \"$#\" -eq 2 ] && [ -n \"$2\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "      api POST /v1/config \"{\\\"op\\\":\\\"get\\\",\\\"id\\\":$(printf '%s' \"$2\" | json_str)}\"\n" +
            "      ;;\n" +
            "    set)\n" +
            "      [ \"$#\" -eq 3 ] && [ -n \"$2\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "      api POST /v1/config \"{\\\"op\\\":\\\"set\\\",\\\"id\\\":$(printf '%s' \"$2\" | json_str),\\\"value\\\":$(printf '%s' \"$3\" | json_str)}\"\n" +
            "      ;;\n" +
            "    list)\n" +
            "      case \"$#:${2:-}\" in\n" +
            "        1:) api POST /v1/config '{\"op\":\"list\",\"format\":\"text\"}' ;;\n" +
            "        2:--json) api POST /v1/config '{\"op\":\"list\"}' ;;\n" +
            "        *) echo \"$usage\" >&2; exit 2 ;;\n" +
            "      esac\n" +
            "      ;;\n" +
            "    export)\n" +
            "      [ \"$#\" -eq 1 ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "      api POST /v1/config '{\"op\":\"export\"}'\n" +
            "      ;;\n" +
            "    apply)\n" +
            "      [ \"$#\" -eq 2 ] && [ -n \"$2\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "      if [ \"$2\" = - ]; then body=$(json_str); else\n" +
            "        [ -r \"$2\" ] || { echo \"launcherctl config: cannot read $2\" >&2; exit 2; }\n" +
            "        body=$(json_str < \"$2\")\n" +
            "      fi\n" +
            "      api POST /v1/config \"{\\\"op\\\":\\\"apply\\\",\\\"text\\\":$body}\"\n" +
            "      ;;\n" +
            "    *) echo \"$usage\" >&2; exit 2 ;;\n" +
            "  esac\n" +
            "}\n" +
            "look_cmd() {\n" +
            "  usage='usage: launcherctl look get|set|reset ... (see launcherctl look --help)'\n" +
            "  op=\"${1:-}\"\n" +
            "  case \"$op\" in get|set|reset) shift ;; *) echo \"$usage\" >&2; exit 2 ;; esac\n" +
            "  prop='' val='' elem='' have_val=0\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      --element) [ \"$#\" -ge 2 ] || { echo \"$usage\" >&2; exit 2; }; elem=\"$2\"; shift 2 ;;\n" +
            "      --page|--kind) echo 'launcherctl look: the look is the same on every page: leave out --page and --kind' >&2; exit 2 ;;\n" +
            "      -*) echo \"launcherctl look: unknown option $1\" >&2; exit 2 ;;\n" +
            "      *) if [ -z \"$prop\" ]; then prop=\"$1\"; elif [ \"$have_val\" -eq 0 ] && [ \"$op\" = set ]; then val=\"$1\"; have_val=1; else echo \"$usage\" >&2; exit 2; fi; shift ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  [ \"$op\" = reset ] || [ -n \"$prop\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "  [ \"$op\" != set ] || [ \"$have_val\" -eq 1 ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "  body=\"{\\\"op\\\":\\\"$op\\\",\\\"property\\\":$(printf '%s' \"$prop\" | json_str)\"\n" +
            "  [ \"$op\" != set ] || body=\"$body,\\\"value\\\":$(printf '%s' \"$val\" | json_str)\"\n" +
            "  [ -z \"$elem\" ] || body=\"$body,\\\"element\\\":$(printf '%s' \"$elem\" | json_str)\"\n" +
            "  api POST /v1/look \"$body}\"\n" +
            "}\n" +
            "volume_cmd() {\n" +
            "  if [ \"$#\" -eq 0 ]; then api GET /v1/volume; return; fi\n" +
            "  [ \"$#\" -eq 2 ] || { echo 'usage: launcherctl volume [STREAM VALUE]' >&2; exit 2; }\n" +
            "  case \"$2\" in ''|*[!0-9]*) echo \"launcherctl volume: value must be a whole number, got: $2\" >&2; exit 2 ;; esac\n" +
            "  api POST /v1/volume \"{\\\"stream\\\":$(printf '%s' \"$1\" | json_str),\\\"volume\\\":$2}\"\n" +
            "}\n" +
            "wallpaper_cmd() {\n" +
            "  usage='usage: launcherctl wallpaper set FILE [--home|--lock|--both] | get'\n" +
            "  case \"${1:-}\" in\n" +
            "    get) api GET /v1/wallpaper; return ;;\n" +
            "    set) shift ;;\n" +
            "    *) echo \"$usage\" >&2; exit 2 ;;\n" +
            "  esac\n" +
            "  target=both file=''\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      --home) target=home; shift ;;\n" +
            "      --lock) target=lock; shift ;;\n" +
            "      --both) target=both; shift ;;\n" +
            "      --) shift; file=\"${1:-}\"; break ;;\n" +
            "      -*) echo \"launcherctl wallpaper: unknown option $1\" >&2; exit 2 ;;\n" +
            "      *) [ -z \"$file\" ] || { echo \"$usage\" >&2; exit 2; }; file=\"$1\"; shift ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  [ -n \"$file\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "  case \"$file\" in /*) ;; *) file=\"$PWD/$file\" ;; esac\n" +
            "  [ -f \"$file\" ] || { echo \"launcherctl wallpaper: no such file: $file\" >&2; exit 2; }\n" +
            "  path=$(printf '%s' \"$file\" | json_str)\n" +
            "  api POST /v1/wallpaper \"{\\\"path\\\":$path,\\\"target\\\":\\\"$target\\\"}\"\n" +
            "}\n" +
            "toast_cmd() {\n" +
            "  usage='usage: launcherctl toast [--short] <text>'\n" +
            "  short=false\n" +
            "  while [ \"$#\" -gt 0 ]; do\n" +
            "    case \"$1\" in\n" +
            "      -s|--short) short=true; shift ;;\n" +
            "      --) shift; break ;;\n" +
            "      -*) echo \"launcherctl toast: unknown option $1\" >&2; exit 2 ;;\n" +
            "      *) break ;;\n" +
            "    esac\n" +
            "  done\n" +
            "  if [ \"$#\" -gt 0 ]; then text=$(printf '%s' \"$*\" | json_str); else text=$(json_str); fi\n" +
            "  if [ \"$text\" = '\"\"' ]; then echo \"$usage\" >&2; exit 2; fi\n" +
            "  api POST /v1/toast \"{\\\"text\\\":$text,\\\"short\\\":$short}\"\n" +
            "}\n" +
            "cmd=\"${1:-help}\"\n" +
            "# launcherctl <group> --help prints that group's help. A group that only works with a\n" +
            "# command prints the same help to stderr and exits 2 when given none, rather than acting.\n" +
            "case \"${2:-}\" in\n" +
            "  -h|--help) group_help \"$cmd\" && exit 0 ;;\n" +
            "esac\n" +
            "if [ \"$#\" -eq 1 ]; then\n" +
            "  case \"$cmd\" in\n" +
            "    launch|action|pane|window|agent|progress|clipboard|keyboard|torch|wallpaper|x11|linux-app|media|config|layout)\n" +
            "      group_help \"$cmd\" >&2\n" +
            "      exit 2\n" +
            "      ;;\n" +
            "  esac\n" +
            "fi\n" +
            "case \"$cmd\" in\n" +
            "  -h|--help|help)\n" +
            "    if [ \"$#\" -ge 2 ]; then\n" +
            "      group_help \"$2\" || { echo \"launcherctl: no such group: $2\" >&2; exit 2; }\n" +
            "    else\n" +
            "      print_help\n" +
            "    fi\n" +
            "    ;;\n" +
            "  launch)\n" +
            "    shift || true\n" +
            "    [ \"$#\" -gt 0 ] || { echo \"usage: launcherctl launch <app name or package>\" >&2; exit 2; }\n" +
            "    need_server\n" +
            "    QUERY=$(printf '%s' \"$*\" | sed 's/\\\\/\\\\\\\\/g; s/\"/\\\\\"/g')\n" +
            "    curl -fsS --connect-timeout 2 --max-time 10 -X POST \\\n" +
            "      -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: application/json\" \\\n" +
            "      --data \"{\\\"query\\\":\\\"$QUERY\\\"}\" \"$BASE/v1/apps/launch\"\n" +
            "    ;;\n" +
            "  pane)\n" +
            "    shift || true\n" +
            "    pane_cmd \"$@\"\n" +
            "    ;;\n" +
            "  window)\n" +
            "    shift || true\n" +
            "    window_cmd \"$@\"\n" +
            "    ;;\n" +
            "  agent)\n" +
            "    shift || true\n" +
            "    agent_cmd \"$@\"\n" +
            "    ;;\n" +
            "  notify)\n" +
            "    shift || true\n" +
            "    notify_cmd \"$@\"\n" +
            "    ;;\n" +
            "  progress)\n" +
            "    shift || true\n" +
            "    progress_cmd \"$@\"\n" +
            "    ;;\n" +
            "  clipboard)\n" +
            "    shift || true\n" +
            "    clipboard_cmd \"$@\"\n" +
            "    ;;\n" +
            "  notifications)\n" +
            "    shift || true\n" +
            "    notifications_cmd \"$@\"\n" +
            "    ;;\n" +
            "  vibrate)\n" +
            "    shift || true\n" +
            "    vibrate_cmd \"$@\"\n" +
            "    ;;\n" +
            "  torch)\n" +
            "    shift || true\n" +
            "    torch_cmd \"$@\"\n" +
            "    ;;\n" +
            "  battery)\n" +
            "    api GET /v1/battery\n" +
            "    ;;\n" +
            "  motion-log)\n" +
            "    case \"${2:-}\" in\n" +
            "      dump)\n" +
            "        # The buffered lines, one per line, oldest first.\n" +
            "        out=$(api GET /v1/motion-log) || { printf '%s\\n' \"$out\"; exit 1; }\n" +
            "        case \"$out\" in\n" +
            "          *'\"lines\":[]'*) ;;\n" +
            "          *) printf '%s\\n' \"$out\" | sed 's/^.*\"lines\":\\[\"//; s/\"\\]}$//; s/\",\"/\\n/g' ;;\n" +
            "        esac\n" +
            "        ;;\n" +
            "      clear) api POST /v1/motion-log/clear '{}' ;;\n" +
            "      places) api GET /v1/motion-log/places ;;\n" +
            "      go) [ -n \"${3:-}\" ] || { echo 'usage: launcherctl motion-log go home:N|workspace:N' >&2; exit 2; }\n" +
            "        api POST /v1/motion-log/go \"{\\\"place\\\":\\\"$3\\\"}\" ;;\n" +
            "      *) echo 'usage: launcherctl motion-log dump|clear|places|go PLACE' >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  pagebar-glass)\n" +
            "    case \"${2:-}\" in\n" +
            "      '') api GET /v1/pagebar-glass ;;\n" +
            "      concave|well) api POST /v1/pagebar-glass \"{\\\"style\\\":\\\"$2\\\"}\" ;;\n" +
            "      *) echo 'usage: launcherctl pagebar-glass [concave|well]' >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  layout)\n" +
            "    shift || true; layout_cmd \"$@\"\n" +
            "    ;;\n" +
            "  config)\n" +
            "    shift || true\n" +
            "    config_cmd \"$@\"\n" +
            "    ;;\n" +
            "  look)\n" +
            "    shift || true\n" +
            "    look_cmd \"$@\"\n" +
            "    ;;\n" +
            "  volume)\n" +
            "    shift || true\n" +
            "    volume_cmd \"$@\"\n" +
            "    ;;\n" +
            "  toast)\n" +
            "    shift || true\n" +
            "    toast_cmd \"$@\"\n" +
            "    ;;\n" +
            "  wallpaper)\n" +
            "    shift || true\n" +
            "    wallpaper_cmd \"$@\"\n" +
            "    ;;\n" +
            "  keyboard)\n" +
            "    shift || true\n" +
            "    sub=\"${1:-}\"\n" +
            "    [ \"$sub\" = show ] || [ \"$sub\" = hide ] || \\\n" +
            "      { echo \"usage: launcherctl keyboard show|hide [--source manual|focus] [--hold]\" >&2; exit 2; }\n" +
            "    shift || true\n" +
            "    source=manual hold=false\n" +
            "    while [ \"$#\" -gt 0 ]; do\n" +
            "      case \"$1\" in\n" +
            "        --source) source=\"${2:-}\"; shift 2 || true ;;\n" +
            "        --hold) hold=true; shift ;;\n" +
            "        *) echo \"launcherctl keyboard: unknown option $1\" >&2; exit 2 ;;\n" +
            "      esac\n" +
            "    done\n" +
            "    [ \"$source\" = manual ] || [ \"$source\" = focus ] || \\\n" +
            "      { echo \"launcherctl keyboard: --source must be manual or focus\" >&2; exit 2; }\n" +
            "    # --hold only means anything on hide: it asks the launcher to keep the keyboard\n" +
            "    # down until this same shell either shows it again or ends, not for one call.\n" +
            "    api POST \"/v1/keyboard/$sub\" \"{\\\"source\\\":\\\"$source\\\",\\\"hold\\\":$hold}\"\n" +
            "    ;;\n" +
            "  x11)\n" +
            "    shift || true\n" +
            "    case \"${1:-}\" in\n" +
            "      gpu)\n" +
            "        # What this phone's GPU can do for Linux apps on the display, and the exact\n" +
            "        # environment that asks for it: JSON, or with --env lines to eval in a shell.\n" +
            "        # --table is the profile list termux-x11-gpu-setup benchmarks.\n" +
            "        case \"${2:-}\" in\n" +
            "          --env) api GET \"/v1/x11/gpu?format=env\" ;;\n" +
            "          --table) api GET \"/v1/x11/gpu?format=table\" ;;\n" +
            "          --lent-ready) api GET \"/v1/x11/gpu?format=lent-ready\" ;;\n" +
            "          --lent-check) api GET \"/v1/x11/gpu?format=lent-check&app=${3:-tl-gl-check}\" ;;\n" +
            "          --wayland-env) api GET \"/v1/x11/gpu?format=wayland-env&profile=${3:-}&x=${4:-}\" ;;\n" +
            "          *) api GET /v1/x11/gpu ;;\n" +
            "        esac\n" +
            "        ;;\n" +
            "      *) echo \"usage: launcherctl x11 gpu [--env|--table|--wayland-env PROFILE [XDISPLAY]|--lent-ready|--lent-check [APPID]]\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  action)\n" +
            "    usage='usage: launcherctl action list [--json] | run ID [NAME=VALUE...]'\n" +
            "    case \"${2:-}:$#\" in\n" +
            "      list:2) api GET /v1/actions ;;\n" +
            "      list:3) [ \"$3\" = --json ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "        api GET \"/v1/actions?format=json\" ;;\n" +
            "      run:2) echo \"$usage\" >&2; exit 2 ;;\n" +
            "      run:*)\n" +
            "        [ -n \"$3\" ] || { echo \"$usage\" >&2; exit 2; }\n" +
            "        id=$(printf '%s' \"$3\" | json_str) values=''\n" +
            "        shift 3\n" +
            "        for pair in \"$@\"; do\n" +
            "          case \"$pair\" in ?*=*) ;; *) echo \"launcherctl action: not NAME=VALUE: $pair\" >&2; exit 2 ;; esac\n" +
            "          values=\"$values${values:+,}$(printf '%s' \"${pair%%=*}\" | json_str):$(printf '%s' \"${pair#*=}\" | json_str)\"\n" +
            "        done\n" +
            "        api POST /v1/actions/run \"{\\\"id\\\":$id,\\\"arguments\\\":{$values}}\"\n" +
            "        ;;\n" +
            "      *) echo \"$usage\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  linux-apps)\n" +
            "    case \"${2:-}\" in\n" +
            "      '') api GET /v1/linux-apps ;;\n" +
            "      --json) api GET \"/v1/linux-apps?format=json\" ;;\n" +
            "      *) echo 'usage: launcherctl linux-apps [--json]' >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  linux-app)\n" +
            "    if [ \"${2:-}\" = open ] && [ \"$#\" -eq 3 ] && [ -n \"$3\" ]; then\n" +
            "      api POST /v1/linux-apps/open \"{\\\"id\\\":$(printf '%s' \"$3\" | json_str)}\"\n" +
            "    else\n" +
            "      echo 'usage: launcherctl linux-app open ID' >&2; exit 2\n" +
            "    fi\n" +
            "    ;;\n" +
            "  dns)\n" +
            "    if [ \"$#\" -eq 1 ]; then\n" +
            "      api GET /v1/dns\n" +
            "    elif [ \"$#\" -eq 2 ] && [ \"$2\" = sync ]; then\n" +
            "      api POST /v1/dns/sync '{}'\n" +
            "    else\n" +
            "      echo 'usage: launcherctl dns [sync]' >&2; exit 2\n" +
            "    fi\n" +
            "    ;;\n" +
            "  media)\n" +
            "    shift || true\n" +
            "    sub=\"${1:-}\" name=\"${2:-}\"\n" +
            "    case \"$sub\" in\n" +
            "      player|gone|seeked) ;;\n" +
            "      streams)\n" +
            "        case \"$name\" in ''|*[!0-9]*) echo \"usage: launcherctl media streams COUNT\" >&2; exit 2 ;; esac\n" +
            "        api POST \"/v1/media/streams?playing=$name\" '{}'\n" +
            "        exit $?\n" +
            "        ;;\n" +
            "      *) group_help media >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    # A bus name, which is also safe in a URL as it stands.\n" +
            "    case \"$name\" in\n" +
            "      org.mpris.MediaPlayer2.*) ;;\n" +
            "      *) echo \"launcherctl media: NAME must be an MPRIS bus name\" >&2; exit 2 ;;\n" +
            "    esac\n" +
            "    case \"$name\" in *[!A-Za-z0-9._-]*) echo \"launcherctl media: NAME must be an MPRIS bus name\" >&2; exit 2 ;; esac\n" +
            "    case \"$sub\" in\n" +
            "      gone) api POST \"/v1/media/gone?name=$name\" '{}' ;;\n" +
            "      seeked)\n" +
            "        position=\"${3:-}\"\n" +
            "        case \"$position\" in ''|-|*[!0-9-]*|?*-*) echo \"usage: launcherctl media seeked NAME MICROSECONDS\" >&2; exit 2 ;; esac\n" +
            "        api POST \"/v1/media/seeked?name=$name&position=$position\" '{}'\n" +
            "        ;;\n" +
            "      player)\n" +
            "        pid=\"${3:-0}\"\n" +
            "        case \"$pid\" in ''|*[!0-9]*) pid=0 ;; esac\n" +
            "        need_server\n" +
            "        # The reply goes as it was printed, on stdin; the launcher reads it.\n" +
            "        out=$(curl -sS --connect-timeout 2 --max-time \"$API_MAX_TIME\" -X POST -w '\\n%{http_code}' \\\n" +
            "          -H \"Authorization: Bearer $TOKEN\" -H \"Content-Type: text/plain\" \\\n" +
            "          --data-binary @- \"$BASE/v1/media/player?name=$name&pid=$pid\")\n" +
            "        code=$(printf '%s\\n' \"$out\" | tail -n 1)\n" +
            "        printf '%s\\n' \"$out\" | sed '$d'\n" +
            "        [ \"$code\" -lt 400 ] 2>/dev/null\n" +
            "        ;;\n" +
            "    esac\n" +
            "    ;;\n" +
            "  *)\n" +
            "    echo \"launcherctl: unknown command: $cmd\" >&2\n" +
            "    echo \"launcherctl supports: launch, action, pane, window, agent, notify, progress, clipboard, notifications, keyboard, vibrate, torch, battery, motion-log, look, config, volume, toast, wallpaper, x11, linux-apps, linux-app, dns, media. For local AI use tai.\" >&2\n" +
            "    exit 2\n" +
            "    ;;\n" +
            "esac\n";
    }

    /**
     * Removes helpers shipped by older builds: the @tai alias and the launcherctl agent/MCP
     * clients whose server-side endpoints no longer exist. launcherctl itself is not on the
     * list: it is reinstalled above as the launch-only client.
     */
    private void deleteLegacyHelperScripts() {
        String[] legacyPaths = {
            TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/@tai",
            TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/launcherctl-mcp",
            TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/launcher-restart",
        };
        for (String path : legacyPaths) {
            File file = new File(path);
            if (file.exists() && !file.delete()) {
                Logger.logWarn(LOG_TAG, "Failed to remove legacy helper at " + file.getAbsolutePath());
            }
        }
    }

    private void writeTextFile(String path, String content) throws IOException {
        File file = new File(path);
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Failed to create dir for " + path);
        }
        try (FileOutputStream stream = new FileOutputStream(file, false)) {
            stream.write(content.getBytes(StandardCharsets.UTF_8));
        }
        file.setReadable(false, false);
        file.setWritable(false, false);
        file.setReadable(true, true);
        file.setWritable(true, true);
    }

    /** The mode {@link #writeExecutableTextFile} leaves behind: owner rw, everyone r and x. */
    private static final int EXECUTABLE_SCRIPT_MODE = 0755;

    /**
     * Installs a CLI script, unless the one there already has this content and mode: every start
     * of the server and every bootstrap callback asks, and the tai script alone is a thousand
     * lines, so an unchanged install costs a stat and a read instead of a rewrite and four chmods.
     */
    private void writeExecutableTextFile(String path, String content) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        File file = new File(path);
        if (hasContent(file, bytes) && hasMode(file, EXECUTABLE_SCRIPT_MODE)) return;
        writeTextFile(path, content);
        if (file.exists()) {
            file.setExecutable(true, false);
            file.setReadable(true, false);
        }
    }

    /** True when {@code file} is a regular file holding exactly {@code expected}. */
    static boolean hasContent(@NonNull File file, @NonNull byte[] expected) {
        if (!file.isFile() || file.length() != expected.length) return false;
        byte[] actual = new byte[expected.length];
        try (InputStream input = new java.io.FileInputStream(file)) {
            int offset = 0;
            while (offset < actual.length) {
                int count = input.read(actual, offset, actual.length - offset);
                if (count < 0) return false;
                offset += count;
            }
            // Longer than it said a moment ago: it is being written, so it is not ours yet.
            if (input.read() != -1) return false;
        } catch (IOException e) {
            return false;
        }
        return java.util.Arrays.equals(actual, expected);
    }

    /** True when {@code file}'s permission bits are exactly {@code mode}; false when unknown. */
    private static boolean hasMode(@NonNull File file, int mode) {
        try {
            return (android.system.Os.stat(file.getAbsolutePath()).st_mode & 07777) == mode;
        } catch (Exception e) {
            return false;
        }
    }

    /** Stores the tier override ({@code auto}, 1, 2 or 3) and answers with the tier it gives now. */
    private JSONObject setTierOverride(Context context, @Nullable String body) throws JSONException {
        JSONObject request = body == null || body.trim().isEmpty() ? new JSONObject() : new JSONObject(body);
        String value = request.optString("tier", "").trim().toLowerCase(Locale.ROOT);
        if (!"auto".equals(value) && !"1".equals(value) && !"2".equals(value) && !"3".equals(value)) {
            return statusError(400, "bad_request", "tier must be 1, 2, 3 or auto.");
        }
        TaiSettings settings = new TaiSettings(context);
        settings.setTierOverride(value);
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("tierOverride", settings.getTierOverrideValue());
        // Read-only here: Settings, TAI, Advanced, Memory limits is where it changes.
        response.put("memoryMode", settings.getMemoryMode().id);
        response.put("tier", com.termux.ai.TaiDeviceTier.forDevice(context).number());
        return response;
    }

    /** A device route's answer that carries {@link ConfigCommand#TEXT} as text/plain, else null. */
    @Nullable
    static HttpResponse textAnswer(@NonNull JSONObject result) {
        String text = result.optString(ConfigCommand.TEXT, null);
        if (text == null) return null;
        return new HttpResponse(200, "text/plain; charset=utf-8",
            text.getBytes(StandardCharsets.UTF_8), null);
    }

    private HttpResponse jsonResponse(JSONObject response) {
        int statusCode = response.optInt("_statusCode", 200);
        response.remove("_statusCode");
        // A handler (embeddings' insufficient-memory refusal, e.g.) may ask for a Retry-After header
        // without going through the rate limiter; see TaiManager's embedding_memory / 503 refusal.
        int retryAfterSeconds = response.optInt("_retryAfterSeconds", 0);
        response.remove("_retryAfterSeconds");
        if (statusCode >= 400 || (!response.optBoolean("ok", true) && response.has("error"))) {
            try {
                withOpenAiErrorEnvelope(response, statusCode);
            } catch (JSONException ignored) {
            }
        }
        Map<String, String> headers = null;
        if (retryAfterSeconds > 0) {
            headers = new HashMap<>();
            headers.put("Retry-After", Integer.toString(retryAfterSeconds));
        }
        return new HttpResponse(statusCode, "application/json; charset=utf-8",
            response.toString().getBytes(StandardCharsets.UTF_8), headers);
    }

    static HttpResponse ollamaJsonResponse(JSONObject response) throws JSONException {
        int statusCode = response.optInt("_statusCode", 200);
        response.remove("_statusCode");
        Object error = response.opt("error");
        if (error instanceof JSONObject) {
            JSONObject nested = (JSONObject) error;
            response.put("error", nested.optString("message", "Request failed"));
        }
        return new HttpResponse(statusCode, "application/json; charset=utf-8",
            response.toString().getBytes(StandardCharsets.UTF_8), null);
    }

    private HttpResponse sseResponse(BodyWriter bodyWriter) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-cache");
        headers.put("X-Accel-Buffering", "no");
        return new HttpResponse(200, "text/event-stream; charset=utf-8", bodyWriter, headers);
    }

    private HttpResponse ndjsonResponse(BodyWriter bodyWriter) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-cache");
        headers.put("X-Accel-Buffering", "no");
        return new HttpResponse(200, "application/x-ndjson; charset=utf-8", bodyWriter, headers);
    }

    /** Plain text written line by line as it happens: what {@code tai benchmark} prints live. */
    private HttpResponse textStreamResponse(BodyWriter bodyWriter) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-cache");
        headers.put("X-Accel-Buffering", "no");
        return new HttpResponse(200, "text/plain; charset=utf-8", bodyWriter, headers);
    }

    /** A single chat reply from Feature request, as the OpenAI chat route returns it. */
    private static JSONObject chatReply(Context context, String body) throws JSONException {
        return FeatureRequest.get(context).reply(FeatureRequest.Call.http(FeatureRequest.Kind.CHAT, body));
    }

    private static JSONObject completionReply(Context context, String body) throws JSONException {
        return FeatureRequest.get(context).reply(FeatureRequest.Call.http(FeatureRequest.Kind.COMPLETION, body));
    }

    /**
     * Streams a chat or completion from Feature request into one of this server's writers: TEXT and
     * ERROR events go to {@code onEvent} as the exact OpenAI chunk, DONE to {@code onDone}, WAITING and
     * LOADING to nothing.
     *
     * The writers' IOException (the HTTP client went away) must come out of this sink, never be
     * swallowed: Feature request cancels that one request when its sink throws, which stops the
     * generation (or drops the remote connection) instead of letting it run on unheard.
     */
    private static void streamFeature(Context context, FeatureRequest.Kind kind, String body,
                                      TaiManager.OpenAiStreamSink sink) throws JSONException, IOException {
        FeatureRequest.get(context).start(FeatureRequest.Call.http(kind, body).stream(true), event -> {
            if (event.type == FeatureRequest.Event.Type.DONE) {
                sink.onDone();
            } else if (event.openAi != null) {
                sink.onEvent(event.openAi);
            }
        }).await();
    }

    private void writeResponsesStream(Context context, String chatBody, OutputStream output) throws IOException {
        String responseId = "resp_" + System.currentTimeMillis();
        String messageId = "msg_" + System.currentTimeMillis();
        final String model;
        try {
            model = new JSONObject(chatBody).optString("model", "");
            JSONObject created = TaiApiCompatibility.responseEnvelope(responseId, model, "in_progress");
            writeSseEvent(output, new JSONObject().put("type", "response.created").put("response", created).toString());
            JSONObject item = TaiApiCompatibility.messageOutputItem(messageId, "", "in_progress");
            writeSseEvent(output, new JSONObject().put("type", "response.output_item.added")
                .put("output_index", 0).put("item", item).toString());
            writeSseEvent(output, new JSONObject().put("type", "response.content_part.added")
                .put("item_id", messageId).put("output_index", 0).put("content_index", 0)
                .put("part", new JSONObject().put("type", "output_text").put("text", "").put("annotations", new JSONArray())).toString());
        } catch (JSONException e) {
            throw new IOException(e);
        }
        StringBuilder fullText = new StringBuilder();
        boolean[] failed = new boolean[]{false};
        try {
            streamFeature(context, FeatureRequest.Kind.CHAT, chatBody, new TaiManager.OpenAiStreamSink() {
                @Override
                public void onEvent(@NonNull JSONObject event) throws IOException {
                    try {
                        if (event.has("error")) {
                            failed[0] = true;
                            JSONObject failure = TaiApiCompatibility.responseEnvelope(responseId, model, "failed");
                            failure.put("error", event.opt("error"));
                            writeSseEvent(output, new JSONObject().put("type", "response.failed").put("response", failure).toString());
                            return;
                        }
                        JSONArray choices = event.optJSONArray("choices");
                        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
                        JSONObject delta = choice == null ? null : choice.optJSONObject("delta");
                        if (delta == null) return;
                        String text = delta.optString("content", "");
                        if (!text.isEmpty()) {
                            fullText.append(text);
                            writeSseEvent(output, new JSONObject().put("type", "response.output_text.delta")
                                .put("item_id", messageId).put("output_index", 0).put("content_index", 0)
                                .put("delta", text).toString());
                        }
                        JSONArray calls = delta.optJSONArray("tool_calls");
                        if (calls != null) for (int i = 0; i < calls.length(); i++) {
                            JSONObject call = calls.optJSONObject(i);
                            if (call == null) continue;
                            JSONObject function = call.optJSONObject("function");
                            String callId = call.optString("id", "call_" + i);
                            String itemId = "fc_" + callId;
                            String name = function == null ? "" : function.optString("name", "");
                            String arguments = function == null ? "{}" : function.optString("arguments", "{}");
                            JSONObject functionItem = new JSONObject().put("type", "function_call").put("id", itemId)
                                .put("call_id", callId).put("name", name).put("arguments", "").put("status", "in_progress");
                            writeSseEvent(output, new JSONObject().put("type", "response.output_item.added")
                                .put("output_index", i + 1).put("item", functionItem).toString());
                            writeSseEvent(output, new JSONObject().put("type", "response.function_call_arguments.delta")
                                .put("item_id", itemId).put("output_index", i + 1).put("delta", arguments).toString());
                            writeSseEvent(output, new JSONObject().put("type", "response.function_call_arguments.done")
                                .put("item_id", itemId).put("output_index", i + 1).put("arguments", arguments).toString());
                            functionItem.put("arguments", arguments).put("status", "completed");
                            writeSseEvent(output, new JSONObject().put("type", "response.output_item.done")
                                .put("output_index", i + 1).put("item", functionItem).toString());
                        }
                    } catch (JSONException e) {
                        throw new IOException(e);
                    }
                }

                @Override
                public void onDone() throws IOException {
                    try {
                        if (failed[0]) {
                            writeSseEvent(output, "[DONE]");
                            return;
                        }
                        writeSseEvent(output, new JSONObject().put("type", "response.output_text.done")
                            .put("item_id", messageId).put("output_index", 0).put("content_index", 0)
                            .put("text", fullText.toString()).toString());
                        JSONObject doneItem = TaiApiCompatibility.messageOutputItem(messageId, fullText.toString(), "completed");
                        writeSseEvent(output, new JSONObject().put("type", "response.output_item.done")
                            .put("output_index", 0).put("item", doneItem).toString());
                        JSONObject completed = TaiApiCompatibility.responseEnvelope(responseId, model, "completed");
                        completed.put("output", new JSONArray().put(doneItem));
                        completed.put("usage", new JSONObject().put("input_tokens", 0).put("output_tokens", 0).put("total_tokens", 0));
                        writeSseEvent(output, new JSONObject().put("type", "response.completed").put("response", completed).toString());
                        writeSseEvent(output, "[DONE]");
                    } catch (JSONException e) {
                        throw new IOException(e);
                    }
                }
            });
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private void writeOllamaChatStream(Context context, String chatBody, OutputStream output, boolean generate) throws IOException {
        final String model;
        try {
            model = new JSONObject(chatBody).optString("model", "");
        } catch (JSONException e) {
            throw new IOException(e);
        }
        try {
            streamFeature(context, FeatureRequest.Kind.CHAT, chatBody, new TaiManager.OpenAiStreamSink() {
                @Override
                public void onEvent(@NonNull JSONObject event) throws IOException {
                    try {
                        if (event.has("error")) {
                            writeNdjsonEvent(output, new JSONObject().put("error", event.opt("error")));
                            return;
                        }
                        JSONArray choices = event.optJSONArray("choices");
                        JSONObject choice = choices == null ? null : choices.optJSONObject(0);
                        JSONObject delta = choice == null ? null : choice.optJSONObject("delta");
                        if (delta == null || delta.length() == 0) return;
                        JSONObject chunk = new JSONObject().put("model", model)
                            .put("created_at", Instant.now().toString()).put("done", false);
                        if (generate) {
                            chunk.put("response", delta.optString("content", ""));
                        } else {
                            JSONObject message = new JSONObject().put("role", "assistant")
                                .put("content", delta.optString("content", ""));
                            if (delta.has("tool_calls")) message.put("tool_calls", delta.opt("tool_calls"));
                            chunk.put("message", message);
                        }
                        writeNdjsonEvent(output, chunk);
                    } catch (JSONException e) {
                        throw new IOException(e);
                    }
                }

                @Override
                public void onDone() throws IOException {
                    try {
                        JSONObject done = new JSONObject().put("model", model)
                            .put("created_at", Instant.now().toString()).put("done", true)
                            .put("done_reason", "stop").put("total_duration", 0L).put("load_duration", 0L)
                            .put("prompt_eval_count", 0).put("prompt_eval_duration", 0L)
                            .put("eval_count", 0).put("eval_duration", 0L);
                        if (generate) done.put("response", "");
                        else done.put("message", new JSONObject().put("role", "assistant").put("content", ""));
                        writeNdjsonEvent(output, done);
                    } catch (JSONException e) {
                        throw new IOException(e);
                    }
                }
            });
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private void writeNdjsonEvent(OutputStream output, JSONObject event) throws IOException {
        output.write((event.toString() + "\n").getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    private void writeChatCompletionStream(Context context, String body, OutputStream output) throws IOException {
        try {
            streamFeature(context, FeatureRequest.Kind.CHAT, body, new TaiManager.OpenAiStreamSink() {
                @Override
                public void onEvent(@NonNull JSONObject event) throws IOException {
                    writeSseEvent(output, event.toString());
                }

                @Override
                public void onDone() throws IOException {
                    writeSseEvent(output, "[DONE]");
                }
            });
        } catch (JSONException e) {
            writeSseJsonError(output, "internal_error", e.getMessage());
            writeSseEvent(output, "[DONE]");
        }
    }

    /** Bench v1 events as SSE, one {@code data:} line per event, ended by {@code [DONE]}. */
    private void writeBenchStream(Context context, String body, OutputStream output) throws IOException {
        try {
            TaiManager.getInstance(context).benchHost().benchRun(body, new TaiManager.OpenAiStreamSink() {
                @Override
                public void onEvent(@NonNull JSONObject event) throws IOException {
                    writeSseEvent(output, event.toString());
                }

                @Override
                public void onDone() throws IOException {
                    writeSseEvent(output, "[DONE]");
                }
            });
        } catch (JSONException e) {
            writeSseJsonError(output, "internal_error", e.getMessage());
            writeSseEvent(output, "[DONE]");
        }
    }

    /** The same events as the lines {@code tai benchmark} shows; token events are not printed. */
    private void writeBenchTextStream(Context context, String body, OutputStream output) throws IOException {
        try {
            TaiManager.getInstance(context).benchHost().benchRun(body, new TaiManager.OpenAiStreamSink() {
                @Override
                public void onEvent(@NonNull JSONObject event) throws IOException {
                    String line = TaiCliFormatter.formatBenchEvent(event);
                    if (line == null) return;
                    output.write(line.getBytes(StandardCharsets.UTF_8));
                    output.flush();
                }

                @Override
                public void onDone() {
                }
            });
        } catch (JSONException e) {
            output.write(("  error: " + e.getMessage() + "\n").getBytes(StandardCharsets.UTF_8));
            output.flush();
        }
    }

    private void writeCompletionStream(Context context, String body, OutputStream output) throws IOException {
        try {
            streamFeature(context, FeatureRequest.Kind.COMPLETION, body, new TaiManager.OpenAiStreamSink() {
                @Override
                public void onEvent(@NonNull JSONObject event) throws IOException {
                    writeSseEvent(output, event.toString());
                }

                @Override
                public void onDone() throws IOException {
                    writeSseEvent(output, "[DONE]");
                }
            });
        } catch (JSONException e) {
            writeSseJsonError(output, "internal_error", e.getMessage());
            writeSseEvent(output, "[DONE]");
        }
    }

    /**
     * POST /v1/ai/subject, {@code tai subject}: {@code {photo, output, model:
     * ormbg|u2net|sam2-encoder, accelerator: cpu|gpu|auto, stream}} downloads the model when
     * it is missing (on mobile data too), then makes the mask of the photo and answers the run's
     * result object ({@link com.termux.ai.SubjectMaker.Result}): ok, cancelled, code, message, model,
     * acceleratorRequested, acceleratorUsed, loadMs, inferenceMs, totalMs, rssBeforeBytes,
     * hwmAfterBytes, lowestAvailableBytes, maskWritten, a failure included, with status 200. The SAM
     * encoder only times its run: no {@code output} is needed and no file is written.
     * With {@code stream} and {@code X-TAI-Output: text} the answer is lines: {@code download N},
     * {@code stage NAME N}, then {@code done PATH}, {@code timed no mask written} or
     * {@code error TEXT} and {@code measure TEXT} lines. {@code /v1/ai/subject/cancel} stops the download or the run.
     */
    private HttpResponse subjectMake(Context context, HttpRequest request) throws JSONException {
        JSONObject body = new JSONObject(request.body == null || request.body.trim().isEmpty() ? "{}" : request.body);
        String photo = body.optString("photo", "").trim();
        String output = body.optString("output", "").trim();
        String model = body.optString("model", "").trim();
        String modelId = com.termux.ai.TaiSubjectModels.model(model);
        // The SAM encoder only times its run: it writes nothing and needs no output path.
        boolean needsOutput = modelId == null || com.termux.ai.TaiSubjectModels.writesMask(modelId);
        if (photo.isEmpty() || (output.isEmpty() && needsOutput)) {
            JSONObject error = jsonError("bad_request", "A photo and an output path are required.");
            error.put("_statusCode", 400);
            return jsonResponse(error);
        }
        File outputFile = output.isEmpty() ? null : new File(output);
        // Blank means the phone's own choice when no model is named, else the CPU.
        String accelerator = body.optString("accelerator", "");
        // A measurement option: a lowered free-memory floor in MB for this run (the guard clamps it).
        String floorMb = body.has("floorMb") ? body.optString("floorMb", "") : "";
        boolean text = body.optBoolean("stream", false) && "text".equalsIgnoreCase(request.headers.get("x-tai-output"));
        if (text) {
            return textStreamResponse(out -> {
                com.termux.ai.SubjectMaker.Result result = TaiSubject.run(context, new File(photo), outputFile,
                    model, accelerator, floorMb, true, new TaiSubject.Listener() {
                        @Override
                        public void onDownloading(int percent) {
                            writeQuietly(out, TaiCliFormatter.subjectDownloadLine(percent));
                        }

                        @Override
                        public void onMaking(String stage, int percent) {
                            writeQuietly(out, TaiCliFormatter.subjectStageLine(stage, percent));
                        }
                    });
                try {
                    writeTextLine(out, TaiCliFormatter.subjectResultLines(result.toJson(), output));
                } catch (JSONException e) {
                    writeTextLine(out, "error " + e.getMessage() + "\n");
                }
            });
        }
        return jsonResponse(TaiSubject.run(context, new File(photo), outputFile, model, accelerator, floorMb, true,
            new TaiSubject.Listener() {
                @Override
                public void onDownloading(int percent) {
                }

                @Override
                public void onMaking(String stage, int percent) {
                }
            }).toJson());
    }

    /**
     * POST /v1/ai/layered/download, {@code tai layered download}: {@code {allowMetered, stream}}
     * downloads the whole set of models a Layered photo needs on this phone as one job and answers
     * {@code {ok, cancelled, code, message, modelId, doneBytes, bytesToFetch, setBytes}}; a failure
     * is {@code ok:false} with status 200. {@code allowMetered} (default false) lets a transfer
     * paused for the network go on over mobile data. With {@code stream} and {@code X-TAI-Output:
     * text} the answer is lines: {@code size MB}, {@code download PERCENT}, then {@code done},
     * {@code cancelled} or {@code error CODE: message}. GET /v1/ai/layered answers the set and what is
     * on the phone; /v1/ai/layered/cancel stops the download; /v1/ai/layered/delete removes the set.
     */
    private HttpResponse layeredDownload(Context context, HttpRequest request) throws JSONException {
        JSONObject body = new JSONObject(request.body == null || request.body.trim().isEmpty() ? "{}" : request.body);
        boolean allowMetered = body.optBoolean("allowMetered", false);
        boolean text = body.optBoolean("stream", false) && "text".equalsIgnoreCase(request.headers.get("x-tai-output"));
        if (text) {
            return textStreamResponse(out -> {
                JSONObject result = TaiLayeredPhoto.download(context, allowMetered, new TaiLayeredPhoto.Listener() {
                    @Override
                    public void onStart(long bytesToFetch, long setBytes) {
                        writeQuietlyLayered(out, TaiCliFormatter.layeredSizeLine(bytesToFetch));
                    }

                    @Override
                    public void onProgress(long doneBytes, long bytesToFetch) {
                        writeQuietlyLayered(out, TaiCliFormatter.layeredProgressLine(doneBytes, bytesToFetch));
                    }
                });
                writeTextLine(out, TaiCliFormatter.layeredResultLines(result));
            });
        }
        return jsonResponse(TaiLayeredPhoto.download(context, allowMetered, new TaiLayeredPhoto.Listener() {
            @Override
            public void onStart(long bytesToFetch, long setBytes) {
            }

            @Override
            public void onProgress(long doneBytes, long bytesToFetch) {
            }
        }));
    }

    /**
     * POST /v1/ai/layered/make, {@code tai layered make}: {@code {photo, id, level, stream}} makes a
     * Layered photo of the photo at the path {@code photo} (a new id and folder), or retries the
     * failed make {@code id} (then {@code photo} is not needed), and answers when it ends:
     * {@code {ok, cancelled, code, message, id, folder, front: subject|depth|none, model, empty, level,
     * ms: {download, depth, subject, fill, save}}}; a failure is {@code ok:false} with status 200.
     * {@code level} (0-1) is where the depth map is cut on a phone that runs no subject model.
     * Downloads started here may use mobile data. With {@code stream} and {@code X-TAI-Output: text}
     * the answer is lines: {@code step NAME STEPPERCENT PERCENT}, then {@code done ID FOLDER} with
     * {@code measure} lines, {@code cancelled} or {@code error CODE: message}. The make belongs to the
     * app, not to this request: a client that leaves cancels it, as {@code /v1/ai/layered/make/cancel} does.
     * GET /v1/ai/layered/photos lists the made Layered photos; POST /v1/ai/layered/remove {@code {id}} deletes one.
     */
    private HttpResponse layeredMake(Context context, HttpRequest request) throws JSONException {
        JSONObject body = new JSONObject(request.body == null || request.body.trim().isEmpty() ? "{}" : request.body);
        String photo = body.optString("photo", "").trim();
        String id = body.optString("id", "").trim();
        float level = body.has("level") ? (float) body.optDouble("level", Double.NaN) : Float.NaN;
        boolean text = body.optBoolean("stream", false) && "text".equalsIgnoreCase(request.headers.get("x-tai-output"));
        if (text) {
            return textStreamResponse(out -> {
                JSONObject result = runLayeredMake(context, photo, id, level, out);
                writeTextLine(out, TaiCliFormatter.layeredMakeResultLines(result));
            });
        }
        return jsonResponse(runLayeredMake(context, photo, id, level, null));
    }

    /** Starts the make and waits for its end, writing the steps to {@code out} when there is one. */
    private JSONObject runLayeredMake(Context context, String photo, String id, float level, OutputStream out) {
        LayeredMaker maker = LayeredMaker.get(context);
        LayeredMaker.Started started = maker.start(photo.isEmpty() ? null : new File(photo),
            id.isEmpty() ? null : id, level, true);
        if (!started.accepted) {
            try {
                return new JSONObject().put("ok", false).put("cancelled", false).put("code", started.code)
                    .put("message", started.message);
            } catch (JSONException e) {
                return new JSONObject();
            }
        }
        String lastStep = "";
        int lastPercent = -1;
        while (true) {
            LayeredMaker.State state = maker.state();
            if (!state.id.equals(started.id)) {
                // Another make replaced this one before its end was read.
                try {
                    return new JSONObject().put("ok", false).put("cancelled", false).put("code", "run_failed")
                        .put("message", "The Layered photo could not be made. Try again.");
                } catch (JSONException e) {
                    return new JSONObject();
                }
            }
            if (state.phase != LayeredMaker.Phase.RUNNING) return state.toJson();
            if (out != null && !state.step.isEmpty()
                && (!state.step.equals(lastStep) || state.stepPercent != lastPercent)) {
                lastStep = state.step;
                lastPercent = state.stepPercent;
                try {
                    writeTextLine(out, TaiCliFormatter.layeredMakeStepLine(state.step, state.stepPercent, state.percent));
                } catch (IOException e) {
                    maker.cancel();
                    out = null;
                }
            }
            try {
                Thread.sleep(200L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                maker.cancel();
                return maker.state().toJson();
            }
        }
    }

    /** GET /v1/ai/layered/photos: {@code {ok, photos: [{id, folder, front, model, empty, level, createdAt}]}}, newest first. */
    private JSONObject layeredPhotos(Context context) throws JSONException {
        org.json.JSONArray photos = new org.json.JSONArray();
        for (LayeredStore.Entry entry : LayeredStore.list(context)) {
            LayeredStore.Choices c = entry.choices;
            JSONObject item = new JSONObject().put("id", entry.id)
                .put("folder", LayeredStore.dir(context, entry.id).getPath())
                .put("front", c.empty ? LayeredStore.Front.NONE.stored : c.front.stored).put("model", c.model)
                .put("empty", c.empty).put("createdAt", c.createdAtMs);
            if (!Float.isNaN(c.level)) item.put("level", (double) c.level);
            photos.put(item);
        }
        return new JSONObject().put("ok", true).put("photos", photos);
    }

    /** POST /v1/ai/layered/remove {@code {id}}: deletes a Layered photo's folder; {@code {ok, removed, code, message}}. */
    private JSONObject layeredRemove(Context context, HttpRequest request) throws JSONException {
        JSONObject body = new JSONObject(request.body == null || request.body.trim().isEmpty() ? "{}" : request.body);
        String id = body.optString("id", "").trim();
        boolean existed;
        try {
            existed = LayeredStore.dir(context, id).isDirectory();
        } catch (IllegalArgumentException e) {
            return new JSONObject().put("ok", false).put("removed", false).put("code", "bad_request")
                .put("message", "A Layered photo id is required.");
        }
        if (LayeredMaker.get(context).isMaking(id)) {
            return new JSONObject().put("ok", false).put("removed", false).put("code", "make_busy")
                .put("message", "That Layered photo is being made. Stop it first.");
        }
        boolean gone = LayeredStore.delete(context, id);
        if (gone && existed && id.equals(activeLayeredPhotoId(context))) {
            // The wallpaper was this one: it stays the same photo, drawn plain.
            LayeredPhotoWallpaper.clearNow(context);
            DeviceControlRoutes.homeWallpaperLanded(context.getApplicationContext(), ManagedWallpaper.FLAGS_HOME);
        }
        return new JSONObject().put("ok", gone).put("removed", gone && existed)
            .put("code", gone ? "" : "write_failed").put("message", gone ? "" : "It could not be removed.");
    }

    /**
     * POST /v1/ai/layered/tap {@code {id, x, y, add, out?, remake?}}: one tap of tap-to-choose on a
     * made Layered photo, as the making screen runs it, without saving it into the photo: the
     * object's mask goes to {@code out} (a 256 x 256 grey PNG over the whole photo) when given.
     * {@code remake} ({@code cpu} or {@code gpu}) makes the photo's features again on that
     * accelerator first. Answers {@code {ok, code, message, id, x, y, add, out, tap, encoded,
     * frontPercentBefore, frontPercentAfter}}; {@code tap.detail} holds the decoder's three scores,
     * the mask's coverage, the features' figures and whether the decoder was warm.
     */
    private JSONObject layeredTap(Context context, HttpRequest request) throws JSONException {
        JSONObject body = new JSONObject(request.body == null || request.body.trim().isEmpty() ? "{}" : request.body);
        String id = body.optString("id", "").trim();
        double x = body.optDouble("x", Double.NaN);
        double y = body.optDouble("y", Double.NaN);
        boolean add = body.optBoolean("add", true);
        String outPath = body.optString("out", "").trim();
        String remake = body.optString("remake", "").trim();
        JSONObject reply = new JSONObject().put("id", id).put("x", x).put("y", y).put("add", add);
        if (id.isEmpty() || !(x >= 0.0 && x <= 1.0) || !(y >= 0.0 && y <= 1.0)
            || !(remake.isEmpty() || "cpu".equals(remake) || "gpu".equals(remake))
            || !(outPath.isEmpty() || outPath.startsWith("/"))) {
            return reply.put("ok", false).put("code", "bad_request")
                .put("message", "An id, x and y from 0 to 1, an absolute --out path and --remake cpu or gpu are what it takes.");
        }
        try {
            LayeredStore.dir(context, id);
        } catch (IllegalArgumentException e) {
            return reply.put("ok", false).put("code", "bad_request").put("message", "That is not a Layered photo id.");
        }
        if (LayeredMaker.get(context).isMaking(id)) {
            return reply.put("ok", false).put("code", "make_busy")
                .put("message", "That Layered photo is being made. Wait for it, or stop it first.");
        }
        File out = outPath.isEmpty() ? new File(context.getCacheDir(), "layered-tap-probe.png") : new File(outPath);
        LayeredTapping.Outcome outcome = LayeredTapping.tapTo(context, id, (float) x, (float) y, out,
            remake.isEmpty() ? null : remake, () -> { });
        if (outcome.encoded != null) reply.put("encoded", outcome.encoded.toJson());
        if (outcome.result != null) {
            reply.put("tap", outcome.result.toJson());
            reply.put("message", outcome.result.message);
        }
        if (outcome.ok) {
            double[] front = LayeredTapping.frontWith(context, id, out, (float) x, (float) y, add);
            if (front != null) reply.put("frontPercentBefore", front[0]).put("frontPercentAfter", front[1]);
        } else if (!reply.has("message") || reply.optString("message").isEmpty()) {
            reply.put("message", LayeredTapping.CODE_NOT_TAPPABLE.equals(outcome.code)
                ? "That Layered photo is not made." : "The tap did not work.");
        }
        if (outPath.isEmpty()) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
        }
        return reply.put("ok", outcome.ok).put("code", outcome.code).put("out", outcome.ok ? outPath : "");
    }

    /**
     * POST /v1/ai/layered/apply {@code {id}}: makes a made Layered photo the wallpaper, as a photo
     * set from the picker; {@code {ok, applied, code, message}}.
     */
    private JSONObject layeredApply(Context context, HttpRequest request) throws JSONException {
        JSONObject body = new JSONObject(request.body == null || request.body.trim().isEmpty() ? "{}" : request.body);
        String id = body.optString("id", "").trim();
        if (id.isEmpty()) {
            return new JSONObject().put("ok", false).put("applied", false).put("code", "bad_request")
                .put("message", "A Layered photo id is required.");
        }
        String error = LayeredPhotoWallpaper.applyNow(context, id);
        if (error == null) {
            DeviceControlRoutes.homeWallpaperLanded(context.getApplicationContext(), ManagedWallpaper.FLAGS_HOME);
            return new JSONObject().put("ok", true).put("applied", true).put("code", "").put("message", "");
        }
        String message;
        switch (error) {
            case "bad_request": message = "That is not a Layered photo id."; break;
            case "not_found": message = "There is no such Layered photo."; break;
            case "not_made": message = "That Layered photo is not finished."; break;
            default: message = "The wallpaper could not be set."; break;
        }
        return new JSONObject().put("ok", false).put("applied", false).put("code", error)
            .put("message", message);
    }

    /** The id of the Layered photo the wallpaper is drawn from, or empty. */
    private static String activeLayeredPhotoId(Context context) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context.getApplicationContext(), false);
        return preferences == null ? "" : LayeredPhotoWallpaper.activeId(preferences.getSharedPreferences());
    }

    /** POST /v1/ai/layered/clear: the wallpaper stays the same photo, drawn plain; {@code {ok}}. */
    private JSONObject layeredClear(Context context) throws JSONException {
        LayeredPhotoWallpaper.clearNow(context);
        DeviceControlRoutes.homeWallpaperLanded(context.getApplicationContext(), ManagedWallpaper.FLAGS_HOME);
        return new JSONObject().put("ok", true);
    }

    /** A progress line that cannot be written (the client left) stops the download. */
    private void writeQuietlyLayered(OutputStream output, String text) {
        try {
            writeTextLine(output, text);
        } catch (IOException e) {
            TaiLayeredPhoto.cancel();
        }
    }

    /** A progress line that cannot be written (the client left) stops the request. */
    private void writeQuietly(OutputStream output, String text) {
        try {
            writeTextLine(output, text);
        } catch (IOException e) {
            TaiSubject.cancel();
        }
    }

    private void writeSseJsonError(OutputStream output, String code, String message) throws IOException {
        JSONObject error = jsonError(code, message == null ? "" : message);
        writeSseEvent(output, error.toString());
    }

    private void writeSseEvent(OutputStream output, String data) throws IOException {
        output.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    private HttpResponse maybeTextResponse(HttpRequest request, String command, JSONObject response) {
        if (!"text".equalsIgnoreCase(request.headers.get("x-tai-output"))) {
            return jsonResponse(response);
        }
        int statusCode = response.optInt("_statusCode", 200);
        response.remove("_statusCode");
        String body = TaiCliFormatter.format(command, response);
        return new HttpResponse(statusCode, "text/plain; charset=utf-8",
            body.getBytes(StandardCharsets.UTF_8), null);
    }

    private static boolean secureEquals(String expected, String actual) {
        byte[] e = expected.getBytes(StandardCharsets.UTF_8);
        byte[] a = actual.getBytes(StandardCharsets.UTF_8);
        if (e.length != a.length) return false;
        int result = 0;
        for (int i = 0; i < e.length; i++) {
            result |= (e[i] ^ a[i]);
        }
        return result == 0;
    }

    private void cleanupSocket() {
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            } finally {
                serverSocket = null;
            }
        }
    }

    private void closeQuietly(Socket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private static class HttpRequest {
        String method;
        String target;
        String path;
        String query;
        Map<String, String> headers;
        String body;
        /** The body as received; multipart uploads are read from here, never from the decoded string. */
        byte[] bodyBytes = new byte[0];
    }

    static class HttpResponse {
        final int statusCode;
        final String contentType;
        final byte[] body;
        final BodyWriter bodyWriter;
        final Map<String, String> headers;

        HttpResponse(int statusCode, String contentType, byte[] body, Map<String, String> headers) {
            this.statusCode = statusCode;
            this.contentType = contentType;
            this.body = body != null ? body : new byte[0];
            this.bodyWriter = null;
            this.headers = headers;
        }

        HttpResponse(int statusCode, String contentType, BodyWriter bodyWriter, Map<String, String> headers) {
            this.statusCode = statusCode;
            this.contentType = contentType;
            this.body = new byte[0];
            this.bodyWriter = bodyWriter;
            this.headers = headers;
        }
    }

    private interface BodyWriter {
        void write(OutputStream output) throws IOException;
    }

    private static class HttpParseException extends Exception {
        final int statusCode;
        final String errorCode;

        HttpParseException(int statusCode, String errorCode, String message) {
            super(message);
            this.statusCode = statusCode;
            this.errorCode = errorCode;
        }
    }

    private static class SimpleRateLimiter {
        private final int maxRequests;
        private final long windowMs;
        private final Deque<Long> timestamps = new ArrayDeque<>();

        SimpleRateLimiter(int maxRequests, long windowMs) {
            this.maxRequests = maxRequests;
            this.windowMs = windowMs;
        }

        synchronized boolean allow() {
            long now = System.currentTimeMillis();
            while (!timestamps.isEmpty() && (now - timestamps.peekFirst()) > windowMs) {
                timestamps.removeFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }

        synchronized long retryAfterSeconds() {
            if (timestamps.isEmpty()) return 1;
            long waitMs = (timestamps.peekFirst() + windowMs) - System.currentTimeMillis();
            if (waitMs <= 0) return 1;
            return (waitMs + 999) / 1000;
        }
    }

    private static class AppSearchCandidate {
        final LauncherAppEntry entry;
        final int tier;

        AppSearchCandidate(LauncherAppEntry entry, int tier) {
            this.entry = entry;
            this.tier = tier;
        }
    }

    static class AppLaunchMatch {
        final int statusCode;
        final String errorCode;
        final String message;
        final LauncherAppEntry entry;
        final JSONArray candidates;

        AppLaunchMatch(int statusCode, String errorCode, String message, LauncherAppEntry entry, JSONArray candidates) {
            this.statusCode = statusCode;
            this.errorCode = errorCode;
            this.message = message;
            this.entry = entry;
            this.candidates = candidates != null ? candidates : new JSONArray();
        }

        static AppLaunchMatch success(LauncherAppEntry entry) {
            return new AppLaunchMatch(200, null, null, entry, null);
        }

        static AppLaunchMatch error(int statusCode, String errorCode, String message) {
            return new AppLaunchMatch(statusCode, errorCode, message, null, null);
        }

        static AppLaunchMatch error(int statusCode, String errorCode, String message, JSONArray candidates) {
            return new AppLaunchMatch(statusCode, errorCode, message, null, candidates);
        }
    }
}
