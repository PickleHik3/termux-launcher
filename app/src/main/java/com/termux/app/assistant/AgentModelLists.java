package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.TaiModelNames;
import com.termux.app.assistant.link.AgentModel;
import com.termux.app.assistant.link.AgentModels;
import com.termux.app.assistant.link.CodingAgent;
import com.termux.shared.termux.TermuxConstants;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The models the user's coding agents can answer with, as each last said ({@link AgentModels}). What an agent said is kept over
 * restarts, so the list of models is whole at once and an agent is asked behind it. Main thread, but for the asking.
 */
final class AgentModelLists {
    /** An agent that said its models is not asked again for so long, and one that did not for the second. */
    static final long HOLDS_MS = 10 * 60_000L, FAILS_MS = 60_000L;

    /** The phone, as far as the asking needs it. */
    interface Phone {
        /** Where {@code agent} is installed; null for nowhere. */
        @Nullable File find(@NonNull CodingAgent agent);

        /** Runs {@code agent}, {@code program}, until it has answered or ended; the lines it said. */
        @NonNull @WorkerThread List<String> ask(@NonNull CodingAgent agent, @NonNull File program) throws IOException;

        /** What was kept of {@code agent}; null for nothing. */
        @Nullable String kept(@NonNull CodingAgent agent);

        void keep(@NonNull CodingAgent agent, @Nullable String said);

        long now();
    }

    interface Observer {
        void onAgentModels();
    }

    @Nullable private static AgentModelLists shared;

    @NonNull
    static AgentModelLists getInstance(@NonNull Context context) {
        if (shared == null) {
            // One after the other: each is a program as large as the launcher.
            ThreadPoolExecutor asks = new ThreadPoolExecutor(1, 1, 5L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
                Thread thread = new Thread(r, "agent-models");
                thread.setDaemon(true);
                return thread;
            });
            asks.allowCoreThreadTimeOut(true);
            shared = new AgentModelLists(new OnPhone(context), asks, new android.os.Handler(android.os.Looper.getMainLooper())::post);
        }
        return shared;
    }

    private final Phone phone;
    private final Executor asks, main;
    private final Map<CodingAgent, List<AgentModel>> known = new EnumMap<>(CodingAgent.class);
    private final Map<CodingAgent, Long> saidAt = new EnumMap<>(CodingAgent.class), askedAt = new EnumMap<>(CodingAgent.class);
    private final Set<CodingAgent> read = new HashSet<>();
    @Nullable private Observer observer;

    AgentModelLists(@NonNull Phone phone, @NonNull Executor asks, @NonNull Executor main) {
        this.phone = phone;
        this.asks = asks;
        this.main = main;
    }

    void setObserver(@Nullable Observer observer) {
        this.observer = observer;
    }

    /** Its models in its own order, each with a name; empty when it has none, null while it has not said. */
    @Nullable
    List<AgentModel> of(@NonNull CodingAgent agent) {
        if (read.add(agent)) read(agent, phone.kept(agent));
        return known.get(agent);
    }

    /** What {@code model} of {@code agent} is called, listed or not. */
    @NonNull
    String nameOf(@NonNull CodingAgent agent, @NonNull String model) {
        AgentModel found = find(agent, model);
        return found == null ? TaiModelNames.of(model) : found.name;
    }

    /** {@code model} of {@code agent} as it lists it; null where it does not. */
    @Nullable
    AgentModel find(@NonNull CodingAgent agent, @Nullable String model) {
        List<AgentModel> all = of(agent);
        if (all != null) for (AgentModel each : all) if (each.id.equals(model)) return each;
        return null;
    }

    /** Has {@code agent} say its models again, unless it just did. */
    void look(@NonNull CodingAgent agent) {
        List<AgentModel> has = of(agent);
        long now = phone.now();
        Long asked = askedAt.get(agent), said = saidAt.get(agent);
        if (asked != null && now - asked < FAILS_MS) return;
        // One with none may have an account by now.
        if (has != null && !has.isEmpty() && said != null && now >= said && now - said < HOLDS_MS) return;
        askedAt.put(agent, now);
        asks.execute(() -> {
            List<AgentModel> says = says(agent);
            main.execute(() -> {
                // Forgotten meanwhile: it was asked again, or will be.
                if (says == null || !Long.valueOf(now).equals(askedAt.get(agent))) return;
                saidAt.put(agent, now);
                phone.keep(agent, written(says, now));
                if (says.equals(known.put(agent, says))) return;
                if (observer != null) observer.onAgentModels();
            });
        });
    }

    /** The user signed in with {@code agent}: it may have others now. */
    void forget(@NonNull CodingAgent agent) {
        saidAt.remove(agent);
        askedAt.remove(agent);
    }

    @Nullable
    @WorkerThread
    private List<AgentModel> says(@NonNull CodingAgent agent) {
        File program = phone.find(agent);
        if (program == null) return null;
        try {
            List<AgentModel> said = AgentModels.read(agent, phone.ask(agent, program));
            return said == null ? null : named(said);
        } catch (IOException | RuntimeException e) {
            Log.w("AgentModelLists", agent.title + " did not say its models: " + e.getClass().getSimpleName());
            return null;
        }
    }

    /** Each with a name, and no two with the same: what else tells them apart is the service they come from. */
    @NonNull
    static List<AgentModel> named(@NonNull List<AgentModel> said) {
        List<String> ids = new ArrayList<>();
        for (AgentModel each : said) ids.add(each.id);
        List<String> made = TaiModelNames.of(ids);
        Set<String> once = new HashSet<>(), twice = new HashSet<>();
        for (AgentModel each : said) if (!each.name.isEmpty() && !once.add(each.name)) twice.add(each.name);
        List<AgentModel> out = new ArrayList<>();
        for (int i = 0; i < said.size(); i++) {
            AgentModel each = said.get(i);
            int slash = each.id.indexOf('/');
            if (each.name.isEmpty()) each = each.named(made.get(i));
            else if (twice.contains(each.name)) each = each.named(slash > 0 ? each.name + " (" + each.id.substring(0, slash) + ")" : each.id);
            out.add(each);
        }
        return out;
    }

    // ---- what is kept ----

    @NonNull
    private static String written(@NonNull List<AgentModel> models, long at) {
        try {
            JSONArray all = new JSONArray();
            for (AgentModel each : models) {
                all.put(new JSONObject().put("id", each.id).put("name", each.name).put("efforts", new JSONArray(each.efforts)));
            }
            return new JSONObject().put("at", at).put("models", all).toString();
        } catch (JSONException e) {
            return "";
        }
    }

    private void read(@NonNull CodingAgent agent, @Nullable String kept) {
        if (kept == null) return;
        try {
            JSONObject said = new JSONObject(kept);
            JSONArray all = said.getJSONArray("models");
            List<AgentModel> models = new ArrayList<>();
            for (int i = 0; i < all.length(); i++) {
                JSONObject each = all.getJSONObject(i);
                JSONArray efforts = each.getJSONArray("efforts");
                List<String> words = new ArrayList<>();
                for (int j = 0; j < efforts.length(); j++) words.add(efforts.getString(j));
                models.add(new AgentModel(each.getString("id"), each.getString("name"), words));
            }
            known.put(agent, models);
            saidAt.put(agent, said.getLong("at"));
        } catch (JSONException e) {
            // It is asked again.
        }
    }

    /** {@link Phone}: programs run as the Assistant's do. */
    private static final class OnPhone implements Phone {
        private static final long ANSWERS_WITHIN_S = 60L;
        private static final int MOST_CHARS = 16 * 1024 * 1024;
        private final AssistantBash bash;
        private final SharedPreferences store;
        private final File home = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);

        OnPhone(@NonNull Context context) {
            Context app = context.getApplicationContext();
            bash = new AssistantBash(app);
            store = app.getSharedPreferences("assistant_agent_models", Context.MODE_PRIVATE);
        }

        @Nullable
        @Override
        public File find(@NonNull CodingAgent agent) {
            return AssistantBash.program(agent.program);
        }

        @NonNull
        @Override
        public List<String> ask(@NonNull CodingAgent agent, @NonNull File program) throws IOException {
            List<String> argv = new ArrayList<>(AgentModels.words(agent));
            argv.set(0, program.getPath());
            Process process = bash.converse(argv, home, Collections.emptyMap(), 0L);
            thread("agent-models-err", () -> drain(process.getErrorStream()));
            // Its end closes what is read here.
            thread("agent-models-end", () -> {
                try {
                    if (!process.waitFor(ANSWERS_WITHIN_S, TimeUnit.SECONDS)) bash.end(process);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            List<String> said = new ArrayList<>();
            boolean ended = false;
            // It stays open until the answer is there: some end with it at once.
            try (OutputStream in = process.getOutputStream();
                 BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line : AgentModels.says(agent)) in.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                in.flush();
                int chars = 0;
                while (chars < MOST_CHARS) {
                    String line = out.readLine();
                    ended = line == null;
                    if (ended) break;
                    chars += line.length();
                    said.add(line);
                    if (AgentModels.answers(agent, line)) return said;
                }
                // All it said is the answer, where it came to its end.
                if (!ended || process.waitFor() != 0) throw new IOException("It did not say all of them");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            } finally {
                if (process.isAlive()) bash.end(process);
            }
            return said;
        }

        private static void drain(@NonNull InputStream from) {
            byte[] some = new byte[4096];
            try (InputStream in = from) {
                //noinspection StatementWithEmptyBody
                while (in.read(some) >= 0) { }
            } catch (IOException e) {
                // Its end.
            }
        }

        private static void thread(@NonNull String name, @NonNull Runnable run) {
            Thread thread = new Thread(run, name);
            thread.setDaemon(true);
            thread.start();
        }

        @Nullable
        @Override
        public String kept(@NonNull CodingAgent agent) {
            return store.getString(agent.program, null);
        }

        @Override
        public void keep(@NonNull CodingAgent agent, @Nullable String said) {
            store.edit().putString(agent.program, said).apply();
        }

        @Override
        public long now() {
            return System.currentTimeMillis();
        }
    }
}
