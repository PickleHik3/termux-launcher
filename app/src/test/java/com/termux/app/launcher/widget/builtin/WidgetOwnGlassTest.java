package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;

import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.WidgetCellRect;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

/**
 * A widget's own Opacity as policy: follow against own, what a widget offers, what a
 * reset of the look clears, and that its record is all there is to remove with the widget.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31)
public class WidgetOwnGlassTest {

    private static LauncherWidgetRecord record(int id, String kind, Bundle options) {
        return LauncherWidgetRecord.builtin(id, kind, new WidgetCellRect(0, 0, 2, 1), 0, options);
    }

    @Test public void aWidgetHoldingNothingFollowsTheLook() {
        assertEquals(-1, WidgetOwnGlass.opacityOf(new Bundle()));
        assertEquals(-1, WidgetOwnGlass.opacityOf(null));
        Bundle junk = new Bundle();
        junk.putString("glass_opacity", "lots");
        assertEquals("unreadable follows too", -1, WidgetOwnGlass.opacityOf(junk));
        assertFalse(WidgetOwnGlass.holdsOpacity(junk));
    }

    @Test public void anOwnValueIsFittedAndPresenceIsTheOverride() {
        Bundle own = WidgetOwnGlass.withOpacity(new Bundle(), 140);
        assertEquals("clamped", 100, WidgetOwnGlass.opacityOf(own));
        assertTrue(WidgetOwnGlass.holdsOpacity(own));
        Bundle back = WidgetOwnGlass.withOpacity(own, -1);
        assertFalse("a negative gives the value back to the Look", back.containsKey("glass_opacity"));
        assertTrue("the source is not changed", own.containsKey("glass_opacity"));
    }

    @Test public void aBlurAnEarlierBuildStoredIsIgnoredAndGoesWhereverTheOpacityGoes() {
        Bundle old = new Bundle();
        old.putString("glass_blur", "12");
        old.putString("face", "mono");
        assertEquals("nothing reads it", -1, WidgetOwnGlass.opacityOf(old));
        assertFalse(WidgetOwnGlass.holdsOpacity(old));
        assertTrue("and it never rebuilds a widget", WidgetOwnGlass.isKey("glass_blur"));
        assertFalse("any write drops it", WidgetOwnGlass.withOpacity(old, 40).containsKey("glass_blur"));
        assertEquals("mono", WidgetOwnGlass.withOpacity(old, 40).getString("face"));
        assertFalse(WidgetOwnGlass.following(old).containsKey("glass_blur"));
        List<LauncherWidgetRecord> out = WidgetOwnGlass.followLook(
            Arrays.asList(record(-1, "clock", old)));
        assertEquals("a reset of the look clears it", 1, out.size());
        assertFalse(out.get(0).sizeOptions().containsKey("glass_blur"));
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
        Bundle own = WidgetOwnGlass.withOpacity(new Bundle(), 30);
        own.putString("glass_blur", "12");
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
