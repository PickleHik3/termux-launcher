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

/**
 * The separate Linux folder a chat can work in (ADR 0088): Alpine, started with Termux's proot. One for all such
 * chats, each with its own folder and its project in it. Separate and not protected: it runs as the launcher does.
 */
public final class AssistantSandbox {
    /** A file of its own and no launcher setting: what can change those must not switch this on. */
    private static final String FILE = "assistant_sandbox", ON = "on";
    private static final String RELEASES = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/";
    static final String OFF = "Nothing ran: this chat works in the sandbox, which the user has switched off. They can switch it on in "
        + "Settings, AI, Experimental, or take the chat out of the sandbox with the × beside the text field.";
    static final String MISSING = "Nothing ran: this chat works in the sandbox, which is not set up. The user can set it up with Add, "
        + "Work in a sandbox, or take the chat out of it with the × beside the text field.";
    static final String NAME = "Nothing ran: the project folder's name has a : in it or ends with !, which the sandbox cannot take. The user can "
        + "rename it, or take the chat out of the sandbox with the × beside the text field.";
    static final String COMING = "Nothing ran: the sandbox is still being set up. Tell the user to ask again once it is.";

    private final Context app;
    private final SharedPreferences store;
    private final File home;
    private final File folder;

    public AssistantSandbox(@NonNull Context context) {
        this(context, new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
    }

    @VisibleForTesting
    AssistantSandbox(@NonNull Context context, @NonNull File home) {
        app = context.getApplicationContext();
        store = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        this.home = home;
        folder = folder(home);
    }

    /** All that is kept of it. */
    @NonNull
    static File folder(@NonNull File home) {
        return new File(home, ".assistant/sandbox");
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
        return ready(folder).isFile() && proot().canExecute();
    }

    boolean isBeingSetUp() {
        return InstallRun.get(app).holdsKind(InstallJob.Kind.SANDBOX);
    }

    @NonNull
    private static File ready(File folder) {
        return new File(folder, "ready");
    }

    @NonNull
    private static File proot() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "proot");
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
        List<File> shared = new ArrayList<>(Arrays.asList(own, outputs));
        // proot reads these signs in a folder's name as its own.
        boolean named = project == null || !project.getPath().contains(":") && !project.getPath().endsWith("!");
        if (project != null) shared.add(project);
        return new Sandbox(new File(folder, "root"), shared,
            Arrays.asList(new File(home, ".assistant/skills"), new File(home, ".agents/skills"), new File(home, ".assistant/guide")), () -> named ? problem() : NAME);
    }

    /** What runs {@code command} in {@code sandbox}, the program first; it is to start with {@link #environment}. */
    @NonNull
    static List<String> argv(@NonNull Sandbox sandbox, @NonNull File directory, @NonNull String command) {
        List<String> argv = inside(sandbox.root);
        for (File each : sandbox.shared) argv.addAll(Arrays.asList("-b", each.getPath()));
        argv.addAll(Arrays.asList("-w", directory.getPath()));
        argv.addAll(guest("/bin/bash", "-c", command));
        return argv;
    }

    private static List<String> inside(File root) {
        // --kill-on-exit: without it a command ends only once everything it left running has.
        return new ArrayList<>(Arrays.asList(proot().getPath(), "--kill-on-exit", "--link2symlink", "--sysvipc", "-0", "-r", root.getPath(),
            "-b", "/dev", "-b", "/proc", "-b", root.getPath() + "/tmp:/dev/shm"));
    }

    /** The launcher's environment names what lies outside: none of it goes in. */
    private static List<String> guest(String... command) {
        List<String> argv = new ArrayList<>(Arrays.asList("/usr/bin/env", "-i", "HOME=" + Sandbox.HOME, "USER=root", "LANG=C.UTF-8", "TERM=dumb",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"));
        argv.addAll(Arrays.asList(command));
        return argv;
    }

    /** What proot itself needs of the environment, as NAME and value. */
    @NonNull
    static String[][] environment(@NonNull Sandbox sandbox) {
        return new String[][] {{"PATH", TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH}, {"PROOT_TMP_DIR", sandbox.root.getParent() + "/tmp"}};
    }

    /** Sets it up, on the install screen; a second time over what is there, which is then gone. */
    @NonNull
    InstallJob job() {
        return InstallJob.of(InstallJob.Kind.SANDBOX, setUp(folder)).checkedBy(this::isReady);
    }

    @VisibleForTesting
    @NonNull
    static String setUp(@NonNull File folder) {
        String at = WorkspaceRestore.quoted(folder.getPath());
        List<String> add = inside(new File(folder, "new"));
        add.addAll(Arrays.asList("-w", "/"));
        add.addAll(guest("/sbin/apk", "add", "--no-progress", "bash"));
        StringBuilder bash = new StringBuilder("env -u LD_PRELOAD PROOT_TMP_DIR=" + at + "/tmp");
        for (String word : add) bash.append(' ').append(WorkspaceRestore.quoted(word));
        return "{ command -v proot >/dev/null 2>&1 || " + InstallScript.sayWhichIfFails("pkg install -y proot", "proot") + "; }"
            // Its own kind of processor, not the phone's: a 32-bit Termux runs on phones that do 64.
            + " && case \"$(uname -m)\" in aarch64|arm64) tl_arch=aarch64;; arm*) tl_arch=armv7;; x86_64) tl_arch=x86_64;; i?86) tl_arch=x86;;"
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
            + " && echo 'Installing bash in it'"
            + " && " + bash
            + " && rm -rf root && mv new root && touch ready";
    }

    /** Deletes it with all that was installed and saved in it. The chats' own folders are not in it. Off the main thread. */
    static void delete(@NonNull File folder) {
        //noinspection ResultOfMethodCallIgnored
        ready(folder).delete();
        AssistantStorage.clear(folder, false);
    }
}
