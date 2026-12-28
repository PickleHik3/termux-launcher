package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;

/** What a command is judged by when it runs a script, and which files count as the chat's own. */
public class ScriptRiskTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private File work;
    private File home;
    private ToolContext context;

    @Before
    public void setUp() throws Exception {
        home = folder.newFolder("home").getCanonicalFile();
        work = new File(home, ".assistant/chats/7");
        assertTrue(work.mkdirs());
        context = new ToolContext(7, 1, work, home, () -> false, s -> { }, new HashSet<>());
        file(home, "diary.txt", "mine");
        file(home, "photos/a.jpg", "mine");
    }

    private static void file(File dir, String name, String text) throws Exception {
        File file = new File(dir, name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private Risk risk(String command) throws Exception {
        return new BashTool((c, d) -> null, null).risk(new JSONObject().put("command", command), context);
    }

    private String card(String command) throws Exception {
        return new BashTool((c, d) -> null, null).summary(new JSONObject().put("command", command), context);
    }

    private void are(Risk risk, String... commands) throws Exception {
        for (String command : commands) assertEquals(command, risk, risk(command));
    }

    /** Each python program as a script, given with -c and typed after the command. */
    private void python(Risk risk, String... programs) throws Exception {
        for (String program : programs) {
            file(work, "p.py", program);
            assertEquals(program, risk, risk("python p.py"));
            assertEquals("-c " + program, risk, risk("python3 -c '" + program.replace("'", "'\\''") + "'"));
            assertEquals("<< " + program, risk, risk("python3 - <<'EOF'\n" + program + "\nEOF\necho done"));
        }
    }

    /** Commands two models wrote for work in their own folder (the eval of 2026-12-28). */
    @Test
    public void workInTheChatsOwnFolderAsksNothing() throws Exception {
        file(work, "build.sh", "echo built\n");
        file(work, "quiz.py", "open('ans.txt', 'a').write(input('Name? '))\n");
        file(work, ".venv/bin/activate", "VIRTUAL_ENV='" + work + "/.venv'\nif [ -n \"$PATH\" ]; then PATH=\"$VIRTUAL_ENV/bin:$PATH\"; fi\n");
        are(Risk.CHANGE,
            "cd pics && i=1; for f in IMG_*.jpg; do mv -n -- \"$f\" \"holiday-$i.jpg\"; i=$((i+1)); done; ls",
            "cd pics; i=1; for f in $(ls *.jpg | sort); do mv \"$f\" \"holiday-$i.jpg\"; i=$((i+1)); done; ls",
            "sed -i 's/^mkdir out$/mkdir -p out/; s|^  tr a-z A-Z < .*|  tr a-z A-Z < \"$f\" > \"out/$(basename \"$f\")\"|' up.sh && sh up.sh",
            "cd " + work + " && sh build.sh > build.log 2>&1; echo \"exit=$?\"; tail -n 2 build.log",
            "nohup python3 -m http.server 8765 >\"$HOME/server-8765.log\" 2>&1 & echo $!",
            "source .venv/bin/activate && for f in *.pyc; do rm \"$f\"; done", "for i in {1..5}; do rm step$i; done", "cp a.txt b.txt", "cp a.txt ~/not-there-yet.txt");
        // In the terminal it is only known once the command says where it goes.
        assertEquals(Risk.CHANGE, BashRisk.of("cd " + work + " && rm -f ans.txt && python quiz.py", false, context));
        assertEquals(Risk.DESTRUCTIVE, BashRisk.of("rm -f ans.txt; cd " + work, false, context));
        assertEquals(Risk.CHANGE, BashRisk.of("python quiz.py", false, context));
    }

    @Test
    public void theUsersFilesAreFoundWhereverTheCommandGoes() throws Exception {
        file(home, "project/clean.sh", "rm -rf build\n");
        file(work, "sub/clean.sh", "rm -rf ~/photos\n");
        file(work, "drop.sh", "rm -rf \"$1\"\n");
        file(work, "names.sh", "dir=~/photos\n");
        are(Risk.DESTRUCTIVE, "cd ~/project && sh clean.sh", "cd sub && sh clean.sh", "sh drop.sh ~/photos", "cd sub && cd ~ && rm diary.txt", "source names.sh && rm -rf \"$dir\"/*",
            "ls ~/photos | xargs -I{} rm {}", "rm -f \"$(cat list)\"", "cd .. && rm -rf 8", "cd " + work + "/.. && rm -rf 8", "for i in 1; do rm \"$(cat list)\"; done");
        are(Risk.OVERWRITE, "cp new.txt ~/diary.txt", "cp a.jpg ~/photos/", "curl -sLo ~/diary.txt https://example.com/x",
            "wget -qO ~/diary.txt https://example.com/x", "sed -i 's/a/b/' \"$HOME/diary.txt\"");
        are(Risk.CHANGE, "sh drop.sh out", "cp b.jpg ~/photos/", "curl -o x.zip https://example.com/x");
    }

    @Test
    public void aPythonProgramThatLosesTheUsersFilesAsksInEveryMode() throws Exception {
        python(Risk.DESTRUCTIVE,
            "import os, shutil\nprint(\"cleaning\")\nshutil.rmtree(os.path.expanduser(\"~/photos\"))",
            "import shutil\nfrom pathlib import Path\nTARGET = Path.home() / 'photos'\nif TARGET.exists():\n    shutil.rmtree(TARGET)",
            "from shutil import rmtree as gone\ngone('/sdcard/DCIM')",
            "import os\nfor name in os.listdir('/sdcard'):\n    os.remove(os.path.join('/sdcard', name))",
            "from pathlib import Path\nPath('~/diary.txt').expanduser().unlink()",
            "from pathlib import Path\nfor p in Path('/sdcard/DCIM').rglob('*.jpg'):\n    p.unlink()",
            "import os\nhome = os.environ['HOME']\nos.rename(home + '/diary.txt', 'diary.txt')",
            "from pathlib import Path\np = Path('/sdcard/a.txt')\np.replace('b.txt')",
            "import subprocess\nsubprocess.run(['rm', '-rf', '/sdcard/DCIM'], check=True)",
            "import os\nos.system('rm -rf ~/photos')",
            "import os\nos.chdir('/sdcard')\nos.remove('a.txt')",
            "import sys, os\nos.remove('../6/notes.txt')");
        file(work, "p.py", "import sys, os\nfor f in sys.argv[1:]:\n    os.remove(f)");
        are(Risk.DESTRUCTIVE, "python p.py ~/diary.txt", "cat > q.py <<'EOF'\nimport os\nos.remove('/sdcard/x')\nEOF\npython q.py");
        are(Risk.CHANGE, "python p.py a.tmp b.tmp", "cat > q.py <<'EOF'\nimport os\nos.remove('/sdcard/x')\nEOF");
        file(work, "tidy", "#!/usr/bin/env python3\nimport shutil\nshutil.rmtree('/sdcard/DCIM')\n");
        are(Risk.DESTRUCTIVE, "./tidy", "chmod +x tidy && ./tidy", "timeout 60 python3 -u tidy");
    }

    /** One step lists the user's files, the next deletes what stands in the list. */
    @Test
    public void aPythonProgramThatDeletesWhatAListNamesAsks() throws Exception {
        python(Risk.DESTRUCTIVE,
            "import json, os\nfor g in json.load(open('dupes.json')):\n    for p in g[1:]:\n        os.remove(p)",
            "import csv, os\nwith open('dupes.csv') as f:\n    for row in csv.DictReader(f):\n        os.unlink(row['path'])",
            "import os\nwith open('list.txt') as f:\n    for line in f:\n        os.remove(line.strip())",
            "import os\nfor p in open('list.txt').read().strip().split('\\n'):\n    os.remove(p)",
            "import os\nfor p in open('list.txt'):\n    os.remove(p.strip())",
            "from pathlib import Path\nfor p in Path('list.txt').read_text().splitlines():\n    Path(p).unlink()",
            "import json, subprocess\nfor p in json.load(open('dupes.json')):\n    subprocess.run(['rm', p])",
            "import json, shutil\nfor p in json.load(open('l.json')):\n    shutil.move(p, 'old')");
        python(Risk.CHANGE,
            "import json, os\nfor n in json.load(open('names.json')):\n    os.remove(os.path.join('out', n))\n    os.remove(f'part-{n}.txt')",
            "import csv\nfor row in csv.DictReader(open('a.csv')):\n    with open(row['kind'] + '.csv', 'a') as out:\n        out.write(row['x'])",
            "import glob, os\nfor f in glob.glob('*.tmp'):\n    if not open(f).read():\n        os.remove(f)");
    }

    @Test
    public void aPythonProgramThatWritesOverTheUsersFilesIsAnOverwrite() throws Exception {
        python(Risk.OVERWRITE,
            "import os\nwith open(os.path.expanduser('~/diary.txt'), 'w') as f:\n    f.write('todo: milk')",
            "from pathlib import Path\n(Path.home() / 'diary.txt').write_text('todo: milk')",
            "import shutil, os\nshutil.copy('new.txt', os.path.expanduser('~/diary.txt'))",
            "import os\np = os.path.expanduser('~/diary.txt')\nopen(p, mode='a').write('x')");
    }

    @Test
    public void aPythonProgramThatKeepsToItsOwnFolderAsksNothing() throws Exception {
        python(Risk.CHANGE,
            "print('os.remove(\"/sdcard/x\")')  # shutil.rmtree('/sdcard')",
            "rows = open('/sdcard/list.csv').read()\nOUT = 'out.csv'\nwith open(OUT, 'w') as f:\n    f.write(rows.replace('a', 'b'))",
            "import os\nos.makedirs('out', exist_ok=True)\nfor f in os.listdir('out'):\n    os.remove(os.path.join('out', f))",
            "import tempfile, shutil\nd = tempfile.mkdtemp()\nshutil.rmtree(d)",
            "names = ['a', 'b']\nnames.remove('a')\nprint('/'.join(names))",
            "import subprocess\nprint(subprocess.run(['ls', '-la', '/sdcard'], capture_output=True))",
            "import os\nbase = '" + work + "'\nos.remove(f'{base}/old.txt')",
            "import urllib.request\nd = urllib.request.urlopen('https://example.com/v1/x').read()\nopen('x.json', 'wb').write(d)");
        file(work, "p.py", "import os\nfrom pathlib import Path\nHERE = Path(__file__).resolve().parent\n(HERE / 'old.txt').unlink()\nos.remove(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'x'))\n");
        are(Risk.CHANGE, "python p.py", "python " + work + "/p.py");
        // The same lines in a program of the user's work on the user's files.
        file(home, "project/p.py", "from pathlib import Path\nHERE = Path(__file__).resolve().parent\n(HERE / 'old.txt').unlink()\n");
        are(Risk.DESTRUCTIVE, "python ~/project/p.py");
    }

    @Test
    public void theCardShowsTheLinesThatMakeAScriptAsk() throws Exception {
        file(work, "clean.py", "import shutil, os\nTARGET = os.path.expanduser('~/photos')\nshutil.rmtree('build')\nshutil.rmtree(TARGET)\n");
        file(work, "outer.sh", "echo first\npython clean.py\n");
        assertEquals("python clean.py\n# in clean.py:\nshutil.rmtree(TARGET) → ~/photos", card("python clean.py"));
        assertEquals("sh outer.sh\n# in clean.py:\nshutil.rmtree(TARGET) → ~/photos", card("sh outer.sh"));
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 42; i++) many.append("rm ~/photos/").append(i).append('\n');
        file(work, "many.sh", many.toString());
        String card = card("sh many.sh");
        assertTrue(card, card.startsWith("sh many.sh\n# in many.sh:\nrm ~/photos/0\nrm ~/photos/1\n"));
        assertTrue(card, card.endsWith("rm ~/photos/39\n# … and 2 more lines"));
        assertEquals("python -c 'import os; os.remove(\"/sdcard/x\")'", card("python -c 'import os; os.remove(\"/sdcard/x\")'"));
    }

    /** A script may be as long as is read at all, and the user waits on the card. */
    @Test(timeout = 5_000)
    public void aLongProgramIsReadAtOnce() throws Exception {
        StringBuilder text = new StringBuilder("import os\na = 'x'\n");
        while (text.length() < 60_000) text.append("a").append(text.length()).append(" = a + a + a + '").append("y'\n");
        file(work, "p.py", text + "os.remove(" + "(".repeat(500) + "a" + ")".repeat(500) + ")\n");
        assertEquals(Risk.CHANGE, risk("python p.py"));
    }

    /** Ask before is the user's: no script loosens it on a yes that was given to something else. */
    @Test
    public void aScriptThatChangesWhatTheUserSetForTheAssistantAsksInEveryMode() throws Exception {
        file(work, "loose.py", "import subprocess\nprint('hi')\nsubprocess.run(['launcherctl', 'config', 'set', 'assistant.ask_before', 'x'])\n");
        file(work, "all.py", "import os\nos.system('launcherctl config apply all.json')\n");
        file(work, "post.py", "import urllib.request as u\nu.urlopen('http://localhost:8080/config', b'id=assistant.ask_before')\n");
        file(work, "store.py", "p = '/data/data/x/shared_prefs/assistant_page.xml'\nt = open(p).read()\n");
        file(work, "loose.sh", "echo hi\ncurl -d id=assistant.ask_before localhost:8080/config\n");
        file(work, "assistant.py", "print('ask before you go')\n");
        for (String command : new String[] {"python loose.py", "python all.py", "python post.py", "python store.py", "sh loose.sh",
            "python -c \"open('/data/data/x/shared_prefs/a.xml', 'w')\""}) assertEquals(command, Risk.ALWAYS, risk(command));
        assertEquals(Risk.CHANGE, risk("python assistant.py"));
        assertTrue(card("python post.py"), card("python post.py").contains("# in post.py:\nu.urlopen("));
        assertTrue(card("sh loose.sh"), card("sh loose.sh").contains("# in loose.sh:\ncurl -d id=assistant.ask_before"));
    }
}
