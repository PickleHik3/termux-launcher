package com.termux.app.install;

import androidx.annotation.NonNull;


/**
 * The script an install runs: bash, its pid recorded (a stop ends its whole process group), then a
 * prelude that keeps every package question from stalling a run nobody can answer, then the
 * command. Pure.
 *
 * <p>The prelude's {@code pkg} speaks both package managers. On apt it is Termux's {@code pkg}
 * with {@code -y}, a new package's config files as shipped and an upgrade keeping the user's. On a
 * pacman prefix (told apart by {@link PrefixPackageManager#SHELL_PACMAN_TEST}) {@code pkg
 * install} is {@code pacman -S --needed --noconfirm} without the {@code *-repo} names apt needs
 * (pacman's repositories come configured, they are not packages there), and {@code pkg update} and
 * {@code upgrade} are {@code pacman -Syu --noconfirm}: Termux's own {@code pkg} passes {@code -y}
 * through to pacman, where it means something else, and asks before it installs. On apt a dpkg an
 * earlier run left half-done is finished first.
 *
 * <p>Every package step waits up to {@link #LOCK_WAIT_SECONDS} for a lock another run holds (the
 * user's own {@code pkg}, a first setup): {@code pacman} and {@code apt-get} are functions that
 * wait, and {@code pkg} on apt passes apt the wait.
 */
public final class InstallScript {

    /** How long a package step waits for another holder of the package manager's lock. */
    public static final int LOCK_WAIT_SECONDS = 600;

    /** apt's option to wait {@link #LOCK_WAIT_SECONDS} for the lock rather than fail at once. */
    public static final String APT_LOCK_WAIT = "-o DPkg::Lock::Timeout=" + LOCK_WAIT_SECONDS;

    /** apt options that keep a changed config file rather than ask about it. */
    public static final String KEEP_CONFIG_FILES =
        "-o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold";

    private InstallScript() {}

    static final String PRELUDE =
        "export DEBIAN_FRONTEND=noninteractive TLSTORE_ASSUME_YES=1\n"
            + "if " + PrefixPackageManager.SHELL_PACMAN_TEST + "; then TL_PM=pacman; else TL_PM=apt; fi\n"
            + "pacman() {\n"
            + "  tl_n=0; while [ -e \"$PREFIX/var/lib/pacman/db.lck\" ] && [ $tl_n -lt " + (LOCK_WAIT_SECONDS / 5)
            + " ]; do sleep 5; tl_n=$((tl_n + 1)); done\n"
            + "  command pacman \"$@\"\n"
            + "}\n"
            + "apt-get() { command apt-get " + APT_LOCK_WAIT + " \"$@\"; }\n"
            + "pkg() {\n"
            + "  case \"$1\" in\n"
            + "    install|add|i)\n"
            + "      shift\n"
            + "      if [ \"$TL_PM\" = pacman ]; then\n"
            + "        tl_names=\n"
            + "        for tl_p in \"$@\"; do case \"$tl_p\" in -*|*-repo) ;; *) tl_names=\"$tl_names $tl_p\" ;; esac; done\n"
            + "        [ -n \"$tl_names\" ] || return 0\n"
            + "        pacman -S --needed --noconfirm $tl_names\n"
            + "      else\n"
            + "        command pkg install -y " + APT_LOCK_WAIT + " -o Dpkg::Options::=--force-confnew \"$@\"\n"
            + "      fi ;;\n"
            + "    update|upgrade|up|upd)\n"
            + "      if [ \"$TL_PM\" = pacman ]; then pacman -Syu --noconfirm\n"
            + "      elif [ \"$1\" = update ] || [ \"$1\" = upd ]; then command pkg update\n"
            + "      else command pkg upgrade -y " + APT_LOCK_WAIT + " " + KEEP_CONFIG_FILES + "; fi ;;\n"
            + "    *) command pkg \"$@\" ;;\n"
            + "  esac\n"
            + "}\n"
            // Finish what a stopped run left half-done. dpkg's exit 2 (a fatal error: a lock still
            // held is the one that passes) is retried for a few seconds; a package that will not
            // configure (exit 1) is apt's to report.
            + "if [ \"$TL_PM\" = apt ]; then tl_i=0; while :; do dpkg --configure -a --force-confdef --force-confold >/dev/null 2>&1;"
            + " [ $? -eq 2 ] && [ \"$tl_i\" -lt 9 ] || break; tl_i=$((tl_i + 1)); sleep 1; done; fi\n";

    /** The script file's text for {@code command}, recording its pid in {@code pidFile}. */
    @NonNull
    public static String of(@NonNull String bash, @NonNull String pidFile, @NonNull String command) {
        return "#!" + bash + "\n"
            + "echo $$ > '" + pidFile.replace("'", "'\\''") + "'\n"
            + PRELUDE
            + command + "\n";
    }
}
