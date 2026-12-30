package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class AppsRoutesTest {

    private static LauncherAppEntry app(String label, String packageName, String activity) {
        return new LauncherAppEntry(new AppRef(packageName, activity), label, null);
    }

    private final List<LauncherAppEntry> apps = Arrays.asList(
        app("Camera", "com.example.camera", "Main"),
        app("Clock", "com.example.clock", "Clock"),
        app("Clock\tWorld", "com.example.clock", "World"));

    @Test public void anAppIsNamedByItsPackageUnlessAnotherHasTheSame() {
        assertEquals("Camera\tcom.example.camera\n"
            + "Clock\t" + apps.get(1).appRef.stableId() + "\n"
            + "Clock World\t" + apps.get(2).appRef.stableId() + "\n", AppsRoutes.text(apps, null));
    }

    @Test public void everyWordAskedForIsInTheNameOrThePackage() throws Exception {
        assertEquals("Camera\tcom.example.camera\n", AppsRoutes.text(apps, " CAM example "));
        assertEquals("", AppsRoutes.text(apps, "camera clock"));
        JSONObject found = AppsRoutes.json(apps, "world");
        assertEquals(1, found.getJSONArray("apps").length());
        JSONObject world = found.getJSONArray("apps").getJSONObject(0);
        assertEquals("the id tells it from its twin, found or not", apps.get(2).appRef.stableId(), world.getString("id"));
        assertEquals("World", world.getString("activityName"));
    }
}
