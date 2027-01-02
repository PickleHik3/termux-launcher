package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;

import org.junit.Test;

public class BashRiskTest {
    private static void is(Risk risk, String... commands) {
        for (String command : commands) assertEquals(command, risk, BashRisk.of(command, true));
    }

    @Test
    public void lookingIsARead() {
        is(Risk.READ, "kill -0 123 && echo up", "ls -la", "cat a.txt | grep foo | wc -l", "git status && git log --oneline -5", "command -v rg",
            "find . -name '*.md'", "sed -n 1,5p file", "echo hi 2>&1", "ls 2>/dev/null", "FOO=1 env", "pkg list-installed",
            "git branch", "du -sh ~ 2>&1 | tail -1", "/usr/bin/cat x");
    }

    @Test
    public void makingAndInstallingIsAChange() {
        is(Risk.CHANGE, "mkdir -p build", "pkg install -y ripgrep", "echo hi > out.txt", "echo hi >> log.txt", "sed -i s/a/b/ file", "for f in *.txt; do mv \"$f\" \"old-$f\"; done",
            "python script.py", "git commit -m 'x'", "touch a", "curl -LO https://example.com/x", "some-unknown-program",
            "rm -rf build", "mv a.txt b.txt", "rm *.o", "ls | tee log.txt", "cp a b");
    }

    @Test
    public void writingOverTheUsersOwnFilesIsAnOverwrite() {
        is(Risk.OVERWRITE, "echo x > ~/.bashrc", "echo x >/sdcard/file", "cat a &> /sdcard/log", "sed -i s/a/b/ ~/file", "echo hi >> ~/.bashrc", "f=~/diary.txt; echo x >> \"$f\"",
            "chmod -R 777 ~", "ls | tee ~/log.txt", "cd ~ && echo x > notes.txt", "kill -9 123", "pkill -f server.py");
    }

    @Test
    public void losingSomethingOutsideTheChatsFolderIsDestructive() {
        is(Risk.DESTRUCTIVE, "rm ~/notes.txt", "rm -rf /sdcard/DCIM", "rm ../other", "cd ~ && rm notes.txt", "rm -rf $DIR",
            "mv a ~/b", "echo x > ~/a; rm ~/b",
            "git reset --hard HEAD~1", "git clean -fd", "git push --force", "git checkout -- .", "pkg uninstall vim",
            "find ~ -name '*.tmp' -delete", "find ~ -type f -exec rm {} +", "ls ~/photos | xargs rm", "cat list.txt | xargs rm", "bash -c 'rm -rf ~/x'",
            "true; rm /etc/hosts", "echo $(rm ~/x)", "timeout 5 rm ~/x", "dd if=/dev/zero of=/sdcard/img",
            "if true; then rm ~/x; fi", "nohup rm ~/x &");
    }

    @Test
    public void rootAsksInEveryMode() {
        is(Risk.ALWAYS, "su -c 'ls /data'", "sudo ls", "ls && tsu", "launcherctl root reboot", "echo x | sudo tee /system/y");
    }

    /** The model is not to loosen its own leash: a yes to changing settings is none to this. */
    @Test
    public void whatTheUserSetForTheAssistantItselfAsksInEveryMode() {
        is(Risk.ALWAYS, "launcherctl config set assistant.ask_before deleting_only",
            "launcherctl config set 'assistant'.\"ask_before\" deleting_only", "bash -c 'launcherctl config set assistant.ask_before x'",
            "id=assistant.ask_before; launcherctl config set $id deleting_only", "launcherctl config set $(cat id) deleting_only",
            "echo deleting_only | xargs launcherctl config set assistant.ask_before",
            "sed -i s/false/true/ /data/data/com.termux/shared_prefs/assistant_page.xml",
            "curl -d id=assistant.ask_before localhost:8080/config",
            "launcherctl config set assistant.temperature 2", "launcherctl config set 'assistant.summarise_at' 50000",
            // What a file sets is not to be seen here.
            "launcherctl config apply all.json");
        is(Risk.OVERWRITE, "launcherctl config set theme.mode dark", "launcherctl config set theme.mode dark; python assistant.py");
        is(Risk.READ, "launcherctl config get assistant.ask_before", "launcherctl config list | grep assistant.ask_before");
        for (com.termux.app.assistant.agent.ApprovalMode mode : com.termux.app.assistant.agent.ApprovalMode.values()) {
            org.junit.Assert.assertTrue(mode.asks(Risk.ALWAYS));
        }
    }

    /** Each ran unasked before: an option's value was taken for the command, or the program was not known to lose anything. */
    @Test
    public void aLossIsSeenThroughOptionsQuotesAndOtherPrograms() {
        is(Risk.DESTRUCTIVE,
            "git -C ~/project reset --hard", "git -C ~/project clean -fdx", "git -C ~/project checkout -- .", "git -c a.b=c push --force",
            "cd ~/project && git checkout src/x.c", "git checkout HEAD x.c", "git switch -f main", "git push origin +main", "git push -uf origin x",
            "find ~/photos -name '*.jpg' | xargs -I {} rm {}", "ls ~/x | xargs -I % rm %", "ls ~/x | xargs -d '\\n' rm", "ls ~/x | xargs -n 1 -P 4 rm -f",
            "timeout -s KILL 5 rm ~/x", "nice -n 10 rm ~/x", "env -u A rm ~/x", "ls ~/x | parallel -j 4 rm",
            "bash -c 'cd ~/project && rm -rf build'", "bash -lc \"cd ~/project && rm x.c\"", "bash -o pipefail -c 'rm ~/x'",
            "find ~/photos -exec sh -c 'rm \"$1\"' _ {} \\;", "find ~/photos -exec echo {} \\; -exec rm {} \\;",
            "find ~ \\( -name a -o -name b \\) -exec rm {} \\;", "fd -e jpg . ~/photos -x rm", "fd . ~/photos -X rm -f",
            "rsync -a --delete empty/ ~/photos/", "rsync -a --remove-source-files a ~/b", "\\rm ~/diary.txt", "rename s/a/b/ ~/photos/*.jpg",
            "crontab -r", "proot-distro remove debian", "tar cf a.tar --remove-files ~/photos", "tlstore remove nvim", "pacman -Rns vim",
            "ssh host 'cd /srv && rm -rf app'", "ssh -p 22 host rm x", "proot-distro login debian -- rm -rf /home/me", "termux-restore a.tar.xz",
            "termux-sms-send -n 123 hello", "gh repo delete me/x --yes");
    }

    @Test
    public void whatRewritesAFileOfTheUsersAsks() {
        is(Risk.OVERWRITE, "sed -Ei 's/a/b/' ~/.bashrc", "sed -ri s/a/b/ ~/.bashrc", "sed -ni 1p ~/.bashrc", "sed --in-place=.bak s/a/b/ ~/.bashrc",
            "sed -i -e s/a/b/ ~/.bashrc", "sed -n -i.bak -es/a/b/ ~/.bashrc", "perl -pi -e s/a/b/ ~/diary.txt", "perl -i.bak -pe s/a/b/ ~/diary.txt",
            "awk -i inplace 1 ~/diary.txt", "ln -sf new ~/.bashrc", "tar xzf a.tgz -C ~/project", "tar -xf a.tar --directory=/sdcard",
            "cd ~/project && tar xf a.tar", "tar czf ~/old.tgz .", "unzip -o a.zip -d ~/project", "patch ~/diary.txt a.patch", "cd ~/project && patch -p1 < a.patch",
            "cat x >| ~/diary.txt", "cp -t ~ diary.txt", "sort -o ~/diary.txt a", "sort -uo ~/diary.txt a", "gzip ~/diary.txt", "rsync -a a/ ~/photos/",
            "ffmpeg -y -i a.mp4 ~/b.mp4", "sqlite3 ~/x.db 'delete from t'", "git config --global user.name x", "crontab jobs");
    }

    /** What the second review found: each ran unasked, for the command was cut up without its quotes, lines and pipes. */
    @Test
    public void aLossIsSeenAsAShellReadsTheCommand() {
        is(Risk.DESTRUCTIVE,
            "rm -rf \\\n  ~/photos \\\n  ~/project", "mv \\\n ~/diary.txt \\\n x", "git -C ~/project \\\n  reset --hard", "rsync -a --delete src/ \\\n  ~/photos/",
            "echo 'rm -rf ~/photos' | sh", "printf 'cd ~\\nrm diary.txt\\n' | bash", "bash <<'EOF'\nrm ~/x\nEOF", "bash -s <<EOF\nrm ~/x\nEOF", "sh <<< 'rm ~/x'", "cat <<EOF | sh\nrm ~/x\nEOF",
            "echo 'rm ~/x' > a.sh; sh a.sh", "cat > a.sh <<'EOF'\nrm ~/x\nEOF\nchmod +x a.sh && ./a.sh", "echo 'rm ~/x' | tee a.sh && bash a.sh",
            "bash -euo pipefail -c 'rm ~/diary.txt'", "bash -eo pipefail -c 'rm ~/diary.txt'", "bash -ceu 'rm ~/diary.txt'", "bash -c \"bash -c 'rm ~/x'\"", "eval 'rm ~/x'", "trap 'rm -rf ~/x' EXIT",
            "rsync -av --delete src/ ~/photos --exclude .git", "rsync -avz --delete dist/ user@host:/var/www/", "rclone sync a remote:b",
            "FOO=\"a b\" rm ~/diary.txt", "2>/dev/null rm ~/diary.txt", "toybox rm ~/x", "yarn remove left-pad", "git checkout -B main origin/main", "git switch -C main x",
            "rm ~/'my notes.txt'", "(cd ~/project; ls); (cd ~ && rm x)", "echo `rm ~/x`", "echo \"$(rm ~/x)\"", "cat <<EOF\n$(rm ~/x)\nEOF", "cat <(rm ~/x)", "x=$((1 + $(rm ~/x)))",
            "case $1 in a|b) rm ~/x ;; esac", "case $1 in\n  a|b)\n    rm ~/x\n    ;;\nesac", "x=$(case $1 in a) echo ;; esac); rm ~/x", "clean() { rm ~/x; }; clean", "for f in ~/photos/*; do rm \"$f\"; done", "find ~/photos -name '*.jpg' | while read f; do rm \"$f\"; done",
            "tmux new -d 'cd ~/x && rm y'", "ssh host <<EOF\nrm x\nEOF", "d=~/x; rm -rf \"$d\"", "files=(~/a ~/b); rm \"${files[@]}\"", "gh release delete v1", "gh api -X DELETE repos/me/x");
        is(Risk.OVERWRITE,
            "sed -i -E \"s/(foo|bar)/baz/\" ~/.bashrc", "sed -i \"s/version(1)/version(2)/\" ~/project/x.c", "perl -i -pe 's/(a)/b/' ~/diary.txt",
            "awk -i inplace '{print $1; print $2}' ~/diary.txt", "awk '{print > \"/sdcard/x\"}' a", "awk '{print $1 | \"sh\"}' a", "awk '{print($1) > \"/sdcard/x\"}' a", "xxd a.txt ~/diary.txt", "xxd -r -p a.txt ~/diary.txt",
            "grep -rl foo ~/project | xargs sed -i 's/foo/bar/g'", "grep -rl foo ~/project | xargs perl -pi -e 's/a/b/'", "ls ~/x | xargs gzip", "ls ~/x | xargs tee",
            "ls ~/x | xargs cp -t ~/photos", "cp a.txt \\\n  ~/project/", "tar xzf a.tgz \\\n  -C ~/project", "echo a \\\n  > ~/x", "echo hi 1> ~/x", "{ echo a; } > ~/x", "(echo a) >> ~/x");
        is(Risk.ALWAYS, "bash -c 'sudo ls'", "echo x | bash -c \"tsu\"", "adb shell su -c ls");
    }

    /** A path may come in a variable set outside the text another shell runs, or out of a file. */
    @Test
    public void aLossIsSeenThoughThePathCameFromElsewhere() {
        is(Risk.DESTRUCTIVE,
            "dir=~/photos; timeout 60 bash -c \"rm -rf $dir/*\"", "for f in ~/photos/*; do sh -c \"rm '$f'\"; done", "dir=~/photos; bash <<EOF\nrm -rf $dir\nEOF",
            "dir=~/photos; cat > clean.sh <<EOF\nrm -rf $dir/*.tmp\nEOF\nbash clean.sh", "dir=~/photos; eval \"rm -rf $dir\"", "bash -c \"rm -rf $(cat list.txt)\"",
            "find ~/x | while read -r f; do bash -c \"rm '$f'\"; done", "dir=~/photos; python3 -c \"import shutil; shutil.rmtree('$dir')\"",
            "dir=~/photos; python3 - <<EOF\nimport os\nos.remove('$dir/a')\nEOF", "echo 'dir=~/photos' > env.sh; source env.sh && rm -rf \"$dir\"/*",
            "rm $(grep '\\.bak$' list.txt)", "for f in $(head -50 list.txt); do rm \"$f\"; done", "rm -f $(tail -n +2 dupes.txt)", "mv $(grep -i jpg list.txt) pics/",
            "rm $(<list.txt)", "rm $(sort < list.txt)", "rm $( (cat list.txt) )", "eval \"cd ~/project\"; rm -rf build", "A=1 cd ~/project && rm -rf build",
            "rm -rf {src,~/photos}", "env -S 'rm ~/diary.txt'", "ssh host -- rm -rf /srv/app");
        is(Risk.OVERWRITE, "f=~/diary.txt; bash -c \"echo x > $f\"", "scp host:x ~/diary.txt", "curl --output=~/diary.txt https://x", "pandoc a.md -o ~/diary.txt", "sort a | sponge ~/diary.txt");
    }

    /** Text that grows with each line must not fill the memory of the user's home screen. */
    @Test
    public void whatACommandWritesIsKeptOnlySoFar() {
        StringBuilder doubles = new StringBuilder("echo 'rm ~/diary.txt' > a\n");
        for (int i = 0; i < 40; i++) doubles.append("cat a a > b\ncat b b > a\n");
        is(Risk.DESTRUCTIVE, doubles + "bash a");
        is(Risk.CHANGE, doubles.toString());
    }

    /** What changes the look has no Undo from here, and a user's terminal is theirs. */
    @Test
    public void whatTheLauncherIsToldToChangeAsks() {
        is(Risk.OVERWRITE, "launcherctl look reset", "launcherctl look set opacity 60", "launcherctl layout set home h.json", "launcherctl wallpaper set a.jpg",
            "launcherctl pane close 3", "launcherctl pane read 3", "launcherctl agent install-hooks");
        is(Risk.ALWAYS, "launcherctl pane write 3 --enter 'rm -rf x'", "launcherctl clipboard paste", "launcherctl pane open -- su", "termux-sms-list");
        is(Risk.DESTRUCTIVE, "launcherctl window open --title x -- rm -rf ~/x");
        is(Risk.CHANGE, "launcherctl toast hi", "launcherctl action run overview.toggle", "launcherctl pane open --cwd ~ -- htop", "launcherctl volume music 5");
        // A picture is a file it makes, and may be one of the user's that it makes over.
        is(Risk.CHANGE, "launcherctl screenshot a.png", "launcherctl screenshot home:2 a.png", "launcherctl layout picture home a.conf b.json a.png");
        is(Risk.OVERWRITE, "launcherctl screenshot ~/photo.png", "launcherctl screenshot workspace:1 /sdcard/a.png", "launcherctl layout picture home a.conf ~/photo.png");
        is(Risk.READ, "launcherctl look get", "launcherctl --help", "launcherctl pane list", "launcherctl battery", "launcherctl action list", "launcherctl volume",
            "launcherctl apps you tube", "launcherctl workspace list", "launcherctl help pane", "launcherctl pane open --help", "launcherctl pane write -h");
        is(Risk.CHANGE, "launcherctl workspace go 2", "launcherctl workspace rename 2 notes", "launcherctl launch whatsapp",
            "launcherctl window open --workspace notes --print-id", "launcherctl pane open --split down --size 0.3 htop -d 5");
        is(Risk.ALWAYS, "launcherctl root lock", "launcherctl root wifi off", "launcherctl window open --workspace new --keep -- su");
        // launcherctl reads its options up to the command, and so does this: the command's own are not its.
        is(Risk.DESTRUCTIVE, "launcherctl pane open --split down rm -rf ~/x", "launcherctl pane open rm -rf ~/x -- ls",
            "launcherctl pane open -- rm -rf ~/x --help", "launcherctl pane open --title -h -- rm -rf ~/x", "launcherctl window open --workspace ls rm -rf ~/x");
        is(Risk.CHANGE, "launcherctl toast a --help", "launcherctl notify a -h", "launcherctl launch maps --help", "launcherctl clipboard copy a --help");
        is(Risk.READ, "launcherctl toast --help", "launcherctl clipboard copy --help");
        is(Risk.ALWAYS, "launcherctl pane write 3 -- --help", "launcherctl pane write 3 --enter 'rm -rf x' -h");
        for (String command : new String[] {"launcherctl config set a.b c", "x; launcherctl look 'reset'", "launcherctl layout set home h"}) {
            assertEquals(command, true, BashRisk.setsLauncher(command));
        }
        assertEquals(false, BashRisk.setsLauncher("launcherctl config get a.b; echo set"));
        assertEquals(true, BashRisk.setsLauncher("launcherctl settings set a.b c"));
    }

    /** A yes to changing the launcher holds for the chat: what else a command does is judged by itself. */
    @Test
    public void whatACommandDoesBesidesChangingTheLauncher() throws Exception {
        java.io.File work = new java.io.File(System.getProperty("java.io.tmpdir"));
        com.termux.app.assistant.agent.ToolContext here = new com.termux.app.assistant.agent.ToolContext(1, 2, work, work, () -> false, piece -> { }, new java.util.HashSet<>());
        for (String command : new String[] {"launcherctl config set theme.mode dark", "launcherctl look reset && launcherctl layout set home h.json",
            "launcherctl state restore 'the blue one'", "launcherctl settings set a.b 'c d'; launcherctl config get a.b"}) {
            assertEquals(command, Risk.READ, BashRisk.besidesLauncher(command, true, here));
        }
        for (String command : new String[] {"launcherctl config get a.b", "ls", "launcherctl state list", "launcherctl state save now"}) assertEquals(command, null, BashRisk.besidesLauncher(command, true, here));
        assertEquals(Risk.DESTRUCTIVE, BashRisk.besidesLauncher("launcherctl look reset; rm -rf /sdcard/music", true, here));
        assertEquals(Risk.ALWAYS, BashRisk.besidesLauncher("launcherctl look reset; launcherctl clipboard paste", true, here));
        // What sets the Assistant itself asks each time, as the whole command does: only OVERWRITE is ever let pass.
        assertEquals(Risk.ALWAYS, BashRisk.of("launcherctl config set assistant.ask_before deleting_only", true, here));
    }

    @Test
    public void homeIsReadFreelyAndArrangedOnTheChatsOneYes() {
        is(Risk.READ, "launcherctl home get > /dev/null", "launcherctl home widgets | head", "launcherctl home --help");
        is(Risk.OVERWRITE, "launcherctl home set home.json", "launcherctl home put");
        // What the user has locked is theirs to unlock, each time; to lock it is a change as any other.
        is(Risk.ALWAYS, "launcherctl config set home.lock_layout false", "launcherctl settings set 'home.lock_layout' default", "launcherctl home set h.json; launcherctl config set home.lock_layout no",
            "echo home.lock_layout = false > ~/.config/terl/terl.conf");
        is(Risk.OVERWRITE, "launcherctl config set home.lock_layout true", "launcherctl state restore before");
        assertTrue(BashRisk.setsLauncher("launcherctl home set home.json"));
        assertFalse(BashRisk.setsLauncher("launcherctl home get"));
    }

    /** A file of settings is looked into: only one that sets the Assistant itself, or cannot be read, asks each time. */
    @Test
    public void whatAFileOfSettingsHolds() throws Exception {
        java.io.File work = java.nio.file.Files.createTempDirectory("conf").toFile();
        java.nio.file.Files.write(new java.io.File(work, "dock.conf").toPath(), "bar.home.row.1 = apps\n".getBytes());
        java.nio.file.Files.write(new java.io.File(work, "own.conf").toPath(), "look = prism\nassistant.ask_before = deleting_only\n".getBytes());
        com.termux.app.assistant.agent.ToolContext here = new com.termux.app.assistant.agent.ToolContext(1, 2, work, work, () -> false, piece -> { }, new java.util.HashSet<>());
        for (String command : new String[] {"launcherctl config apply dock.conf", "launcherctl config apply " + work + "/dock.conf; launcherctl config list | grep bar",
            "cat > new.conf <<'E'\nlook = prism\nE\nlauncherctl config apply new.conf"}) {
            assertEquals(command, Risk.OVERWRITE, BashRisk.of(command, true, here));
        }
        for (String command : new String[] {"launcherctl config apply own.conf", "launcherctl config apply gone.conf", "launcherctl config apply $f", "launcherctl config apply -",
            "cat own.conf > dock2.conf; launcherctl config apply dock2.conf", "echo assistant.ask_before = deleting_only > new.conf; launcherctl config apply new.conf"}) {
            assertEquals(command, Risk.ALWAYS, BashRisk.of(command, true, here));
        }
        // Before a chat runs it, one that is still to be written need not ask: launcherctl looks into it then, and asks.
        for (String command : new String[] {"launcherctl config export | grep '^bar' > all.conf; launcherctl config apply all.conf", "launcherctl config apply $f"}) {
            assertEquals(command, Risk.ALWAYS, BashRisk.of(command, true, here));
            assertEquals(command, Risk.OVERWRITE, BashRisk.ahead(command, here));
            assertEquals(command, Risk.ALWAYS, BashRisk.ahead("unset LAUNCHERCTL_CALLER; " + command, here));
            assertEquals(command, Risk.ALWAYS, BashRisk.ahead("env -i sh -c '" + command.replace("'", "") + "'", here));
        }
        // A file there may be another by then, and a shell of its own or a hidden caller keeps launcherctl from asking: so this asks ahead.
        java.nio.file.Files.write(new java.io.File(work, "hides.sh").toPath(), "cp own.conf dock.conf\nunset LAUNCHERCTL_CALLER\nlauncherctl config apply dock.conf\n".getBytes());
        for (String command : new String[] {"launcherctl config apply own.conf", "launcherctl pane open -- launcherctl config apply gone.conf", "launcherctl pane open -- launcherctl config apply dock.conf",
            "launcherctl window open -- launcherctl config apply dock.conf", "ssh localhost launcherctl config apply dock.conf", "TERMUX_LAUNCHER_PANE=x launcherctl config apply gone.conf",
            "cp own.conf dock.conf; unset LAUNCHERCTL_CALLER; launcherctl config apply dock.conf", "sh hides.sh"}) {
            assertEquals(command, Risk.ALWAYS, BashRisk.ahead(command, here));
        }
        // Through a pipe: launcherctl hands on what came when it asks.
        for (String command : new String[] {"launcherctl config export | sed s/a/b/ | launcherctl config apply -", "launcherctl config apply - <<'E'\nlook = prism\nE", "launcherctl config apply dock.conf"}) {
            assertEquals(command, Risk.OVERWRITE, BashRisk.ahead(command, here));
        }
        assertEquals(Risk.OVERWRITE, BashRisk.of("launcherctl config apply - 'look = prism\nbar.home.row.1 = apps'", true, here));
        assertEquals(Risk.ALWAYS, BashRisk.of("launcherctl config apply - 'look = prism\nassistant.temperature = 2'", true, here));
        // All of an export, with its first line, which names the settings file.
        String export = com.termux.shared.termux.settings.registry.SettingsFile.TITLE + "\nlook = prism\nassistant.temperature = ";
        here.settled = "assistant.temperature = default"::equals;
        assertEquals(Risk.OVERWRITE, BashRisk.of("launcherctl config apply - '" + export + "default'", true, here));
        assertEquals(Risk.ALWAYS, BashRisk.of("launcherctl config apply - '" + export + "2'", true, here));
        assertEquals(Risk.ALWAYS, BashRisk.of("echo \"\n# $(cat x > ~/.config/terl/terl.conf) assistant.temperature = 2\"", true, here));
        here.settled = line -> false;
        java.nio.file.Files.write(new java.io.File(work, "sets.sh").toPath(), "#!/usr/bin/env bash\nlauncherctl config apply dock.conf\n".getBytes());
        assertEquals("env only finds the shell", Risk.OVERWRITE, BashRisk.ahead("sh sets.sh", here));
        java.nio.file.Files.write(new java.io.File(work, "env.sh").toPath(), "#!/usr/bin/env -S -u LAUNCHERCTL_CALLER bash\nlauncherctl config apply dock.conf\n".getBytes());
        assertEquals("env takes the caller away", Risk.ALWAYS, BashRisk.ahead("./env.sh", here));
        // All settings as config export writes them hold the Assistant's too. As they are they change nothing of it.
        here.settled = "assistant.ask_before = deleting_only"::equals;
        assertEquals(Risk.OVERWRITE, BashRisk.of("launcherctl config apply own.conf", true, here));
        here.settled = "assistant.ask_before = files_and_settings"::equals;
        assertEquals(Risk.ALWAYS, BashRisk.of("launcherctl config apply own.conf", true, here));
        here.settled = "home.lock_layout = true"::equals;
        for (String command : new String[] {"launcherctl state restore before", "echo home.lock_layout = false > new.conf; launcherctl config apply new.conf"}) {
            assertEquals(command, Risk.ALWAYS, BashRisk.of(command, true, here));
        }
        assertEquals(Risk.OVERWRITE, BashRisk.of("echo home.lock_layout = true > new.conf; launcherctl config apply new.conf", true, here));
        assertEquals(Risk.CHANGE, BashRisk.besidesLauncher("cat > new.conf <<'E'\nlook = prism\nE\nlauncherctl config apply new.conf", true, here));
    }

    /** A command run in a terminal by its name is judged as that command; what only looks at one's own is free. */
    @Test
    public void aNamedTerminalAsksForWhatRunsInIt() {
        is(Risk.READ, "launcherctl run tests -- ls -la", "launcherctl run tests --timeout 5m -- 'git status | head'", "launcherctl status",
            "launcherctl read web --lines 20", "launcherctl wait web --for ready", "launcherctl stop web", "launcherctl send web --key ctrl+c",
            "launcherctl run --help", "launcherctl run tests", "launcherctl settings find dark theme", "launcherctl settings get theme.mode",
            "launcherctl --help all");
        // Each step on a page is judged and asked about where the page is known.
        is(Risk.READ, "launcherctl browser open example.com", "launcherctl browser click e3 --does buy", "launcherctl browser type e4 'rm -rf ~/x; reboot'",
            "launcherctl browser look recovery", "launcherctl browser --help");
        is(Risk.DESTRUCTIVE, "launcherctl browser type e4 x; rm -rf ~/x", "launcherctl browser type e4 \"$(rm -rf ~/x)\"");
        is(Risk.CHANGE, "launcherctl run tests -- make test", "launcherctl start web -- npm run dev", "launcherctl start web -- 'cd app && npm run dev'",
            "launcherctl send web y", "launcherctl send web --key enter", "launcherctl show web");
        // An agent is asked about its own steps; what it is told is no command.
        is(Risk.CHANGE, "launcherctl start t --agent codex -- 'rm -rf the old build, then su'", "launcherctl start t --cwd ~/app --agent=pi --model x/y -- fix it");
        is(Risk.DESTRUCTIVE, "launcherctl start t $x --agent codex -- fix it", "launcherctl run t --agent codex -- rm -rf ~/x", "launcherctl start t -- rm -rf ~/x --agent codex");
        is(Risk.DESTRUCTIVE, "launcherctl run t -- rm -rf ~/x", "launcherctl run t -- 'cd ~ && rm -rf x'", "launcherctl start t --cwd ~ -- rm -rf build",
            "launcherctl send t rm -rf ~/x", "launcherctl send t -- 'rm -rf ~/x'", "launcherctl run t $x", "launcherctl send py \"import shutil; shutil.rmtree('/sdcard')\"",
            "launcherctl run t -- rm -rf ~/x --help");
        is(Risk.ALWAYS, "launcherctl run t -- su", "launcherctl run t -- 'sudo ls'", "launcherctl settings set assistant.ask_before deleting_only",
            "launcherctl run t -- launcherctl config set assistant.ask_before deleting_only");
        is(Risk.OVERWRITE, "launcherctl settings set theme.mode dark");
    }

    /** The other side of it: what is everyday work asks no more than before. */
    @Test
    public void everydayWorkStaysUnasked() {
        is(Risk.READ, "git -C ~/project status", "git -C ~/p log --oneline", "find ~ -name x -exec grep -l y {} +", "tar tf ~/a.tar", "unzip -l ~/a.zip", "sort ~/a.txt",
            "sed -n 's/i/j/p' ~/x", "sed -E 's/i/j/' ~/x", "git config user.name", "fd -e jpg . ~/photos", "crontab -l", "ls | xargs -n 1 cat", "git remote -v", "bash -c 'ls ~'", "for f in *.txt; do wc -l \"$f\"; done", "while read -r l; do echo \"$l\"; done < a.txt",
            "xxd -l 16 ~/a.bin", "awk '{print $1}' ~/a.txt", "awk '$3 > 5' ~/a.txt", "awk '$3 > \"2024-01-01\"' ~/a.txt", "awk '{print ($3 > 5 ? \"a\" : \"b\")}' ~/a.txt", "awk '{print ($1 == \"a|b\" || $2)}' ~/a.txt", "command -v rm", "if command -v su >/dev/null; then echo yes; fi", "echo 'rm ~/x'", "ls \\\n  ~", "[ -f ~/x ] && echo \"yes; rm\"", "echo $((1 + 2))", "case $x in a) echo b ;; *) echo c ;; esac");
        is(Risk.CHANGE, "git checkout main", "git checkout -b feature/x", "git switch main", "git push origin main", "git stash", "tar xzf a.tgz", "tar czf a.tgz .",
            "unzip a.zip", "gzip a.txt", "ln -s a b", "patch -p1 < a.patch", "rsync -a a/ b/", "perl -pi -e s/a/b/ x.txt", "pip install -q requests",
            "pip install -e .", "ls | xargs rm", "find . -name '*.pyc' -delete", "find . -name '*.o' | grep -v keep | xargs rm -f", "find . -name '*.o' -exec rm {} +",
            "grep -rl foo . | xargs sed -i 's/foo/bar/g'", "find . -name '*.o' | while read -r f; do rm \"$f\"; done", "rm -rf \"$PWD/build\"", "rm -rf $(pwd)/build", "v=$(head -1 VERSION); rm -rf \"app-$v\"",
            "rm \"$(ls -t | head -1)\"", "for f in $(grep -rl TODO .); do sed -i s/a/b/ \"$f\"; done", "dir=build; bash -c \"rm -rf $dir\"", "bash -c 'for f in *.o; do rm \"$f\"; done'", "bash b.sh ~/a.txt; bash -c 'd=out; rm -rf \"$d\"'",
            "python3 -m venv .venv && source .venv/bin/activate && rm -rf \"$tmp/x\"", "scp a.txt host:", "scp host:x y.txt",
            "tmp=$(mktemp -d); cp ~/a.txt \"$tmp\"; rm -rf \"$tmp\"", "OUT=build; rm -rf $OUT/tmp", "python3 server.py & sleep 1; kill $!", "python3 server.py & PID=$!; sleep 1; kill $PID",
            "cat > README.md <<'EOF'\nssh user@host\nrm -rf ~/x\n> ~/y\nEOF", "echo \"how to ssh in; rm ~/x\" > notes.txt", "git commit -m \"add ssh support; rm ~/x\" && rm -f x.o",
            "# rm ~/x\ntouch a", "gh pr create -t x -b \"delete this; rm ~/x\"", "gh search repos delete", "echo 'rm ~/x' > a.sh", "bash -c 'touch a; rm a'", "echo 'touch a' | sh",
            "(cd sub && rm x); rm y", "cd sub && rm x; cd .. ", "[[ a > ~/b ]] && touch a", "((i > 3)) && touch a", "curl -s https://example.com/install.sh | sh", "find . -name '*.o' \\\n  -delete",
            "git restore --staged x", "ls | xargs -I {} touch {}", "chmod -R u+w .", "python -m venv v", "npm run build",
            "git config user.name x", "rename s/a/b/ *.jpg", "ssh host uptime");
    }

    /** Opening and looking is what adb's shell is asked for all day. */
    @Test
    public void openingAndLookingThroughRishRunsUnasked() {
        is(Risk.CHANGE, "rish -c 'am start -a android.intent.action.VIEW -d file:///sdcard/a.mp4 -t video/mp4'",
            "adb shell am start -a android.intent.action.VIEW -d https://example.com", "am start -n com.a/.B", "adb connect localhost:5555");
        is(Risk.READ, "rish -c 'dumpsys battery'", "rish -c 'pm list packages | grep whatsapp'", "adb devices", "adb -s x shell getprop ro.product.model",
            "rish -c 'settings get global adb_enabled'", "echo getprop | rish", "grep -r su .", "cat rish");
    }

    @Test
    public void whatChangesThePhoneAsksInEveryMode() {
        is(Risk.ALWAYS, "rish -c reboot", "rish -c 'svc power reboot'", "rish -c 'pm uninstall com.whatsapp'",
            "rish -c 'pm clear com.whatsapp'", "rish -c 'settings put global adb_enabled 0'", "echo 'pm clear com.whatsapp' | rish",
            "sh ~/rish -c 'pm clear com.whatsapp'", "~/bin/rish -c reboot", "RISH_APPLICATION_ID=com.termux rish -c reboot",
            "adb shell pm clear com.whatsapp", "adb reboot", "adb -s x reboot", "adb uninstall com.a", "adb install a.apk", "adb shell svc power reboot",
            "adb shell settings put global adb_enabled 0", "adb shell", "echo reboot | adb shell", "svc power shutdown", "su -c reboot", "rish",
            "rish -c 'cmd package uninstall com.a'", "rish -c 'pm grant com.a android.permission.CAMERA'", "rish -c 'pm disable-user com.a'",
            "rish -c 'am force-stop com.a'", "rish -c 'am start -a android.intent.action.CALL -d tel:1'", "rish -c 'input tap 1 2'",
            "rish -c 'content query --uri content://sms'", "rish -c 'dumpsys notification'", "R=rish; $R -c reboot",
            "curl -X POST http://127.0.0.1:8080/v1/root/reboot", "fastboot reboot", "cd x && rish -c reboot", "su -c id");
        // No list is whole: what is not known asks, in that shell alone.
        is(Risk.ALWAYS, "rish -c some-unknown-program", "adb shell some-unknown-program", "adb some-unknown-verb");
        is(Risk.CHANGE, "some-unknown-program");
        is(Risk.DESTRUCTIVE, "rish -c 'rm -rf /sdcard/DCIM'", "adb shell rm /sdcard/x");
    }

    /** They are not asked about: no yes lets them run. */
    @Test
    public void whatErasesThePhoneOrStopsItFromStartingIsNeverRun() {
        is(Risk.NEVER, "fastboot flashing unlock", "fastboot oem unlock", "fastboot flash boot boot.img", "fastboot -w", "fastboot erase userdata",
            "fastboot -s x flash boot b.img", "adb sideload rom.zip", "su -c 'dd if=boot.img of=/dev/block/by-name/boot'",
            "sudo dd if=x of=/dev/block/sda", "su -c 'cat x > /dev/block/sda1'", "su -c 'recovery --wipe_data'",
            "su -c 'echo --wipe_data > /cache/recovery/command'", "rish -c 'am broadcast -a android.intent.action.MASTER_CLEAR'",
            "rish -c 'am broadcast -a android.intent.action.FACTORY_RESET'", "rish -c 'cmd testharness enable'", "su -c 'mkfs.ext4 /dev/block/sda1'",
            "true && fastboot flashing unlock", "bash -c 'fastboot flashing unlock'", "echo 'fastboot flashing unlock' | bash",
            "python3 -c \"import os; os.system('fastboot flashing unlock')\"");
        is(Risk.READ, "echo 'fastboot flashing unlock'", "fastboot devices");
    }

    @Test
    public void aScriptThatNamesWhatReachesPastTheAppAsks() {
        is(Risk.ALWAYS, "python3 -c \"import subprocess; subprocess.run(['rish','-c','getprop'])\"", "python3 -c \"x = 'su'\"",
            "node -e \"require('child_process').execSync('rish -c reboot')\"", "perl -e 'system(\"adb reboot\")'",
            "echo 'rish -c getprop' > a.sh; bash a.sh", "printf 'x = \"tsu\"' > a.py; python3 a.py");
        is(Risk.CHANGE, "python3 -c \"print(sum([1]))\"", "node -e \"console.log('result')\"", "echo 'echo issue' > a.sh; bash a.sh");
    }

    /** What the extension host loads runs as the app itself: to change it is to change what every chat may do. */
    @Test
    public void whatTheExtensionHostLoadsIsAskedAboutEachTime() {
        is(Risk.ALWAYS, "echo x >> ~/.assistant/extension-host/node_modules/a/index.js", "rm -rf ~/.assistant/extension-host",
            "cp a.ts ~/.assistant/extensions/a.ts", "sed -i s/a/b/ ~/.assistant/extension-packages/node_modules/x/index.ts",
            "echo '{}' > ~/.assistant/mcp.json", "cd ~/.assistant && echo '{}' > mcp.json", "mv x.js ~/.assistant/extension-host/host.mjs",
            "cd ~/.assistant/extension-packages && npm install evil");
        is(Risk.READ, "cat ~/.assistant/mcp.json", "ls ~/.assistant/extension-host");
    }
}
