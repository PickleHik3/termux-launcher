package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.tools.ReadTool;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Pictures read by the model and sent with a question. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantImagesTest extends AgentHarness {
    private boolean sees = true;
    private final List<String> rejected = new ArrayList<>();
    private File pictures;

    @Override ToolRegistry tools() {
        return new ToolRegistry().add(new ReadTool(() -> sees));
    }

    @Before
    public void setUp() {
        pictures = new File(home, "kept");
        engine.setImages(pictures);
        agent.seeing(() -> sees);
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) { }
            @Override public void onChatsChanged() { }
            @Override public void onSendRejected(long chatId, String text) { rejected.add(text); }
        });
    }

    private File picture(String name, int width, int height) throws Exception {
        File file = new File(home, name);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xff336699);
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(name.endsWith(".png") ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 90, out);
        }
        return file;
    }

    private JSONArray messages(int i) throws Exception {
        return bodies.get(i).getJSONArray("messages");
    }

    private File[] kept() {
        File[] files = new File(pictures, String.valueOf(chat)).listFiles();
        return files == null ? new File[0] : files;
    }

    @Test
    public void whatReadShowsFollowsTheResultInAMessageOfTheUsers() throws Exception {
        picture("photo.png", 40, 30);
        replies.add(calls("read", "{\"path\":\"~/photo.png\"}"));
        replies.add(says("Blue."));

        engine.send(chat, "what is in it?");

        JSONArray sent = messages(1);
        assertTrue(sent.getJSONObject(3).getString("content").startsWith("Read image file "));
        JSONArray content = sent.getJSONObject(4).getJSONArray("content");
        assertEquals("user", sent.getJSONObject(4).getString("role"));
        assertTrue(content.getJSONObject(1).getJSONObject("image_url").getString("url").startsWith("data:image/png;base64,"));
        assertFalse(bodies.get(1).toString().contains("_tai_images"));
        // The chat keeps a path, not the bytes.
        assertFalse(store.agentSteps(chat).get(answer().id).toString().contains("base64"));
        assertEquals(1, kept().length);

        // A model that takes none, asked next, is told there was one.
        sees = false;
        replies.add(says("Ok."));
        engine.send(chat, "again?");
        assertFalse(bodies.get(2).toString().contains("base64"));
        assertTrue(messages(2).getJSONObject(3).getString("content").endsWith("(image not shown: this model takes no images)"));

        engine.chatDeleted(chat, false);
        assertFalse(new File(pictures, String.valueOf(chat)).exists());
    }

    @Test
    public void aModelThatTakesNoImagesIsToldPlainly() throws Exception {
        picture("photo.png", 4, 4);
        sees = false;
        replies.add(calls("read", "{\"path\":\"~/photo.png\"}"));
        replies.add(says("I cannot see it."));

        engine.send(chat, "look");

        assertTrue(sent(1).get(2).contains("This model takes no images"));
        assertEquals(0, kept().length);
    }

    @Test
    public void aLargePhotoIsMadeSmall() throws Exception {
        AgentImage copy = AgentImage.copy(picture("big.jpg", 5000, 2500), pictures);

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(copy.path, bounds);
        assertEquals("2000x1000", bounds.outWidth + "x" + bounds.outHeight);
        assertEquals("image/jpeg", copy.mime);
        assertTrue(new File(copy.path).length() <= 3_000_000);
    }

    @Test
    public void aQuestionCarriesItsPicturesAndSoDoesOneSteeredIn() throws Exception {
        File one = picture("one.png", 8, 8);
        File two = picture("two.png", 8, 8);
        replies.add(says("One.").during(() -> assertTrue(engine.steer(chat, "and this", List.of(two)))));
        replies.add(says("Two."));

        assertTrue(engine.send(chat, "see this", List.of(one)));

        JSONArray first = messages(0).getJSONObject(1).getJSONArray("content");
        assertEquals("see this", first.getJSONObject(0).getString("text"));
        assertEquals("image_url", first.getJSONObject(1).getString("type"));
        JSONArray second = messages(1).getJSONObject(3).getJSONArray("content");
        assertEquals("and this", second.getJSONObject(0).getString("text"));
        assertEquals("image_url", second.getJSONObject(1).getString("type"));
        assertEquals(2, kept().length);
        assertFalse(store.messages(chat).get(0).images.contains("base64"));

        replies.add(says("Both."));
        engine.send(chat, "both?");
        assertEquals("image_url", messages(2).getJSONObject(3).getJSONArray("content").getJSONObject(1).getString("type"));

        engine.deleteAllChats(false);
        assertFalse(new File(pictures, String.valueOf(chat)).exists());
    }

    @Test
    public void aFileThatIsNoPictureHandsTheQuestionBack() throws Exception {
        write(new File(home, "not.png"), "text");

        assertTrue(engine.send(chat, "see", List.of(new File(home, "not.png"))));

        assertEquals(List.of("see"), rejected);
        assertTrue(store.messages(chat).isEmpty());
        assertFalse(engine.isGenerating(chat));
    }

    @Test
    public void aSteeredPictureTheModelNeverGotStaysWithItsHeldQuestion() throws Exception {
        File one = picture("one.png", 8, 8);
        replies.add(fails().during(() -> engine.steer(chat, "this", List.of(one))));
        replies.add(says("Seen."));

        engine.send(chat, "go");

        AssistantMessage held = store.messages(chat).get(2);
        assertEquals("this", held.text);
        assertEquals(1, AgentImage.read(held.images).size());
        JSONObject sent = messages(1).getJSONObject(1);
        assertEquals("image_url", sent.getJSONArray("content").getJSONObject(1).getString("type"));
    }

    @Test
    public void runningOutOfMemoryFailsTheAnswerAndNotTheLauncher() throws Exception {
        replies.add(says("never").during(() -> {
            throw new OutOfMemoryError("pictures");
        }));
        assertTrue(engine.send(chat, "look"));
        assertEquals(AssistantMessage.STATE_ERROR, answer().state);
        replies.add(says("Back."));
        assertTrue(engine.send(chat, "again"));
        assertEquals("Back.", answer().text);
    }
}
