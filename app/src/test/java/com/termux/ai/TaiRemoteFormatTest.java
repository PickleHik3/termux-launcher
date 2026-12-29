package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Which format a server speaks, and that requests then go out in it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiRemoteFormatTest {

    @Test
    public void anAddressMayNameItsFormat() {
        assertEquals(TaiRemoteFormat.MESSAGES, TaiRemoteFormat.named("https://api.anthropic.com"));
        assertEquals(TaiRemoteFormat.MESSAGES, TaiRemoteFormat.named("https://api.anthropic.com/v1/"));
        assertEquals(TaiRemoteFormat.OPENAI, TaiRemoteFormat.named("https://api.anthropic.com/v1/chat/completions"));
        assertEquals(TaiRemoteFormat.MESSAGES, TaiRemoteFormat.named("https://x.example/anthropic/v1"));
        assertEquals(TaiRemoteFormat.MESSAGES, TaiRemoteFormat.named("https://x.example/api/v1/messages"));
        assertEquals(TaiRemoteFormat.RESPONSES, TaiRemoteFormat.named("https://api.openai.com/v1/responses/"));
        assertNull("OpenAI stays on chat completions", TaiRemoteFormat.named("https://api.openai.com/v1"));
        assertNull(TaiRemoteFormat.named("https://x.example/v1"));
        assertNull(TaiRemoteFormat.named("https://api.anthropic.com.example/v1"));
    }

    @Test
    public void aServersAnswersTellItsFormat() {
        assertEquals("has both", TaiRemoteFormat.OPENAI, TaiRemoteFormat.judge(400, 400));
        assertEquals(TaiRemoteFormat.OPENAI, TaiRemoteFormat.judge(422, 404));
        assertEquals(TaiRemoteFormat.MESSAGES, TaiRemoteFormat.judge(404, 400));
        assertEquals("needs a key", TaiRemoteFormat.MESSAGES, TaiRemoteFormat.judge(404, 401));
        assertEquals("needs a key", TaiRemoteFormat.OPENAI, TaiRemoteFormat.judge(401, 404));
        assertNull("asks for the key before it looks", TaiRemoteFormat.judge(401, 401));
        assertNull("nothing there", TaiRemoteFormat.judge(404, 404));
        assertEquals("broken by an empty request", TaiRemoteFormat.OPENAI, TaiRemoteFormat.judge(500, 404));
        assertEquals("broken by an empty request", TaiRemoteFormat.MESSAGES, TaiRemoteFormat.judge(404, 500));
        for (int passing : new int[] {302, 429, 500, 503, 521, 529}) {
            assertNull("an outage says nothing: " + passing, TaiRemoteFormat.judge(passing, passing));
        }
        assertNull(TaiRemoteFormat.judge(0, 0));
    }

    /** A server that only has {@code /v1/messages}, as the app meets it: found, listed, tested and asked. */
    @Test
    public void aMessagesServerIsFoundAndAskedInItsOwnFormat() throws Exception {
        try (MessagesServer server = new MessagesServer()) {
            assertEquals(TaiRemoteFormat.MESSAGES,
                new TaiRemoteClient(null, server.address(), "key-1", TaiRemoteFormat.OPENAI).findFormat());
            TaiRemoteClient client = new TaiRemoteClient(null, server.address(), "key-1", TaiRemoteFormat.MESSAGES);
            assertEquals(Collections.singletonList("mini"), client.listModels().ids);
            assertTrue(client.testConnection("mini").ok);
            JSONObject reply = client.chatCompletions(chat(), 5_000L, new TaiRemoteClient.Cancel());
            assertEquals("Hi there", reply.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"));
            StringBuilder streamed = new StringBuilder();
            client.chatCompletionsStream(chat(), 5_000L, new TaiManager.OpenAiStreamSink() {
                @Override public void onEvent(@NonNull JSONObject event) {
                    streamed.append(event.optJSONArray("choices").optJSONObject(0).optJSONObject("delta").optString("content"));
                }

                @Override public void onDone() { streamed.append(" done"); }
            }, new TaiRemoteClient.Cancel());
            assertEquals("Hi there done", streamed.toString());
            assertEquals(Collections.emptyList(), server.refused);
        }
    }

    /** As the client meets a Responses server: its address, the bearer key, a retry, a whole reply and a stream. */
    @Test
    public void aResponsesServerIsAskedInItsOwnFormat() throws Exception {
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        try (MessagesServer server = new MessagesServer() {
            @Override void answer(@NonNull Socket client, @NonNull String request, @NonNull String key, @NonNull String version,
                                  @NonNull String body) throws Exception {
                JSONObject sent = new JSONObject(body);
                asked.add(request.split(" ")[1] + " " + sent.has("temperature"));
                if (sent.has("temperature")) reply(client, "400 Bad Request", "application/json",
                    "{\"error\":{\"message\":\"Unsupported parameter: 'temperature'.\"}}");
                else if (sent.optBoolean("stream")) reply(client, "200 OK", "text/event-stream",
                    "event: response.output_text.delta\ndata: {\"type\":\"response.output_text.delta\",\"delta\":\"Hi\"}\n\n"
                    + "event: response.completed\ndata: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\"}}\n\n");
                else reply(client, "200 OK", "application/json", "{\"status\":\"completed\",\"output\":[{\"type\":\"message\","
                    + "\"content\":[{\"type\":\"output_text\",\"text\":\"Hi\"}]}]}");
            }
        }) {
            TaiRemoteClient client = new TaiRemoteClient(null, server.address() + "/v1/responses", "key-1", TaiRemoteFormat.RESPONSES);
            assertTrue(client.testConnection("mini").ok);
            JSONObject reply = client.chatCompletions(new JSONObject(chat()).put("temperature", 0.3).toString(), 5_000L,
                new TaiRemoteClient.Cancel());
            assertEquals("Hi", reply.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"));
            List<String> heard = new ArrayList<>();
            client.chatCompletionsStream(chat(), 5_000L, new TaiManager.OpenAiStreamSink() {
                @Override public void onEvent(@NonNull JSONObject event) {
                    heard.add(event.has("error") ? "error" : event.optJSONArray("choices").optJSONObject(0)
                        .optJSONObject("delta").optString("content"));
                }

                @Override public void onDone() { heard.add("done"); }
            }, new TaiRemoteClient.Cancel());
            assertEquals(java.util.Arrays.asList("Hi", "", "done"), heard);
        }
        assertEquals(java.util.Arrays.asList("/v1/responses false", "/v1/responses true", "/v1/responses false",
            "/v1/responses false"), asked);
    }

    @NonNull
    private static String chat() throws Exception {
        return new JSONObject().put("model", "mini").put("messages", new JSONArray()
            .put(new JSONObject().put("role", "user").put("content", "Hi"))).toString();
    }

    /** An agent asks once a step: a service that takes no temperature while it thinks is not made to refuse it at each. */
    @Test
    public void whatAServiceRefusedIsNotSentToItAgain() throws Exception {
        List<String> temperatures = Collections.synchronizedList(new ArrayList<>());
        try (MessagesServer server = new MessagesServer() {
            @Override void answer(@NonNull Socket client, @NonNull String request, @NonNull String key, @NonNull String version,
                                  @NonNull String body) throws Exception {
                JSONObject asked = new JSONObject(body);
                String warm = asked.optString("temperature");
                temperatures.add(warm);
                if (warm.equals("0.2") && asked.has("reasoning_effort")) reply(client, "400 Bad Request", "application/json",
                    "{\"error\":{\"message\":\"'temperature' does not support 0.2 with this model.\"}}");
                else reply(client, "200 OK", "text/event-stream", "data: [DONE]\n\n");
            }
        }) {
            for (String effort : new String[] {"high", "high", null}) {
                new TaiRemoteClient(null, server.address() + "/v1", "key-1", TaiRemoteFormat.OPENAI).chatCompletionsStream(
                    new JSONObject(chat()).put("temperature", 0.2).putOpt("reasoning_effort", effort).toString(), 5_000L, new TaiManager.OpenAiStreamSink() {
                        @Override public void onEvent(@NonNull JSONObject event) { }

                        @Override public void onDone() { }
                    }, new TaiRemoteClient.Cancel());
            }
        }
        assertEquals(java.util.Arrays.asList("0.2", "", "", "0.2"), temperatures);
    }

    /** One chat's thought that a service refuses says nothing of the model: the other chats go on asking it to think. */
    @Test
    public void aRefusedThoughtTurnsThinkingOffForNoOtherChat() throws Exception {
        List<Boolean> thinks = Collections.synchronizedList(new ArrayList<>());
        try (MessagesServer server = new MessagesServer() {
            @Override void answer(@NonNull Socket client, @NonNull String request, @NonNull String key, @NonNull String version,
                                  @NonNull String body) throws Exception {
                thinks.add(new JSONObject(body).has("thinking"));
                if (body.contains("signature")) reply(client, "400 Bad Request", "application/json",
                    "{\"error\":{\"message\":\"messages.1.content.0: Invalid `signature` in `thinking` block\"}}");
                else super.answer(client, request, key, version, body);
            }
        }) {
            JSONObject tool = new JSONObject().put("type", "function").put("function", new JSONObject().put("name", "ls"));
            String fresh = new JSONObject(chat()).put("tools", new JSONArray().put(tool)).toString();
            JSONObject thought = new JSONObject().put("type", "reasoning.text").put("text", "Hm.").put("signature", "x");
            JSONObject spoilt = new JSONObject(fresh);
            spoilt.getJSONArray("messages").put(new JSONObject().put("role", "assistant").put("content", "Done.")
                .put("reasoning_details", new JSONArray().put(thought))).put(new JSONObject().put("role", "user").put("content", "Again"));
            for (String chat : new String[] {spoilt.toString(), fresh}) {
                new TaiRemoteClient(null, server.address(), "key-1", TaiRemoteFormat.MESSAGES).chatCompletionsStream(chat, 5_000L,
                    new TaiManager.OpenAiStreamSink() {
                        @Override public void onEvent(@NonNull JSONObject event) { }

                        @Override public void onDone() { }
                    }, new TaiRemoteClient.Cancel());
            }
        }
        assertEquals(java.util.Arrays.asList(true, false, true), thinks);
    }

    /** The server takes the word on what to do with a thought that no longer fits only beside this header. */
    @Test
    public void aRequestWithToolsToAMessagesServerNamesTheBetaItNeeds() throws Exception {
        try (MessagesServer server = new MessagesServer()) {
            TaiRemoteClient client = new TaiRemoteClient(null, server.address(), "key-1", TaiRemoteFormat.MESSAGES);
            client.chatCompletions(chat(), 5_000L, new TaiRemoteClient.Cancel());
            JSONObject tool = new JSONObject().put("type", "function").put("function", new JSONObject().put("name", "ls"));
            client.chatCompletions(new JSONObject(chat()).put("tools", new JSONArray().put(tool)).toString(), 5_000L,
                new TaiRemoteClient.Cancel());
            assertEquals(java.util.Arrays.asList("", TaiMessagesFormat.BETA), server.betas);
        }
    }

    /** What a new try may cure is marked, and an answer that broke off is no whole answer. */
    @Test
    public void aFailureOfTheMomentIsToldFromOneThatStays() throws Exception {
        String words = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hi\"}}]}\n\n";
        String ended = "data: {\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n";
        assertEquals("Hi, passing", streamed("200 OK", words));
        assertEquals("Hi, done", streamed("200 OK", words + ended));
        assertEquals("Hi, done", streamed("200 OK", words + "data: [DONE]\n\n"));
        assertEquals("Hi, passing", streamed("200 OK", words + "data: {\"error\":{\"message\":\"Upstream failed\"}}\n\n"));
        assertEquals("stays", streamed("200 OK", "data: {\"error\":{\"status_code\":429,\"message\":\"You exceeded your current quota\"}}\n\n"));
        assertEquals("passing", streamed("502 Bad Gateway", "{}"));
        assertEquals("stays", streamed("401 Unauthorized", "{}"));
    }

    /** What the reader of a stream hears when the server answers so. */
    @NonNull
    private static String streamed(@NonNull String status, @NonNull String body) throws Exception {
        List<String> heard = new ArrayList<>();
        try (MessagesServer server = new MessagesServer() {
            @Override void answer(@NonNull Socket client, @NonNull String request, @NonNull String key, @NonNull String version,
                                  @NonNull String asked) throws Exception {
                reply(client, status, "text/event-stream", body);
            }
        }) {
            new TaiRemoteClient(null, server.address() + "/v1", "key-1", TaiRemoteFormat.OPENAI).chatCompletionsStream(chat(), 5_000L,
                new TaiManager.OpenAiStreamSink() {
                    private boolean failed;

                    @Override public void onEvent(@NonNull JSONObject event) {
                        failed = event.has("error");
                        JSONObject tai = event.optJSONObject("tai");
                        if (failed) heard.add(tai != null && tai.optBoolean(TaiRemoteClient.PASSING) ? "passing" : "stays");
                        else if (body.contains("Hi") && heard.isEmpty()) heard.add("Hi");
                    }

                    @Override public void onDone() { if (!failed) heard.add("done"); }
                }, new TaiRemoteClient.Cancel());
        }
        return String.join(", ", heard);
    }

    /** One request a connection; what a real server would refuse lands in {@link #refused}. */
    private static class MessagesServer implements AutoCloseable {
        final List<String> refused = Collections.synchronizedList(new ArrayList<>());
        /** The {@code anthropic-beta} of each request, empty for none. */
        final List<String> betas = Collections.synchronizedList(new ArrayList<>());
        private final ServerSocket socket = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));

        MessagesServer() throws IOException {
            Thread thread = new Thread(() -> {
                while (!socket.isClosed()) {
                    try (Socket client = socket.accept()) {
                        serve(client);
                    } catch (Exception e) {
                        if (!socket.isClosed()) refused.add(String.valueOf(e));
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        @NonNull
        String address() {
            return "http://127.0.0.1:" + socket.getLocalPort();
        }

        private void serve(@NonNull Socket client) throws Exception {
            BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            if (line == null) return;
            String[] request = line.split(" ");
            String key = "";
            String version = "";
            String beta = "";
            int length = 0;
            while (!(line = in.readLine()).isEmpty()) {
                String lower = line.toLowerCase(Locale.ROOT);
                String value = line.substring(line.indexOf(':') + 1).trim();
                if (lower.startsWith("x-api-key:")) key = value;
                if (lower.startsWith("anthropic-version:")) version = value;
                if (lower.startsWith("anthropic-beta:")) beta = value;
                if (lower.startsWith("content-length:")) length = Integer.parseInt(value);
            }
            betas.add(beta);
            char[] body = new char[length];
            for (int read = 0; read < length; ) read += in.read(body, read, length - read);
            answer(client, request[0] + " " + request[1], key, version, new String(body));
        }

        void answer(@NonNull Socket client, @NonNull String request, @NonNull String key, @NonNull String version,
                            @NonNull String body) throws Exception {
            boolean known = request.equals("POST /v1/messages") || request.startsWith("GET /v1/models");
            if (!known) {
                reply(client, "404 Not Found", "application/json", "{}");
            } else if (!key.equals("key-1") || version.isEmpty()) {
                refused.add(request + " without key or version");
                reply(client, "401 Unauthorized", "application/json", "{}");
            } else if (request.startsWith("GET")) {
                reply(client, "200 OK", "application/json", "{\"data\":[{\"type\":\"model\",\"id\":\"mini\"}]}");
            } else {
                JSONObject asked = new JSONObject(body);
                if (!asked.has("max_tokens") || !"mini".equals(asked.optString("model"))) {
                    if (asked.length() > 0) refused.add(body);
                    reply(client, "400 Bad Request", "application/json",
                        "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"model: Field required\"}}");
                } else if (asked.optBoolean("stream")) {
                    reply(client, "200 OK", "text/event-stream",
                        "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,"
                            + "\"delta\":{\"type\":\"text_delta\",\"text\":\"Hi there\"}}\n\n"
                            + "event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n");
                } else {
                    reply(client, "200 OK", "application/json", "{\"id\":\"msg_1\",\"type\":\"message\",\"model\":\"mini\","
                        + "\"content\":[{\"type\":\"text\",\"text\":\"Hi there\"}],\"stop_reason\":\"end_turn\"}");
                }
            }
        }

        static void reply(@NonNull Socket client, @NonNull String status, @NonNull String type, @NonNull String body)
            throws IOException {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            client.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: "
                + bytes.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            client.getOutputStream().write(bytes);
            client.getOutputStream().flush();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
