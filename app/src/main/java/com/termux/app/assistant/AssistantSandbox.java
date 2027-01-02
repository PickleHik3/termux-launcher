package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.Sandbox;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.install.InstallScript;
import com.termux.app.terminal.WorkspaceRestore;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The separate Linux folder a chat can work in (ADR 0103): Alpine, started with Termux's proot. One for all such
 * chats, each with its own folder and its project in it. Separate and not protected: it runs as the launcher does.
 */
public final class AssistantSandbox {
    /** A file of its own and no launcher setting: what can change those must not switch this on. */
    private static final String FILE = "assistant_sandbox", ON = "on";
    private static final String RELEASES = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/";
    private static final String PROOT = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/proot";
    static final String OFF = "Not done: this chat works in the sandbox, which the user has switched off. They can switch it on in "
        + "Settings, AI, Experimental, or take the chat out of the sandbox with the × beside the text field.";
    static final String MISSING = "Not done: this chat works in the sandbox, which is not set up. The user can set it up with Add, "
        + "Work in a sandbox, or take the chat out of it with the × beside the text field.";
    static final String NAME = "Not done: the project folder's name has a : in it or ends with !, which the sandbox cannot take. The user can "
        + "rename it, or take the chat out of the sandbox with the × beside the text field.";
    static final String COMING = "Not done: the sandbox is still being set up. Tell the user to ask again once it is.";
    /** Installs with Alpine's own tool, whose packages hold hard links. */
    private static final Pattern INSTALLS = Pattern.compile("(^|[^\\w.-])apk(\\s|$)");
    /** proot's stand-in for hard links, which Android refuses: links by whole path. */
    private static final String HARD_LINKS = "--link2symlink";

    private final Context app;
    private final SharedPreferences store;
    private final File home;
    private final File folder;
    private final File proot;

    public AssistantSandbox(@NonNull Context context) {
        this(context, new File(TermuxConstants.TERMUX_HOME_DIR_PATH), new File(PROOT));
    }

    @VisibleForTesting
    AssistantSandbox(@NonNull Context context, @NonNull File home, @NonNull File proot) {
        app = context.getApplicationContext();
        store = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        this.home = home;
        this.proot = proot;
        folder = folder(home);
    }

    /** All that is kept of it. */
    @NonNull
    static File folder(@NonNull File home) {
        return new File(home, ".assistant/sandbox");
    }

    /** Whether {@code path} is in there. Such a folder is no project: it goes when the sandbox is deleted. */
    static boolean isIn(@NonNull File home, @NonNull String path) {
        String top = folder(home).getPath();
        return path.equals(top) || path.startsWith(top + "/");
    }

    /** Whether chats are offered it. */
    public boolean isOn() {
        return store.getBoolean(ON, false);
    }

    public void setOn(boolean on) {
        store.edit().putBoolean(ON, on).apply();
    }

    /** Whether it can run a command. Its last step makes the file, once a command in it has worked. */
    boolean isReady() {
        return ready(folder).isFile() && proot.canExecute();
    }

    boolean isBeingSetUp() {
        return InstallRun.get(app).holdsKind(InstallJob.Kind.SANDBOX);
    }

    @NonNull
    private static File ready(File folder) {
        return new File(folder, "ready");
    }

    /** Why nothing runs in it now, for the model; null when it does. */
    @Nullable
    private String problem() {
        return !isOn() ? OFF : isBeingSetUp() ? COMING : isReady() ? null : MISSING;
    }

    /**
     * It, as a chat sees it. {@code own}: the chat's folder; {@code outputs}: where its long outputs are kept;
     * {@code project}: the user's folder it works in, or null.
     */
    @NonNull
    Sandbox forChat(@NonNull File own, @NonNull File outputs, @Nullable File project) {
        // proot reads these signs in a folder's name as its own.
        boolean named = project == null || !project.getPath().contains(":") && !project.getPath().endsWith("!");
        return new Sandbox(new File(folder, "root"), Arrays.asList(own, outputs), project,
            Arrays.asList(new File(home, ".assistant/skills"), new File(home, ".agents/skills"), new File(home, ".assistant/guide")), () -> named ? problem() : NAME);
    }

    /** What runs {@code command} in {@code sandbox}, the program first; it is to start with {@link #environment}. */
    @NonNull
    static List<String> argv(@NonNull Sandbox sandbox, @NonNull File directory, @NonNull String command) {
        // Such links in the user's project would lead nowhere once it is moved, and git and others copy where none can be made.
        List<String> argv = inside(sandbox.root, INSTALLS.matcher(command).find());
        for (File each : sandbox.shared) argv.addAll(Arrays.asList("-b", each.getPath()));
        argv.addAll(Arrays.asList("-w", directory.getPath()));
        argv.addAll(guest("/bin/bash", "-c", command));
        return argv;
    }

    private static List<String> inside(File root, boolean installs) {
        // --kill-on-exit: without it a command ends only once everything it left running has.
        List<String> argv = new ArrayList<>(Arrays.asList(PROOT, "--kill-on-exit", "--sysvipc", "-0", "-r", root.getPath(),
            "-b", "/dev", "-b", "/proc", "-b", root.getPath() + "/tmp:/dev/shm"));
        if (installs) argv.add(1, HARD_LINKS);
        return argv;
    }

    /** The launcher's environment names what lies outside: none of it goes in. */
    private static List<String> guest(String... command) {
        List<String> argv = new ArrayList<>(Arrays.asList("/usr/bin/env", "-i", "HOME=" + Sandbox.HOME, "USER=root", "LANG=C.UTF-8", "TERM=dumb",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            // Hard links from its cache into the project would lead into the sandbox.
            "UV_LINK_MODE=copy", "npm_config_package_import_method=copy"));
        argv.addAll(Arrays.asList(command));
        return argv;
    }

    /** What proot itself needs of the environment, as NAME and value. */
    @NonNull
    static String[][] environment(@NonNull Sandbox sandbox) {
        return new String[][] {{"PATH", TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH}, {"PROOT_TMP_DIR", sandbox.root.getParent() + "/tmp"}};
    }

    /** Sets it up, on the install screen. One that is there whole stays, and only what starts it is installed. */
    @NonNull
    InstallJob job() {
        return InstallJob.of(InstallJob.Kind.SANDBOX, setUp(folder)).checkedBy(this::isReady);
    }

    @VisibleForTesting
    @NonNull
    static String setUp(@NonNull File folder) {
        String at = WorkspaceRestore.quoted(folder.getPath());
        List<String> add = inside(new File(folder, "new"), true);
        add.addAll(Arrays.asList("-w", "/"));
        add.addAll(guest("/sbin/apk", "add", "--no-progress", "bash"));
        StringBuilder bash = new StringBuilder("env -u LD_PRELOAD PROOT_TMP_DIR=" + at + "/tmp");
        for (String word : add) bash.append(' ').append(WorkspaceRestore.quoted(word));
        return "{ command -v proot >/dev/null 2>&1 || " + InstallScript.sayWhichIfFails("pkg install -y proot", "proot") + "; }"
            + " && { [ -f " + at + "/ready ] && [ -d " + at + "/root ] || {"
            // Its own kind of processor, not the phone's: a 32-bit Termux runs on phones that do 64.
            + " case \"$(uname -m)\" in aarch64|arm64) tl_arch=aarch64;; arm*) tl_arch=armv7;; x86_64) tl_arch=x86_64;; i?86) tl_arch=x86;;"
            + " *) echo \"There is no Alpine for this processor: $(uname -m).\"; false;; esac"
            + " && rm -rf " + at + "/new " + at + "/tmp " + at + "/ready && mkdir -p " + at + "/new " + at + "/tmp && cd " + at + "/tmp"
            + " && echo 'Downloading Alpine Linux'"
            + " && " + InstallScript.sayWhichIfFails("curl -fsSL --retry 3 -o list " + RELEASES + "\"$tl_arch\"/latest-releases.yaml", "Alpine: its list of downloads did not load")
            + " && awk '$1==\"-\"{f=0} $1==\"flavor:\"{f=($2==\"alpine-minirootfs\")} f&&$1==\"file:\"{n=$2} f&&$1==\"sha256:\"{print $2\"  \"n; exit}' list > sum"
            + " && tl_file=\"$(awk '{print $2}' sum)\" && case \"$tl_file\" in alpine-minirootfs-*.tar.gz) ;; *) echo 'Alpine has no such download now.'; false;; esac"
            + " && " + InstallScript.sayWhichIfFails("curl -fSL --retry 3 --no-progress-meter -o \"$tl_file\" " + RELEASES + "\"$tl_arch/$tl_file\"", "Alpine: the download failed")
            + " && sha256sum -c sum"
            + " && tar -xzf \"$tl_file\" -C " + at + "/new && cd " + at + " && rm -f tmp/*"
            // The phone's servers for names, as Termux has them.
            + " && { cp \"$PREFIX/etc/resolv.conf\" new/etc/resolv.conf 2>/dev/null || printf 'nameserver 1.1.1.1\\nnameserver 8.8.8.8\\n' > new/etc/resolv.conf; }"
            // Where a command installs and commits in one, git still makes files and no links.
            + " && printf '[core]\\n\\tcreateObject = rename\\n' > new/etc/gitconfig"
            + " && echo 'Installing bash in it'"
            + " && " + bash
            + " && rm -rf root && mv new root && touch ready; }; }";
    }

    /** Deletes it with all that was installed and saved in it. The chats' own folders are not in it. Off the main thread. */
    static void delete(@NonNull File folder) {
        //noinspection ResultOfMethodCallIgnored
        ready(folder).delete();
        AssistantStorage.clear(folder, false);
    }
}
