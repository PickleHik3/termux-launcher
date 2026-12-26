package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Undo and Revert on a widget's card know every setting the card offers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class BuiltinWidgetRowsTest {

    @Test public void undoTakesBackEverySettingOfEveryWidget() {
        Context context = RuntimeEnvironment.getApplication();
        BuiltinWidgetServices services = new BuiltinWidgetServices(context,
            new BuiltinWidgetServices.Host() {
                @Override public void requestCalendarPermission() { }
                @Override public boolean openCommandWindow(@NonNull List<String> command, String title) {
                    return false;
                }
                @Override public android.graphics.Typeface monoTypeface() { return null; }
            });
        BuiltinWidgetStyle style = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.values()[0], false, null);
        List<String> missed = new ArrayList<>();
        for (BuiltinWidgetKind kind : BuiltinWidgetKind.values()) {
            BuiltinWidgetView view = BuiltinWidgetFactory.create(context, kind, services, style);
            view.bind(null);
            for (BuiltinWidgetView.ConfigField field : view.configFields()) {
                for (String key : new String[] {field.key, field.secondKey}) {
                    if (key == null) continue;
                    Bundle was = new Bundle();
                    Bundle now = BuiltinWidgetRows.with(was, key, "changed");
                    if (!BuiltinWidgetRows.differ(was, now)
                        || BuiltinWidgetRows.restored(now, was).containsKey(key)) {
                        missed.add(kind + " " + key);
                    }
                }
            }
        }
        services.destroy();
        assertTrue("settings Undo misses: " + missed, missed.isEmpty());
    }
}
