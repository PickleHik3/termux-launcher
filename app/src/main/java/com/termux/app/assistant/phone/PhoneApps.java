package com.termux.app.assistant.phone;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.net.Uri;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The phone's apps, as {@link PhoneRules} judges them and the model names them. */
final class PhoneApps implements PhoneControl.Apps {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final int CLOSEST = 8;

    private final Context app;

    PhoneApps(@NonNull Context app) {
        this.app = app;
    }

    @NonNull @Override
    public PhoneRules.App of(@NonNull String name) {
        PackageManager pm = app.getPackageManager();
        String label = name;
        boolean system = false;
        try {
            ApplicationInfo info = pm.getApplicationInfo(name, 0);
            label = info.loadLabel(pm).toString();
            system = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            // Judged by its name.
        }
        ResolveInfo settings = pm.resolveActivity(new Intent(Settings.ACTION_SETTINGS), 0);
        boolean isSettings = settings != null && name.equals(settings.activityInfo.packageName) || system && name.contains(".settings");
        return new PhoneRules.App(name, label, pays(name), keepsPasswords(name), isSettings);
    }

    @Nullable @Override
    public ComponentName opens(@NonNull String name) {
        Intent intent = app.getPackageManager().getLaunchIntentForPackage(name);
        return intent == null ? null : intent.getComponent();
    }

    @NonNull @Override
    public List<String> named(@NonNull String said) {
        String wanted = said.trim().toLowerCase(Locale.ROOT);
        PackageManager pm = app.getPackageManager();
        List<ResolveInfo> all = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        List<String> same = new ArrayList<>(), like = new ArrayList<>();
        for (ResolveInfo each : all) {
            String name = each.activityInfo.packageName;
            if (name.equalsIgnoreCase(wanted)) return Collections.singletonList(name);
            String label = each.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
            if (label.equals(wanted) && !same.contains(name)) same.add(name);
            else if (!wanted.isEmpty() && (label.contains(wanted) || wanted.contains(label)) && !like.contains(name) && like.size() < CLOSEST) like.add(name);
        }
        return same.isEmpty() ? like : same;
    }

    /** It takes the phone's place at a till. */
    private boolean pays(@NonNull String name) {
        PackageManager pm = app.getPackageManager();
        for (ResolveInfo service : pm.queryIntentServices(new Intent("android.nfc.cardemulation.action.HOST_APDU_SERVICE").setPackage(name),
            PackageManager.GET_META_DATA)) {
            try (XmlResourceParser xml = service.serviceInfo.loadXmlMetaData(pm, "android.nfc.cardemulation.host_apdu_service")) {
                if (xml == null) continue;
                for (int at = xml.next(); at != XmlPullParser.END_DOCUMENT; at = xml.next()) {
                    if (at == XmlPullParser.START_TAG && "aid-group".equals(xml.getName()) && "payment".equals(xml.getAttributeValue(ANDROID, "category"))) return true;
                }
            } catch (XmlPullParserException | IOException | Resources.NotFoundException e) {
                // What cannot be read is no sign of it.
            }
        }
        return false;
    }

    /** It fills in passwords for other apps. A browser that does is still a browser. */
    private boolean keepsPasswords(@NonNull String name) {
        PackageManager pm = app.getPackageManager();
        for (String does : new String[] {"android.service.autofill.AutofillService", "android.service.credentials.CredentialProviderService"}) {
            if (pm.queryIntentServices(new Intent(does).setPackage(name), 0).isEmpty()) continue;
            return pm.queryIntentActivities(new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(name), 0).isEmpty();
        }
        return false;
    }
}
