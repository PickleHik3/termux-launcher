package com.termux.app.launcher.arrange;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.home.HomeSettings;
import com.termux.app.launcher.model.AppIds;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeArrangement;
import com.termux.app.launcher.widget.HomeDesk;
import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** {@code launcherctl home get|set|widgets}: what stands on Home's pages and what is pinned, read and arranged as one file. */
public final class HomeCommand {
    private static final long MAIN_MOST_SECONDS = 20;

    private HomeCommand() {
    }

    /** {@code {"op":"get"}}, {@code {"op":"widgets"}} or {@code {"op":"set","home":{…}}}. */
    @WorkerThread
    @NonNull
    public static JSONObject handle(@NonNull Context context, @NonNull JSONObject said) throws JSONException {
        String op = said.optString("op", "get");
        if (!op.equals("get") && !op.equals("widgets") && !op.equals("set")) return refused(400, "bad_op", "op is get, set or widgets");
        JSONObject file = op.equals("set") ? said.optJSONObject("home") : null;
        if (op.equals("set") && file == null) return refused(400, "bad_home", "The file is not a JSON object, as home get prints one");
        AppIds apps = new AppIds(LauncherAppDataProvider.getInstance(context).getAllAppsWithCurrentLinuxAppsBlocking());
        FutureTask<JSONObject> task = new FutureTask<>((Callable<JSONObject>) () -> answer(context, op, file, apps));
        new Handler(Looper.getMainLooper()).post(task);
        try {
            return task.get(MAIN_MOST_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return refused(503, "interrupted", "The launcher did not answer");
        } catch (Exception e) {
            return refused(500, "failed", "The launcher did not answer: " + e.getMessage());
        }
    }

    @NonNull
    static JSONObject answer(@NonNull Context context, @NonNull String op, @Nullable JSONObject file, @NonNull AppIds apps) throws JSONException {
        HomeDesk desk = HomeDesk.open();
        if (desk == null) return refused(503, "not_open", "The launcher is not open");
        LauncherConfigRepository pins = LauncherConfigRepository.getInstance(context);
        HomeText text = new HomeText(context, desk, apps);
        HomeArrangement now = desk.now();
        List<PinnedItem> pinned = pins.loadPinnedItems();
        boolean locked = HomeSettings.isLayoutLocked(context);
        if (file == null) return op.equals("widgets") ? text.widgets(now) : text.of(now, pinned, locked);
        HomeText.Asked asked = text.read(file, now, pinned);
        if (!asked.refused.isEmpty()) return refused(400, "bad_home", asked.why());
        HomeArrangement next = asked.home != null && !asked.home.text().equals(now.text()) ? asked.home : null;
        if (next != null && locked) {
            return refused(409, "locked", "Nothing was changed: Lock Home layout is on, so nothing on Home's pages moves. The user can turn it off in Settings > Home, "
                + "or say yes to home.lock_layout being set to false. The pinned apps are not under it: a file with pinned alone can be set.");
        }
        String taken = next == null ? null : desk.refuses(next);
        if (taken != null) return refused(409, "busy", "Nothing was changed: " + taken);
        // What could be refused has been by now: both are stored, or the store itself fails.
        if (next != null && !desk.put(next)) return refused(500, "not_stored", "Nothing was changed: Home could not be stored");
        String wasPinned = pins.pinnedText();
        if (asked.pinned != null && !pins.replacePinnedItems(asked.pinned)) return refused(500, "not_stored", "The pinned apps could not be stored");
        List<Integer> came = new ArrayList<>(), went = new ArrayList<>(), changed = new ArrayList<>();
        if (next != null) now.to(desk.now(), came, went, changed);
        JSONObject done = new JSONObject().put("ok", true).put("added", names(desk, desk.now(), came)).put("removed", names(desk, now, went))
            .put("changed", names(desk, desk.now(), changed));
        String pages = HomeText.pages(desk.now()).toString();
        if (!pages.equals(HomeText.pages(now).toString())) done.put("pages", new JSONArray(pages));
        return wasPinned.equals(pins.pinnedText()) ? done : done.put("pinned", names(pins.loadPinnedItems(), apps));
    }

    @NonNull
    private static JSONArray names(@NonNull HomeDesk desk, @NonNull HomeArrangement home, @NonNull List<Integer> keys) {
        JSONArray names = new JSONArray();
        for (int key : keys) {
            LauncherWidgetRecord item = home.items().get(key);
            if (item == null) continue;
            BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(item.builtinKind);
            names.put(item.isFolder() ? item.folderName() : item.hasPlatformId() ? desk.nameOf(item) : kind != null ? kind.id : item.appLabel());
        }
        return names;
    }

    @NonNull
    private static JSONArray names(@NonNull List<PinnedItem> pinned, @NonNull AppIds apps) {
        JSONArray names = new JSONArray();
        for (PinnedItem pin : pinned) {
            names.put(pin instanceof PinnedFolderItem ? ((PinnedFolderItem) pin).title : apps.of(((PinnedAppItem) pin).appRef));
        }
        return names;
    }

    @NonNull
    private static JSONObject refused(int status, @NonNull String error, @NonNull String why) throws JSONException {
        return new JSONObject().put("ok", false).put("error", error).put("message", why).put("_statusCode", status);
    }
}
