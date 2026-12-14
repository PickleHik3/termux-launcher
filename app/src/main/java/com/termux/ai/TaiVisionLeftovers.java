package com.termux.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One-time cleanup of the wallpaper vision models. The scene and cut-out models served an analysis
 * that is gone, so any copy still under {@code files/tai/models} is dead weight: it is deleted
 * once, with the picks that named the removed wallpaper functions. The two depth models stay: the
 * photo wallpaper's depth maker uses them. Reads and deletes files: never on the main thread.
 */
final class TaiVisionLeftovers {
    private static final String TAG = "TaiVisionLeftovers";
    /** The scene and cut-out ids that shipped, for a download whose record carries no capabilities. */
    private static final Set<String> LEGACY_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
        "segformer-b0-ade20k", "u2net")));
    /** Picks and accelerators of the removed wallpaper functions, in the TAI settings file. */
    private static final List<String> LEGACY_KEYS = Collections.unmodifiableList(Arrays.asList(
        "wallpaper_depth_model", "tai_fn_wallpaper_reader_model", "tai_fn_wallpaper_reader_accel",
        "tai_fn_wallpaper_depth_accel"));
    static final String KEY_DONE = "tai_vision_leftovers_cleaned_v1";
    /** The subject models a first Layered photo build offered and a later one dropped: BiRefNet-Lite and DIS-ISNet. */
    static final Set<String> RETIRED_SUBJECT_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
        "birefnet-lite", "dis-isnet")));
    /** The second pass's own flag: a phone that ran the first pass still runs this one once. */
    static final String KEY_RETIRED_SUBJECTS_DONE = "tai_vision_leftovers_retired_subjects_v1";

    private TaiVisionLeftovers() {}

    /**
     * The model ids to delete: every spec with a scene or cut-out capability or a legacy id, and
     * every legacy id the store still has a download record for. A depth model and a Layered photo model are never listed.
     */
    @NonNull
    static Set<String> idsToDelete(@NonNull Collection<TaiModelSpec> specs, @NonNull Collection<String> recordIds) {
        Set<String> ids = new LinkedHashSet<>();
        for (TaiModelSpec spec : specs) {
            if (isDepth(spec) || isLayeredPhotoModel(spec)) continue;
            if (spec.isVisionTool() || LEGACY_IDS.contains(spec.id)) ids.add(spec.id);
        }
        for (String id : recordIds) {
            if (LEGACY_IDS.contains(id)) ids.add(id);
        }
        return ids;
    }

    /** The Layered photo's models (subject and SAM 2.1 Tiny) are current, not leftovers. */
    private static boolean isLayeredPhotoModel(@NonNull TaiModelSpec spec) {
        return TaiModelCatalog.U2NET_SUBJECT_ID.equals(spec.id)
            || TaiModelCatalog.ORMBG_ID.equals(spec.id)
            || TaiModelCatalog.SAM2_TINY_ENCODER_ID.equals(spec.id)
            || TaiModelCatalog.SAM2_TINY_DECODER_ID.equals(spec.id);
    }

    /**
     * The second pass: the retired subject models still on the phone, by id, from its specs, its
     * download records and the folders its store holds. Nothing else is ever listed, so the depth
     * models, ormbg, U-2-Net and both SAM models survive.
     */
    @NonNull
    static Set<String> retiredSubjectIdsToDelete(@NonNull Collection<TaiModelSpec> specs,
                                                 @NonNull Collection<String> recordIds,
                                                 @NonNull Collection<String> folderNames) {
        Set<String> ids = new LinkedHashSet<>();
        for (TaiModelSpec spec : specs) {
            if (RETIRED_SUBJECT_IDS.contains(spec.id)) ids.add(spec.id);
        }
        for (String id : recordIds) {
            if (RETIRED_SUBJECT_IDS.contains(id)) ids.add(id);
        }
        for (String name : folderNames) {
            if (RETIRED_SUBJECT_IDS.contains(name)) ids.add(name);
        }
        return ids;
    }

    private static boolean isDepth(@NonNull TaiModelSpec spec) {
        return TaiModelCatalog.DEPTH_ANYTHING_3_SMALL_ID.equals(spec.id)
            || TaiModelCatalog.DEPTH_ANYTHING_V2_SMALL_ID.equals(spec.id)
            || spec.capabilities.contains(TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION)
            || spec.endpointCapabilities.contains(TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION);
    }

    /**
     * Runs each pass the first time only, the first pass before the second; a failure leaves that
     * pass's flag unset so the next start retries it.
     */
    static void cleanOnce(@NonNull Context context) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE);
        cleanLegacyOnce(app, prefs);
        cleanRetiredSubjectsOnce(app, prefs);
    }

    private static void cleanLegacyOnce(@NonNull Context app, @NonNull SharedPreferences prefs) {
        if (prefs.getBoolean(KEY_DONE, false)) return;
        try {
            TaiModelStore store = new TaiModelStore(app);
            Map<String, TaiModelSpec> specs = new LinkedHashMap<>(store.getUserModels());
            specs.putAll(store.getDownloadedReadableModels());
            Set<String> recordIds = recordIds(store);
            Set<String> ids = idsToDelete(specs.values(), recordIds);
            // A folder put there by hand has no record; its id still names it.
            for (String id : LEGACY_IDS) {
                if (new File(store.getModelsDirectory(), id).exists()) ids.add(id);
            }
            for (String id : ids) store.deleteUserModel(id);
            Log.i(TAG, "Wallpaper vision models deleted: " + (ids.isEmpty() ? "none" : ids));
            SharedPreferences.Editor edit = prefs.edit();
            for (String key : LEGACY_KEYS) edit.remove(key);
            edit.putBoolean(KEY_DONE, true).apply();
        } catch (RuntimeException e) {
            Log.w(TAG, "Deleting the wallpaper vision models failed; retried on the next start", e);
        }
    }

    private static void cleanRetiredSubjectsOnce(@NonNull Context app, @NonNull SharedPreferences prefs) {
        if (prefs.getBoolean(KEY_RETIRED_SUBJECTS_DONE, false)) return;
        try {
            TaiModelStore store = new TaiModelStore(app);
            Map<String, TaiModelSpec> specs = new LinkedHashMap<>(store.getUserModels());
            specs.putAll(store.getDownloadedReadableModels());
            List<String> folders = new ArrayList<>();
            File[] children = store.getModelsDirectory().listFiles();
            if (children != null) for (File child : children) folders.add(child.getName());
            Set<String> ids = retiredSubjectIdsToDelete(specs.values(), recordIds(store), folders);
            for (String id : ids) store.deleteUserModel(id);
            Log.i(TAG, "Retired subject models deleted: " + (ids.isEmpty() ? "none" : ids));
            prefs.edit().putBoolean(KEY_RETIRED_SUBJECTS_DONE, true).apply();
        } catch (RuntimeException e) {
            Log.w(TAG, "Deleting the retired subject models failed; retried on the next start", e);
        }
    }

    @NonNull
    private static Set<String> recordIds(@NonNull TaiModelStore store) {
        Set<String> recordIds = new LinkedHashSet<>();
        JSONArray downloads = store.getDownloads();
        for (int i = 0; i < downloads.length(); i++) {
            JSONObject item = downloads.optJSONObject(i);
            if (item != null) recordIds.add(item.optString("modelId", ""));
        }
        return recordIds;
    }
}
