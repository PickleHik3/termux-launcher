package com.termux.app.install;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads an install's output as it arrives: a sign for every line, the step in words, how many
 * packages are done of how many, and the one reason a failed run comes down to. Pure: text goes in,
 * answers come out. apt, pacman, tlstore and proot-distro print what it reads; anything else is a
 * plain line.
 *
 * <p>Not thread-safe: one {@link Reader} is fed by one thread and copied for the screen.
 */
public final class InstallLog {

    private InstallLog() {}

    /** What a line is about; the screen gives each its sign. */
    public enum Sign { DOWNLOAD, UNPACK, SETUP, WARNING, ERROR, OTHER }

    /** What the run is doing now. */
    public enum Step {
        PREPARING, DOWNLOADING, UNPACKING, SETTING_UP, INSTALLING, REMOVING,
        /** A script's own step; {@link Reader#subject} is its words. */
        STEP
    }

    /** What a failed run comes down to, read from its last lines. */
    public enum Failure { NO_NETWORK, SERVER, NO_SPACE, LOCKED, NOT_FOUND, UNKNOWN }

    /** One line as the screen shows it. */
    public static final class Line {
        @NonNull public final Sign sign;
        @NonNull public final String text;

        Line(@NonNull Sign sign, @NonNull String text) {
            this.sign = sign;
            this.text = text;
        }
    }

    private static final String READING_DATABASE = "(Reading database";
    private static final Pattern APT_SUMMARY =
        Pattern.compile("^(\\d+) upgraded, (\\d+) newly installed(?:, (\\d+) to remove)?");
    /**
     * A package download: {@code Get:N URL suite/component arch name arch version [size]}. The
     * package lists ({@code Get:N URL suite InRelease [size]}) have fewer fields and do not match.
     */
    private static final Pattern APT_GET =
        Pattern.compile("^Get:\\d+\\s+\\S+\\s+\\S+\\s+\\S+\\s+(\\S+)\\s+\\S+\\s+(\\S+)\\s+\\[([^\\]]*)\\]");
    /** apt's trailing " ..." on a step line. */
    private static final Pattern TRAILING_DOTS = Pattern.compile("^((?:Unpacking|Setting up|Removing|Preparing to unpack) .*?)\\s*\\.\\.\\.$");
    /** The smallest batch the screen counts; see {@link Reader#shownTotal}. */
    static final int MIN_COUNTED = 2;
    private static final Pattern APT_UNPACK = Pattern.compile("^Unpacking (\\S+)");
    private static final Pattern APT_SETUP = Pattern.compile("^Setting up (\\S+)");
    private static final Pattern APT_REMOVE = Pattern.compile("^Removing (\\S+)");
    private static final Pattern PACMAN_STEP =
        Pattern.compile("^\\((\\d+)/(\\d+)\\) (installing|upgrading|reinstalling|downgrading|removing) (\\S+)");
    private static final Pattern PACMAN_DOWNLOAD = Pattern.compile("^\\s*(\\S+?)(?:-[0-9][^ ]*)? downloading\\.\\.\\.");
    /** A script's own step line, as the graphics test prints it: {@code == Step 2 of 5: Mesa ==}. */
    private static final Pattern SCRIPT_STEP = Pattern.compile("^== Step (\\d{1,3}) of (\\d{1,3}): (.*?) ==$");
    private static final Pattern WORD_DOWNLOAD = Pattern.compile("(?i)^(?:tlstore: )?(?:downloading|fetching)\\b");

    /** A server that answered and gave no file: apt's own line and its last word, then curl's and pacman's. */
    private static final Pattern REFUSED = Pattern.compile("^\\s*[45]\\d\\d {2,}[a-z]"
        + "|failed to fetch \\S+ +[45]\\d\\d\\b|returned error: [45]\\d\\d\\b");
    /** Lines every healthy run prints and nobody can act on: Termux trying its mirrors, apt on its own use. */
    private static final Pattern NOISE = Pattern.compile("^\\[\\*] .*https?://\\S+: (?:ok|bad)$"
        + "|^WARNING: apt does not have a stable CLI interface");

    /** Strips a {@code :arch} and the version tail apt and pacman put after a name. */
    @NonNull
    static String bareName(@NonNull String name) {
        int colon = name.indexOf(':');
        return colon > 0 ? name.substring(0, colon) : name;
    }

    /** What {@code line} is about. */
    @NonNull
    public static Sign signOf(@NonNull String line) {
        String t = line.trim();
        if (t.isEmpty()) return Sign.OTHER;
        if (t.startsWith("E: ") || t.startsWith("error:") || t.startsWith("Error:") || t.startsWith("ERROR")
            || t.startsWith("curl: (") || t.startsWith("fatal:") || t.startsWith("Failed to fetch")
            || t.startsWith("dpkg: error") || t.contains("Sub-process ") && t.contains("returned an error")) {
            return Sign.ERROR;
        }
        if (t.startsWith("W: ") || t.startsWith("warning:") || t.startsWith("Warning:")
            || t.startsWith("dpkg: warning")) return Sign.WARNING;
        if (APT_GET.matcher(t).find()) return Sign.DOWNLOAD;
        if (PACMAN_DOWNLOAD.matcher(t).find() || WORD_DOWNLOAD.matcher(t).find()) return Sign.DOWNLOAD;
        if (APT_UNPACK.matcher(t).find() || t.startsWith("Extracting")) return Sign.UNPACK;
        if (APT_SETUP.matcher(t).find()) return Sign.SETUP;
        Matcher p = PACMAN_STEP.matcher(t);
        if (p.find()) return p.group(3).equals("removing") ? Sign.OTHER : Sign.SETUP;
        return Sign.OTHER;
    }

    /** The output as it arrives, read line by line. */
    public static final class Reader {
        /** Lines kept for the screen; older ones fall off the top (the log file keeps them all). */
        public static final int KEEP_LINES = 1500;

        private final List<Line> lines = new ArrayList<>();
        private final StringBuilder partial = new StringBuilder();
        @Nullable private final String secret;
        @NonNull private Step step = Step.PREPARING;
        @Nullable private String subject;
        /** Packages in the current batch (apt's summary, pacman's count); 0 while unknown. */
        private int total;
        private int downloaded;
        private int unpacked;
        private int done;
        /** Packages finished across every batch of the run. */
        private int doneAll;
        private boolean pacmanBatch;
        /** The script prints steps of its own: they are the count, and package lines leave it be. */
        private boolean scriptStep;
        /**
         * Whether the package the count is on got through: apt says so only by moving on, to
         * "Fetched" after the downloads, "Preparing to unpack" the next package after an unpack,
         * or "Processing triggers" after the set-ups.
         */
        private boolean through;
        /** Lines read so far, the dropped ones included: the screen appends only what is new. */
        private long added;

        public Reader(@Nullable String secret) {
            this.secret = secret == null || secret.isEmpty() ? null : secret;
        }

        /** Feeds output as it came; a line that has not ended yet waits for the rest. */
        public void feed(@NonNull String chunk) {
            for (int i = 0; i < chunk.length(); i++) {
                char c = chunk.charAt(i);
                if (c == '\n') {
                    line(partial.toString());
                    partial.setLength(0);
                } else {
                    partial.append(c);
                }
            }
        }

        /** The last line, even without its newline (a run that ended mid-line). */
        public void finish() {
            if (partial.length() > 0) {
                line(partial.toString());
                partial.setLength(0);
            }
        }

        private void line(@NonNull String raw) {
            // A carriage return redraws a line in place: what was written last is the line.
            int cr = raw.lastIndexOf('\r');
            String text = cr >= 0 && cr < raw.length() - 1 ? raw.substring(cr + 1) : raw.replace("\r", "");
            text = stripEscapes(text).replaceAll("\\s+$", "");
            if (secret != null) text = text.replace(secret, REDACTED);
            if (text.trim().isEmpty() || NOISE.matcher(text.trim()).find()) return;
            Sign sign = signOf(text);
            track(text.trim());
            lines.add(new Line(sign, readable(text)));
            added++;
            if (lines.size() > KEEP_LINES) lines.subList(0, lines.size() - KEEP_LINES).clear();
        }

        private void track(@NonNull String t) {
            trackStep(t);
        }

        /** The line as the screen shows it: a download as its package, version and size; no trailing dots. */
        @NonNull
        static String readable(@NonNull String text) {
            String t = text.trim();
            // dpkg without a terminal writes its database progress as one run-on line; its last
            // count ("11873 files and directories currently installed.") is the line.
            int db = t.lastIndexOf(READING_DATABASE);
            if (db > 0) return t.substring(db);
            Matcher get = APT_GET.matcher(t);
            if (get.find()) return get.group(1) + " " + get.group(2) + " · " + get.group(3);
            Matcher dots = TRAILING_DOTS.matcher(t);
            if (dots.find()) return dots.group(1);
            return text;
        }

        private void trackStep(@NonNull String t) {
            Matcher own = SCRIPT_STEP.matcher(t);
            if (own.find()) {
                int n = Integer.parseInt(own.group(1));
                int of = Integer.parseInt(own.group(2));
                scriptStep = true;
                step = Step.STEP;
                subject = own.group(3);
                total = of;
                done = Math.max(0, Math.min(of, n - 1));
                return;
            }
            // Within a script's own steps, its step is what the screen shows.
            if (scriptStep) return;
            // dpkg prepares a package only once the one before it is unpacked.
            if (t.startsWith("Processing triggers for ") || t.startsWith("Fetched ")
                    || t.startsWith("Preparing to unpack ")) {
                through = true;
                return;
            }
            Matcher m = APT_SUMMARY.matcher(t);
            if (m.find()) {
                through = false;
                total = Integer.parseInt(m.group(1)) + Integer.parseInt(m.group(2));
                downloaded = unpacked = done = 0;
                pacmanBatch = false;
                return;
            }
            m = PACMAN_STEP.matcher(t);
            if (m.find()) {
                through = false;
                int i = Integer.parseInt(m.group(1));
                int n = Integer.parseInt(m.group(2));
                if (!pacmanBatch || n != total) {
                    pacmanBatch = true;
                    total = n;
                    done = 0;
                }
                String verb = m.group(3);
                step = verb.equals("removing") ? Step.REMOVING : Step.INSTALLING;
                subject = m.group(4);
                if (i > done) {
                    doneAll += i - done;
                    done = i;
                }
                downloaded = unpacked = total;
                return;
            }
            m = APT_GET.matcher(t);
            if (m.find()) {
                through = false;
                downloaded++;
                step = Step.DOWNLOADING;
                subject = bareName(m.group(1));
                return;
            }
            m = PACMAN_DOWNLOAD.matcher(t);
            if (m.find()) {
                through = false;
                downloaded++;
                step = Step.DOWNLOADING;
                subject = m.group(1);
                return;
            }
            m = APT_UNPACK.matcher(t);
            if (m.find()) {
                through = false;
                unpacked++;
                step = Step.UNPACKING;
                subject = bareName(m.group(1));
                return;
            }
            m = APT_SETUP.matcher(t);
            if (m.find()) {
                through = false;
                done++;
                doneAll++;
                step = Step.SETTING_UP;
                subject = bareName(m.group(1));
                return;
            }
            m = APT_REMOVE.matcher(t);
            if (m.find()) {
                step = Step.REMOVING;
                subject = bareName(m.group(1));
                return;
            }
            if (WORD_DOWNLOAD.matcher(t).find()) {
                step = Step.DOWNLOADING;
                subject = null;
            }
        }

        @NonNull public List<Line> lines() { return new ArrayList<>(lines); }
        public int lineCount() { return lines.size(); }
        /** Lines read since the start, the ones dropped off the top included. */
        public long added() { return added; }
        @NonNull public Step step() { return step; }
        /** The package the step is about, or null. */
        @Nullable public String subject() { return subject; }
        /**
         * Packages through the step now going, in the current batch: apt downloads, then unpacks,
         * then sets up each one, and the count follows whichever it is doing; pacman and a
         * script's own steps report one count.
         */
        public int done() {
            if (!pacmanBatch && !scriptStep) {
                if (step == Step.DOWNLOADING) return Math.min(downloaded, total);
                if (step == Step.UNPACKING) return Math.min(unpacked, total);
                // apt sets some up between unpacks: until all are in, the unpacks still count, so
                // the number never runs backwards.
                if (step == Step.SETTING_UP && unpacked < total) return Math.min(Math.max(unpacked, done), total);
            }
            return Math.min(done, total);
        }
        /**
         * Packages the current batch finished, for a run that ended before it did: apt, dpkg and
         * pacman name a package as they start on it and say nothing when it is through, so the
         * one {@link #done} counts as going was cut off. A script's own step count already leaves
         * its current step out, and a download with no package named counts none.
         */
        public int finished() {
            int count = done();
            if (scriptStep || count == 0 || through) return count;
            // Set-ups between unpacks show the unpacks, which are all through.
            if (!pacmanBatch && step == Step.SETTING_UP && unpacked < total && unpacked >= done) return count;
            boolean going = step == Step.UNPACKING || step == Step.SETTING_UP || step == Step.INSTALLING
                || (step == Step.DOWNLOADING && subject != null)
                || (step == Step.REMOVING && pacmanBatch);
            return going ? count - 1 : count;
        }

        /** Packages in the current batch, or 0 while unknown. */
        public int total() { return total; }

        /**
         * The count the screen shows, or 0 while the batch is under two: a one-package batch (a
         * repair or an upgrade before a retry's real install) is named by its step line, and a
         * 1 / 1 there reads as the whole job. Its percent still shows.
         */
        public int shownTotal() { return total >= MIN_COUNTED ? total : 0; }
        /** Packages finished across the run. */
        public int doneAll() { return doneAll; }

        /**
         * How far the current batch is, 0..100, or -1 while no count is known: downloads are the
         * first 40, unpacking the next 30, setting up the last 30 (pacman reports one count).
         */
        public int percent() {
            if (total <= 0) return -1;
            if (pacmanBatch || scriptStep) return Math.min(100, done * 100 / total);
            float f = 0.4f * Math.min(downloaded, total) / total
                + 0.3f * Math.min(unpacked, total) / total
                + 0.3f * Math.min(done, total) / total;
            return Math.min(100, Math.round(f * 100));
        }

        /** What the run comes down to when it failed, from what it printed. */
        @NonNull
        public Failure failure() {
            return InstallLog.failure(lines);
        }
    }

    /** What stands in for the password where it would show. */
    public static final String REDACTED = "••••";

    /** Terminal colour and cursor sequences, which a log line has no use for. */
    @NonNull
    static String stripEscapes(@NonNull String text) {
        if (text.indexOf('\u001b') < 0) return text;
        return text.replaceAll("\u001b\\[[0-9;?]*[ -/]*[@-~]", "").replaceAll("\u001b[@-Z\\\\-_]", "");
    }

    /** The reason in the last lines, the latest one that matches; {@link Failure#UNKNOWN} when none does. */
    @NonNull
    static Failure failure(@NonNull List<Line> lines) {
        // Both apt and pacman end on "failed to fetch" whatever stopped the download: the lines before say what.
        boolean download = false;
        for (int i = lines.size() - 1, seen = 0; i >= 0 && seen < 60; i--, seen++) {
            String t = lines.get(i).text.toLowerCase(Locale.ROOT);
            if (REFUSED.matcher(t).find() || t.contains("hash sum mismatch") || t.contains("mirror sync in progress"))
                return Failure.SERVER;
            if (t.contains("no space left on device") || t.contains("not enough free space")
                || t.contains("you don't have enough free space")) return Failure.NO_SPACE;
            if (t.contains("could not resolve host") || t.contains("temporary failure resolving")
                || t.contains("could not resolve") || t.contains("network is unreachable")
                || t.contains("none of the mirrors are accessible") || t.contains("connection timed out"))
                return Failure.NO_NETWORK;
            if (t.contains("failed to retrieve some files") || t.contains("failed to fetch")) download = true;
            // What came before the download that failed is not why.
            if (download) continue;
            if (t.contains("could not get lock") || t.contains("unable to lock") || t.contains("db.lck")
                || t.contains("unable to acquire the dpkg frontend lock")) return Failure.LOCKED;
            if (t.contains("unable to locate package") || t.contains("target not found")
                || t.contains("has no installation candidate")) return Failure.NOT_FOUND;
        }
        return download ? Failure.NO_NETWORK : Failure.UNKNOWN;
    }
}
