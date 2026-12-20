package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** What a scene.json says (spec §5a). */
public class ScenePackageTest {

    @Test
    public void absentFieldsReadAsTheDefaults() {
        ScenePackage.Scene s = ScenePackage.parseScene("{\"name\":\" Rain \"}");
        assertEquals("Rain", s.name);
        assertEquals(ShaderSafety.Quality.HALF, s.quality);
        assertEquals(30, s.rateHz);
        assertFalse(s.keepMovingDefault);
        assertFalse(s.overPhoto);
        assertEquals("", s.minLauncher);
    }

    @Test
    public void anotherFormatNoNameOrNotJsonIsRefused() {
        assertNull(ScenePackage.parseScene("{\"format\":2,\"name\":\"Later\"}"));
        assertNull(ScenePackage.parseScene("{\"format\":1,\"name\":\"  \"}"));
        assertNull(ScenePackage.parseScene("[]"));
        assertNull(ScenePackage.parseScene(null));
    }
}
