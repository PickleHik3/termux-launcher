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

    /** A file that is no picture is told by its path, and none of it is sent. */
    @Test
    public void aFileIsToldByItsPathAndNotSent() throws Exception {
        AgentImage file = AgentImage.file(new File("/home/.assistant/chats/4/attached/report.pdf"));
        AgentImage picture = new AgentImage("/files/a.png", "image/png");
        java.util.List<AgentImage> both = java.util.Arrays.asList(file, picture);
        assertEquals("What is it?\n\nAttached file: /home/.assistant/chats/4/attached/report.pdf", AgentImage.told("What is it?", both));
        assertEquals(Collections.singletonList(picture), AgentImage.sent(both));
        java.util.List<AgentImage> read = AgentImage.fromJson(AgentImage.toJson(both));
        assertTrue(read.get(0).asFile);
        assertEquals(file.path, read.get(0).path);
        assertEquals("one kept before stays a picture", false, AgentImage.fromJson(new JSONArray("[{\"path\":\"/a\",\"mime\":\"image/png\"}]")).get(0).asFile);
    }

    @Test
    public void whatAPictureIsIsReadFromTheFileNotItsName() throws Exception {
        File text = folder.newFile("notes.png");
        java.nio.file.Files.write(text.toPath(), "PNG is a format".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(false, AgentImage.isPicture(text));
        File png = folder.newFile("scan");
        java.nio.file.Files.write(png.toPath(), new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        assertTrue(AgentImage.isPicture(png));
        assertEquals(false, AgentImage.isPicture(new File(folder.getRoot(), "gone.png")));
    }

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
