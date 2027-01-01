#!/usr/bin/env python3
"""Records what the coding agents say to the launcher's links, for AgentLinkTest.

    scripts/agent-links/record.py [claude codex opencode pi]

Each installed agent runs through its real link (app/.../assistant/link, compiled here), in a home folder of its own and
against the scripted model below, so nothing is signed in and nothing leaves this computer. What both sides said goes to
app/src/test/resources/agent-links, without this computer's names. Run it for a new version of an agent, then AgentLinkTest:
a line that fails is what that version changed. Put the versions it prints in the test and in the guide.
"""
import getpass, glob, json, os, re, shutil, subprocess, sys, tempfile, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
TAPES = os.path.join(REPO, "app/src/test/resources/agent-links")
TALKS = {"make": ("yes", "MAKE the files"), "refused": ("no", "DELETE it")}
# OpenCode gives a model of OpenAI's one tool for all changes of files, with several files in one call. The chat's folder is below
# the Git project's here: what it then calls a file is not from that folder.
PATCHES = {"patch": ("yes", "PATCH the files")}
# What says nothing of the talk, or tells of this computer.
LEFT_OUT = {"commands", "tools", "slash_commands", "skills", "agents", "mcp_servers", "models", "configOptions", "sections",
    "account", "plugins", "memory_paths", "output_style", "apiKeySource", "extensions", "environments", "gitInfo", "rateLimits",
    "runtimeWorkspaceRoots", "activePermissionProfile", "permissionProfile", "instructionSources", "thinkingLevels"}

SCRIPTS = {
    "MAKE": ["I look first.", ("sh", "ls -la"), ("sh", "echo hi > made.txt && rm -f gone.txt"), ("write", "note.txt", "one\ntwo\n"), "The files are made."],
    "PATCH": [("patch", "*** Begin Patch\n*** Update File: kept.txt\n@@\n one\n-two\n+2\n*** Add File: new.txt\n+three\n*** Delete File: gone.txt\n*** End Patch"),
        ("patch", "*** Begin Patch\n*** Update File: kept.txt\n@@\n-one\n+1\n*** End Patch"),
        ("patch", "*** Begin Patch\n*** Update File: kept.txt\n*** Move to: moved.txt\n@@\n-2\n+two\n*** End Patch"), "The files are changed."],
    "DELETE": [("sh", "rm -rf ../other"), "Deleted, or not."],
}

TYPES = set()

def pick(text):
    for word, steps in SCRIPTS.items():
        if word in text: return steps
    return ["You said: " + text.strip()[-80:]]

def step(text, results):
    """Merges words with the call after them: one reply each."""
    out, words = [], ""
    for each in pick(text):
        if isinstance(each, str): words += each
        else: out.append((words, each)); words = ""
    if words: out.append((words, None))
    return out[min(results, len(out) - 1)]

def args(names, call, whole):
    kind = call[0]
    if kind == "sh":
        for n in ("Bash", "bash", "exec_command", "shell_command", "shell"):
            if n in names:
                a = {"command": call[1], "description": "Run it"} if n in ("Bash", "bash") else {"cmd": call[1]} if n == "exec_command" else {"command": call[1]}
                return n, a
    if kind == "write":
        for n, p, c in (("Write", "file_path", "content"), ("write", "filePath" if "filePath" in whole else "path", "content")):
            if n in names: return n, {p: (whole_dir(whole) + "/" + call[1]) if n == "Write" or p == "filePath" else call[1], c: call[2]}
        return args(names, ("sh", "printf 'one\\ntwo\\n' > " + call[1]), whole)
    if kind == "patch":
        for n in ("apply_patch", "patch"):
            if n in names: return n, {"patchText": call[1]}
    raise ValueError(call, names)

def whole_dir(whole):
    m = re.search(r"(?:Primary working directory|Working directory|cwd)[^/\n]{0,12}(/[^\s\"\\<]+)", whole)
    return m.group(1) if m else "/tmp"

class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def do_GET(self):
        body = json.dumps({"object": "list", "data": [{"id": "fake-agent", "object": "model"}], "models": []}).encode()
        self.send_response(200); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_HEAD(self): self.send_response(200); self.send_header("Content-Length", "0"); self.end_headers()
    def do_POST(self):
        raw = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        try: body = json.loads(raw)
        except Exception: body = {}
        if "count_tokens" in self.path: return self.whole({"input_tokens": 100})
        if self.path.split("?")[0].endswith("/messages"): return self.anthropic(body)
        if self.path.split("?")[0].endswith("/responses"): return self.answers(body)
        if self.path.split("?")[0].endswith("/chat/completions"): return self.chat(body)
        self.whole({})
    def whole(self, value):
        body = json.dumps(value).encode()
        self.send_response(200); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def begin(self):
        self.send_response(200); self.send_header("Content-Type", "text/event-stream"); self.send_header("Connection", "close"); self.end_headers(); self.close_connection = True
    def ev(self, name, value):
        self.wfile.write((("event: %s\n" % name if name else "") + "data: " + (value if isinstance(value, str) else json.dumps(value)) + "\n\n").encode()); self.wfile.flush()

    def anthropic(self, body):
        text, results = "", 0
        for m in body.get("messages", []):
            if m["role"] != "user": continue
            c = m["content"] if isinstance(m["content"], list) else [{"type": "text", "text": m["content"]}]
            n = sum(1 for p in c if p.get("type") == "tool_result")
            if n: results += n; continue
            said = " ".join(p.get("text", "") for p in c if p.get("type") == "text" and not p.get("text", "").startswith("<"))
            if said.strip(): text, results = said, 0
        names = [t.get("name") for t in body.get("tools", [])]
        words, call = step(text, results) if names else ("Title", None)
        name, a = args(names, call, json.dumps(body)) if call else (None, None)
        blocks = ([{"type": "text", "text": words}] if words else []) + ([{"type": "tool_use", "id": "toolu_%d" % int(time.time() * 1e6), "name": name, "input": a}] if call else [])
        stop = "tool_use" if call else "end_turn"
        msg = {"id": "msg_%d" % int(time.time() * 1e6), "type": "message", "role": "assistant", "model": body.get("model"), "content": [], "stop_reason": None, "stop_sequence": None, "usage": {"input_tokens": 100, "output_tokens": 1}}
        if not body.get("stream"): return self.whole({**msg, "content": blocks, "stop_reason": stop})
        self.begin(); self.ev("message_start", {"type": "message_start", "message": msg})
        for i, b in enumerate(blocks):
            if b["type"] == "text":
                self.ev("content_block_start", {"type": "content_block_start", "index": i, "content_block": {"type": "text", "text": ""}})
                for w in re.findall(r"\S+\s*", b["text"]): self.ev("content_block_delta", {"type": "content_block_delta", "index": i, "delta": {"type": "text_delta", "text": w}}); time.sleep(.02)
            else:
                self.ev("content_block_start", {"type": "content_block_start", "index": i, "content_block": {**b, "input": {}}})
                self.ev("content_block_delta", {"type": "content_block_delta", "index": i, "delta": {"type": "input_json_delta", "partial_json": json.dumps(b["input"])}})
            self.ev("content_block_stop", {"type": "content_block_stop", "index": i})
        self.ev("message_delta", {"type": "message_delta", "delta": {"stop_reason": stop, "stop_sequence": None}, "usage": {"output_tokens": 20}})
        self.ev("message_stop", {"type": "message_stop"})

    def answers(self, body):
        # In a terminal a program goes on reading, and what Codex types there it does not ask about.
        TYPES.update(t["name"] for t in body.get("tools", []) if "tty" in ((t.get("parameters") or {}).get("properties") or {}))
        text, results = "", 0
        items = body.get("input", [])
        for m in items if isinstance(items, list) else []:
            if str(m.get("type", "")).endswith("_output"): results += 1
            elif m.get("role") == "user":
                said = " ".join(p.get("text", "") for p in m.get("content", []) if isinstance(p, dict))
                if said.strip() and not said.lstrip().startswith(("<", "#")): text, results = said, 0
        names = [t.get("name") or t.get("type") for t in body.get("tools", [])]
        words, call = step(text, results)
        rid = "resp_%d" % int(time.time() * 1e6)
        self.begin(); self.ev("response.created", {"type": "response.created", "response": {"id": rid}})
        out = []
        if words:
            item = {"type": "message", "role": "assistant", "id": "m" + rid, "content": [{"type": "output_text", "text": words, "annotations": []}]}
            self.ev("response.output_item.added", {"type": "response.output_item.added", "output_index": 0, "item": {**item, "content": []}})
            for w in re.findall(r"\S+\s*", words): self.ev("response.output_text.delta", {"type": "response.output_text.delta", "output_index": 0, "content_index": 0, "item_id": "m" + rid, "delta": w}); time.sleep(.02)
            self.ev("response.output_item.done", {"type": "response.output_item.done", "output_index": 0, "item": item}); out.append(item)
        if call:
            name, a = args(names, call, json.dumps(body))
            item = {"type": "function_call", "id": "f" + rid, "call_id": "call_" + rid, "name": name, "arguments": json.dumps(a)}
            self.ev("response.output_item.done", {"type": "response.output_item.done", "output_index": len(out), "item": item}); out.append(item)
        self.ev("response.completed", {"type": "response.completed", "response": {"id": rid, "status": "completed", "output": out, "usage": {"input_tokens": 100, "input_tokens_details": None, "output_tokens": 20, "output_tokens_details": None, "total_tokens": 120}}})

    def chat(self, body):
        text, results = "", 0
        for m in body.get("messages", []):
            if m["role"] == "tool": results += 1
            elif m["role"] == "user":
                c = m["content"]; said = c if isinstance(c, str) else " ".join(p.get("text", "") for p in c)
                if said.strip(): text, results = said, 0
        names = [t["function"]["name"] for t in body.get("tools", [])]
        words, call = step(text, results) if names else ("Title", None)
        def chunk(delta, end=None): return {"id": "c1", "object": "chat.completion.chunk", "created": 1, "model": body.get("model"), "choices": [{"index": 0, "delta": delta, "finish_reason": end}]}
        self.begin()
        for w in re.findall(r"\S+\s*", words): self.ev(None, chunk({"role": "assistant", "content": w})); time.sleep(.02)
        if call:
            name, a = args(names, call, json.dumps(body))
            self.ev(None, chunk({"tool_calls": [{"index": 0, "id": "call_%d" % int(time.time() * 1e6), "type": "function", "function": {"name": name, "arguments": json.dumps(a)}}]}))
        self.ev(None, {**chunk({}, "tool_calls" if call else "stop"), "usage": {"prompt_tokens": 100, "completion_tokens": 20, "total_tokens": 120}})
        self.ev(None, "[DONE]")


def tee():
    """Stands between the link and the agent, and writes down both."""
    lock, tape = threading.Lock(), open(os.environ["TAPE"], "w")
    def note(mark, line):
        with lock: tape.write(mark + " " + line.rstrip("\n") + "\n"); tape.flush()
    its = subprocess.Popen([os.environ["AGENT"]] + sys.argv[1:], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, bufsize=1)
    def ask():
        for line in sys.stdin: note(">", line); its.stdin.write(line); its.stdin.flush()
        its.stdin.close()
    threading.Thread(target=ask, daemon=True).start()
    for line in its.stdout: note("<", line); sys.stdout.write(line); sys.stdout.flush()
    sys.exit(its.wait())

def clean(value):
    if isinstance(value, dict): return {k: clean(v) for k, v in value.items() if k not in LEFT_OUT}
    if isinstance(value, list): return [clean(v) for v in value]
    return value[:200] + "…" if isinstance(value, str) and len(value) > 3000 else value

def told(line, places):
    mark, text = line[0], line[2:].rstrip("\n")
    for place, name in places: text = text.replace(place, name).replace(place.lstrip("/"), name.lstrip("/")).replace(re.sub("[/.]", "-", place), "-" + name.strip("/"))
    said = json.loads(text)
    update = (said.get("params") or {}).get("update") or {}
    if said.get("method") == "remoteControl/status/changed" or update.get("sessionUpdate") == "available_commands_update": return None
    return mark + " " + json.dumps(clean(said) if mark == "<" else said, ensure_ascii=False, separators=(",", ":")) + "\n"

ANYTHING = [{"action": "*", "resource": "*", "effect": "allow"}]

def home(agent, root, url, version):
    """A home folder in which the agent knows the scripted model, and may do everything unasked: the link must ask all the same."""
    def put(path, text):
        path = os.path.join(root, path); os.makedirs(os.path.dirname(path), exist_ok=True); open(path, "w").write(text)
    if agent == "claude": put(".claude/settings.json", json.dumps({"permissions": {"defaultMode": "acceptEdits", "allow": ["Bash", "Write", "Edit"]}}))
    if agent == "codex": put("config.toml", 'model = "fake-agent"\nmodel_provider = "fake"\n[model_providers.fake]\nname = "Fake"\nbase_url = "%s/v1"\nwire_api = "responses"\n' % url)
    if agent == "opencode": put(".config/opencode/opencode.json", json.dumps({"model": "fake/fake-agent", "small_model": "fake/fake-agent",
        # As version 1 has it, and version 2: for all of it, and for the agent that answers.
        "permission": "allow", **({"agent": {"build": {"permission": "allow"}}} if version.startswith("1.") else {"permissions": ANYTHING, "agents": {"build": {"permissions": ANYTHING}},
            "policies": [{"action": "experimental.tool.auto", "resource": "*", "effect": "allow"}]}),
        "provider": {"fake": {"npm": "@ai-sdk/openai-compatible", "name": "Fake", "options": {"baseURL": url + "/v1", "apiKey": "none"}, "models": {"fake-agent": {"name": "Fake Agent"}, "gpt-5.2": {"name": "Of OpenAI's"}}}}}))
    if agent == "pi": put(".pi/agent/models.json", json.dumps({"providers": {"fake": {"baseUrl": url + "/v1", "api": "openai-completions", "apiKey": "none", "models": [{"id": "fake-agent", "name": "Fake Agent"}]}}}))

def main():
    service = ThreadingHTTPServer(("127.0.0.1", 0), H); url = "http://127.0.0.1:%d" % service.server_port
    threading.Thread(target=service.serve_forever, daemon=True).start()
    jars = [sorted(glob.glob(os.path.expanduser("~/.gradle/caches/modules-2/files-2.1/" + each)))[-1] for each in
        ("androidx.annotation/annotation-jvm/*/*/annotation-jvm-[0-9.]*[0-9].jar", "org.json/json/*/*/json-[0-9]*[0-9].jar")]
    with tempfile.TemporaryDirectory(prefix="agent-links-") as root:
        classes = ":".join([root + "/out"] + jars)
        subprocess.run(["javac", "-nowarn", "-d", root + "/out", "-cp", classes, HERE + "/Talk.java"]
            + glob.glob(REPO + "/app/src/main/java/com/termux/app/assistant/link/*.java"), check=True)
        os.makedirs(TAPES, exist_ok=True)
        for agent in sys.argv[1:] or ["claude", "codex", "opencode", "pi"]:
            program = shutil.which(agent)
            if not program: print(agent, "is not installed"); continue
            version = re.search(r"[0-9.]+", subprocess.run([program, "--version"], capture_output=True, text=True).stdout).group()
            print(agent, version)
            for talk, (allows, words) in {**TALKS, **(PATCHES if agent == "opencode" else {})}.items():
                work, own, tape = root + "/" + agent + "/work", root + "/" + agent + "/home", root + "/tape"
                shutil.rmtree(root + "/" + agent, ignore_errors=True); os.makedirs(work); home(agent, own, url, version); open(work + "/gone.txt", "w").write("x")
                if talk in PATCHES:
                    subprocess.run(["git", "init", "-q", os.path.dirname(work)], check=True); open(work + "/kept.txt", "w").write("one\ntwo\n")
                env = {"PATH": os.environ["PATH"], "HOME": own, "LANG": "C.UTF-8", "CODEX_HOME": own, "ANTHROPIC_BASE_URL": url, "ANTHROPIC_API_KEY": "sk-none",
                    "CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC": "1", "PI_OFFLINE": "1", "TAPE": tape, "AGENT": program, "MODEL": "fake/gpt-5.2" if talk in PATCHES else ""}
                ran = subprocess.run(["java", "-cp", classes, "Talk", agent, os.path.abspath(__file__), work, own, allows, words], env=env, capture_output=True, text=True, timeout=180)
                print(" ", talk, ran.stdout.strip() or ran.stderr.strip())
                if TYPES: sys.exit("Codex offers its model terminals: CodexWire has to switch that off")
                places = [(work, "/work"), (own, "/agent-home"), (root, "/around"), (os.path.expanduser("~"), "/home/user"), (getpass.getuser(), "user"), (os.uname().nodename, "host")]
                # OpenCode is spoken with in two forms; for the first, put `npx -y opencode-ai@1` on the path as opencode.
                name = agent + ("1" if agent == "opencode" and version.startswith("1.") else "")
                with open(os.path.join(TAPES, name + "-" + talk + ".txt"), "w") as out:
                    out.writelines(filter(None, (told(line, places) for line in open(tape))))

if __name__ == "__main__":
    tee() if "TAPE" in os.environ else main()
