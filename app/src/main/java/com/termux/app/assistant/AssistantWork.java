package com.termux.app.assistant;

import android.content.res.Resources;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.PluralsRes;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.assistant.agent.Risk;
import com.termux.shared.termux.TermuxConstants;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What an answer did, as one card of the chat: its steps in the order they were taken, what it said between them and
 * what it thought. Under a title that says what came of it, once there is more than one line.
 */
final class AssistantWork {
    /** How much of a card stands. */
    enum Shows {
        /** Its title, and what lost something or still needs the user. */
        TITLE,
        /** The newest too, enough to follow it by. */
        NEWEST,
        ALL
    }

    /** A line of the card: a step, a remark, or what it thought. */
    static final class Line {
        /** The step's number within the card's job; -1 for words. */
        final int step;
        /** The remark; "" for a step, null for what it thought. */
        @Nullable final String words;

        private Line(int step, @Nullable String words) {
            this.step = step;
            this.words = words;
        }

        boolean isStep() {
            return step >= 0;
        }

        boolean isThought() {
            return words == null;
        }
    }

    /** As many of the newest steps show. */
    private static final int NEWEST_STEPS = 3;
    /** Longer than this it is no remark on the work, but something to read. */
    private static final int REMARK_CHARS = 280;
    /** What a list, a heading, a quote, a table or code begins with. */
    private static final Pattern BLOCK = Pattern.compile("(?m)^\\s*(?:#{1,6} |[-*+] |\\d+[.)] |>|\\||```|~~~)");
    private static final Pattern HOME = Pattern.compile(Pattern.quote(TermuxConstants.TERMUX_HOME_DIR_PATH) + "(?![^/\\s'\":;,)])");

    @NonNull final AssistantJob job;
    @NonNull final List<Line> lines;

    private AssistantWork(@NonNull AssistantJob job, @NonNull List<Line> lines) {
        this.job = job;
        this.lines = Collections.unmodifiableList(lines);
    }

    /** Whether {@code words}, said before a step, are a remark on the work, which stands in its card. */
    static boolean isRemark(@NonNull String words) {
        return words.length() <= REMARK_CHARS && !BLOCK.matcher(words).find();
    }

    /** A card in the making. */
    static final class Builder {
        private final List<Line> lines = new ArrayList<>();
        private boolean steps;

        void thought() {
            lines.add(new Line(-1, null));
        }

        void says(@NonNull String words) {
            lines.add(new Line(-1, words));
        }

        /** Step {@code step} of the card's own job. */
        void does(int step) {
            lines.add(new Line(step, ""));
            steps = true;
        }

        boolean hasSteps() {
            return steps;
        }

        @NonNull
        AssistantWork build(@NonNull AssistantJob job) {
            return new AssistantWork(job, lines);
        }
    }

    /** One line needs no title: it says itself what was done. */
    boolean hasTitle() {
        return lines.size() > 1;
    }

    /**
     * Which of the lines stand; {@code work}: what the agents its steps gave work to do now, by step. One of those that
     * is not done stands however little shows, and so does what lost something.
     */
    @NonNull
    boolean[] standing(@NonNull Shows shows, @NonNull Map<Integer, Conversation.Work> work) {
        boolean[] stands = new boolean[lines.size()];
        int from = shows == Shows.ALL || !hasTitle() ? 0 : shows == Shows.TITLE ? lines.size() : newestFrom(work);
        for (int i = 0; i < stands.length; i++) {
            Line line = lines.get(i);
            stands[i] = i >= from || line.isStep() && (work.containsKey(line.step) || lost(job.steps.get(line.step)));
        }
        return stands;
    }

    /** The first line of the newest steps; 0 where that leaves nothing but words out. */
    private int newestFrom(@NonNull Map<Integer, Conversation.Work> work) {
        int from = lines.size();
        for (int i = lines.size() - 1, steps = 0; i >= 0; i--) {
            Line line = lines.get(i);
            // An agent that is not done stands beside them.
            if (!line.isStep() || work.containsKey(line.step)) continue;
            if (steps++ == NEWEST_STEPS) return from;
            from = i;
        }
        return 0;
    }

    /** Whether {@code step} lost something: one that did not run lost nothing. */
    private static boolean lost(@NonNull AssistantJob.Step step) {
        return step.loses() && step.state != AssistantJob.State.REFUSED;
    }

    /** How many steps failed. */
    int failed() {
        int n = 0;
        for (AssistantJob.Step step : job.steps) if (step.failed()) n++;
        return n;
    }

    /** Whether a step touched something of the user's, and lost nothing: that one is seen by itself. */
    boolean touched() {
        for (AssistantJob.Step step : job.steps) {
            if ((step.risk == Risk.OVERWRITE || step.risk == Risk.ALWAYS) && step.state != AssistantJob.State.REFUSED) return true;
        }
        return false;
    }

    /** What came of it so far; {@code live}: what it is at. */
    @NonNull
    String title(@NonNull Resources says, boolean live) {
        // 1 for a file that was made, 2 for one that was changed, 3 for both.
        Map<String, Integer> files = new LinkedHashMap<>();
        List<AssistantJob.Step> others = new ArrayList<>(), commands = new ArrayList<>();
        java.util.Set<Long> agents = new java.util.HashSet<>();
        int looks = 0, ran = 0;
        boolean onlyLooks = true;
        for (AssistantJob.Step step : job.steps) {
            if (step.kind == AssistantJob.Kind.PLAN || step.state == AssistantJob.State.REFUSED || step.state == AssistantJob.State.ASKING) continue;
            ran++;
            String file = step.file();
            boolean command = step.kind == AssistantJob.Kind.COMMAND || step.kind == AssistantJob.Kind.PROGRAM;
            if (step.kind == AssistantJob.Kind.LOOK) {
                looks++;
            } else if (command) {
                commands.add(step);
                onlyLooks &= step.risk == Risk.READ;
            } else if (step.failed() || step.state == AssistantJob.State.STOPPED) {
                // Nothing came of it.
                continue;
            } else if (file != null) {
                files.merge(file, step.edits() ? 2 : 1, (was, now) -> was | now);
            } else if (step.kind != AssistantJob.Kind.AGENT || agents.add(step.chat)) {
                // Whatever it did with one agent, that is one.
                others.add(step);
            }
        }
        if (ran == 0) return says.getString(R.string.assistant_job_refused);
        if (files.size() == 1) {
            Map.Entry<String, Integer> file = files.entrySet().iterator().next();
            @StringRes int what = file.getValue() == 1 ? live ? R.string.assistant_work_writing : R.string.assistant_work_wrote
                : live ? R.string.assistant_work_changing : file.getValue() == 2 ? R.string.assistant_work_changed : R.string.assistant_work_wrote_changed;
            return says.getString(what, file.getKey().substring(file.getKey().lastIndexOf('/') + 1));
        }
        if (files.size() > 1) return count(says, live ? R.plurals.assistant_work_files_now : R.plurals.assistant_work_files, files.size());
        if (others.size() == 1) return firstLine(others.get(0).command);
        if (others.size() > 1 && agents.size() == others.size()) return count(says, live ? R.plurals.assistant_work_agents_now : R.plurals.assistant_work_agents, agents.size());
        if (others.size() > 1) return count(says, R.plurals.assistant_job_steps, others.size());
        if (commands.size() + looks == 0) return count(says, R.plurals.assistant_job_steps, ran);
        if (commands.size() == 1 && (looks == 0 || !onlyLooks)) {
            return says.getString(live ? R.string.assistant_work_running : R.string.assistant_work_ran, inShort(commands.get(0).command));
        }
        if (onlyLooks) return says.getString(live ? R.string.assistant_work_looking : R.string.assistant_work_looked);
        return count(says, live ? R.plurals.assistant_work_commands_now : R.plurals.assistant_work_commands, commands.size());
    }

    @NonNull
    private static String count(@NonNull Resources says, @PluralsRes int what, int n) {
        return says.getQuantityString(what, n, n);
    }

    @NonNull
    private static String firstLine(@NonNull String command) {
        return command.trim().split("\n", 2)[0];
    }

    /** {@code command} as a line of the card says it: the first of its lines, with the user's home as they write it. */
    @NonNull
    static String inShort(@NonNull String command) {
        String line = firstLine(command), said = HOME.matcher(line).replaceAll("~");
        return line.length() == command.trim().length() ? said : said + " …";
    }
}
