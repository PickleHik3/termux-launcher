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
        is(Risk.READ, "ls -la", "cat a.txt | grep foo | wc -l", "git status && git log --oneline -5", "command -v rg",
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
}
