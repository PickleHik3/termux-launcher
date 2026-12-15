package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;

import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.WidgetCellRect;
import com.termux.app.look.TrmxProperty;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

/**
 * A widget's own Opacity and Blur as policy: follow against own, what a widget offers, what a
 * reset of the look clears, and that its record is all there is to remove with the widget.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31)
public class WidgetOwnGlassTest {

    private static LauncherWidgetRecord record(int id, String kind, Bundle options) {
        return LauncherWidgetRecord.builtin(id, kind, new WidgetCellRect(0, 0, 2, 1), 0, options);
    }

    @Test public void aWidgetHoldingNothingFollowsTheLook() {
        assertEquals(-1, WidgetOwnGlass.valueOf(new Bundle(), TrmxProperty.OPACITY));
        assertEquals(-1, WidgetOwnGlass.valueOf(null, TrmxProperty.BLUR));
        Bundle junk = new Bundle();
        junk.putString("glass_opacity", "lots");
        assertEquals("unreadable follows too", -1, WidgetOwnGlass.valueOf(junk, TrmxProperty.OPACITY));
        assertFalse(WidgetOwnGlass.holdsAny(junk));
    }

    @Test public void anOwnValueIsFittedAndPresenceIsTheOverride() {
        Bundle own = WidgetOwnGlass.with(new Bundle(), TrmxProperty.OPACITY, 140);
        assertEquals("clamped", 100, WidgetOwnGlass.valueOf(own, TrmxProperty.OPACITY));
        Bundle blur = WidgetOwnGlass.with(own, TrmxProperty.BLUR, 13);
        assertEquals("Blur lands on a stop", TrmxProperty.BLUR.fit(13),
            WidgetOwnGlass.valueOf(blur, TrmxProperty.BLUR));
        assertTrue(WidgetOwnGlass.holds(blur, TrmxProperty.BLUR));
        Bundle back = WidgetOwnGlass.with(blur, TrmxProperty.OPACITY, -1);
        assertFalse("a negative gives the value back to the Look", back.containsKey("glass_opacity"));
        assertTrue("the other stays", WidgetOwnGlass.holds(back, TrmxProperty.BLUR));
        assertTrue("the source is not changed", blur.containsKey("glass_opacity"));
    }

    @Test public void theCardOffersTheSlidersOnlyWhereThereIsGlassToChange() {
        assertTrue(WidgetOwnGlass.offered(BuiltinWidgetKind.CLOCK, null, true));
        assertTrue("On makes glass of a page that has none", WidgetOwnGlass.offered(BuiltinWidgetKind.CLOCK, "on", false));
        assertFalse("a solid card has none", WidgetOwnGlass.offered(BuiltinWidgetKind.CLOCK, "off", true));
        assertFalse("the page's glass is off", WidgetOwnGlass.offered(BuiltinWidgetKind.CLOCK, null, false));
        assertFalse("Bare draws no card", WidgetOwnGlass.offered(BuiltinWidgetKind.CLOCK, "bare", true));
        assertFalse("Glance is always Bare", WidgetOwnGlass.offered(BuiltinWidgetKind.GLANCE, null, true));
        assertFalse("an unknown kind", WidgetOwnGlass.offered(null, null, true));
    }

    @Test public void aResetOfTheLookWritesOnlyTheRecordsThatHoldOne() {
        Bundle own = WidgetOwnGlass.with(WidgetOwnGlass.with(new Bundle(), TrmxProperty.OPACITY, 30),
            TrmxProperty.BLUR, 12);
        own.putString("face", "mono");
        LauncherWidgetRecord holding = record(-1, "clock", own);
        LauncherWidgetRecord following = record(-2, "calendar", new Bundle());
        List<LauncherWidgetRecord> out = WidgetOwnGlass.followLook(Arrays.asList(holding, following));
        assertEquals(1, out.size());
        Bundle written = out.get(0).sizeOptions();
        assertFalse(written.containsKey("glass_opacity"));
        assertFalse(written.containsKey("glass_blur"));
        assertEquals("its other settings stay", "mono", written.getString("face"));
        assertNull(following.sizeOptions().getString("glass_opacity"));
    }

    @Test public void theAppearanceResetScrubsEveryRecordWhereverItStands() throws Exception {
        String state = "{\"version\":4,\"records\":[{\"id\":-1,\"options\":{\"glass_opacity\":\"30\","
            + "\"face\":\"mono\"}}],\"layouts\":{\"p\":{\"cells\":[{\"id\":-2,\"options\":"
            + "{\"glass_blur\":\"12\"}}]}}}";
        String scrubbed = WidgetOwnGlass.scrub(state);
        assertFalse(scrubbed.contains("glass_opacity"));
        assertFalse(scrubbed.contains("glass_blur"));
        assertTrue("the rest of the record stays", scrubbed.contains("\"face\":\"mono\""));
        assertEquals(-1, new JSONObject(scrubbed).getJSONArray("records").getJSONObject(0).getInt("id"));
        assertEquals("a state with none comes back as it was", "{\"a\":1}", WidgetOwnGlass.scrub("{\"a\":1}"));
        assertEquals("not JSON comes back as it was", "nope", WidgetOwnGlass.scrub("nope"));
    }

    @Test public void theStoredWallIsScrubbedInPlaceBeforeAnyRepositoryReadsIt() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.content.SharedPreferences store =
            context.getSharedPreferences("launcher_widget_repository", android.content.Context.MODE_PRIVATE);
        assertFalse("nothing stored, nothing written",
            com.termux.app.launcher.widget.LauncherWidgetRepository.scrubOwnGlass(context));
        store.edit().putString("state", "{\"records\":[{\"id\":-1,\"options\":{\"glass_opacity\":\"30\"}}]}").commit();
        assertTrue(com.termux.app.launcher.widget.LauncherWidgetRepository.scrubOwnGlass(context));
        assertFalse(store.getString("state", "").contains("glass_opacity"));
        assertFalse("a second run has nothing to take",
            com.termux.app.launcher.widget.LauncherWidgetRepository.scrubOwnGlass(context));
    }
}
