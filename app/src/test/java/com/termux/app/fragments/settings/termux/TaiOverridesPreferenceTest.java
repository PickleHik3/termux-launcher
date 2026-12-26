package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.preference.PreferenceViewHolder;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;

/** Two values side by side stand on one line, also where only one of their names takes two. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h914dp-420dpi")
public class TaiOverridesPreferenceTest {

    @Test public void aWrappedNameKeepsItsValueLevelWithTheOneBesideIt() {
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            R.style.Theme_TermuxApp_DayNight_NoActionBar);
        TaiOverridesPreference grid = new TaiOverridesPreference(context);
        grid.setItems(Arrays.asList(new TaiOverridesPreference.Item("Decodificación especulativa", "1"),
            new TaiOverridesPreference.Item("Backend", "2")));
        View view = LayoutInflater.from(context).inflate(R.layout.preference_tai_overrides,
            new FrameLayout(context), false);
        grid.onBindViewHolder(PreferenceViewHolder.createInstanceForTests(view));
        int width = Math.round(379 * context.getResources().getDisplayMetrics().density);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, width, view.getMeasuredHeight());
        ViewGroup row = (ViewGroup) ((ViewGroup) view).getChildAt(0);
        TextView wrapped = row.getChildAt(0).findViewById(R.id.tai_override_key);
        assertTrue("the name takes two lines here", wrapped.getLineCount() > 1);
        assertEquals(valueTop(row, 0), valueTop(row, 1));
    }

    private static int valueTop(ViewGroup row, int index) {
        View cell = row.getChildAt(index);
        return cell.getTop() + cell.findViewById(R.id.tai_override_value).getTop();
    }
}
