package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The question a Look pick asks while something holds its own value, for every case: the surfaces
 * start the sentence, capitalised, and one dock or keyboard takes the singular verb. It names no
 * setting, so it is never wrong about which ones a surface holds.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EditModePickAskTest {

    private static List<TrmxLookStore.OwnValue> own(TrmxSurface... surfaces) {
        List<TrmxLookStore.OwnValue> out = new ArrayList<>();
        for (TrmxSurface surface : surfaces) {
            out.add(new TrmxLookStore.OwnValue(surface, TrmxProperty.OPACITY, 50));
        }
        return out;
    }

    private static String ask(List<TrmxLookStore.OwnValue> clears, boolean widgets) {
        Context context = RuntimeEnvironment.getApplication();
        return EditModeController.pickAsk(context, "Frosted", clears, widgets);
    }

    @Test
    public void oneSingularSurfaceTakesTheSingularVerb() {
        assertEquals("Use Frosted everywhere? The dock goes back to the Look.",
            ask(own(TrmxSurface.CONTROL_BAR), false));
        assertEquals("Use Frosted everywhere? The keyboard goes back to the Look.",
            ask(own(TrmxSurface.KEYBOARD), false));
    }

    @Test
    public void aPluralSurfaceAloneTakesThePluralVerb() {
        assertEquals("Use Frosted everywhere? The windows go back to the Look.",
            ask(own(TrmxSurface.WINDOWS), false));
        assertEquals("Use Frosted everywhere? The widgets go back to the Look.",
            ask(Collections.emptyList(), true));
    }

    @Test
    public void severalSurfacesTakeThePluralVerb() {
        assertEquals("Use Frosted everywhere? The dock and the widgets go back to the Look.",
            ask(own(TrmxSurface.CONTROL_BAR), true));
        assertEquals("Use Frosted everywhere? The dock, the keyboard, the windows and the widgets"
                + " go back to the Look.",
            ask(own(TrmxSurface.CONTROL_BAR, TrmxSurface.KEYBOARD, TrmxSurface.WINDOWS), true));
        assertEquals("Use Frosted everywhere? The dock and the keyboard go back to the Look.",
            ask(Arrays.asList(own(TrmxSurface.KEYBOARD).get(0), own(TrmxSurface.CONTROL_BAR).get(0)),
                false));
    }
}
