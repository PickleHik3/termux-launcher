package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.items.LegacyItemBackend;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An app moved in a dock folder's popup, the folder holding apps the popup leaves out (Linux apps
 * while the drawer does not list them, written "-" here): the apps it shows keep the order it
 * showed them in, and the others keep theirs.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DeckFolderReorderTest {

    private LauncherConfigRepository pins;
    private DeckCarry deck;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        pins = LauncherConfigRepository.getInstance(activity);
        // The process's one backend holds the store of whichever test asked for it first.
        ReflectionHelpers.setStaticField(LegacyItemBackend.class, "sDock", null);
        deck = new DeckCarry(new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { }
        }), () -> { }, null);
    }

    @Test public void theOrderShownIsTheOrderKeptAroundHiddenApps() {
        assertEquals("one step on, past a hidden first app", "-x b a c", moved("-x a b c", "a", "b a c"));
        assertEquals("to the front", "-x c a b", moved("-x a b c", "c", "c a b"));
        assertEquals("to the end, a hidden app last", "b a -x", moved("a b -x", "a", "b a"));
        assertEquals("over a hidden app", "-x b a", moved("a -x b", "a", "b a"));
        assertEquals("nothing hidden", "b c a", moved("a b c", "a", "b c a"));
    }

    /** The folder's stored order after {@code app} was let go and the popup shows {@code shown}. */
    private String moved(String stored, String app, String shown) {
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        for (String name : stored.split(" ")) folder.apps.add(new PinnedAppItem(ref(name)));
        pins.savePinnedItems(Collections.<PinnedItem>singletonList(folder));
        List<AppRef> order = new ArrayList<>();
        for (String name : shown.split(" ")) order.add(ref(name));

        deck.reorder("tools", ref(app), order);

        StringBuilder kept = new StringBuilder();
        for (PinnedAppItem member : ((PinnedFolderItem) pins.loadPinnedItems().get(0)).apps) {
            if (kept.length() > 0) kept.append(' ');
            kept.append(member.appRef.packageName);
        }
        return kept.toString();
    }

    private static AppRef ref(String name) {
        return new AppRef(name, "Main");
    }
}
