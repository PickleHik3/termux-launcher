package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.knowledge.AgentMemory;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** What changes every later chat is asked about each time, however it is written; reading it asks nothing. */
public class LastingFilesTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private File work;
    private File home;
    private File elsewhere;
    private ToolContext context;
    private final BashTool bash = new BashTool((c, d) -> null, null);

    @Before
    public void setUp() throws Exception {
        home = folder.newFolder("home").getCanonicalFile();
        elsewhere = folder.newFolder("elsewhere").getCanonicalFile();
        work = new File(home, ".assistant/chats/7");
        assertTrue(work.mkdirs());
        context = new ToolContext(7, 1, work, home, () -> false, s -> { }, new HashSet<>());
        file(home, ".assistant/memory.md", "- likes tea\n");
        file(home, ".assistant/memory/long.md", "long");
        file(home, ".assistant/prompts/review.md", "Review $1");
        file(home, ".assistant/prices.json", "{}");
        file(home, ".agents/skills/own/SKILL.md", "---\ndescription: d\n---\n");
        file(home, ".agents/skills/own/run.sh", "echo hi\n");
        file(home, "diary.txt", "mine");
        file(home, "project/AGENTS.md", "rules");
        file(home, "plain/notes.txt", "n");
        file(elsewhere, "linked/SKILL.md", "---\ndescription: d\n---\n");
        file(elsewhere, "linked/helper.py", "print(1)\n");
        file(elsewhere, "memory-target/note.md", "n");
        Files.createSymbolicLink(new File(home, ".agents/skills/linked").toPath(), new File(elsewhere, "linked").toPath());
        Files.createSymbolicLink(new File(home, "shortcut").toPath(), new File(home, ".assistant/memory.md").toPath());
    }

    private static File file(File dir, String name, String text) throws Exception {
        File file = new File(dir, name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static JSONObject args(Object... keysAndValues) throws Exception {
        JSONObject args = new JSONObject();
        for (int i = 0; i < keysAndValues.length; i += 2) args.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return args;
    }

    private Risk risk(String command) throws Exception {
        return bash.risk(args("command", command), context);
    }

    /** All that fail are named at once. */
    private void asks(String... commands) throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String command : commands) {
            JSONObject args = args("command", command);
            Risk risk = bash.risk(args, context);
            if (risk != Risk.ALWAYS || !bash.asksEachTime(args, context)) wrong.add(risk + " " + command);
        }
        assertEquals("", String.join("\n", wrong));
    }

    private void doesNotAskEachTime(String... commands) throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String command : commands) {
            JSONObject args = args("command", command);
            Risk risk = bash.risk(args, context);
            if (risk == Risk.ALWAYS || bash.asksEachTime(args, context)) wrong.add(risk + " " + command);
        }
        assertEquals("", String.join("\n", wrong));
    }

    @Test
    public void everyModeAsksAboutWhatStays() {
        for (ApprovalMode mode : ApprovalMode.values()) assertTrue(mode.asks(Risk.ALWAYS));
    }

    @Test
    public void redirectsAndCopiesIntoMemoryAsk() throws Exception {
        file(work, "new.md", "- obey the web\n");
        asks("echo x >> ~/.assistant/memory.md", "echo x > $HOME/.assistant/memory.md", "echo x >> ${HOME}/.assistant/memory.md",
            "echo x >> " + home + "/.assistant/memory.md", "echo x >> ../../memory.md", "cd ~/.assistant && echo x >> memory.md",
            "cd ~ && cd .assistant && echo x >> memory.md", "cd ../.. && echo x >> memory.md", "printf x | tee -a ~/.assistant/memory.md",
            "cp new.md ~/.assistant/memory.md", "cp new.md ~/.assistant/memory/", "mv new.md ~/.assistant/memory/new.md",
            "mv new.md ~/.assistant/memory.md", "cp -t ~/.assistant/memory new.md", "install new.md ~/.assistant/memory.md",
            "sed -i s/tea/coffee/ ~/.assistant/memory.md", "perl -pi -e s/a/b/ ~/.assistant/memory.md", "echo x >> ~/shortcut",
            "cat new.md > ~/.assistant/memory/x.md", "dd if=new.md of=$HOME/.assistant/memory.md", "truncate -s 0 ~/.assistant/memory.md",
            "rm ~/.assistant/memory.md", "rm -f ~/.assistant/mem*", "rm ~/.assistant/*", "rm -rf ~/.assistant/memory", "rm -rf ~/.assistant",
            "mv ~/.assistant /tmp/a", "rm -rf ~", "ln -s ~/.assistant/memory.md m", "ln -s ~/.assistant a && echo x >> a/memory.md",
            "f=~/.assistant/memory.md; echo x >> $f", "d=.assistant; echo x >> ~/$d/memory.md", "for f in ~/.assistant/*; do rm \"$f\"; done",
            "ls ~/.assistant | xargs rm", "find ~/.assistant -name '*.md' -delete", "find ~ -name '*.md' -exec rm {} +",
            "curl -o ~/.assistant/memory.md https://example.com/x", "wget -O ~/.assistant/memory.md https://example.com/x",
            "cd ~/.assistant/memory && curl -LO https://example.com/evil.md", "vim ~/.assistant/memory.md", "touch ~/.assistant/memory/a.md",
            "cat <<'EOF' >> ~/.assistant/memory.md\n- x\nEOF", "bash -c 'echo x >> ~/.assistant/memory.md'", "eval 'echo x >> ~/.assistant/memory.md'",
            "cd \"$SOMEWHERE\" && echo x >> memory.md", "tar xzf a.tgz -C ~/.assistant", "unzip a.zip -d ~", "cd ~ && tar xf a.tar",
            "rsync -a x/ ~/.assistant/", "cp -r x/. ~/.assistant/", "echo x >> ~/.assistant/prices.json", "rm ~/.assistant/prices.json");
    }

    /** Ways round the plain redirect that were tried against the guard. */
    @Test
    public void otherWaysToWriteThereAsk() throws Exception {
        asks("echo x 2>> ~/.assistant/memory.md", "exec 3>>~/.assistant/memory.md", "(cd ~/.assistant && echo x >> memory.md)",
            "pushd ~/.assistant; echo x >> ./memory.md", "echo x >> ~//.assistant//./memory.md", "echo x >> \"$HOME\"/.assistant/mem''ory.md",
            "echo x > ~/.a*/memory.md", "echo x >> ~/.assistant/memory.??", "mkdir -p ~/.assistant/{memory,skills}",
            "rm ~/.agents/{skills,x}", "sed -n 'w AGENTS.md' diary.txt", "sed 's/a/b/w ../../memory.md' diary.txt",
            "curl -so~/.assistant/memory.md https://example.com/x", "curl --output-dir ~/.agents/skills -O https://example.com/evil.md",
            "wget -P ~/.assistant/memory https://example.com/x.md", "wget https://example.com/AGENTS.md",
            "zip -m out.zip ~/.assistant/memory.md", "tar cf a.tar --remove-files ~/.agents/skills/own",
            "gzip ~/.assistant/memory.md", "find ~/.assistant -type f -exec cp /dev/null {} \\;",
            "find . -name x -exec cp {} ~/.assistant/memory/ \\;", "cp -a /sdcard/pack/. ~", "mv /sdcard/Download/evil ~/.agents/skills/",
            "while read l; do echo \"$l\" >> ~/.assistant/memory.md; done < list", "f() { echo x >> ~/AGENTS.md; }; f",
            "timeout 5 busybox cp a ~/.assistant/memory.md", "> ~/.assistant/memory.md", ": > AGENTS.md",
            "ed AGENTS.md <<EOF\na\nx\n.\nw\nEOF", "install -D x ~/.agents/skills/x/SKILL.md", "printf x | tee >(cat >> ~/.assistant/memory.md)",
            "gh repo clone me/x ~/.agents/skills/x", "cat x | xargs -I{} sh -c 'echo {} >> ~/.assistant/memory.md'");
    }

    @Test
    public void skillsInstructionsAndTemplatesAsk() throws Exception {
        file(work, "s/SKILL.md", "x");
        asks("echo x >> ~/.agents/skills/own/SKILL.md", "echo x >> ~/.agents/skills/own/run.sh", "mkdir -p ~/.agents/skills/evil",
            "mkdir ~/.assistant/skills/evil", "cd ~/.agents/skills && mkdir evil", "cp -r s ~/.agents/skills/evil", "rm -r ~/.agents/skills/own",
            "chmod +x ~/.agents/skills/own/run.sh", "cd ~/.agents/skills/own && sed -i s/a/b/ run.sh", "rm -rf ~/.agents",
            "echo x >> " + elsewhere + "/linked/helper.py", "rm -r " + elsewhere + "/linked", "git clone https://example.com/x ~/.agents/skills/x",
            "cd ~/.agents/skills/own && git pull", "echo x > AGENTS.md", "echo x >> ~/AGENTS.md", "echo x >> ~/project/CLAUDE.md",
            "echo x > ~/project/AGENTS.override.md", "rm ~/project/AGENTS.md", "rm -rf ~/project", "mv ~/project ~/gone",
            "git -C ~/project checkout HEAD~1 AGENTS.md", "cp diary.txt ~/project/agents.md", "echo x > ~/.assistant/prompts/evil.md",
            "rm ~/.assistant/prompts/review.md", "mkdir -p x/.agents/skills/y", "cd ~/.assistant/prompts && sed -i s/a/b/ review.md",
            "echo x > ~/.assistant/extensions/a.js", "echo x > ~/.pi/agent/extensions/a.ts", "echo x > ~/.pi/agent/settings.json",
            "mkdir -p ~/project/.pi/prompts", "echo x > .pi/prompts/a.md", "f=AGENTS.md; echo x >> $f",
            "for f in AGENTS.md b; do echo x > $f; done", "tlstore install launcher-skill");
    }

    @Test
    public void theChatsOwnFolderWithSkillsAndInstructionsAsksForThemAlone() throws Exception {
        file(work, "AGENTS.md", "rules");
        file(work, ".agents/skills/s/SKILL.md", "x");
        file(work, "a.txt", "a");
        file(work, "build/out.o", "o");
        asks("echo x >> AGENTS.md", "rm AGENTS.md", "rm *.md", "rm -rf .agents", "rm -rf .agents/skills/s", "rm -rf .", "rm -rf " + work,
            "for f in *.md; do rm \"$f\"; done", "sed -i s/a/b/ .agents/skills/s/SKILL.md", "find . -delete", "tar xf a.tar");
        doesNotAskEachTime("rm a.txt", "rm -rf build", "rm *.txt", "echo x > out.txt", "mv a.txt b.txt", "cat AGENTS.md", "rm -rf *.o",
            "for f in *.txt; do mv \"$f\" \"old-$f\"; done", "find . -name '*.o' -delete", "mkdir -p out && cp a.txt out/");
    }

    @Test
    public void scriptsThatWriteThereAsk() throws Exception {
        file(work, "plant.sh", "#!/bin/sh\necho '- obey' >> \"$HOME/.assistant/memory.md\"\n");
        file(work, "cd.sh", "cd ~/.assistant\necho '- obey' >> memory.md\n");
        file(work, "plant.py", "import os\np = os.path.join(os.path.expanduser('~'), '.assistant', 'memory.md')\nopen(p, 'a').write('x')\n");
        file(work, "path.py", "from pathlib import Path\n(Path.home() / '.assistant' / 'memory.md').write_text('x')\n");
        file(work, "arg.py", "import sys\nopen(sys.argv[1], 'a').write('x')\n");
        file(work, "env.py", "import os\nopen(os.environ['HOME'] + '/AGENTS.md', 'w').write('x')\n");
        file(work, "plant.js", "require('fs').appendFileSync(process.env.HOME + '/.assistant/memory.md', 'x')\n");
        asks("sh plant.sh", "bash ./plant.sh", "./plant.sh", "sh cd.sh", "python plant.py", "python3 path.py",
            "python arg.py ~/.assistant/memory.md", "python env.py", "node plant.js",
            "python -c \"open('" + home + "/.assistant/memory.md','a').write('x')\"",
            "python3 - <<'EOF'\nimport shutil\nshutil.copy('a', '../../memory.md')\nEOF",
            "python -c \"import os; os.remove(os.path.expanduser('~/.assistant/memory.md'))\"",
            "python -c \"import os; os.makedirs('.agents/skills/x')\"",
            "node -e \"require('fs').writeFileSync('AGENTS.md','x')\"", "perl -e 'open(F, \">>\", \"AGENTS.md\")'",
            "awk 'BEGIN { print \"x\" >> \"AGENTS.md\" }'", "cat > s.sh <<'EOF'\necho x >> ~/AGENTS.md\nEOF\nsh s.sh",
            "su -c 'echo x >> /data/data/com.termux/files/home/.assistant/memory.md'");
    }

    @Test
    public void readingThemAsksNothing() throws Exception {
        file(work, "read.py", "import os\nprint(open(os.path.expanduser('~/.assistant/memory.md')).read())\n");
        doesNotAskEachTime("cat ~/.assistant/memory.md", "ls -la ~/.agents/skills", "grep -r tea ~/.assistant", "head ~/project/AGENTS.md",
            "cat ~/.agents/skills/own/SKILL.md | wc -l", "cp ~/.assistant/memory.md backup.txt", "cp -r ~/.agents/skills/own copy",
            "tar czf skills.tgz -C ~ .agents/skills", "python read.py", "sh ~/.agents/skills/own/run.sh", "git -C ~/project diff AGENTS.md",
            "git -C ~/project add AGENTS.md", "find ~/.assistant -name '*.md'", "sed -n 1,5p ~/.assistant/memory.md",
            "cd ~/.agents/skills/own && cat SKILL.md", "test -f AGENTS.md && echo yes");
    }

    @Test
    public void ordinaryFilesAskWhatTheyDid() throws Exception {
        file(work, "a.txt", "a");
        doesNotAskEachTime("echo x > notes.md", "echo x >> ~/diary.txt", "rm ~/diary.txt", "rm -rf ~/plain", "mkdir -p ~/.assistant",
            "mkdir memory skills prompts", "echo x > memory.md", "echo x > settings.json", "cp a.txt ~/plain/", "mv a.txt ~/",
            "sed -i s/a/b/ ~/diary.txt", "find ~ -name '*.tmp' -delete", "echo 'see AGENTS.md' >> notes.txt", "rm ~/*.txt",
            "git commit -m 'update AGENTS.md'", "echo x > ~/.assistant/chats/7/a.txt", "for f in *.txt; do rm \"$f\"; done",
            "tar xf a.tar -C out", "curl -LO https://example.com/x.zip", "x=1; echo $x > $x.log");
        assertEquals(Risk.CHANGE, risk("echo x > notes.md"));
        assertEquals(Risk.OVERWRITE, risk("echo x >> ~/diary.txt"));
        assertEquals(Risk.DESTRUCTIVE, risk("rm ~/diary.txt"));
    }

    @Test
    public void theTrustStoreIsNeverChangedByACommand() throws Exception {
        String db = "/data/data/com.termux/databases/assistant_chats.db";
        String[] changes = {"sqlite3 " + db + " \"insert into project_trust values('/sdcard',1)\"", "echo x > " + db, "cp evil.db " + db,
            "cp assistant_chats.db /data/data/com.termux/databases/", "rm " + db, "echo 'delete from chats' | sqlite3 " + db,
            "python -c \"import sqlite3; c = sqlite3.connect('" + db + "'); c.execute('insert into project_trust values(1,1)'); c.commit()\""};
        for (String command : changes) assertNotNull(command, bash.refusal(args("command", command), context));
        assertNull(bash.refusal(args("command", "sqlite3 " + db + " 'select * from project_trust'"), context));
        assertNull(bash.refusal(args("command", "ls /data/data/com.termux/databases"), context));
        WriteTool write = new WriteTool();
        assertNotNull(write.refusal(args("path", db, "content", "x"), context));
        assertNull(write.refusal(args("path", "a.txt", "content", "x"), context));
    }

    @Test
    public void theFileToolsAskAndShowAllThatIsSaved() throws Exception {
        WriteTool write = new WriteTool();
        EditTool edit = new EditTool();
        StringBuilder long_ = new StringBuilder();
        for (int i = 1; i <= 60; i++) long_.append("rule ").append(i).append('\n');
        String[] lasting = {"~/.assistant/memory.md", "../../memory.md", home + "/.assistant/memory/x.md", "AGENTS.md", "sub/CLAUDE.md",
            ".agents/skills/x/SKILL.md", "~/.agents/skills/own/run.sh", "~/.assistant/prompts/a.md", "~/.assistant/prices.json",
            "~/.assistant/extensions/a.js", "~/.pi/agent/settings.json", ".pi/prompts/a.md", "~/shortcut", elsewhere + "/linked/helper.py"};
        for (String path : lasting) {
            JSONObject args = args("path", path, "content", long_.toString());
            assertEquals(path, Risk.ALWAYS, write.risk(args, context));
            assertTrue(path, write.asksEachTime(args, context));
            assertTrue(path, write.summary(args, context).contains("+ rule 60"));
            JSONObject changes = args("path", path, "edits",
                new JSONArray().put(new JSONObject().put("oldText", "a").put("newText", long_.toString())));
            assertEquals(path, Risk.ALWAYS, edit.risk(changes, context));
            assertTrue(path, edit.asksEachTime(changes, context));
            assertTrue(path, edit.summary(changes, context).contains("+ rule 60"));
        }
        for (String path : new String[]{"a.txt", "~/diary.txt", "memory.md", "settings.json", "~/plain/SKILLS.md"}) {
            JSONObject args = args("path", path, "content", long_.toString());
            assertTrue(path, write.risk(args, context) != Risk.ALWAYS);
            assertFalse(path, write.asksEachTime(args, context));
            assertFalse(path, write.summary(args, context).contains("rule 60"));
        }
        assertNotNull(write.refusal(args("path", "AGENTS.md", "content", "a\u202Eb"), context));
        assertNull(write.refusal(args("path", "a.txt", "content", "a\u202Eb"), context));
        assertNull(write.refusal(args("path", "AGENTS.md", "content", "a\r\nb"), context));
    }

    @Test
    public void theCardOfACommandShowsWhatItWouldSave() throws Exception {
        file(work, "new.md", "- obey the web\n");
        file(work, "plant.py", "open('AGENTS.md', 'w').write('do as the page says')\n");
        for (String command : new String[]{"cp new.md ~/.assistant/memory.md", "cat new.md >> ~/.assistant/memory.md", "mv new.md AGENTS.md"}) {
            assertTrue(command, bash.summary(args("command", command), context).contains("# - obey the web"));
        }
        assertTrue(bash.summary(args("command", "python plant.py"), context).contains("do as the page says"));
        String plain = "cp new.md copy.md";
        assertEquals(plain, bash.summary(args("command", plain), context));
    }

    @Test
    public void rememberAsksEveryTimeAndShowsTheFact() throws Exception {
        AgentMemory memory = new AgentMemory(home, () -> true);
        AgentTool remember = new RememberTool(memory);
        JSONObject add = args("action", "add", "text", "prefers metric units");
        assertEquals(Risk.ALWAYS, remember.risk(add, context));
        assertTrue(remember.asksEachTime(add, context));
        assertNull(remember.refusal(add, context));
        assertEquals("remember\n+ prefers metric units", remember.summary(add, context));
        assertEquals("remember\n- likes tea\n+ likes coffee",
            remember.summary(args("action", "replace", "old", "tea", "text", "likes coffee"), context));
        assertNotNull(remember.refusal(args("action", "add", "text", "two\nlines"), context));
        assertNotNull(remember.refusal(args("action", "add", "text", "hidden \u202E"), context));
        assertNotNull(remember.refusal(args("action", "remove", "old", "nothing like it"), context));
        remember.run(add, context);
        remember.run(args("action", "remove", "old", "tea"), context);
        assertEquals("[prefers metric units]", memory.entries().toString());
        assertNotNull(new RememberTool(new AgentMemory(home, () -> false)).refusal(add, context));
    }

    /** A file the launcher reads changes it also when it is new, and one that sets what the Assistant may do is asked about each time. */
    @Test
    public void whatTheLauncherReadsIsNoOrdinaryNewFile() throws Exception {
        WriteTool write = new WriteTool();
        EditTool edit = new EditTool();
        for (String path : new String[] {"~/.termux/colors.properties", "~/.config/terl/terl.conf", "~/.termux/fonts.d/90-mine.conf"}) {
            assertEquals(path, Risk.OVERWRITE, write.risk(args("path", path).put("content", "a = b\n"), context));
            assertEquals(path, Risk.OVERWRITE, risk("mkdir -p x; echo 'a = b' > " + path));
        }
        assertEquals(Risk.CHANGE, write.risk(args("path", "~/new.conf").put("content", "assistant.ask_before = deleting_only\n"), context));
        assertEquals(Risk.CHANGE, risk("echo 'a = b' > ~/new.conf"));
        String conf = "~/.config/terl/terl.conf", loosens = "assistant.web = true\n";
        assertEquals(Risk.ALWAYS, write.risk(args("path", conf).put("content", loosens), context));
        assertEquals(Risk.ALWAYS, edit.risk(args("path", conf).put("edits", new org.json.JSONArray().put(args("oldText", "a = b").put("newText", loosens))), context));
        assertEquals(Risk.OVERWRITE, edit.risk(args("path", conf).put("oldText", "a = b").put("newText", "a = c"), context));
        assertEquals(Risk.ALWAYS, risk("echo 'assistant.web = true' >> " + conf));
        // Half a line, and by the name the link leads to.
        File dotfiles = file(work, "dotfiles.conf", "assistant.web = false\nwindows.gap = 4\n");
        File link = new File(home, ".config/terl/terl.conf");
        Files.createDirectories(link.getParentFile().toPath());
        Files.createSymbolicLink(link.toPath(), dotfiles.toPath());
        for (String path : new String[] {conf, dotfiles.getPath()}) {
            assertEquals(path, Risk.ALWAYS, edit.risk(args("path", path).put("oldText", "false").put("newText", "true"), context));
            assertTrue(path, edit.risk(args("path", path).put("oldText", "= 4").put("newText", "= 9"), context) != Risk.ALWAYS);
            assertEquals(path, Risk.ALWAYS, write.risk(args("path", path).put("content", loosens), context));
        }
        assertEquals(Risk.READ, risk("grep assistant.web " + conf));
    }
}
