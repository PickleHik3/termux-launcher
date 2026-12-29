package com.termux.app.assistant.agent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.Collections;

/** The pictures of one request. */
public class AgentImageTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void theOldestPicturesAreLeftOutOfARequestThatWouldHoldTooManyAndThatIsSaid() throws Exception {
        JSONArray messages = new JSONArray();
        for (int i = 0; i < 20; i++) {
            File file = folder.newFile(i + ".jpeg");
            java.nio.file.Files.write(file.toPath(), new byte[2_900_000]);
            messages.put(new JSONObject().put("role", "user").put("content", "picture " + i)
                .put(AgentImage.IMAGES, AgentImage.toJson(Collections.singletonList(new AgentImage(file.getPath(), "image/jpeg")))));
        }
        JSONArray sent = AgentImage.attach(messages, true);
        String body = sent.toString();
        assertTrue("" + body.length(), body.length() < 17_000_000);
        assertEquals(4, body.split("\"image_url\":\\{", -1).length - 1);
        assertTrue(sent.getJSONObject(0).getString("content").endsWith(AgentTranscript.OLD_IMAGE));
        assertEquals("image_url", sent.getJSONObject(19).getJSONArray("content").getJSONObject(1).getString("type"));
    }
}
