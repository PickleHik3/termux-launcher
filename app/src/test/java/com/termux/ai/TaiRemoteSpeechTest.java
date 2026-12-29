package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Dictation through the online model's service: which services have it, and what one phrase looks
 * like on the wire, held against a server that reads the upload the way OpenAI's address does.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiRemoteSpeechTest {
    private TaiRemoteSettings settings;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences prefs = context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        settings = new TaiRemoteSettings(prefs, new TaiSecretStore(new TaiRemoteSettingsTest.PlainKeys(),
            new TaiRemoteSettingsTest.MapStorage()));
    }

    /** Four of the named services take a recording; Google's and NVIDIA's addresses and Anthropic's API do not. */
    @Test
    public void onlyTheServicesWithASpeechAddressOfferIt() {
        assertEquals("whisper-large-v3-turbo", TaiRemoteSpeech.modelOf(TaiRemotePresets.GROQ));
        assertEquals("gpt-transcribe", TaiRemoteSpeech.modelOf(TaiRemotePresets.OPENAI));
        assertEquals("voxtral-mini-transcribe-3", TaiRemoteSpeech.modelOf(TaiRemotePresets.MISTRAL));
        assertEquals("openai/whisper-large-v3", TaiRemoteSpeech.modelOf(TaiRemotePresets.OPENROUTER));
        for (TaiRemotePresets.Preset none : new TaiRemotePresets.Preset[] {
                TaiRemotePresets.GOOGLE, TaiRemotePresets.NVIDIA, TaiRemotePresets.ANTHROPIC, TaiRemotePresets.CUSTOM}) {
            assertEquals(none.id, "", TaiRemoteSpeech.modelOf(none));
        }
        assertEquals("", TaiRemoteSpeech.modelOf(null));
    }

    @Test
    public void theServiceInUseIsOfferedOnlyWhenItCanTakeSpeech() {
        assertNull("nothing set up", TaiRemoteSpeech.available(settings));
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        TaiRemoteSpeech.Service groq = TaiRemoteSpeech.available(settings);
        assertNotNull(groq);
        assertEquals("Groq", groq.name);
        assertEquals("whisper-large-v3-turbo", groq.model);
        settings.setBaseUrl(TaiRemotePresets.GOOGLE.baseUrl);
        assertNull(TaiRemoteSpeech.available(settings));
        settings.setBaseUrl(TaiRemotePresets.ANTHROPIC.baseUrl);
        assertNull(TaiRemoteSpeech.available(settings));
    }

    /** OpenAI's Responses format is spoken by servers that have OpenAI's other addresses: speech stays. */
    @Test
    public void theResponsesFormatKeepsTheServicesSpeech() {
        settings.useAddress("https://api.openai.com/v1");
        TaiRemoteSpeech.Service chat = TaiRemoteSpeech.available(settings);
        assertNotNull(chat);
        settings.useAddress("https://api.openai.com/v1/responses");
        assertEquals(TaiRemoteFormat.RESPONSES, settings.format());
        TaiRemoteSpeech.Service responses = TaiRemoteSpeech.available(settings);
        assertNotNull("typing the Responses address took Dictation's service away", responses);
        assertEquals(chat.model, responses.model);
    }

    /** An address of the user's own has it once they name its speech model, and another address starts without. */
    @Test
    public void anAddressOfTheUsersOwnNeedsItsSpeechModelNamed() {
        settings.setBaseUrl("https://speech.example.com/v1");
        assertNull(TaiRemoteSpeech.available(settings));
        settings.setSpeechModel(" whisper-1 ");
        TaiRemoteSpeech.Service own = TaiRemoteSpeech.available(settings);
        assertNotNull(own);
        assertEquals("whisper-1", own.model);
        assertEquals("speech.example.com", own.name);
        settings.chooseFormat(TaiRemoteFormat.MESSAGES);
        assertNull("the Messages format has no speech address", TaiRemoteSpeech.available(settings));
        settings.chooseFormat(TaiRemoteFormat.OPENAI);
        settings.setSpeechModel("");
        assertNull(TaiRemoteSpeech.available(settings));
        settings.setSpeechModel("whisper-1");
        settings.setBaseUrl("https://other.example.com/v1");
        assertEquals("a model named for one address is not assumed of the next", "", settings.speechModel());
    }

    @Test
    public void onlyTheModelsThatTakeOneLanguageAreSentIt() {
        assertTrue(TaiRemoteSpeech.takesLanguage("whisper-large-v3-turbo"));
        assertTrue(TaiRemoteSpeech.takesLanguage("voxtral-mini-transcribe-3"));
        assertFalse(TaiRemoteSpeech.takesLanguage("gpt-transcribe"));
    }

    @Test
    public void aPhraseIsAMonoSixteenBitWavFile() {
        byte[] wav = TaiRemoteSpeech.wav(new short[] {1, -2, 300}, 16_000);
        assertEquals(44 + 6, wav.length);
        assertEquals("RIFF", new String(wav, 0, 4, StandardCharsets.US_ASCII));
        assertEquals("WAVEfmt ", new String(wav, 8, 8, StandardCharsets.US_ASCII));
        ByteBuffer header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(36 + 6, header.getInt(4));
        assertEquals("PCM", 1, header.getShort(20));
        assertEquals("mono", 1, header.getShort(22));
        assertEquals(16_000, header.getInt(24));
        assertEquals(32_000, header.getInt(28));
        assertEquals(16, header.getShort(34));
        assertEquals(6, header.getInt(40));
        assertEquals(1, header.getShort(44));
        assertEquals(-2, header.getShort(46));
        assertEquals(300, header.getShort(48));
    }

    @Test
    public void aPhraseGoesUpAsAFormAndComesBackAsText() throws Exception {
        try (SpeechServer server = new SpeechServer(200, "{\"text\":\" hello there \",\"language\":null}")) {
            TaiRemoteClient client = new TaiRemoteClient(null, server.address() + "/v1", "key-1", TaiRemoteFormat.OPENAI);
            byte[] wav = TaiRemoteSpeech.wav(new short[1600], 16_000);
            JSONObject answer = client.transcribe(wav, "whisper-large-v3-turbo", "de", 5_000L, new TaiRemoteClient.Cancel());
            assertEquals("hello there", answer.optString("text"));
            assertFalse("a null language is none", answer.has("language"));
            assertEquals("POST /v1/audio/transcriptions", server.request);
            assertEquals("Bearer key-1", server.headers.get("authorization"));
            String type = server.headers.get("content-type");
            assertTrue(type, type.startsWith("multipart/form-data; boundary="));
            Map<String, byte[]> parts = server.parts(type.substring(type.indexOf('=') + 1));
            assertEquals("whisper-large-v3-turbo", new String(parts.get("model"), StandardCharsets.UTF_8));
            assertEquals("de", new String(parts.get("language"), StandardCharsets.UTF_8));
            assertEquals("the file arrives byte for byte", java.util.Arrays.toString(wav),
                java.util.Arrays.toString(parts.get("file")));
        }
    }

    @Test
    public void withNoLanguageNoneIsSentAndPlainTextIsTheText() throws Exception {
        try (SpeechServer server = new SpeechServer(200, "just words\n")) {
            TaiRemoteClient client = new TaiRemoteClient(null, server.address() + "/v1", null, TaiRemoteFormat.OPENAI);
            JSONObject answer = client.transcribe(TaiRemoteSpeech.wav(new short[16], 16_000), "whisper-1", null, 5_000L, new TaiRemoteClient.Cancel());
            assertEquals("just words", answer.optString("text"));
            String type = server.headers.get("content-type");
            assertFalse(server.parts(type.substring(type.indexOf('=') + 1)).containsKey("language"));
            assertNull("no key, no header", server.headers.get("authorization"));
        }
    }

    /** What the dictation shows the user comes from the service, with the status kept. */
    @Test
    public void aRefusalComesBackAsTheServicesOwnWords() throws Exception {
        try (SpeechServer server = new SpeechServer(400, "{\"error\":{\"message\":\"model `nope` does not exist\"}}")) {
            TaiRemoteClient client = new TaiRemoteClient(null, server.address() + "/v1", "key", TaiRemoteFormat.OPENAI);
            JSONObject answer = client.transcribe(TaiRemoteSpeech.wav(new short[16], 16_000), "nope", null, 5_000L,
                new TaiRemoteClient.Cancel());
            assertEquals(400, answer.optInt("_statusCode"));
            assertEquals("model `nope` does not exist", answer.optString("message"));
            assertFalse(answer.optString("error").isEmpty());
            assertEquals(1, server.requests);
        }
    }

    /** A free plan allows few phrases a minute: the phrase waits as long as the service says and goes again. */
    @Test
    public void aRateLimitIsWaitedOutAndThePhraseSentAgain() throws Exception {
        try (SpeechServer server = new SpeechServer(new int[] {429, 200},
                new String[] {"{\"error\":{\"message\":\"Rate limit reached\"}}", "{\"text\":\"after the wait\"}"}, "2")) {
            TaiRemoteClient client = new TaiRemoteClient(null, server.address() + "/v1", "key", TaiRemoteFormat.OPENAI);
            long[] waited = {0};
            JSONObject answer = client.transcribe(TaiRemoteSpeech.wav(new short[16], 16_000), "whisper-1", null, 20_000L,
                new TaiRemoteClient.Cancel(), ms -> waited[0] += ms);
            assertEquals("after the wait", answer.optString("text"));
            assertEquals(2, server.requests);
            assertEquals("as long as the service asked", 2_000L, waited[0]);
        }
    }

    /** With no room left in the phrase's deadline the limit is told, not waited for. */
    @Test
    public void aRateLimitLongerThanTheDeadlineIsTold() throws Exception {
        try (SpeechServer server = new SpeechServer(new int[] {429},
                new String[] {"{\"error\":{\"message\":\"Rate limit reached\"}}"}, "30")) {
            TaiRemoteClient client = new TaiRemoteClient(null, server.address() + "/v1", "key", TaiRemoteFormat.OPENAI);
            JSONObject answer = client.transcribe(TaiRemoteSpeech.wav(new short[16], 16_000), "whisper-1", null, 5_000L,
                new TaiRemoteClient.Cancel(), ms -> { throw new AssertionError("no wait"); });
            assertEquals(429, answer.optInt("_statusCode"));
            assertEquals("Rate limit reached", answer.optString("message"));
        }
    }

    @Test
    public void aDictationThrownAwayEndsThePhraseOnItsWay() throws Exception {
        TaiRemoteClient.Cancel cancel = new TaiRemoteClient.Cancel();
        cancel.cancel();
        TaiRemoteClient client = new TaiRemoteClient(null, "https://api.groq.com/openai/v1", "key", TaiRemoteFormat.OPENAI);
        JSONObject answer = client.transcribe(new byte[44], "whisper-1", null, 5_000L, cancel);
        assertEquals("generation_cancelled", answer.optString("error"));
    }

    /** The user's tap is for one service: another one set up later is not sent their voice. */
    @Test
    public void thePickIsOfOneServer() {
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        assertFalse(settings.pickedForSpeech());
        settings.pickForSpeech();
        assertTrue(settings.pickedForSpeech());
        settings.setBaseUrl(TaiRemotePresets.OPENAI.baseUrl);
        assertFalse("OpenAI takes speech too, and was not picked", settings.pickedForSpeech());
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        assertTrue("back on the service that was", settings.pickedForSpeech());
        settings.clearAll();
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        assertFalse("Remove ends it", settings.pickedForSpeech());
    }

    @Test
    public void theMessagesFormatHasNoSpeechAddress() throws Exception {
        TaiRemoteClient client = new TaiRemoteClient(null, "https://api.anthropic.com/v1", "key", TaiRemoteFormat.MESSAGES);
        JSONObject answer = client.transcribe(new byte[44], "whisper-1", null, 5_000L, new TaiRemoteClient.Cancel());
        assertEquals(TaiRemoteClient.NO_SPEECH, answer.optString("error"));
    }

    /** One request a connection, read as bytes: the upload is a file. Each connection gets the next answer. */
    private static final class SpeechServer implements AutoCloseable {
        private final ServerSocket socket = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        final Map<String, String> headers = new HashMap<>();
        volatile String request = "";
        volatile int requests;
        private volatile byte[] body = new byte[0];

        SpeechServer(int status, @NonNull String answer) throws IOException {
            this(new int[] {status}, new String[] {answer}, null);
        }

        /** @param retryAfter sent with every answer that is not a 200, when given */
        SpeechServer(@NonNull int[] statuses, @NonNull String[] answers, @Nullable String retryAfter) throws IOException {
            Thread thread = new Thread(() -> {
                for (int i = 0; i < statuses.length; i++) {
                    try (Socket client = socket.accept()) {
                        InputStream in = client.getInputStream();
                        String first = line(in);
                        int length = 0;
                        for (String header = line(in); !header.isEmpty(); header = line(in)) {
                            String name = header.substring(0, header.indexOf(':')).toLowerCase(Locale.ROOT);
                            String value = header.substring(header.indexOf(':') + 1).trim();
                            headers.put(name, value);
                            if (name.equals("content-length")) length = Integer.parseInt(value);
                        }
                        request = first.substring(0, first.lastIndexOf(' '));
                        byte[] read = new byte[length];
                        for (int at = 0; at < length; ) at += in.read(read, at, length - at);
                        body = read;
                        requests++;
                        byte[] out = answers[i].getBytes(StandardCharsets.UTF_8);
                        OutputStream stream = client.getOutputStream();
                        stream.write(("HTTP/1.1 " + statuses[i] + " X\r\nContent-Type: application/json\r\n"
                            + (statuses[i] != 200 && retryAfter != null ? "Retry-After: " + retryAfter + "\r\n" : "")
                            + "Content-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                        stream.write(out);
                        stream.flush();
                    } catch (Exception ignored) {
                        return;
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

        @NonNull
        private static String line(@NonNull InputStream in) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int b = in.read(); b != -1 && b != '\n'; b = in.read()) if (b != '\r') out.write(b);
            return out.toString("UTF-8");
        }

        /** The form's parts by name, each as its bytes. */
        @NonNull
        Map<String, byte[]> parts(@NonNull String boundary) {
            Map<String, byte[]> out = new HashMap<>();
            byte[] mark = ("--" + boundary).getBytes(StandardCharsets.UTF_8);
            int at = find(body, mark, 0);
            while (at >= 0) {
                int start = at + mark.length + 2;
                int next = find(body, mark, start);
                if (next < 0) break;
                int headEnd = find(body, "\r\n\r\n".getBytes(StandardCharsets.UTF_8), start);
                String head = new String(body, start, headEnd - start, StandardCharsets.UTF_8);
                String name = head.substring(head.indexOf("name=\"") + 6);
                name = name.substring(0, name.indexOf('"'));
                out.put(name, java.util.Arrays.copyOfRange(body, headEnd + 4, next - 2));
                at = next;
            }
            return out;
        }

        private static int find(byte[] in, byte[] what, int from) {
            outer:
            for (int i = from; i <= in.length - what.length; i++) {
                for (int j = 0; j < what.length; j++) if (in[i + j] != what[j]) continue outer;
                return i;
            }
            return -1;
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
