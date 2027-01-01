package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.sight.PlaceSight;
import com.termux.app.sight.SightPlace;
import com.termux.terminal.TerminalSession;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** {@code launcher_look}: a picture of a place of the launcher for a model that sees, the user staying where they are. */
final class AssistantLookTool implements AgentTool {
    static final String NAME = "launcher_look";
    /** The picture is waited for a few seconds, and then the chip; longer than this nothing takes. */
    private static final long WAIT_MS = 12_000L;

    /** Who takes the picture: {@link PlaceSight}, but in a test. */
    interface Eyes {
        void look(@NonNull SightPlace place, @NonNull Predicate<TerminalSession> mayRead, @NonNull Consumer<PlaceSight.Seen> done);
    }

    @NonNull private final Eyes eyes;
    @NonNull private final BooleanSupplier sees;
    @NonNull private final Function<SightPlace, String> words;

    AssistantLookTool(@NonNull Eyes eyes, @NonNull BooleanSupplier sees, @NonNull Function<SightPlace, String> words) {
        this.eyes = eyes;
        this.sees = sees;
        this.words = words;
    }

    /** {@code sees}: whether the model takes images. */
    @NonNull
    static AssistantLookTool of(@NonNull Context app, @NonNull BooleanSupplier sees) {
        return new AssistantLookTool((place, mayRead, done) -> PlaceSight.look(app, place, mayRead, done), sees, place -> said(app, place));
    }

    @NonNull
    private static String said(@NonNull Context app, @NonNull SightPlace place) {
        switch (place.kind) {
            case HOME: return place.number == 0 ? app.getString(R.string.assistant_looked_home) : app.getString(R.string.assistant_looked_home_page, place.number);
            case WORKSPACE: return place.number == 0 ? app.getString(R.string.assistant_looked_workspace) : app.getString(R.string.assistant_looked_workspace_n, place.number);
            case DISPLAY: return app.getString(R.string.assistant_looked_display);
            default: return app.getString(R.string.assistant_looked_front);
        }
    }

    @NonNull @Override
    public String name() {
        return NAME;
    }

    @NonNull @Override
    public String description() {
        return "A picture of a place of the launcher as it looks now: wallpaper, icons, widgets, panes, top bar and Dock. The place need not be in "
            + "front, and the user stays where they are. Terminals are empty in it, but for your own and those shared with this chat. The chat "
            + "shows the user the picture too.";
    }

    @NonNull @Override
    public JSONObject parameters() throws JSONException {
        return new JSONObject().put("type", "object").put("properties", new JSONObject()
            .put("place", new JSONObject().put("type", "string").put("description", SightPlace.NAMES
                + ". front is what the user sees now; home and workspace without a number are the ones they were on last. Left out: front")));
    }

    @Override
    public boolean switchedOn() {
        return sees.getAsBoolean();
    }

    @NonNull @Override
    public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    @Nullable @Override
    public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        return SightPlace.of(args.optString("place")) == null ? "There is no such place. place is " + SightPlace.NAMES + "." : null;
    }

    @NonNull @Override
    public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        SightPlace place = SightPlace.of(args.optString("place"));
        return place == null ? NAME : words.apply(place);
    }

    @NonNull @Override
    public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws IOException, InterruptedException {
        SightPlace place = SightPlace.of(args.optString("place"));
        if (place == null) return ToolResult.error("There is no such place.");
        if (context.imageDir == null) return ToolResult.error("Pictures cannot be kept here.");
        CompletableFuture<PlaceSight.Seen> taken = new CompletableFuture<>();
        long chatId = context.chatId;
        eyes.look(place, shell -> AssistantShells.shared().reads(chatId, shell), taken::complete);
        PlaceSight.Seen seen;
        try {
            seen = taken.get(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException e) {
            return ToolResult.error("The picture was not made in time.");
        }
        File picture = seen.picture;
        if (picture == null) return ToolResult.error(seen.problem);
        try {
            return ToolResult.ok("The picture is " + seen.width + " wide and " + seen.height + " high."
                + (seen.leftOut ? " What a pane in it shows is left out." : "")).withImage(AgentImage.copy(picture, context.imageDir));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            picture.delete();
        }
    }
}
