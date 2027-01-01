package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.Application;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.speech.RecognizerIntent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.termux.R;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiRemoteSpeech;
import com.termux.ai.TaiSettings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** A dictation with no microphone: a service the user picked is the only one that gets their voice. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxActivityDictationNotStartedTest {

    private TermuxActivity activity;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
    }

    @Test
    public void withAServicePickedItOnlySaysWhy() {
        activity.getApplicationContext().getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(TaiRemoteSettings.KEY_BASE_URL, "https://api.groq.com/openai/v1").commit();
        TaiRemoteSpeech.pick(activity);
        String why = activity.getString(R.string.voice_input_mic_unavailable);
        activity.dictationNotStarted(R.string.voice_input_mic_unavailable);
        assertEquals(List.of(why), said(why));
    }

    @Test
    public void withoutOneTheRecognizerIsNamedAsWhatOpensInstead() {
        String why = activity.getString(R.string.voice_input_mic_unavailable);
        activity.dictationNotStarted(R.string.voice_input_mic_unavailable);
        assertEquals(List.of(activity.getString(R.string.voice_input_fallback, why)), said(why));
    }

    /** On Home no terminal is in front: Android's recognizer opens all the same, and what it heard is not lost. */
    @Test
    public void withNoTerminalInFrontTheRecognizerOpensAndItsWordsAreKept() {
        Intent ask = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        ActivityInfo recognizer = new ActivityInfo();
        recognizer.packageName = "speech";
        recognizer.name = "speech.Recognizer";
        ResolveInfo found = new ResolveInfo();
        found.activityInfo = recognizer;
        Shadows.shadowOf(activity.getPackageManager()).addResolveInfoForIntent(ask, found);

        activity.dictationNotStarted(R.string.voice_input_mic_unavailable);

        ShadowActivity.IntentForResult opened = Shadows.shadowOf(activity).getNextStartedActivityForResult();
        assertNotNull("the recognizer opened", opened);
        activity.onActivityResult(opened.requestCode, Activity.RESULT_OK, new Intent().putStringArrayListExtra(
            RecognizerIntent.EXTRA_RESULTS, new ArrayList<>(List.of("open the maps"))));
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        assertEquals("open the maps", clipboard.getPrimaryClip().getItemAt(0).getText().toString());
    }

    /** The texts on the activity's window that begin with {@code start}. */
    private List<String> said(String start) {
        ShadowLooper.idleMainLooper();
        List<String> out = new ArrayList<>();
        collect(activity.getWindow().getDecorView(), start, out);
        return out;
    }

    private static void collect(View view, String start, List<String> out) {
        if (view instanceof TextView && ((TextView) view).getText().toString().startsWith(start)) {
            out.add(((TextView) view).getText().toString());
        }
        if (!(view instanceof ViewGroup)) return;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collect(((ViewGroup) view).getChildAt(i), start, out);
    }
}
