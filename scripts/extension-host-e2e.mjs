#!/usr/bin/env node
// Runs the Assistant's real extension host against real pi examples, through the real protocol.
//   node scripts/extension-host-e2e.mjs /path/to/node_modules/@earendil-works/pi-coding-agent
// Needs node 22.19 or later and pi 1.12.0 (npm install into any temp folder). Writes only under a temp HOME.
import { spawn } from "node:child_process";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const pi = process.argv[2];
if (!pi) {
	console.error("usage: node scripts/extension-host-e2e.mjs <pi-coding-agent folder>");
	process.exit(2);
}
const root = dirname(dirname(fileURLToPath(import.meta.url)));
const hostFile = join(root, "app/src/main/assets/assistant/extension-host/host.mjs");
const examples = join(resolve(pi), "examples/extensions");
const home = mkdtempSync(join(tmpdir(), "extension-host-e2e-"));
const results = [];

function write(name, source) {
	const path = join(home, name);
	writeFileSync(path, source);
	return path;
}

/** The host as the launcher starts it: the protocol on descriptors of its own. */
function startHost(env = {}) {
	const started = Date.now();
	const child = spawn(
		"sh",
		["-c", 'exec node "$0" "$@" 3>&1 4<&0 1>&2 0</dev/null', hostFile, "--pi", resolve(pi), "--expect", "1.12.0", "--in-fd", "4", "--out-fd", "3"],
		{ env: { ...process.env, HOME: home, PI_CODING_AGENT_DIR: join(home, "agent"), ...env } },
	);
	const host = { child, seen: [], waiting: [], stderr: "", next: 0, started };
	let buffer = "";
	child.stdout.setEncoding("utf8");
	child.stdout.on("data", (chunk) => {
		buffer += chunk;
		let end;
		while ((end = buffer.indexOf("\n")) >= 0) {
			const line = buffer.slice(0, end);
			buffer = buffer.slice(end + 1);
			if (!line) continue;
			let message;
			try {
				message = JSON.parse(line);
			} catch {
				throw new Error(`The protocol was corrupted by: ${line}`);
			}
			host.seen.push(message);
			for (const waiter of [...host.waiting]) {
				if (!waiter.test(message)) continue;
				host.waiting.splice(host.waiting.indexOf(waiter), 1);
				waiter.resolve(message);
			}
		}
	});
	child.stderr.on("data", (chunk) => (host.stderr += chunk));
	host.until = (test, ms = 15_000) =>
		new Promise((resolve, reject) => {
			const found = host.seen.find(test);
			if (found) return resolve(found);
			const timer = setTimeout(() => reject(new Error(`Timed out. Seen: ${JSON.stringify(host.seen.slice(-5))}\n${host.stderr.slice(-2000)}`)), ms);
			host.waiting.push({ test, resolve: (value) => (clearTimeout(timer), resolve(value)) });
		});
	host.say = (message) => child.stdin.write(`${JSON.stringify(message)}\n`);
	host.send = (method, params) => {
		const id = ++host.next;
		host.say({ type: "request", id, method, params });
		return id;
	};
	host.ask = async (method, params, ms) => {
		const id = host.send(method, params);
		const response = await host.until((m) => m.type === "response" && m.id === id, ms);
		if (response.error) throw new Error(response.error);
		return response.result;
	};
	return host;
}

let nextChat = 0;
async function open(host, paths, entries = []) {
	const chat = ++nextChat;
	const result = await host.ask("open", {
		chat,
		cwd: home,
		paths,
		header: { type: "session", version: 3, id: `assistant-chat-${chat}`, timestamp: new Date().toISOString(), cwd: home },
		entries,
		state: { activeTools: ["read", "bash"], builtinTools: [] },
	}, 60_000);
	const registry = host.seen.filter((m) => m.type === "registry" && m.chat === chat).at(-1) ?? { tools: [], commands: [], events: [] };
	return { chat, errors: result.errors, ...registry };
}
const event = (host, chat, body) => host.ask("event", { chat, event: body });
const run = (host, chat, name, args, callId = `c${Math.random()}`) => host.ask("execute", { chat, name, args, callId });

function check(condition, message) {
	if (!condition) throw new Error(message);
}

async function test(name, body) {
	try {
		await body();
		results.push([name, "ok"]);
	} catch (error) {
		results.push([name, `FAILED: ${error.message}`]);
	}
}

const host = startHost();
const ready = await host.until((m) => m.type === "ready");
check(ready.pi === "1.12.0", `ready said ${JSON.stringify(ready)}`);
const readyMs = Date.now() - host.started;
const rss = () => {
	try {
		return Math.round(Number(/VmRSS:\s+(\d+)/.exec(readFileSync(`/proc/${host.child.pid}/status`, "utf8"))[1]) / 1024);
	} catch {
		return 0;
	}
};
const bareRss = rss();
let openMs = 0;

await test("hello: its tool is listed and runs", async () => {
	const started = Date.now();
	const chat = await open(host, [join(examples, "hello.ts")]);
	openMs = Date.now() - started;
	check(chat.tools.some((t) => t.name === "hello"), "hello is not listed");
	const result = await run(host, chat.chat, "hello", { name: "Ada" });
	check(result.content[0].text === "Hello, Ada!" && !result.isError, JSON.stringify(result));
});

await test("todo: state comes back from the session's entries", async () => {
	const first = await open(host, [join(examples, "todo.ts")]);
	const added = await run(host, first.chat, "todo", { action: "add", text: "water plants" });
	const entries = [
		{ type: "message", id: "m1", parentId: null, timestamp: new Date().toISOString(), message: { role: "toolResult", toolCallId: "c1", toolName: "todo", content: added.content, details: added.details, isError: false, timestamp: 1 } },
	];
	const second = await open(host, [join(examples, "todo.ts")], entries);
	const listed = await run(host, second.chat, "todo", { action: "list" });
	check(listed.content[0].text.includes("water plants"), listed.content[0].text);
});

await test("permission-gate: asks through the UI protocol and blocks on no", async () => {
	const chat = await open(host, [join(examples, "permission-gate.ts")]);
	check(chat.events.includes("tool_call"), "no tool_call listened");
	const id = host.send("event", { chat: chat.chat, event: { type: "tool_call", toolName: "bash", toolCallId: "g1", input: { command: "sudo reboot" } } });
	const dialog = await host.until((m) => m.type === "ui" && m.method === "select" && m.chat === chat.chat);
	host.say({ type: "ui_response", ui: dialog.ui, value: "No" });
	const response = await host.until((m) => m.type === "response" && m.id === id);
	check(response.result.block === true, JSON.stringify(response));
	const safe = await event(host, chat.chat, { type: "tool_call", toolName: "bash", toolCallId: "g2", input: { command: "ls" } });
	check(safe.block === false, "ls was blocked");
});

await test("permission-gate: a cancelled dialog blocks", async () => {
	const chat = await open(host, [join(examples, "permission-gate.ts")]);
	const id = host.send("event", { chat: chat.chat, event: { type: "tool_call", toolName: "bash", toolCallId: "g3", input: { command: "rm -rf /tmp/x" } } });
	const dialog = await host.until((m) => m.type === "ui" && m.method === "select" && m.chat === chat.chat);
	host.say({ type: "ui_response", ui: dialog.ui, cancelled: true });
	const response = await host.until((m) => m.type === "response" && m.id === id);
	check(response.result.block === true, JSON.stringify(response));
});

await test("protected-paths: blocks .env and lets other files through", async () => {
	const chat = await open(host, [join(examples, "protected-paths.ts")]);
	const blocked = await event(host, chat.chat, { type: "tool_call", toolName: "write", toolCallId: "p1", input: { path: "/x/.env", content: "" } });
	const fine = await event(host, chat.chat, { type: "tool_call", toolName: "write", toolCallId: "p2", input: { path: "/x/notes", content: "" } });
	check(blocked.block === true && fine.block === false, JSON.stringify([blocked, fine]));
});

await test("input-transform: transforms and handles", async () => {
	const chat = await open(host, [join(examples, "input-transform.ts")]);
	const transformed = await event(host, chat.chat, { type: "input", text: "?quick what is jni" });
	check(transformed.action === "transform" && transformed.text.startsWith("Respond briefly"), JSON.stringify(transformed));
	const handled = await event(host, chat.chat, { type: "input", text: "ping" });
	check(handled.action === "handled", JSON.stringify(handled));
});

await test("pirate: its command changes the system prompt", async () => {
	const chat = await open(host, [join(examples, "pirate.ts")]);
	check(chat.commands.some((c) => c.name === "pirate"), "no command");
	const before = await event(host, chat.chat, { type: "before_agent_start", prompt: "hi", systemPrompt: "BASE" });
	check(before.systemPrompt === "BASE", before.systemPrompt);
	await host.ask("command", { chat: chat.chat, name: "pirate", args: "" });
	const after = await event(host, chat.chat, { type: "before_agent_start", prompt: "hi", systemPrompt: "BASE" });
	check(after.systemPrompt.startsWith("BASE") && after.systemPrompt.includes("PIRATE MODE"), after.systemPrompt);
});

await test("dynamic-tools: tools registered at session start and by a command", async () => {
	const chat = await open(host, [join(examples, "dynamic-tools.ts")]);
	check(chat.tools.some((t) => t.name === "echo_session"), "no echo_session");
	await host.ask("command", { chat: chat.chat, name: "add-echo-tool", args: "echo_two" });
	const later = host.seen.filter((m) => m.type === "registry" && m.chat === chat.chat).at(-1);
	check(later.tools.some((t) => t.name === "echo_two"), "the new tool was not told");
	const result = await run(host, chat.chat, "echo_two", { message: "m" });
	check(result.content[0].text === "[echo_two] m", result.content[0].text);
});

await test("structured-output: says that it ends the turn", async () => {
	const chat = await open(host, [join(examples, "structured-output.ts")]);
	const result = await run(host, chat.chat, "structured_output", { headline: "H", summary: "S", actionItems: ["a"] });
	check(result.terminate === true, JSON.stringify(result));
});

const thrower = write("thrower.ts", `
export default function (pi) {
	pi.on("tool_call", async () => { throw new Error("broken gate"); });
	pi.on("context", async () => { throw new Error("broken context"); });
	pi.registerTool({ name: "boom", label: "Boom", description: "throws", parameters: { type: "object", properties: {} },
		async execute() { throw new Error("it broke"); } });
}
`);
await test("a throwing extension: the call is blocked, the tool is an error, the host lives", async () => {
	const chat = await open(host, [thrower]);
	const verdict = await event(host, chat.chat, { type: "tool_call", toolName: "bash", toolCallId: "t1", input: {} });
	check(verdict.block === true && verdict.reason.includes("broken gate"), JSON.stringify(verdict));
	await run(host, chat.chat, "boom", {}).then(() => check(false, "no error"), (error) => check(error.message === "it broke", error.message));
	const context = await event(host, chat.chat, { type: "context", messages: [] });
	check(context.messages === undefined, "context failed");
	check(host.seen.some((m) => m.type === "diagnostic" && /broken context/.test(m.message)), "no diagnostic");
});

const hanger = write("hanger.ts", `
export default function (pi) {
	pi.on("tool_call", () => new Promise(() => {}));
	pi.registerTool({ name: "stuck", label: "Stuck", description: "never ends", parameters: { type: "object", properties: {} },
		execute() { return new Promise(() => {}); } });
}
`);
await test("a hanging extension: a cancel is answered, and says what still runs", async () => {
	const chat = await open(host, [hanger]);
	const hook = host.send("event", { chat: chat.chat, event: { type: "tool_call", toolName: "bash", toolCallId: "h1", input: {} } });
	setTimeout(() => host.say({ type: "cancel", id: hook }), 100);
	const hooked = await host.until((m) => m.type === "response" && m.id === hook);
	check(hooked.error === "Cancelled.", JSON.stringify(hooked));
	const call = host.send("execute", { chat: chat.chat, name: "stuck", args: {}, callId: "h2" });
	setTimeout(() => host.say({ type: "cancel", id: call }), 100);
	const stopped = await host.until((m) => m.type === "response" && m.id === call);
	check(stopped.stillRunning === true, JSON.stringify(stopped));
	// Later events of the chat are not held up by the one that hangs.
	await event(host, chat.chat, { type: "agent_end", messages: [] });
});

const printer = write("printer.ts", `
import { writeSync } from "node:fs";
import { execSync } from "node:child_process";
console.log("LOADING-NOISE");
export default function (pi) {
	pi.on("input", async () => {
		console.log("LOG-NOISE");
		process.stdout.write("STREAM-NOISE");
		writeSync(1, "FD-NOISE");
		execSync("echo CHILD-NOISE", { stdio: "inherit" });
		return { action: "continue" };
	});
}
`);
await test("an extension that prints to stdout does not corrupt the protocol", async () => {
	const chat = await open(host, [printer]);
	const result = await event(host, chat.chat, { type: "input", text: "x" });
	check(result.action === "continue", JSON.stringify(result));
	await new Promise((resolve) => setTimeout(resolve, 100));
	for (const noise of ["LOADING-NOISE", "LOG-NOISE", "STREAM-NOISE", "FD-NOISE", "CHILD-NOISE"]) check(host.stderr.includes(noise), `${noise} is not on stderr`);
});

const nested = write("nested.ts", `
export default function (pi) {
	pi.registerTool({ name: "both", label: "Both", description: "runs a tool", parameters: { type: "object", properties: {} },
		async execute(id, params, signal, onUpdate, ctx) {
			onUpdate({ content: [{ type: "text", text: "working" }], details: {} });
			const inner = await ctx.executeTool("bash", { command: "ls" });
			return { content: inner.result.content, details: {}, isError: inner.isError };
		} });
	pi.on("session_start", () => pi.appendEntry("state", { n: 1 }));
}
`);
await test("executeTool asks Java, updates stream, entries are told", async () => {
	const chat = await open(host, [nested]);
	await host.until((m) => m.type === "action" && m.action === "append_entry" && m.chat === chat.chat);
	const id = host.send("execute", { chat: chat.chat, name: "both", args: {}, callId: "n1" });
	await host.until((m) => m.type === "update" && m.id === id);
	const asked = await host.until((m) => m.type === "call" && m.method === "execute_tool");
	check(asked.parent === id && asked.params.name === "bash", JSON.stringify(asked));
	host.say({ type: "reply", call: asked.call, result: { content: [{ type: "text", text: "listing" }], isError: false } });
	const response = await host.until((m) => m.type === "response" && m.id === id);
	check(response.result.content[0].text === "listing", JSON.stringify(response));
});

const bulky = write("bulky.ts", `
export default function (pi) {
	pi.registerTool({ name: "bulk", label: "Bulk", description: "says much", parameters: { type: "object", properties: {} },
		async execute() { return { content: [{ type: "text", text: "a".repeat(9e6) }, { type: "image", mimeType: "image/png", data: "b".repeat(9e6) }],
			details: { much: "c".repeat(3e6) } }; } });
	pi.on("context", async () => undefined);
}
`);
await test("what a tool returns is sent in a line the launcher can hold, an untouched context not at all", async () => {
	const chat = await open(host, [bulky]);
	const result = await run(host, chat.chat, "bulk", {});
	check(JSON.stringify(result).length < 1e6 && result.details === undefined, `${JSON.stringify(result).length} characters`);
	const context = await event(host, chat.chat, { type: "context", messages: [{ role: "user", content: "hi", timestamp: 0 }] });
	check(context.messages === undefined, "the context was sent back");
});

const snapper = write("snapper.ts", `
export default function (pi) {
	pi.registerTool({ name: "snap", label: "Snap", description: "a picture", parameters: { type: "object", properties: {} },
		async execute() { return { content: [{ type: "image", mimeType: "image/png", data: "QUJD" },
			{ type: "image", mimeType: "image/png", data: "REVG" }] }; } });
}
`);
await test("a tool's first picture is sent with its bytes, the others are only named", async () => {
	const chat = await open(host, [snapper]);
	const result = await run(host, chat.chat, "snap", {});
	check(result.content[0].data === "QUJD" && result.content[1].data === "", JSON.stringify(result));
});

const chooser = write("chooser.ts", `
export default function (pi) {
	const tool = (name) => ({ name, label: name, description: name, parameters: { type: "object", properties: {} },
		async execute() { return { content: [], details: {} }; } });
	pi.registerTool(tool("first"));
	pi.on("session_start", () => pi.setActiveTools(["first"]));
	pi.registerCommand("add", { handler: async () => pi.registerTool(tool("later")) });
}
`);
await test("a tool registered after setActiveTools is told to be offered", async () => {
	const chat = await open(host, [chooser]);
	await host.ask("command", { chat: chat.chat, name: "add", args: "" });
	const last = host.seen.filter((m) => m.type === "action" && m.action === "set_active_tools" && m.chat === chat.chat).at(-1);
	check(last.names.includes("later") && last.names.includes("first"), JSON.stringify(last));
});

const mcpServer = write("mcp-server.mjs", `
let buffer = "";
const say = (message) => process.stdout.write(JSON.stringify(message) + "\\n");
process.stdin.on("data", (chunk) => {
	buffer += chunk;
	let end;
	while ((end = buffer.indexOf("\\n")) >= 0) {
		const message = JSON.parse(buffer.slice(0, end));
		buffer = buffer.slice(end + 1);
		const reply = (result) => say({ jsonrpc: "2.0", id: message.id, result });
		if (message.method === "initialize") reply({ protocolVersion: message.params.protocolVersion, capabilities: { tools: {} }, serverInfo: { name: "t", version: "1" } });
		else if (message.method === "tools/list") reply({ tools: [{ name: "add", description: "Adds", inputSchema: { type: "object", properties: { a: { type: "number" }, b: { type: "number" } } }, annotations: { readOnlyHint: true } }] });
		else if (message.method === "tools/call") reply({ content: [{ type: "text", text: String(message.params.arguments.a + message.params.arguments.b) }] });
		else if (message.id !== undefined) say({ jsonrpc: "2.0", id: message.id, error: { code: -32601, message: "no" } });
	}
});
`);
const mcpConfig = write("mcp.json", JSON.stringify({ mcpServers: { calc: { command: "node", args: [mcpServer] } } }));
await test("MCP: a server of mcp.json has its tools declared and run", async () => {
	const chat = ++nextChat;
	await host.ask("open", { chat, cwd: home, paths: [], mcp: mcpConfig, header: { type: "session", version: 3, id: "mcp", timestamp: new Date().toISOString(), cwd: home }, entries: [], state: {} }, 60_000);
	await event(host, chat, { type: "before_agent_start", prompt: "hi", systemPrompt: "BASE" });
	const registry = await host.until((m) => m.type === "registry" && m.chat === chat && m.tools.some((t) => t.name === "mcp__calc__add"));
	check(registry.tools.find((t) => t.name === "mcp__calc__add").annotations?.readOnlyHint === true, "annotations are lost");
	const result = await run(host, chat, "mcp__calc__add", { a: 2, b: 3 });
	check(result.content[0].text === "5", JSON.stringify(result));
	await host.ask("close", { chat });
});

const stubborn = write("stubborn.mjs", `
import { writeFileSync } from "node:fs";
writeFileSync(process.argv[2], String(process.pid));
// It does not leave by itself when its input closes.
setInterval(() => {}, 1000);
let buffer = "";
const say = (message) => process.stdout.write(JSON.stringify(message) + "\\n");
process.stdin.on("data", (chunk) => {
	buffer += chunk;
	let end;
	while ((end = buffer.indexOf("\\n")) >= 0) {
		const message = JSON.parse(buffer.slice(0, end));
		buffer = buffer.slice(end + 1);
		if (message.method === "initialize") say({ jsonrpc: "2.0", id: message.id, result: { protocolVersion: message.params.protocolVersion, capabilities: { tools: {} }, serverInfo: { name: "s", version: "1" } } });
		else if (message.id !== undefined) say({ jsonrpc: "2.0", id: message.id, result: { tools: [] } });
	}
});
`);
await test("an MCP server does not outlive a host ended by SIGTERM", async () => {
	const pidFile = join(home, "stubborn.pid");
	mkdirSync(join(home, "stubborn"));
	// pi reads the mcp.json of a folder, whatever the file it is told of is called.
	const config = write("stubborn/mcp.json", JSON.stringify({ mcpServers: { s: { command: "node", args: [stubborn, pidFile] } } }));
	const own = startHost();
	await own.until((m) => m.type === "ready");
	await own.ask("open", { chat: 1, cwd: home, paths: [], mcp: config, header: { type: "session", version: 3, id: "s", timestamp: new Date().toISOString(), cwd: home }, entries: [], state: {} }, 60_000);
	await event(own, 1, { type: "before_agent_start", prompt: "hi", systemPrompt: "BASE" });
	const alive = (pid) => {
		try {
			process.kill(pid, 0);
			return true;
		} catch {
			return false;
		}
	};
	let pid = 0;
	for (let i = 0; i < 100 && !pid; i++) {
		await new Promise((resolve) => setTimeout(resolve, 100));
		try {
			pid = Number(readFileSync(pidFile, "utf8"));
		} catch {}
	}
	check(pid > 0 && alive(pid), `the server did not start: ${own.stderr.slice(-800)} ${JSON.stringify(own.seen.slice(-4))}`);
	const exit = new Promise((resolve) => own.child.on("exit", resolve));
	own.child.kill("SIGTERM");
	await exit;
	await new Promise((resolve) => setTimeout(resolve, 3000));
	const left = alive(pid);
	if (left) process.kill(pid, "SIGKILL");
	check(!left, "the server is still running");
});

const loadedRss = rss();

await test("close emits session_shutdown; shutdown ends the process", async () => {
	const path = write("leaver.ts", `
export default function (pi) { pi.on("session_shutdown", async () => console.log("SHUTDOWN-SEEN")); }
`);
	const chat = await open(host, [path]);
	await host.ask("close", { chat: chat.chat, reason: "quit" });
	await new Promise((resolve) => setTimeout(resolve, 100));
	check(host.stderr.includes("SHUTDOWN-SEEN"), "not seen");
	const exit = new Promise((resolve) => host.child.on("exit", resolve));
	host.say({ type: "shutdown" });
	check((await exit) === 0, "bad exit");
});

host.child.kill();
rmSync(home, { recursive: true, force: true });
for (const [name, outcome] of results) console.log(`${outcome === "ok" ? "ok  " : "FAIL"} ${name}${outcome === "ok" ? "" : `\n     ${outcome}`}`);
console.log(`desktop figures (${process.platform} ${process.arch}, node ${process.version}): ready after ${readyMs} ms at ${bareRss} MB RSS; first chat (hello) opened in ${openMs} ms; ${loadedRss} MB RSS after all extensions`);
const failed = results.filter(([, outcome]) => outcome !== "ok").length;
console.log(`${results.length - failed}/${results.length} passed`);
process.exit(failed ? 1 : 0);
