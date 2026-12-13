package com.termux.app.install;

import androidx.annotation.NonNull;

import com.termux.app.x11.KeyboardDataInstall;

/**
 * The script an install runs: bash, its pid recorded (a stop ends its whole process group), then a
 * prelude that keeps every package question from stalling a run nobody can answer, then the
 * command. Pure.
 *
 * <p>The prelude's {@code pkg} speaks both package managers. On apt it is Termux's {@code pkg}
 * with {@code -y}, a new package's config files as shipped and an upgrade keeping the user's. On a
 * pacman prefix (told apart as {@link KeyboardDataInstall#PACMAN_PREFIX_TEST} does) {@code pkg
 * install} is {@code pacman -S --needed --noconfirm} without the {@code *-repo} names apt needs
 * (pacman's repositories come configured, they are not packages there), and {@code pkg update} and
 * {@code upgrade} are {@code pacman -Syu --noconfirm}: Termux's own {@code pkg} passes {@code -y}
 * through to pacman, where it means something else, and asks before it installs. On apt a dpkg an
 * earlier run left half-done is finished first.
 */
public final class InstallScript {

    private InstallScript() {}

    static final String PRELUDE =
        "export DEBIAN_FRONTEND=noninteractive TLSTORE_ASSUME_YES=1\n"
            + "if " + KeyboardDataInstall.PACMAN_PREFIX_TEST + "; then TL_PM=pacman; else TL_PM=apt; fi\n"
            + "pkg() {\n"
            + "  case \"$1\" in\n"
            + "    install|add|i)\n"
            + "      shift\n"
            + "      if [ \"$TL_PM\" = pacman ]; then\n"
            + "        tl_names=\n"
            + "        for tl_p in \"$@\"; do case \"$tl_p\" in -*|*-repo) ;; *) tl_names=\"$tl_names $tl_p\" ;; esac; done\n"
            + "        [ -n \"$tl_names\" ] || return 0\n"
            + "        command pacman -S --needed --noconfirm $tl_names\n"
            + "      else\n"
            + "        command pkg install -y -o Dpkg::Options::=--force-confnew \"$@\"\n"
            + "      fi ;;\n"
            + "    update|upgrade|up|upd)\n"
            + "      if [ \"$TL_PM\" = pacman ]; then command pacman -Syu --noconfirm\n"
            + "      elif [ \"$1\" = update ] || [ \"$1\" = upd ]; then command pkg update\n"
            + "      else command pkg upgrade -y " + KeyboardDataInstall.KEEP_CONFIG_FILES + "; fi ;;\n"
            + "    *) command pkg \"$@\" ;;\n"
            + "  esac\n"
            + "}\n"
            + "if [ \"$TL_PM\" = apt ]; then dpkg --configure -a --force-confdef --force-confold >/dev/null 2>&1 || true; fi\n";

    /** The script file's text for {@code command}, recording its pid in {@code pidFile}. */
    @NonNull
    public static String of(@NonNull String bash, @NonNull String pidFile, @NonNull String command) {
        return "#!" + bash + "\n"
            + "echo $$ > '" + pidFile.replace("'", "'\\''") + "'\n"
            + PRELUDE
            + command + "\n";
    }
}
