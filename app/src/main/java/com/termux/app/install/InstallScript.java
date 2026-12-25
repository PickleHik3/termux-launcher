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
 * install} is {@code pacman -Sy --needed --noconfirm} without the {@code *-repo} names apt needs
 * (pacman's repositories come configured, they are not packages there). The {@code y} refreshes
 * the package list, as Termux's own {@code pkg} does: a list days old names files the mirrors
 * have since replaced, and every mirror answers 404. {@code pkg update} and
 * {@code upgrade} are {@code pacman -Syu --noconfirm}: Termux's own {@code pkg} passes {@code -y}
 * through to pacman, where it means something else, and asks before it installs. On apt a dpkg an
 * earlier run left half-done is finished first.
 *
 * <p>Every package step waits up to {@link #LOCK_WAIT_SECONDS} for a lock another run holds (the
 * user's own {@code pkg}, a first setup): {@code pkg} on apt and the {@code apt-get} function pass
 * apt the wait; the {@code pacman} function waits before an operation that takes the lock while
 * another pacman runs. Queries never wait, and neither does a lock a stopped run left behind.
 */
public final class InstallScript {

    /** What a flow says when its upgrade failed and it carries on. */
    public static final String UPGRADE_FAILED_NOTE =
        "Packages couldn't be updated right now, so installing what is needed on its own.";

    /**
     * {@code upgrade} as a step that never stops its flow: a repository can be mid-change, so an
     * upgrade can fail for a while, and a flow whose packages are already installed (or that can
     * still install them, as {@code pkg install} does) goes on. The flow's install says which
     * package could not be installed. Pure.
     */
    @NonNull
    public static String carryOnIfFails(@NonNull String upgrade) {
        return "{ " + upgrade + " || echo \"" + UPGRADE_FAILED_NOTE + "\"; }";
    }

    /** A shell test: package {@code name} is installed, under apt or pacman. Pure. */
    @NonNull
    public static String installedTest(@NonNull String name) {
        return "{ dpkg -s " + name + " 2>/dev/null | grep -q '^Status: install ok installed'"
            + " || pacman -Qq " + name + " >/dev/null 2>&1; }";
    }

    /**
     * A shell test: the store may install add-on {@code item} now. It may when the package steps
     * before it succeeded ({@code tl_rc} is 0 or unset), or when the add-on is not installed yet.
     * After a failed package step an add-on that is installed stays: the store lists it at the
     * release the repository moved to, and replacing the one that fits the older installed
     * package would leave it with a mismatched add-on. Pure.
     */
    @NonNull
    public static String addOnMayInstallTest(@NonNull String item) {
        return "{ [ \"${tl_rc:-0}\" = 0 ] || ! grep -q '^" + item
            + "\t' \"$HOME/.local/share/tlstore/installed.tsv\" 2>/dev/null; }";
    }

    /**
     * A store add-on step that runs when package {@code needs} is installed ({@link #addOnMayInstallTest}):
     * the store does not need the package manager. A miss stops nothing. Pure.
     */
    @NonNull
    public static String addOnIfInstalled(@NonNull String needs, @NonNull String item) {
        return "if " + installedTest(needs) + " && " + addOnMayInstallTest(item)
            + "; then { tlstore install " + item + " || true; }; fi";
    }

    /**
     * As {@link #addOnIfInstalled}, but a miss counts: it sets {@code tl_rc} to 1, so
     * {@link #thenAddOns} ends in a failure. For an add-on that nothing else would tell is missing. Pure.
     */
    @NonNull
    public static String addOnIfInstalledStrict(@NonNull String needs, @NonNull String item) {
        return "if " + installedTest(needs) + " && " + addOnMayInstallTest(item)
            + "; then tlstore install " + item + " || tl_rc=1; fi";
    }

    /**
     * {@code packageSteps} then the {@code addOnSteps}, which run even when the package steps
     * failed; the whole stays a failure when the package steps did, or an add-on step set
     * {@code tl_rc}. Pure.
     */
    @NonNull
    public static String thenAddOns(@NonNull String packageSteps, @NonNull String addOnSteps) {
        return "{ { " + packageSteps + "\n} ; tl_rc=$?; " + addOnSteps + "; [ \"$tl_rc\" = 0 ]; }";
    }

    /** {@code install} that, when it fails, says which {@code packages} could not be installed. Pure. */
    @NonNull
    public static String sayWhichIfFails(@NonNull String install, @NonNull String packages) {
        return "{ " + install + " || { echo \"Could not install " + packages + ".\"; false; }; }";
    }

    /** How long a package step waits for another holder of the package manager's lock. */
    public static final int LOCK_WAIT_SECONDS = 600;

    /** apt's option to wait {@link #LOCK_WAIT_SECONDS} for the lock rather than fail at once. */
    public static final String APT_LOCK_WAIT = "-o DPkg::Lock::Timeout=" + LOCK_WAIT_SECONDS;

    /** apt options that keep a changed config file rather than ask about it. */
    public static final String KEEP_CONFIG_FILES =
        "-o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold";

    /** apt's option not to keep a package's file once it is installed: Termux's apt keeps each one. */
    public static final String KEEP_NO_DOWNLOADS = "-o APT::Keep-Downloaded-Packages=false";

    private InstallScript() {}

    static final String PRELUDE =
        "export DEBIAN_FRONTEND=noninteractive TLSTORE_ASSUME_YES=1\n"
            + "if " + PrefixPackageManager.SHELL_PACMAN_TEST + "; then TL_PM=pacman; else TL_PM=apt; fi\n"
            // Termux's apt keeps the file of every package it installs, so an install took its
            // download's size again. A settings file reaches the store's and the scripts' own apt
            // too; one the user set stays theirs. Only what an install fetched itself is dropped.
            + "if [ \"$TL_PM\" = apt ] && [ -z \"${APT_CONFIG-}\" ]; then\n"
            + "  tl_conf=\"${TMPDIR:-$PREFIX/tmp}/tl-apt.conf\"\n"
            + "  printf '%s\\n' 'APT::Keep-Downloaded-Packages \"false\";' 'Binary::apt::APT::Keep-Downloaded-Packages \"false\";'"
            + " > \"$tl_conf\" 2>/dev/null && export APT_CONFIG=\"$tl_conf\"\n"
            + "fi\n"
            // A pacman of this app's that runs now, by the name it was started with (shell built-ins:
            // Termux has no pgrep by default, and a program started through the system linker has
            // a cut path for its comm, so its command line's first word is read).
            + "tl_pacman_runs() {\n"
            + "  for tl_c in /proc/[0-9]*/cmdline; do\n"
            + "    tl_x=; IFS= read -r -d '' tl_x 2>/dev/null < \"$tl_c\"; [ \"${tl_x##*/}\" = pacman ] && return 0\n"
            + "  done\n"
            + "  return 1\n"
            + "}\n"
            // Only what takes the lock waits, and only on a pacman that runs: a lock a stopped run
            // left behind is pacman's to report at once, as it always was.
            + "pacman() {\n"
            + "  case \"$1\" in -S*|-U*|-R*|-D*|--sync|--upgrade|--remove|--database)\n"
            + "    if [ -e \"$PREFIX/var/lib/pacman/db.lck\" ] && tl_pacman_runs; then\n"
            + "      echo \"Waiting for another package install to finish\"\n"
            + "      tl_n=0; while [ -e \"$PREFIX/var/lib/pacman/db.lck\" ] && tl_pacman_runs && [ $tl_n -lt "
            + (LOCK_WAIT_SECONDS / 5) + " ]; do sleep 5; tl_n=$((tl_n + 1)); done\n"
            + "    fi ;;\n"
            + "  esac\n"
            + "  command pacman \"$@\"\n"
            + "}\n"
            // apt's wait does not cover refreshing the package lists: that fails at once while
            // another refresh holds them, so it is tried again until they are free.
            + "tl_lists() {\n"
            + "  tl_n=0; tl_e=$(mktemp) || { \"$@\"; return; }\n"
            + "  while :; do\n"
            // Under pkg's set -e, which would end it at a bare failure.
            + "    if \"$@\" 2>\"$tl_e\"; then tl_r=0; else tl_r=$?; fi\n"
            + "    [ $tl_r != 0 ] && [ $tl_n -lt " + (LOCK_WAIT_SECONDS / 5) + " ] && grep -q 'Could not get lock' \"$tl_e\" || break\n"
            + "    [ $tl_n = 0 ] && echo \"Waiting for another package install to finish\"\n"
            + "    tl_n=$((tl_n + 1)); sleep 5\n"
            + "  done\n"
            + "  cat \"$tl_e\" >&2; rm -f \"$tl_e\"; return $tl_r\n"
            + "}\n"
            + "apt-get() {\n"
            + "  if [ \"$1\" = update ]; then tl_lists command apt-get " + APT_LOCK_WAIT + " \"$@\"\n"
            + "  else command apt-get " + APT_LOCK_WAIT + " \"$@\"; fi\n"
            + "}\n"
            // Exported: pkg is a bash script that refreshes the lists itself, through apt.
            + "apt() { if [ \"$1\" = update ]; then tl_lists command apt \"$@\"; else command apt \"$@\"; fi; }\n"
            + "export -f tl_lists apt\n"
            + "pkg() {\n"
            + "  case \"$1\" in\n"
            + "    install|add|i)\n"
            + "      shift\n"
            + "      if [ \"$TL_PM\" = pacman ]; then\n"
            + "        tl_names=\n"
            + "        for tl_p in \"$@\"; do case \"$tl_p\" in -*|*-repo) ;; *) tl_names=\"$tl_names $tl_p\" ;; esac; done\n"
            + "        [ -n \"$tl_names\" ] || return 0\n"
            + "        pacman -Sy --needed --noconfirm $tl_names\n"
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
