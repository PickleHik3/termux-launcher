package com.termux.ai;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Parcel;
import android.os.RemoteException;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Long text crosses between the app and the runtime process whole. Android drops a one-way message
 * over about half a megabyte, which Robolectric does not do, so the fake runtime here refuses what
 * a phone would. The embeddings of 32 settings, which the Assistant asks for on its first turn, are
 * about a megabyte as a message: dropped, they left the page on "Thinking" until the request timed out.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiRuntimeLongTextTest {
    private static final long PROMPT_MS = 5_000L;
    /** Half of a process's binder buffer (1 MB less two pages): all that one-way messages may hold. */
    private static final int ONE_WAY_BYTES = (1024 * 1024 - 2 * 4096) / 2;

    private final Context context = ApplicationProvider.getApplicationContext();
    private HandlerThread runtimeThread;
    private FakeRuntime runtime;
    private TaiRuntimeServiceClient client;
    private ServiceConnection connection;

    @Before
    public void connectToAFakeRuntimeOnItsOwnThread() throws Exception {
        runtimeThread = new HandlerThread("fake-tai-runtime");
        runtimeThread.start();
        runtime = new FakeRuntime(runtimeThread.getLooper(), context.getCacheDir());
        client = new TaiRuntimeServiceClient(context);
        Field field = TaiRuntimeServiceClient.class.getDeclaredField("connection");
        field.setAccessible(true);
        connection = (ServiceConnection) field.get(client);
        connection.onServiceConnected(runtimeName(), new Messenger(runtime).getBinder());
    }

    @After
    public void stopTheFakeRuntime() {
        runtimeThread.quitSafely();
    }

    @Test
    public void theEmbeddingsOfThirtyTwoSettingsReachTheApp() throws Exception {
        runtime.answer = embeddings(32, 768);

        JSONObject result = client.request(TaiRuntimeIpc.OP_EMBEDDINGS, "{}", PROMPT_MS);

        assertEquals(runtime.answer.toString(), result.toString());
        assertEquals("nothing left behind in the cache", 0, filesInTransit());
    }

    /** A quarter of a million characters: under the old limit in bytes, over Android's as a message. */
    @Test
    public void aLongRequestReachesTheRuntime() throws Exception {
        runtime.answer = new JSONObject().put("ok", true);

        String body = longBody();

        JSONObject result = client.request(TaiRuntimeIpc.OP_OPENAI_CHAT, body, PROMPT_MS);

        assertTrue(result.toString(), result.optBoolean("ok"));
        assertEquals(body, runtime.body);
        assertEquals("nothing left behind in the cache", 0, filesInTransit());
    }

    /** Android kills the runtime for memory while it holds a long prompt it has not read. */
    @Test
    public void aRuntimeThatDiesLeavesNoPromptInTheCache() throws Exception {
        runtime.dies = () -> connection.onServiceDisconnected(runtimeName());

        JSONObject result = client.request(TaiRuntimeIpc.OP_OPENAI_CHAT, longBody(), PROMPT_MS);

        assertTrue(result.toString(), result.toString().contains("tai_runtime_crashed"));
        runtimeThread.quitSafely();
        runtimeThread.join(PROMPT_MS);
        assertEquals("nothing left behind in the cache", 0, filesInTransit());
    }

    private ComponentName runtimeName() {
        return new ComponentName(context, TaiRuntimeService.class);
    }

    private static String longBody() throws Exception {
        return new JSONObject().put("prompt", repeat('a', 300_000)).toString();
    }

    private int filesInTransit() {
        String[] names = new File(context.getCacheDir(), "tai-ipc").list();
        return names == null ? 0 : names.length;
    }

    private static JSONObject embeddings(int inputs, int dimensions) throws Exception {
        JSONArray data = new JSONArray();
        for (int i = 0; i < inputs; i++) {
            JSONArray vector = new JSONArray();
            for (int d = 0; d < dimensions; d++) vector.put(-0.012345678901234567 - d * 1e-9);
            data.put(new JSONObject().put("index", i).put("embedding", vector));
        }
        return new JSONObject().put("data", data);
    }

    private static String repeat(char c, int times) {
        char[] text = new char[times];
        Arrays.fill(text, c);
        return new String(text);
    }

    private static boolean androidWouldCarry(Bundle data) {
        Parcel parcel = Parcel.obtain();
        try {
            parcel.writeBundle(data);
            return parcel.dataSize() < ONE_WAY_BYTES;
        } finally {
            parcel.recycle();
        }
    }

    /** Answers every request with {@link #answer}, and loses any message a phone would not carry. */
    private static final class FakeRuntime extends Handler {
        private final File cacheDir;
        volatile JSONObject answer;
        /** What the last request asked, read as the runtime reads it. */
        volatile String body;
        /** Set for a runtime that dies on the request, with nothing read or answered. */
        volatile Runnable dies;

        FakeRuntime(Looper looper, File cacheDir) {
            super(looper);
            this.cacheDir = cacheDir;
        }

        @Override
        public void handleMessage(Message message) {
            if (message.what != TaiRuntimeIpc.MSG_REQUEST || !androidWouldCarry(message.getData())) return;
            if (dies != null) {
                dies.run();
                return;
            }
            String requestId = message.getData().getString(TaiRuntimeIpc.KEY_REQUEST_ID, "");
            String bodyFile = message.getData().getString(TaiRuntimeIpc.KEY_BODY_FILE, null);
            try {
                body = bodyFile == null ? message.getData().getString(TaiRuntimeIpc.KEY_BODY, "") : TaiIpcText.take(bodyFile);
                Bundle data = TaiRuntimeService.responseData(cacheDir, requestId, answer);
                if (!androidWouldCarry(data)) return;
                Message reply = Message.obtain(null, TaiRuntimeIpc.MSG_RESPONSE);
                reply.setData(data);
                message.replyTo.send(reply);
            } catch (IOException | RemoteException ignored) {
            }
        }
    }
}
