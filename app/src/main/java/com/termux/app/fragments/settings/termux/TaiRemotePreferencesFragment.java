package com.termux.app.fragments.settings.termux;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.activity.OnBackPressedCallback;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.ai.TaiRemoteClient;
import com.termux.ai.TaiRemoteFormat;
import com.termux.ai.TaiRemotePresets;
import com.termux.ai.TaiRemoteProvider;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsPickPreference;
import com.termux.app.notice.AppNotice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/**
 * AI › Online model. One service at a time: a Service row that names it, then its key, model and
 * test. The row opens the list of services, each with a line saying what its key costs, and the
 * page opens on that list while none is set up. A tap in the list only shows a service; the one in
 * use (ticked there) changes when a key (or Custom's address) is saved. Every
 * network call runs on one background thread and lands back here only while the fragment is
 * attached and the answer is still about what is saved. All state lives in {@link TaiRemoteSettings}.
 */
@Keep
public class TaiRemotePreferencesFragment extends MaterialPreferenceFragment {
    private static final String KEY_SERVICE = "tai_remote_service";
    private static final String KEY_SERVER = "tai_remote_server";
    private static final String KEY_SERVICES = "tai_remote_services";
    private static final String KEY_SERVICES_LEDE = "tai_remote_services_lede";
    private static final String KEY_SERVICE_LINE = "tai_remote_service_line:";
    private static final String KEY_MODEL_CATEGORY = "tai_remote_model_category";
    private static final String KEY_GET_KEY = "tai_remote_get_key";
    private static final String KEY_BASE_URL = "tai_remote_base_url";
    private static final String KEY_FORMAT = "tai_remote_format_row";
    private static final String KEY_SPEECH_MODEL = "tai_remote_speech_model";
    private static final String KEY_API_KEY = "tai_remote_api_key";
    private static final String KEY_MODEL = "tai_remote_model";
    private static final String KEY_IMAGES = "tai_remote_images";
    private static final String KEY_ACTIONS = "tai_remote_actions";
    private static final String KEY_TEST = "tai_remote_test";
    private static final String KEY_REMOVE = "tai_remote_remove";
    private static final String KEY_FOOTNOTE = "tai_remote_footnote";
    private static final String STATE_SHOWN = "tai_remote_shown";
    private static final String STATE_CHOOSING = "tai_remote_choosing";

    /** The address shortcut in Custom's address dialog. */
    static final String PRESET_LOCAL = "http://127.0.0.1:11434/v1";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** The service tapped in the list, until something is saved for it; {@code null} shows the one in use. */
    @Nullable private TaiRemotePresets.Preset picked;
    /** The Service row was tapped: the list shows, in place of a service's rows. */
    private boolean choosing;
    /** Back from a service reached through the list is the list, and from the list the service in use. */
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { stepBack(); }
    };
    private boolean probing;
    private boolean fetchingModels;
    /** What the newest request for the models wants them for. */
    @Nullable private BiConsumer<Context, TaiRemoteClient.ModelList> withModels;
    @Nullable private String testSummary;

    /** One service's own rows: nothing to jump between. */
    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requireActivity().getOnBackPressedDispatcher().addCallback(this, back);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        if (savedInstanceState != null) {
            picked = TaiRemotePresets.byId(savedInstanceState.getString(STATE_SHOWN));
            choosing = savedInstanceState.getBoolean(STATE_CHOOSING);
        }
        setPreferencesFromResource(R.xml.tai_remote_preferences, rootKey);
        PreferenceGroup services = findPreference(KEY_SERVICES);
        if (services != null) {
            for (TaiRemotePresets.Preset service : TaiRemotePresets.ALL) {
                // A choice that opens the service's rows: the tick of the one in use, and a chevron.
                SettingsPickPreference row = new SettingsPickPreference(context).opensItsRows();
                row.setKey(KEY_SERVICE_LINE + service.id);
                row.setTitle(nameOf(service));
                row.setSummary(lineOf(service));
                row.setOnPreferenceClickListener(tapped -> {
                    show(service);
                    return true;
                });
                services.addPreference(row);
            }
        }
        SettingsLayoutUtils.applyScreenLayout(this);
        Preference remove = findPreference(KEY_REMOVE);
        if (remove != null) {
            // It deletes: the colour Delete has on a model's page.
            android.text.SpannableString title = new android.text.SpannableString(getString(R.string.tai_remote_remove_title));
            title.setSpan(new android.text.style.ForegroundColorSpan(com.google.android.material.color.MaterialColors.getColor(
                context, androidx.appcompat.R.attr.colorError, 0)), 0, title.length(), 0);
            // A title with the same letters counts as unchanged, colour or not: empty it first.
            remove.setTitle(null);
            remove.setTitle(title);
        }
        onClick(KEY_SERVICE, ui -> {
            // From here Back is the service in use, whichever one was looked at.
            picked = null;
            choosing = true;
            refresh();
            toTop();
        });
        onClick(KEY_GET_KEY, this::openKeyPage);
        onClick(KEY_BASE_URL, this::showBaseUrlDialog);
        onClick(KEY_FORMAT, this::showFormatDialog);
        onClick(KEY_SPEECH_MODEL, this::showSpeechModelDialog);
        onClick(KEY_API_KEY, this::showApiKeyDialog);
        onClick(KEY_MODEL, ui -> fetchModels(ui, false));
        onClick(KEY_TEST, this::testConnection);
        onClick(KEY_REMOVE, this::confirmRemove);
        SwitchPreferenceCompat images = findPreference(KEY_IMAGES);
        if (images != null) images.setOnPreferenceChangeListener((preference, value) -> {
            setImagesOverride(Boolean.TRUE.equals(value));
            return true;
        });
        refresh();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (picked != null) outState.putString(STATE_SHOWN, picked.id);
        outState.putBoolean(STATE_CHOOSING, choosing);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) {
            getActivity().setTitle(R.string.tai_remote_screen_title);
            // The key is masked, but its dialog is on this page; keep it out of screenshots.
            getActivity().getWindow().setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        refresh();
    }

    @Override
    public void onPause() {
        if (getActivity() != null) {
            getActivity().getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        super.onPause();
    }

    @Override
    public void onStop() {
        // "Checked just now" is only true while the page stays open.
        testSummary = null;
        super.onStop();
    }

    @Override
    public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void onClick(@NonNull String key, @NonNull java.util.function.Consumer<Context> action) {
        Preference preference = findPreference(key);
        if (preference == null) return;
        preference.setOnPreferenceClickListener(p -> {
            Context context = getContext();
            if (context != null) action.accept(context);
            return true;
        });
    }

    @Nullable
    private TaiRemoteSettings settings() {
        Context context = getContext();
        return context == null ? null : new TaiRemoteSettings(context);
    }

    /** Whether the list of services shows: asked for, or nothing is set up and none was tapped. */
    private boolean listShown(@NonNull TaiRemoteSettings settings) {
        return choosing || (picked == null && settings.preset() == null);
    }

    /** A tap in the list: that service's rows. Nothing is saved by it. */
    private void show(@NonNull TaiRemotePresets.Preset service) {
        TaiRemoteSettings settings = settings();
        if (settings == null) return;
        picked = service == settings.preset() ? null : service;
        choosing = false;
        refresh();
        toTop();
    }

    private void stepBack() {
        TaiRemoteSettings settings = settings();
        if (settings == null) return;
        if (listShown(settings)) {
            choosing = false;
        } else {
            picked = null;
            choosing = settings.preset() != null;
        }
        refresh();
        toTop();
    }

    private void toTop() {
        if (getListView() != null) getListView().scrollToPosition(0);
    }

    private void setVisible(@NonNull String key, boolean visible) {
        Preference preference = findPreference(key);
        if (preference != null && preference.isVisible() != visible) preference.setVisible(visible);
    }

    /** The service the rows are about: the one tapped in the list, else the one in use, else the first. */
    @NonNull
    private TaiRemotePresets.Preset shown(@NonNull TaiRemoteSettings settings) {
        if (picked != null) return picked;
        TaiRemotePresets.Preset inUse = settings.preset();
        return inUse != null ? inUse : TaiRemotePresets.ALL.get(0);
    }

    /** Redraws every row from the saved settings, for the service shown. */
    private void refresh() {
        TaiRemoteSettings settings = settings();
        if (settings == null) return;
        TaiRemotePresets.Preset shown = shown(settings);
        boolean custom = shown.isCustom();
        // What is saved belongs to the service in use; another one has nothing yet.
        boolean inUse = shown == settings.preset();
        String baseUrl = inUse ? settings.baseUrl() : "";
        String model = inUse ? settings.modelId() : "";

        boolean list = listShown(settings);
        // Back steps through what was opened on this page before it leaves it.
        back.setEnabled(list ? choosing && settings.preset() != null : picked != null);
        setVisible(KEY_SERVICES_LEDE, list);
        setVisible(KEY_SERVICES, list);
        setVisible(KEY_SERVER, !list);
        setVisible(KEY_MODEL_CATEGORY, !list);
        setVisible(KEY_FOOTNOTE, !list);
        for (TaiRemotePresets.Preset each : TaiRemotePresets.ALL) {
            SettingsPickPreference row = findPreference(KEY_SERVICE_LINE + each.id);
            if (row != null) row.setPicked(each == settings.preset());
        }
        Preference service = findPreference(KEY_SERVICE);
        if (service != null) {
            service.setTitle(nameOf(shown));
            service.setSummary(inUse ? getString(R.string.tai_remote_service_in_use, lineOf(shown)) : lineOf(shown));
        }
        Preference getKey = findPreference(KEY_GET_KEY);
        if (getKey != null) {
            getKey.setVisible(!custom);
            getKey.setTitle(shown.freeKey ? R.string.tai_remote_get_free_key_title : R.string.tai_remote_get_key_title);
            getKey.setSummary(getString(R.string.tai_remote_get_key_summary, shown.displayName));
        }
        Preference url = findPreference(KEY_BASE_URL);
        if (url != null) {
            url.setVisible(custom);
            url.setSummary(baseUrl.isEmpty() ? getString(R.string.tai_remote_base_url_summary_none)
                : TaiRemoteClient.isUnencrypted(baseUrl)
                ? getString(R.string.tai_remote_base_url_summary_unencrypted, baseUrl) : baseUrl);
        }
        Preference format = findPreference(KEY_FORMAT);
        if (format != null) {
            // Also for a named service whose format was set by hand, while its address was a Custom one:
            // what the user set stays theirs to see and change.
            format.setVisible((custom || settings.chosenFormat() != null) && inUse);
            format.setSummary(formatSummary(settings));
        }
        Preference key = findPreference(KEY_API_KEY);
        if (key != null) {
            // A key is stored for an address: Custom needs its own first.
            key.setEnabled(inUse || !custom);
            key.setSummary(inUse && settings.hasApiKey() ? R.string.tai_remote_api_key_summary_set
                : custom ? R.string.tai_remote_api_key_summary_optional : R.string.tai_remote_api_key_summary_none);
        }
        Preference modelRow = findPreference(KEY_MODEL);
        if (modelRow != null) {
            modelRow.setEnabled(inUse);
            if (!inUse) modelRow.setSummary(custom ? R.string.tai_remote_model_needs_server
                : R.string.tai_remote_model_needs_key);
            else if (fetchingModels) modelRow.setSummary(R.string.tai_remote_model_loading);
            else modelRow.setSummary(model.isEmpty() ? getString(R.string.tai_remote_model_summary_none) : model);
        }
        Preference speech = findPreference(KEY_SPEECH_MODEL);
        if (speech != null) {
            // An address of the user's own: only they know whether it turns speech into text, and with which model.
            speech.setVisible(custom && inUse && settings.format() != TaiRemoteFormat.MESSAGES);
            String named = settings.speechModel();
            speech.setSummary(named.isEmpty() ? getString(R.string.tai_remote_speech_model_summary_none) : named);
        }
        SwitchPreferenceCompat images = findPreference(KEY_IMAGES);
        if (images != null) {
            images.setVisible(!model.isEmpty());
            images.setChecked(settings.understandsImages());
            images.setSummary(probing ? R.string.tai_remote_images_checking : R.string.tai_remote_images_summary);
        }
        Preference actions = findPreference(KEY_ACTIONS);
        if (actions != null) actions.setVisible(inUse && !list);
        Preference test = findPreference(KEY_TEST);
        if (test != null) {
            test.setEnabled(settings.isConfigured());
            test.setSummary(!settings.isConfigured() ? getString(R.string.tai_remote_test_needs_model)
                : testSummary != null ? testSummary : getString(R.string.tai_remote_test_summary));
        }
        Preference footnote = findPreference(KEY_FOOTNOTE);
        if (footnote != null) footnote.setSummary(custom ? getString(R.string.tai_remote_footnote_custom)
            : getString(R.string.tai_remote_footnote_service, shown.displayName));
    }

    // ---------------------------------------------------------------- service

    @NonNull
    private String nameOf(@NonNull TaiRemotePresets.Preset service) {
        return service.isCustom() ? getString(R.string.tai_remote_provider_custom) : service.displayName;
    }

    /** What a service's key costs and its catch, in one line: what there is to choose by. */
    @NonNull
    private String lineOf(@NonNull TaiRemotePresets.Preset service) {
        switch (service.id) {
            case TaiRemotePresets.ID_GROQ: return getString(R.string.tai_remote_line_groq);
            case TaiRemotePresets.ID_GOOGLE: return getString(R.string.tai_remote_line_google);
            case TaiRemotePresets.ID_OPENROUTER: return getString(R.string.tai_remote_line_openrouter);
            case TaiRemotePresets.ID_MISTRAL: return getString(R.string.tai_remote_line_mistral);
            case TaiRemotePresets.ID_NVIDIA: return getString(R.string.tai_remote_line_nvidia);
            case TaiRemotePresets.ID_CUSTOM: return getString(R.string.tai_remote_line_custom);
            default: return getString(R.string.tai_remote_line_paid);
        }
    }

    private void openKeyPage(@NonNull Context context) {
        TaiRemotePresets.Preset service = shown(new TaiRemoteSettings(context));
        if (service.keyPageUrl.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(service.keyPageUrl));
            if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            // No browser: the address itself is the next best thing.
            AppNotice.show(context, service.keyPageUrl, true);
        }
    }

    /** Saves at once, or after asking when that takes the place of {@code replaced} and its key. */
    private void confirmReplace(@NonNull Context context, @Nullable String replaced,
                                @NonNull String name, @NonNull Runnable save) {
        if (replaced == null) {
            save.run();
            return;
        }
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_remote_replace_title)
            .setMessage(getString(R.string.tai_remote_replace_message, replaced, name))
            .setPositiveButton(R.string.tai_remote_replace, (d, w) -> save.run())
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Something was saved: the page shows the service in use, and an earlier test says nothing of it. */
    private void saved() {
        picked = null;
        choosing = false;
        testSummary = null;
        refresh();
    }

    // ---------------------------------------------------------------- server address

    private void showBaseUrlDialog(@NonNull Context context) {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        TaiRemotePresets.Preset inUse = settings.preset();
        LinearLayout layout = dialogLayout(context);

        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setHint(R.string.tai_remote_base_url_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        fill(input, inUse != null && inUse.isCustom() ? settings.baseUrl() : "");
        layout.addView(input);

        TextView note = hint(context, null);
        layout.addView(note);

        // A button wraps its words; a chip cuts them.
        MaterialButton local = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        local.setText(R.string.tai_remote_preset_local);
        local.setOnClickListener(v -> {
            fill(input, PRESET_LOCAL);
        });
        LinearLayout.LayoutParams shortcut = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        shortcut.topMargin = dp(context, 8);
        layout.addView(local, shortcut);

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                showUrlNote(context, note, s.toString(), false);
            }
        });
        showUrlNote(context, note, input.getText().toString(), false);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_remote_base_url_title)
            .setView(scroll(context, layout))
            .setPositiveButton(R.string.termux_ai_dialog_save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        // Save stays open on a refused address, so the user sees why and can fix it.
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String typed = input.getText().toString();
            String value = TaiRemoteClient.normalizeBaseUrl(typed);
            if (!TaiRemoteClient.checkUrl(value).allowed()) {
                showUrlNote(context, note, value, true);
                return;
            }
            dialog.dismiss();
            confirmReplace(context, settings.replacedByAddress(value), value, () -> {
                settings.useAddress(typed);
                saved();
                startServer(context);
            });
        }));
        dialog.show();
    }

    /** The field's text with the cursor after it, where the next letter goes. */
    private static void fill(@NonNull EditText input, @NonNull String text) {
        input.setText(text);
        input.setSelection(input.getText().length());
        input.requestFocus();
    }

    /** The line under the address: which servers it takes, the unencrypted note, or why it is refused. */
    private void showUrlNote(@NonNull Context context, @NonNull TextView note, @NonNull String url, boolean afterSave) {
        TaiRemoteClient.UrlVerdict verdict = TaiRemoteClient.checkUrl(url);
        int text = R.string.tai_remote_base_url_note;
        switch (verdict) {
            case OK_UNENCRYPTED:
                text = R.string.tai_remote_url_unencrypted_note;
                break;
            case BAD_SCHEME:
                text = R.string.tai_remote_url_bad_scheme;
                break;
            case PUBLIC_HTTP:
                text = R.string.tai_remote_url_public_http;
                break;
            case MALFORMED:
                // While typing, an unfinished address is not an error yet.
                if (afterSave || looksFinished(url)) text = R.string.tai_remote_url_malformed;
                break;
            default:
        }
        note.setText(text);
    }

    private static boolean looksFinished(@NonNull String url) {
        return url.contains("://") && url.indexOf("://") + 3 < url.length() && url.contains(".");
    }

    // ---------------------------------------------------------------- format

    @NonNull
    private String formatSummary(@NonNull TaiRemoteSettings settings) {
        TaiRemoteFormat chosen = settings.chosenFormat();
        if (chosen != null) return getString(formatName(chosen));
        TaiRemoteFormat found = settings.foundFormat();
        return found == null ? getString(R.string.tai_fn_automatic_bare)
            : getString(R.string.tai_remote_format_found, getString(formatName(found)));
    }

    @StringRes
    private static int formatName(@NonNull TaiRemoteFormat format) {
        switch (format) {
            case MESSAGES: return R.string.tai_remote_format_messages;
            case RESPONSES: return R.string.tai_remote_format_responses;
            default: return R.string.tai_remote_format_openai;
        }
    }

    private void showFormatDialog(@NonNull Context context) {
        TaiRemoteFormat[] formats = {null, TaiRemoteFormat.OPENAI, TaiRemoteFormat.RESPONSES,
            TaiRemoteFormat.MESSAGES};
        String[] names = new String[formats.length];
        int checked = 0;
        TaiRemoteFormat chosen = new TaiRemoteSettings(context).chosenFormat();
        for (int i = 0; i < formats.length; i++) {
            names[i] = getString(formats[i] == null ? R.string.tai_fn_automatic_bare : formatName(formats[i]));
            if (formats[i] == chosen) checked = i;
        }
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_remote_format_title)
            .setSingleChoiceItems(names, checked, (dialog, which) -> {
                dialog.dismiss();
                TaiRemoteSettings settings = new TaiRemoteSettings(context);
                settings.chooseFormat(formats[which]);
                saved();
                startServer(context);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    // ---------------------------------------------------------------- API key

    /** Modelled on {@link TaiHuggingFaceTokenDialog}: masked field, Save, Cancel. */
    private void showApiKeyDialog(@NonNull Context context) {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        TaiRemotePresets.Preset service = shown(settings);
        boolean inUse = service == settings.preset();
        LinearLayout layout = dialogLayout(context);
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setHint(R.string.tai_remote_api_key_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        String current = inUse ? settings.apiKey() : null;
        input.setText(current == null ? "" : current);
        input.setSelectAllOnFocus(true);
        input.requestFocus();
        layout.addView(input);
        layout.addView(hint(context, getString(R.string.tai_remote_api_key_dialog_message)));

        new MaterialAlertDialogBuilder(context)
            .setTitle(service.isCustom() ? getString(R.string.tai_remote_api_key_title)
                : getString(R.string.tai_remote_api_key_dialog_title, service.displayName))
            .setView(scroll(context, layout))
            .setPositiveButton(R.string.termux_ai_dialog_save, (d, w) -> {
                String key = input.getText().toString().trim();
                // An empty field takes the saved key away; for a service not in use there is none.
                if (key.isEmpty() && !inUse) return;
                confirmReplace(context, settings.replacedBy(service), service.displayName, () -> saveKey(context, service, key));
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void saveKey(@NonNull Context context, @NonNull TaiRemotePresets.Preset service, @NonNull String key) {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        boolean stored = service.isCustom() ? settings.setApiKey(key) : settings.use(service, key);
        saved();
        if (!stored) AppNotice.show(context, R.string.tai_remote_api_key_save_failed, true);
        else if (!key.isEmpty()) {
            AppNotice.show(context, R.string.tai_remote_api_key_saved, false);
            startModel(context);
        }
    }

    // ---------------------------------------------------------------- model

    /**
     * The model a service starts with, or had, is tested when the service lists it or lists
     * nothing (the test then says why); without one, or with one the service no longer has, the
     * user picks.
     */
    private void startModel(@NonNull Context context) {
        listModels(context, (ui, list) -> {
            String model = new TaiRemoteSettings(ui).modelId();
            boolean listed = TaiRemotePresets.listedModel(list.ids, model) != null;
            if (!model.isEmpty() && (listed || list.ids.isEmpty())) pickModel(ui, model);
            else offerModels(ui, list);
        });
    }

    /**
     * After an address or a format: asking the server finds its format and shows whether the one
     * set is right. One that needs no key lists its models right away; a model kept from before is
     * tested, or picked again when this server does not have it.
     */
    private void startServer(@NonNull Context context) {
        if (new TaiRemoteSettings(context).modelId().isEmpty()) fetchModels(context, true);
        else startModel(context);
    }

    /** The picker, or the free-text field. {@code quietly}: a server that lists none says nothing. */
    private void fetchModels(@NonNull Context context, boolean quietly) {
        listModels(context, (ui, list) -> {
            if (!quietly || !list.ids.isEmpty()) offerModels(ui, list);
        });
    }

    private void offerModels(@NonNull Context context, @NonNull TaiRemoteClient.ModelList list) {
        if (!list.ids.isEmpty()) showModelPicker(context, list.ids);
        else if (list.freeText) showModelNameDialog(context, !list.keyRefused ? getString(R.string.tai_remote_model_free_text_message)
            : new TaiRemoteSettings(context).apiKey() == null ? getString(R.string.tai_remote_model_key_needed)
            : getString(R.string.tai_remote_model_key_refused, new TaiRemoteSettings(context).serviceName()));
        else AppNotice.show(context, getString(R.string.tai_remote_model_list_failed,
            list.error == null ? "" : list.error), true);
    }

    /**
     * Asks the server in use for its models. One request at a time: when another server or key was
     * saved meanwhile, the answer is dropped and that one is asked instead.
     */
    private void listModels(@NonNull Context context,
                            @NonNull BiConsumer<Context, TaiRemoteClient.ModelList> then) {
        withModels = then;
        if (fetchingModels) return;
        TaiRemoteSettings.Connection connection = new TaiRemoteSettings(context).connection();
        fetchingModels = true;
        refresh();
        Context app = context.getApplicationContext();
        runInBackground(() -> {
            TaiRemoteClient.ModelList list = TaiRemoteProvider.clientFor(app, connection).listModels();
            handler.post(() -> {
                fetchingModels = false;
                Context ui = getContext();
                if (!isAdded() || ui == null) return;
                TaiRemoteSettings.Connection now = new TaiRemoteSettings(ui).connection();
                if (!now.baseUrl.isEmpty() && !connection.asksSameServer(now)) {
                    listModels(ui, withModels);
                    return;
                }
                refresh();
                if (!now.baseUrl.isEmpty()) withModels.accept(ui, list);
            });
        });
    }

    /** A searchable single-choice list over the server's model ids. */
    private void showModelPicker(@NonNull Context context, @NonNull List<String> ids) {
        List<String> sorted = new ArrayList<>(ids);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        String current = new TaiRemoteSettings(context).modelId();

        LinearLayout layout = dialogLayout(context);
        EditText search = new EditText(context);
        search.setSingleLine(true);
        search.setHint(R.string.tai_remote_model_search_hint);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        layout.addView(search);

        ListView list = new ListView(context);
        list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context,
            android.R.layout.simple_list_item_single_choice, new ArrayList<>(sorted));
        list.setAdapter(adapter);
        // The list scrolls itself; a fixed height keeps the dialog's buttons on screen.
        layout.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 360)));
        Runnable markCurrent = () -> {
            list.clearChoices();
            int position = adapter.getPosition(current);
            if (position >= 0) list.setItemChecked(position, true);
        };
        markCurrent.run();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                // ArrayAdapter's own filter only matches the start of each word; search the whole id.
                adapter.setNotifyOnChange(false);
                adapter.clear();
                adapter.addAll(TaiRemoteClient.matchingModelIds(sorted, s));
                adapter.notifyDataSetChanged();
                markCurrent.run();
            }
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_remote_model_title)
            .setView(layout)
            .setNeutralButton(R.string.tai_remote_model_type_instead, (d, w) -> showModelNameDialog(context, null))
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            String picked = adapter.getItem(position);
            dialog.dismiss();
            if (picked != null) pickModel(context, picked);
        });
        dialog.show();
    }

    /** Types the id the server expects. {@code why} says why there is no list to pick from, or is 0. */
    private void showModelNameDialog(@NonNull Context context, @Nullable CharSequence why) {
        LinearLayout layout = dialogLayout(context);
        if (why != null) {
            TextView message = new TextView(context);
            message.setText(why);
            layout.addView(message);
        }
        EditText input = new EditText(context);
        input.setSingleLine(true);
        // The example is a name of the service in use, where it has one.
        String example = TaiRemotePresets.exampleModel(new TaiRemoteSettings(context).preset());
        if (example.isEmpty()) input.setHint(R.string.tai_remote_model_free_text_hint);
        else input.setHint(example);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        fill(input, new TaiRemoteSettings(context).modelId());
        layout.addView(input);
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_remote_model_free_text_title)
            .setView(scroll(context, layout))
            .setPositiveButton(R.string.termux_ai_dialog_save, (d, w) -> {
                String model = input.getText().toString().trim();
                if (!model.isEmpty()) pickModel(context, model);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Custom only: the model at the user's address that turns speech into text, which Dictation then offers. */
    private void showSpeechModelDialog(@NonNull Context context) {
        LinearLayout layout = dialogLayout(context);
        TextView message = new TextView(context);
        message.setText(R.string.tai_remote_speech_model_message);
        layout.addView(message);
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setHint("whisper-1");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        fill(input, new TaiRemoteSettings(context).speechModel());
        layout.addView(input);
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_remote_speech_model_title)
            .setView(scroll(context, layout))
            .setPositiveButton(R.string.termux_ai_dialog_save, (d, w) -> {
                new TaiRemoteSettings(context).setSpeechModel(input.getText().toString());
                refresh();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Saves the model, tests it and asks it about images. */
    private void pickModel(@NonNull Context context, @NonNull String model) {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setModelId(model);
        testConnection(context);
        if (settings.probedImages() == null) probeImages(context);
    }

    private void probeImages(@NonNull Context context) {
        TaiRemoteSettings.Connection connection = new TaiRemoteSettings(context).connection();
        probing = true;
        refresh();
        Context app = context.getApplicationContext();
        runInBackground(() -> {
            TaiRemoteProvider.learnImages(app, connection);
            handler.post(() -> {
                probing = false;
                if (isAdded()) refresh();
            });
        });
    }

    /** The switch is the user's override; matching the probe again clears it. */
    private void setImagesOverride(boolean understands) {
        TaiRemoteSettings settings = settings();
        if (settings == null) return;
        Boolean probed = settings.probedImages();
        settings.setImagesOverride(probed != null && probed == understands ? null : understands);
        handler.post(this::refresh);
    }

    // ---------------------------------------------------------------- test, remove

    private void testConnection(@NonNull Context context) {
        TaiRemoteSettings.Connection connection = new TaiRemoteSettings(context).connection();
        testSummary = getString(R.string.tai_remote_test_running);
        refresh();
        Context app = context.getApplicationContext();
        runInBackground(() -> {
            TaiRemoteClient.TestResult result = TaiRemoteProvider.clientFor(app, connection)
                .testConnection(connection.modelId);
            handler.post(() -> {
                Context ui = getContext();
                if (!isAdded() || ui == null) return;
                TaiRemoteSettings settings = new TaiRemoteSettings(ui);
                if (!connection.equals(settings.connection())) return;
                testSummary = result.ok ? getString(R.string.tai_remote_test_ok)
                    : failureText(result, settings);
                refresh();
            });
        });
    }

    /** What a failed test says: the key refused, the limit, no connection, or the server's own words. */
    @NonNull
    private String failureText(@NonNull TaiRemoteClient.TestResult result, @NonNull TaiRemoteSettings settings) {
        String name = settings.serviceName();
        switch (result.failure()) {
            case BAD_KEY: return settings.hasApiKey() ? getString(R.string.tai_remote_test_bad_key, name)
                : getString(R.string.tai_remote_test_needs_key);
            case LIMIT: return getString(R.string.tai_remote_test_limit, name);
            case OFFLINE: return getString(R.string.tai_remote_test_offline, name);
            default: return result.error == null || result.error.trim().isEmpty()
                ? getString(R.string.tai_remote_test_failed) : result.error;
        }
    }

    private void confirmRemove(@NonNull Context context) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_remote_remove_confirm_title)
            .setMessage(R.string.tai_remote_remove_confirm_message)
            .setPositiveButton(R.string.tai_remote_remove_title, (d, w) -> {
                new TaiRemoteSettings(context).clearAll();
                com.termux.ai.TaiFunctionModels.onlineModelRemoved(context);
                AppNotice.show(context, R.string.tai_remote_removed, false);
                saved();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    // ---------------------------------------------------------------- helpers

    private void runInBackground(@NonNull Runnable task) {
        try {
            worker.execute(task);
        } catch (RuntimeException ignored) {
            // The screen is closing; the work is no longer wanted.
        }
    }

    /** "Groq · gpt-oss-120b" for the row on Settings › AI; {@code null} when unset. */
    @Nullable
    static String rowSummary(@NonNull Context context) {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        if (!settings.isConfigured()) return null;
        String model = settings.modelId();
        // A service's ids lead with their maker ("openai/gpt-oss-120b"), which the row has no room for.
        return settings.serviceName() + " · " + model.substring(model.lastIndexOf('/') + 1);
    }

    @NonNull
    private static LinearLayout dialogLayout(@NonNull Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(context, 24);
        layout.setPadding(padH, dp(context, 8), padH, 0);
        return layout;
    }

    @NonNull
    private static ScrollView scroll(@NonNull Context context, @NonNull View content) {
        // A custom view is not scrolled by the dialog; wrap it so the buttons stay reachable.
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);
        return scroll;
    }

    @NonNull
    private static TextView hint(@NonNull Context context, @Nullable CharSequence text) {
        TextView hint = new TextView(context);
        if (text != null) hint.setText(text);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        TypedValue color = new TypedValue();
        if (context.getTheme().resolveAttribute(com.termux.shared.R.attr.termuxColorOnSurfaceVariant, color, true)) {
            hint.setTextColor(color.data);
        }
        hint.setPadding(0, dp(context, 10), 0, 0);
        return hint;
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
