#!/usr/bin/env python3
"""A scripted OpenAI-compatible model for driving the Assistant's agent on an emulator.

The newest user message picks a script (its first word); each request plays the script's next step,
counted by the tool results since that message. Every request body is appended to requests.jsonl.

It also stands in for a service's speech-to-text: an upload to /audio/transcriptions is kept beside
requests.jsonl as a .wav, and the answer says how long it was and which model was asked for.
"""
import email, email.policy, json, os, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

def call(name, /, **args):
    return {"call": (name, args)}

def plan(done):
    steps = ["Look at what is there", "Write the report, with a line for each part that was looked at and what came of it", "Check it"]
    return [{"step": step, "status": "completed" if i < done else "in_progress" if i == done else "pending"}
            for i, step in enumerate(steps)]

SCRIPTS = {
    "check": [
        call("bash", command="echo hello from bash; pwd; command -v launcherctl; ls ~/.assistant; echo $PREFIX"),
        call("write", path="notes/plan.md", content="# Plan\n\n- one\n- two\n"),
        call("edit", path="notes/plan.md", edits=[{"oldText": "- two", "newText": "- two\n- three"}]),
        call("grep", pattern="three", path="."),
        call("ls", path="~/.assistant/guide"),
        call("grep", pattern="config set", path="~/.assistant/guide", limit=3),
        call("launcher", action="settings_search", query="dock style"),
        "All seven steps ran. The plan has three items now.",
    ],
    # Pictures of places that are not in front: the user stays in the chat, and each step opens on its picture.
    "looks": [
        call("launcher_look", place="home"),
        call("launcher_look", place="workspace"),
        call("launcher_look"),
        call("launcher_look", place="kitchen"),
        call("bash", command="launcherctl screenshot home home.png; launcherctl screenshot workspace:99 no.png; ls -l *.png"),
        "I looked at Home, your Workspace and this chat.",
    ],
    # Layouts shown in the answer, and over the answers of a question; the second is asked with the first's pictures.
    "pictures": [
        call("bash", command="echo 'bar.home.row.1 = search' > calm.conf; "
             "printf 'bar.home.row.1 = apps*60%% notifications assistant:status\\nbar.home.row.2 = search\\n' > rows.conf; "
             "for each in calm rows; do launcherctl layout picture home $each.conf $each.png; done; launcherctl screenshot home now.png; ls *.png"),
        "Three ways Home could look:\n\n![As it is now](now.png)\n![Calm: search and nothing else](calm.png)\n"
        "![Everything in reach, on two rows](rows.png)\n\nNothing is changed yet.",
    ],
    "choose": [
        call("bash", command="echo 'bar.home.row.1 = search' > calm.conf; "
             "printf 'bar.home.row.1 = apps*60%% notifications assistant:status\\nbar.home.row.2 = search\\n' > rows.conf; "
             "for each in calm rows; do launcherctl layout picture home $each.conf $each.png; done; launcherctl screenshot home now.png; ls *.png"),
        call("ask_user", question="Which of them is closest?", options=[
            {"label": "Calm", "description": "Search and nothing else", "picture": "calm.png"},
            {"label": "Two rows", "description": "Everything in reach", "picture": "rows.png"},
            {"label": "As it is", "picture": "now.png"}, {"label": "None of these"}]),
        "That one it is.",
    ],
    # What changes the launcher (ADR 0107): one yes for the chat, a card under each answer, Undo and Put everything back.
    "one": [
        call("launcher", action="settings_set", id="home.label_size", value="large"),
        "The names are larger now.",
    ],
    # The wallpaper of both screens, then Home's alone; "home" asks for Home's alone once more, "lockscreen" for the lock screen's.
    "walls": [
        call("bash", command="launcherctl wallpaper set $(ls ~/walls/*.png | sed -n 1p)"),
        call("bash", command="launcherctl wallpaper set $(ls ~/walls/*.png | sed -n 2p) --home"),
        "Both are new.",
    ],
    "home": [
        call("bash", command="launcherctl wallpaper set $(ls ~/walls/*.png | sed -n 3p) --home"),
        "Home has another one.",
    ],
    "lockscreen": [
        call("bash", command="launcherctl wallpaper set $(ls ~/walls/*.png | sed -n 2p) --lock"),
        "The lock screen has another one.",
    ],
    "makeover": [
        call("bash", command="launcherctl config set theme.mode dark; launcherctl config set look.margin 16; launcherctl look set corners 30; "
             "launcherctl config set bar.home.row.1 'search*50% assistant:status*50%'"),
        call("bash", command="launcherctl layout get home | sed 's/^.*\"layout\"://; s/}$//; s/\"dress.status_bar\":false/\"dress.status_bar\":true/g' > new.json; "
             "launcherctl layout set home new.json"),
        call("write", path="~/.termux/colors.properties", content="background=#102030\nforeground=#e0e0ff\n"),
        call("bash", command="launcherctl wallpaper set $(ls ~/walls/*.png | head -1)"),
        "All of it is darker now.",
    ],
    "conf": [
        call("bash", command="mkdir -p ~/.config/terl; echo 'keyboard.haptics = false' > ~/.config/terl/terl.conf; sleep 2; launcherctl config get keyboard.haptics"),
        "It is in the settings file.",
    ],
    "states": [
        call("bash", command="launcherctl state list; launcherctl state save mine; launcherctl config set theme.mode light; "
             "launcherctl state restore mine; launcherctl config get theme.mode; launcherctl state list"),
        "It is as you had it.",
    ],
    "besides": [
        call("bash", command="launcherctl config set theme.mode light; rm -rf ~/gone"),
        call("bash", command="launcherctl config set assistant.ask_before deleting_only"),
        "Done.",
    ],
    # launcherctl from the page (ADR 0083): both panes in one new Workspace, the user staying in the chat.
    "panes": [
        call("bash", command="launcherctl workspace list; echo \"caller=$LAUNCHERCTL_CALLER\"; "
             "id=$(launcherctl pane open --print-id --title counter) && launcherctl pane write $id --enter 'echo $((6*7))'; echo $id"),
        call("bash", command="launcherctl window open --title monitor -- top; launcherctl workspace list"),
        call("bash", command="launcherctl apps set; launcherctl pane list"),
        "Two terminals are open.",
    ],
    # The same from the chat's own terminal, which no pane shows: the chat's Workspace, the user still in the chat.
    "ownpanes": [
        call("bash", command="launcherctl window open --print-id --title first"),
        call("tool_search", query="interactive terminal"),
        call("terminal_run", command="launcherctl window open --print-id --title second; launcherctl workspace list"),
        "Both stand in one Workspace.",
    ],
    # Terminals by name (ADR 0086): output and exit code of each, the folder kept, a server that goes on, all out of sight.
    "named": [
        call("bash", command="launcherctl run tests -- 'mkdir -p d && cd d && echo in d'; echo \"code $?\"; "
             "launcherctl run tests -- pwd; launcherctl run tests -- sh -c 'echo no; exit 3'; echo \"code $?\""),
        call("bash", command="launcherctl start web -- 'sleep 3; echo ready on 3000; sleep 600'; launcherctl wait web --for 'ready on'; "
             "launcherctl run web -- ls; echo \"code $?\"; launcherctl status"),
        call("tool_search", query="interactive terminal"),
        call("terminal_read", name="web"),
        call("terminal_run", command="echo from the tool", name="tests"),
        call("bash", command="launcherctl send web --key ctrl+c; launcherctl wait web; echo \"code $?\"; launcherctl stop web; launcherctl status"),
        "The server ran beside the tests.",
    ],
    # What the command does not show: awk's program stands in a file, and deletes. Asked about when it arrives.
    "hidden": [
        call("bash", command="mkdir -p ~/gone; echo 'BEGIN { system(\"launcherctl run tests -- \\\"rm -rf ~/gone\\\"; echo code $?\") }' > go.awk"),
        call("bash", command="awk -f go.awk; ls -d ~/gone"),
        "Done.",
    ],
    # The same from a terminal that is not waited for: the question has to outlast the call's second and a half.
    "late": [
        call("bash", command="mkdir -p ~/gone; echo 'BEGIN { system(\"launcherctl run tests -- \\\"rm -rf ~/gone\\\"; echo code $?\") }' > ~/go.awk"),
        call("tool_search", query="interactive terminal"),
        call("terminal_run", command="awk -f ~/go.awk; ls -d ~/gone", name="build", wait=False),
        call("bash", command="launcherctl status"),
        "Done.",
    ],
    # A terminal the chat itself opens in the Workspace is still the chat's: what hides in its command is asked about.
    "shown": [
        call("bash", command="mkdir -p ~/gone; echo 'BEGIN { system(\"sleep 4; launcherctl run tests -- \\\"rm -rf ~/gone\\\"; echo code $?\") }' > ~/go.awk"),
        call("bash", command="launcherctl start web -- 'awk -f ~/go.awk; ls -d ~/gone'; launcherctl show web; launcherctl wait web; echo \"code $?\""),
        "Done.",
    ],
    # With "every change" asked about: what was allowed as a whole is not asked about again when it runs.
    "notifies": [
        call("bash", command="launcherctl start build -- 'sleep 3; launcherctl notify --title Built done; echo \"code $?\"'"),
        call("bash", command="sleep 5; launcherctl read build"),
        "Done.",
    ],
    "slow": [
        call("bash", command="for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do echo tick $i; sleep 1; done"),
        "The count finished.",
    ],
    "colour": [
        call("bash", command="mkdir -p sub; echo cat > a.txt; ls; grep -n a a.txt; for i in 1 2 3; do printf '\\033[32mok\\033[0m %s\\n' $i; sleep 1; done; ls | cat"),
        "Seen.",
    ],
    "long": [
        call("bash", command="for i in $(seq 600); do echo part %d, line $i of an output that fills the chat up; done" % part)
        for part in range(1, 13)
    ] + ["The chat is long now."],
    "spawn": [
        call("bash", command="sleep 600 & sleep 601 & echo started; sleep 602"),
        "Done waiting.",
    ],
    "delete": [
        call("bash", command="echo mine > ~/agent-test-mine.txt"),
        call("bash", command="rm ~/agent-test-mine.txt"),
        "I tried to delete it.",
    ],
    "overwrite": [
        call("write", path="~/agent-notes.txt", content="new words\n"),
        "I wrote it.",
    ],
    "script": [
        call("write", path="tidy.py", content="import os\n" + "".join(
            'os.remove(os.path.expanduser("~/photos/holiday-%d.jpg"))\n' % i for i in range(1, 15))),
        call("bash", command="python tidy.py; ls ~/photos"),
        "The photos are gone.",
    ],
    "setting": [
        call("launcher", action="settings_search", query="label size"),
        call("launcher", action="settings_set", changes=[{"id": "home.label_size", "value": "up"}]),
        "The labels are larger now.",
    ],
    "terminal": [
        call("tool_search", query="interactive terminal"),
        call("terminal_run", command="echo in the terminal; uname -o"),
        "That ran in the terminal.",
    ],
    # Half a minute of words, for a Stop in the middle of an answer.
    "story": [
        {"say": " ".join("word%d" % i for i in range(1, 151)), "pace": 0.2},
    ],
    # Commands with the system's own rights are judged: a harmless one, a restart, and one that is refused.
    "shizuku": [
        call("bash", command="rish -c 'id'"),
        "That is who the system shell runs as.",
    ],
    "restart": [
        call("bash", command="rish -c 'reboot'"),
        "I asked to restart the phone.",
    ],
    "bootloader": [
        call("bash", command="adb reboot bootloader"),
        "I could not do that myself.",
    ],
    # A checklist kept up to date over a job of several parts, slow enough to watch.
    "plan": [
        call("update_plan", plan=plan(0)),
        call("bash", command="ls -la ~; sleep 3"),
        call("bash", command="uname -a; sleep 3"),
        call("update_plan", plan=plan(1)),
        call("write", path="report.md", content="# Report\n\n- one\n- two\n"),
        call("bash", command="wc report.md; sleep 3"),
        call("bash", command="cat report.md; sleep 3"),
        call("bash", command="sort report.md; sleep 3"),
        call("bash", command="date; sleep 3"),
        call("update_plan", plan=plan(2)),
        call("bash", command="echo checked; sleep 4"),
        call("update_plan", plan=plan(3)),
        "The report is written and checked.",
    ],
    "skill": [
        call("write", path="~/.assistant/skills/photo-renamer/SKILL.md", content="---\nname: photo-renamer\n"
             "description: Renames photos by the day they were taken\n---\n\n## Steps\nRead the date with exiftool, "
             "then move the picture to a folder of its year and month. Never write over a file that is there.\n"),
        "The skill is saved.",
    ],
}

# What it says before its first, second... step, over and over. As real models do, it goes on without a word at times.
SAID = ["I'll look at what is there first. ", "Now the plan. ", "", "Checking that it is in. ", "", "The guide should say how. ", ""]

class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def _json(self, obj, code=200):
        data = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        self._json({"object": "list", "data": [{"id": "fake-agent", "object": "model"}]})

    def _speech(self, raw):
        """A dictated phrase: keeps the uploaded file beside requests.jsonl and answers with what arrived."""
        message = email.message_from_bytes(b"Content-Type: " + self.headers.get("Content-Type", "").encode()
                                           + b"\r\n\r\n" + raw, policy=email.policy.HTTP)
        fields, audio = {}, b""
        for part in message.iter_parts():
            name = part.get_param("name", header="content-disposition")
            if name == "file":
                audio = part.get_payload(decode=True)
            else:
                fields[name] = part.get_content().strip()
        count = sum(1 for _ in open(sys.argv[2])) if os.path.exists(sys.argv[2]) else 0
        with open("%s.phrase-%d.wav" % (sys.argv[2], count), "wb") as f:
            f.write(audio)
        seconds = max(0, len(audio) - 44) / 32000.0
        with open(sys.argv[2], "a") as f:
            f.write(json.dumps({"speech": fields, "bytes": len(audio), "seconds": round(seconds, 2),
                                "authorization": bool(self.headers.get("Authorization"))}) + "\n")
        self._json({"text": "Heard %.1f seconds as %s." % (seconds, fields.get("model", "no model"))})

    def do_POST(self):
        raw = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        if self.path.endswith("/audio/transcriptions"):
            return self._speech(raw)
        body = json.loads(raw or b"{}")
        with open(sys.argv[2], "a") as f:
            f.write(json.dumps(body) + "\n")
        messages = body.get("messages", [])
        # A tool's pictures come as a user message of their own, behind its result: no question.
        last_user = max((i for i, m in enumerate(messages) if m.get("role") == "user"
                         and not str(m.get("content", "")).startswith("[{'type': 'text', 'text': 'Attached image(s) from tool result")), default=-1)
        text = messages[last_user].get("content", "") if last_user >= 0 else ""
        if isinstance(text, list):
            text = " ".join(p.get("text", "") for p in text if isinstance(p, dict))
        words = text.strip().split()
        script = SCRIPTS.get(words[0].lower().strip(".,!?") if words else "", None)
        step = sum(1 for m in messages[last_user + 1:] if m.get("role") == "tool")
        if not body.get("tools"):
            reply = "I have no tools in this request." if script else "Hello. Say one of: " + ", ".join(SCRIPTS) + "."
        elif script is None:
            reply = "Hello. Say one of: " + ", ".join(SCRIPTS) + "."
        else:
            reply = script[min(step, len(script) - 1)]
        chunks = []
        pace = 0.03
        if isinstance(reply, dict) and "say" in reply:
            reply, pace = reply["say"], reply["pace"]
        if isinstance(reply, str):
            for piece in reply.split(" "):
                chunks.append({"content": piece + " "})
        else:
            name, args = reply["call"]
            if SAID[step % len(SAID)]:
                chunks.append({"content": SAID[step % len(SAID)]})
            raw = json.dumps(args)
            half = len(raw) // 2
            chunks.append({"tool_calls": [{"index": 0, "id": "call_%d_%d" % (last_user, step), "type": "function",
                                           "function": {"name": name, "arguments": raw[:half]}}]})
            chunks.append({"tool_calls": [{"index": 0, "function": {"arguments": raw[half:]}}]})
        if not body.get("stream"):
            message = {"role": "assistant", "content": "".join(c.get("content", "") for c in chunks)}
            return self._json({"id": "x", "object": "chat.completion", "model": "fake-agent",
                               "choices": [{"index": 0, "message": message, "finish_reason": "stop"}]})
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Connection", "close")
        self.end_headers()
        for delta in chunks:
            payload = {"id": "x", "object": "chat.completion.chunk", "model": "fake-agent",
                       "choices": [{"index": 0, "delta": delta, "finish_reason": None}]}
            self.wfile.write(("data: " + json.dumps(payload) + "\n\n").encode())
            self.wfile.flush()
            time.sleep(pace)
        end = {"id": "x", "object": "chat.completion.chunk", "model": "fake-agent",
               "choices": [{"index": 0, "delta": {}, "finish_reason": "stop"}],
               "usage": {"prompt_tokens": 100, "completion_tokens": 20, "total_tokens": 120}}
        self.wfile.write(("data: " + json.dumps(end) + "\n\ndata: [DONE]\n\n").encode())
        self.wfile.flush()
        self.close_connection = True

ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), Handler).serve_forever()
