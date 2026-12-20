package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Collections;
import java.util.List;

/** What the shader page's Gallery row offers from the gallery's index (spec §5b). */
@RunWith(RobolectricTestRunner.class)
public class SceneGalleryTest {

    private static final String INDEX = "https://picklehik3.github.io/scenes/index.json";
    private static final String SHA = "c2506dd4a0a0fa844ad29cc94b81c2506dd4a0a0fa844ad29cc94b81c2506dd4";

    private static String scene(String slug, String extra) {
        return "{\"slug\":\"" + slug + "\",\"name\":\"" + slug + "\",\"sha256\":\"" + SHA + "\","
            + "\"package\":\"" + slug + "/" + slug + ".tlscene\",\"poster\":\"" + slug + "/poster.jpg\"" + extra + "}";
    }

    private static List<SceneGallery.Entry> parse(String... scenes) {
        return SceneGallery.parse("{\"format\":1,\"scenes\":[" + String.join(",", scenes) + "]}", INDEX, "2.0.0",
            Collections.singleton("starfield"));
    }

    @Test
    public void addressesResolveBesideTheIndex() {
        SceneGallery.Entry e = parse(scene("fog", "")).get(0);
        assertEquals("https://picklehik3.github.io/scenes/fog/fog.tlscene", e.pkg);
        assertEquals("https://picklehik3.github.io/scenes/fog/poster.jpg", e.poster);
        assertEquals(SHA, e.sha256);
    }

    @Test
    public void leavesOutWhatItCannotAdd() {
        List<SceneGallery.Entry> got = parse(
            scene("starfield", ""),                                           // already shipped
            scene("later", ",\"minLauncher\":\"2.1.0\""),                     // needs a newer launcher
            scene("huge", ",\"size\":99999999"),                              // past the import's cap
            scene("fog", ""),
            scene("fog", ""),                                                 // twice
            "{\"slug\":\"elsewhere\",\"name\":\"E\",\"sha256\":\"" + SHA + "\",\"package\":\"https://evil.example/x.tlscene\"}",
            "{\"slug\":\"plain\",\"name\":\"P\",\"sha256\":\"" + SHA + "\",\"package\":\"http://picklehik3.github.io/scenes/p.tlscene\"}",
            "{\"slug\":\"nosha\",\"name\":\"N\",\"package\":\"n.tlscene\"}",
            // A slug names cache files: a path in one is refused.
            scene("../../files/home/x", ""),
            scene("Upper", ""));
        assertEquals(1, got.size());
        assertEquals("fog", got.get(0).slug);
    }

    @Test
    public void anIndexItCannotReadOffersNothing() {
        assertTrue(SceneGallery.parse("nope", INDEX, "2.0.0", Collections.emptySet()).isEmpty());
        assertTrue(SceneGallery.parse("{\"format\":2,\"scenes\":[" + scene("fog", "") + "]}", INDEX, "2.0.0",
            Collections.emptySet()).isEmpty());
    }

    @Test
    public void aPosterOffTheHostIsDroppedNotTheScene() {
        SceneGallery.Entry e = parse("{\"slug\":\"fog\",\"name\":\"F\",\"sha256\":\"" + SHA
            + "\",\"package\":\"fog.tlscene\",\"poster\":\"//cdn.example/p.jpg\"}").get(0);
        assertNull(e.poster);
    }
}
