package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.assistant.phone.PhoneClosedApps;
import com.termux.app.fragments.settings.AppIconPreference;
import com.termux.app.fragments.settings.AppSwitchPreference;

import java.util.List;

/** Settings › AI › Experimental › Apps it may not use: every app with a switch, those it never opens last, without one. */
@Keep
public class AssistantPhoneAppsFragment extends AssistantKeepsFragment<List<PhoneClosedApps.Entry>> {

    @Override
    int title() {
        return R.string.assistant_phone_closed;
    }

    @NonNull
    @Override
    List<PhoneClosedApps.Entry> read(@NonNull Context app) {
        return PhoneClosedApps.read(app);
    }

    @Override
    void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull List<PhoneClosedApps.Entry> apps) {
        Context app = context.getApplicationContext();
        PreferenceCategory all = new PreferenceCategory(context);
        all.setKey("assistant_phone_apps");
        screen.addPreference(all);
        PreferenceCategory never = new PreferenceCategory(context);
        never.setKey("assistant_phone_never");
        for (PhoneClosedApps.Entry each : apps) {
            Preference row;
            if (each.always) {
                row = new AppIconPreference(context);
                row.setSelectable(false);
            } else {
                AppSwitchPreference closed = new AppSwitchPreference(context);
                closed.setPersistent(false);
                closed.setChecked(each.closed);
                closed.setOnPreferenceChangeListener((changed, on) -> {
                    PhoneClosedApps.close(app, each.name, Boolean.TRUE.equals(on));
                    return true;
                });
                row = closed;
            }
            row.setKey("phone_app:" + each.name);
            row.setPersistent(false);
            row.setTitle(each.label);
            row.setIcon(each.icon);
            if (each.always && never.getParent() == null) {
                never.setTitle(R.string.assistant_phone_never);
                screen.addPreference(never);
            }
            (each.always ? never : all).addPreference(row);
        }
        screen.addPreference(note(context, getString(R.string.assistant_phone_closed_note)));
    }
}
