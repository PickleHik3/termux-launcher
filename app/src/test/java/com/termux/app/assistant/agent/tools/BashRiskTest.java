package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;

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
            "find . -name '*.tmp' -delete", "find ~ -type f -exec rm {} +", "ls | xargs rm", "bash -c 'rm -rf ~/x'",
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
            "find ~/photos -name '*.jpg' | xargs -I {} rm {}", "ls | xargs -I % rm %", "ls | xargs -d '\\n' rm", "ls | xargs -n 1 -P 4 rm -f",
            "timeout -s KILL 5 rm ~/x", "nice -n 10 rm ~/x", "env -u A rm ~/x", "ls | parallel -j 4 rm",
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

    /** What changes the look has no Undo from here, and a user's terminal is theirs. */
    @Test
    public void whatTheLauncherIsToldToChangeAsks() {
        is(Risk.OVERWRITE, "launcherctl look reset", "launcherctl look set opacity 60", "launcherctl layout set home h.json", "launcherctl wallpaper set a.jpg",
            "launcherctl pane close 3", "launcherctl pane read 3", "launcherctl agent install-hooks");
        is(Risk.ALWAYS, "launcherctl pane write 3 --enter 'rm -rf x'", "launcherctl clipboard paste", "launcherctl pane open -- su", "termux-sms-list");
        is(Risk.DESTRUCTIVE, "launcherctl window open --title x -- rm -rf ~/x");
        is(Risk.CHANGE, "launcherctl toast hi", "launcherctl action run overview.toggle", "launcherctl pane open --cwd ~ -- htop", "launcherctl volume music 5");
        is(Risk.READ, "launcherctl look get", "launcherctl --help", "launcherctl pane list", "launcherctl battery", "launcherctl action list", "launcherctl volume");
        for (String command : new String[] {"launcherctl config set a.b c", "x; launcherctl look 'reset'", "launcherctl layout set home h"}) {
            assertEquals(command, true, BashRisk.setsLauncher(command));
        }
        assertEquals(false, BashRisk.setsLauncher("launcherctl config get a.b; echo set"));
    }

    /** The other side of it: what is everyday work asks no more than before. */
    @Test
    public void everydayWorkStaysUnasked() {
        is(Risk.READ, "git -C ~/project status", "git -C ~/p log --oneline", "find ~ -name x -exec grep -l y {} +", "tar tf ~/a.tar", "unzip -l ~/a.zip", "sort ~/a.txt",
            "sed -n 's/i/j/p' ~/x", "sed -E 's/i/j/' ~/x", "git config user.name", "fd -e jpg . ~/photos", "crontab -l", "ls | xargs -n 1 cat", "git remote -v");
        is(Risk.CHANGE, "git checkout main", "git checkout -b feature/x", "git switch main", "git push origin main", "git stash", "tar xzf a.tgz", "tar czf a.tgz .",
            "unzip a.zip", "gzip a.txt", "ln -s a b", "patch -p1 < a.patch", "rsync -a a/ b/", "perl -pi -e s/a/b/ x.txt", "pip install -q requests",
            "pip install -e .", "git restore --staged x", "ls | xargs -I {} touch {}", "chmod -R u+w .", "python -m venv v", "npm run build",
            "git config user.name x", "rename s/a/b/ *.jpg", "ssh host uptime");
    }
}
