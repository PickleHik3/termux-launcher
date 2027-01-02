package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.sight.LayoutTrial;
import com.termux.app.sight.PlaceSight;
import com.termux.app.sight.SightPlace;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * {@code POST /v1/screenshot}: a picture of a place of the launcher, in a file of the launcher's that {@code launcherctl}
 * moves to where it was asked for. What the caller may not read is left out of it ({@link PlaceSight}).
 */
final class ScreenshotRoute {
    /** Longer than the launcher is waited for and the chip takes; launcherctl's own wait is longer still. */
    private static final long WAIT_MS = 12_000L;

    private ScreenshotRoute() {
    }

    @NonNull
    @WorkerThread
    static JSONObject take(@NonNull Context context, @NonNull JSONObject asked) throws JSONException {
        SightPlace place = SightPlace.of(asked.optString("place"));
        if (place == null) return PaneRoutes.error(400, "bad_request", "No such place: a place is " + SightPlace.NAMES);
        return take(context, place, null, asked);
    }

    /** {@code launcherctl layout picture}: the place as it would be with what {@code files} propose. */
    @NonNull
    @WorkerThread
    static JSONObject ahead(@NonNull Context app, @NonNull JSONObject asked) throws JSONException {
        SightPlace place = SightPlace.of(asked.optString("place"));
        if (place == null || place.kind == SightPlace.Kind.FRONT)
            return PaneRoutes.error(400, "bad_request", "No such place: a place is home, home:N, workspace, workspace:N or display");
        try {
            return take(app, place, LayoutTrial.of(app, place, asked.optJSONArray("files")), asked);
        } catch (LayoutTrial.Unfit e) {
            return PaneRoutes.error(400, "invalid_layout", String.valueOf(e.getMessage()));
        }
    }

    /** {@code trial}: what the place is seen with; null as it is. */
    @NonNull
    @WorkerThread
    private static JSONObject take(@NonNull Context context, @NonNull SightPlace place, @Nullable PlaceSight.Trial trial, @NonNull JSONObject asked) throws JSONException {
        CompletableFuture<PlaceSight.Seen> taken = new CompletableFuture<>();
        PlaceSight.look(context, place, trial, TerminalRoutes.terminals().readableBy(asked.optString("caller")), taken::complete);
        try {
            return answer(taken.get(WAIT_MS, TimeUnit.MILLISECONDS), "text".equals(asked.optString("format")));
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            return PaneRoutes.error(504, "no_picture", "The picture was not made in time");
        }
    }

    /** As text: the file, and on the next line what it is. */
    @NonNull
    static JSONObject answer(@NonNull PlaceSight.Seen seen, boolean text) throws JSONException {
        if (seen.picture == null) return PaneRoutes.error(409, "no_picture", seen.problem);
        JSONObject out = new JSONObject().put("ok", true).put("file", seen.picture.getPath()).put("width", seen.width)
            .put("height", seen.height).put("left_out", seen.leftOut);
        return !text ? out : out.put(ConfigCommand.TEXT, seen.picture.getPath() + "\n" + seen.width + " x " + seen.height + " pixels"
            + (seen.leftOut ? "; what a pane shows that is not yours is left out" : "") + "\n");
    }
}
