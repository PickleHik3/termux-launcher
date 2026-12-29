// Hosts the Assistant's pi extensions in a Node process of their own (ADR 0081). The Java agent keeps the
// loop, the models, the approvals and the storage; this process only runs extension code and says what it wants.
// Protocol: one JSON object a line, split on LF only, over two descriptors of its own (--in-fd, --out-fd) so
// that nothing an extension prints or reads can get between the two sides.
import { createReadStream, createWriteStream, readFileSync } from "node:fs";
import { Socket } from "node:net";
import { dirname, join } from "node:path";
import { pathToFileURL } from "node:url";

const PROTOCOL = 1;
/** How long an event handler may take where nobody on the other side waits for it. */
const HANDLER_MS = 10_000;
/** How long a cancelled call is waited for before it is said to be still running. */
const CANCEL_MS = 2_000;
const UPDATE_MS = 100;

const args = {};
for (let i = 2; i < process.argv.length; i += 2) args[process.argv[i].slice(2)] = process.argv[i + 1];

const inFd = Number(args["in-fd"] ?? 0);
const outFd = Number(args["out-fd"] ?? 1);
function openInput() {
	if (inFd === 0) return process.stdin;
	try {
		return new Socket({ fd: inFd, readable: true, writable: false });
	} catch {
		return createReadStream(null, { fd: inFd });
	}
}
const input = openInput();
const output = outFd === 1 ? null : createWriteStream(null, { fd: outFd });
const writeOut = output ? (text) => output.write(text) : process.stdout.write.bind(process.stdout);
// Whatever an extension prints goes to stderr.
process.stdout.write = process.stderr.write.bind(process.stderr);
const realExit = process.exit.bind(process);
process.exit = () => {
	throw new Error("An extension may not end the extension host.");
};

// The launcher reads a line of a few megabytes at most: it is its home screen's process that reads it.
const TEXT_MOST = 200_000;
const DETAILS_MOST = 2_000_000;
/** The bytes of a result's line it may still take with a picture in it. */
const LINE_WITH_PICTURE_MOST = 7_000_000;

/**
 * A tool's content as the launcher takes it: a long text's ends, and pictures without their bytes but for the
 * first one of a result (`carry`).
 */
function light(content, carry = false) {
	const cut = (value) =>
		typeof value === "string" && value.length > TEXT_MOST
			? `${value.slice(0, TEXT_MOST / 2)}\n[... left out ...]\n${value.slice(-TEXT_MOST / 2)}`
			: value;
	if (!Array.isArray(content)) return cut(content) ?? [];
	let carried = !carry;
	return content.map((part) => {
		if (part?.type === "text") return { ...part, text: cut(part.text) };
		if (part?.type !== "image") return part;
		if (carried || typeof part.data !== "string" || part.data.length > LINE_WITH_PICTURE_MOST) return { ...part, data: "" };
		carried = true;
		return part;
	});
}

/** One protocol line. The leading LF ends whatever a stray writer left unfinished. */
function send(message) {
	let line;
	try {
		line = JSON.stringify(message);
	} catch (error) {
		line = JSON.stringify({ type: "diagnostic", message: `A value could not be sent: ${text(error)}` });
		if (message.type === "response") send({ type: "response", id: message.id, error: "The result could not be written as JSON." });
	}
	writeOut(`\n${line}\n`);
}
const text = (error) => (error instanceof Error ? error.message : String(error));
const diagnostic = (message, path, chat) => send({ type: "diagnostic", message, path, chat });
// Ended by the launcher, it still says goodbye to what it started: pi's MCP servers are in process groups of their own
// and are ended as this process exits.
process.on("SIGTERM", () => realExit(143));
process.on("uncaughtException", (error) => diagnostic(`An extension threw outside a call: ${text(error)}`));
process.on("unhandledRejection", (error) => diagnostic(`An extension's promise was rejected: ${text(error)}`));

// ---- pi, only what is needed of it (the version is pinned, so its dist files are stable) ----

const piDir = args.pi;
const pi = {};
async function piModule(relative) {
	return import(pathToFileURL(join(piDir, "dist", relative)).href);
}

async function loadPi() {
	const version = JSON.parse(readFileSync(join(piDir, "package.json"), "utf8")).version;
	if (args.expect && version !== args.expect) throw new Error(`pi ${version} is installed, ${args.expect} is needed`);
	pi.loader = await piModule("core/extensions/loader.js");
	pi.runner = await piModule("core/extensions/runner.js");
	pi.sessions = await piModule("core/session-manager.js");
	return version;
}

// ---- requests in flight ----

/** Java's request id → {abort: AbortController, chat}. */
const inFlight = new Map();
/** Calls this side made of Java, by their number. */
const asked = new Map();
/** Dialogs that wait for the user, by their number. */
const dialogs = new Map();
let sequence = 0;

function askJava(parent, chat, method, params) {
	const call = ++sequence;
	return new Promise((resolve, reject) => {
		asked.set(call, { resolve, reject });
		send({ type: "call", call, parent, chat, method, params });
	});
}

// ---- one runner per chat ----

const chats = new Map();

/** The model registry extensions see: nothing in it, and no key ever. */
function emptyModelRegistry() {
	const none = {
		getAll: () => [],
		getAvailable: () => [],
		find: () => undefined,
		findOfType: () => undefined,
		getModelsOfType: () => [],
		getRegisteredProviderIds: () => [],
		getApiKeyAndHeaders: async () => ({ ok: false, error: "The launcher keeps the model's key from extensions." }),
		getApiKeyForProvider: async () => undefined,
		getProviderAuth: async () => undefined,
		getProviderAuthStatus: () => ({ configured: false }),
		hasConfiguredAuth: () => false,
		isUsingOAuth: () => false,
		registerProvider: () => {},
		unregisterProvider: () => {},
		registerVirtualModel: () => {},
		unregisterVirtualModel: () => {},
	};
	return none;
}

const plainTheme = new Proxy(
	{},
	{
		get: (_target, name) => {
			if (name === "fg" || name === "bg") return (_color, value) => value;
			return (value) => value;
		},
	},
);

function uiFor(chat) {
	const fire = (method, fields) => send({ type: "ui", chat: chat.id, method, ...fields });
	const dialog = (method, fields, options, cancelled, pick) =>
		new Promise((resolve) => {
			if (options?.signal?.aborted) return resolve(cancelled);
			const id = ++sequence;
			let timer;
			const done = (value) => {
				if (!dialogs.delete(id)) return;
				clearTimeout(timer);
				options?.signal?.removeEventListener("abort", abandon);
				resolve(value);
			};
			const abandon = () => {
				send({ type: "ui_cancel", ui: id });
				done(cancelled);
			};
			dialogs.set(id, { chat: chat.id, answer: (reply) => done(reply.cancelled ? cancelled : pick(reply)) });
			if (options?.timeout > 0) timer = setTimeout(abandon, options.timeout);
			options?.signal?.addEventListener("abort", abandon, { once: true });
			send({ type: "ui", chat: chat.id, ui: id, method, timeout: options?.timeout, ...fields });
		});
	const value = (reply) => reply.value;
	return {
		select: (title, options, opts) => dialog("select", { title, options }, opts, undefined, value),
		confirm: (title, message, opts) => dialog("confirm", { title, message }, opts, false, (reply) => reply.confirmed === true),
		input: (title, placeholder, opts) => dialog("input", { title, placeholder }, opts, undefined, value),
		editor: (title, prefill) => dialog("editor", { title, prefill }, undefined, undefined, value),
		notify: (message, level) => fire("notify", { message: String(message), level: level ?? "info" }),
		setStatus: (key, status) => fire("setStatus", { key, text: status }),
		setWidget: (key, lines, options) => {
			// Component factories are for the terminal interface.
			if (lines === undefined || Array.isArray(lines)) fire("setWidget", { key, lines, placement: options?.placement });
		},
		setTitle: (title) => fire("setTitle", { title }),
		setEditorText: (value) => fire("setEditorText", { text: value }),
		pasteToEditor: (value) => fire("setEditorText", { text: value }),
		getEditorText: () => "",
		custom: async () => undefined,
		onTerminalInput: () => () => {},
		setWorkingMessage: () => {},
		setWorkingVisible: () => {},
		setWorkingIndicator: () => {},
		setHiddenThinkingLabel: () => {},
		setFooter: () => {},
		setHeader: () => {},
		addAutocompleteProvider: () => {},
		setEditorComponent: () => {},
		getEditorComponent: () => undefined,
		theme: plainTheme,
		getAllThemes: () => [],
		getTheme: () => undefined,
		setTheme: () => ({ success: false, error: "Not available here" }),
		getToolsExpanded: () => false,
		setToolsExpanded: () => {},
	};
}

/** What a session's entries are read through: replaced whole when Java sends the chat again. */
function sessionView(chat) {
	return new Proxy(
		{},
		{
			get: (_target, name) => {
				const value = chat.session[name];
				return typeof value === "function" ? value.bind(chat.session) : value;
			},
		},
	);
}

function loadSession(chat, header, entries) {
	chat.session = pi.sessions.SessionManager.inMemory(chat.cwd, undefined, [header, ...entries]);
}

/** The events somebody in the chat listens to. */
function listened(runner) {
	const names = [
		"session_start", "session_shutdown", "session_before_compact", "session_compact", "session_compact_failed",
		"session_info_changed", "before_agent_start", "agent_start", "agent_end", "agent_before_settle", "agent_settled",
		"turn_start", "turn_end", "message_start", "message_update", "message_end", "tool_execution_start",
		"tool_execution_update", "tool_execution_end", "context", "context_with_system", "before_provider_headers",
		"before_provider_request", "after_provider_response", "provider_stream_event", "model_select",
		"thinking_level_select", "tool_call", "tool_result", "user_bash", "input", "resources_discover",
		"session_before_switch", "session_before_fork", "session_before_tree", "session_tree", "project_trust",
		"cache_warming_decision", "ui_prompt_start", "ui_prompt_end",
	];
	return names.filter((name) => runner.hasHandlers(name));
}

function describe(tool) {
	const definition = tool.definition;
	return {
		name: definition.name,
		label: definition.label,
		description: definition.description ?? "",
		parameters: definition.parameters,
		annotations: definition.annotations,
		exposure: definition.exposure ?? "direct",
		defaultActive: definition.defaultActive !== false,
		guidelines: definition.promptGuidelines,
		path: tool.sourceInfo?.path,
	};
}

/** What the chat's extensions registered, said again only when it changed. */
function register(chat) {
	if (!chat.runner) return;
	const registry = {
		tools: chat.runner.getAllRegisteredTools().map(describe),
		commands: chat.runner.getRegisteredCommands().map((command) => ({
			name: command.invocationName,
			description: command.description ?? "",
			path: command.sourceInfo?.path,
		})),
		events: listened(chat.runner),
	};
	let line;
	try {
		line = JSON.stringify(registry);
	} catch (error) {
		diagnostic(`A tool's definition could not be read: ${text(error)}`, undefined, chat.id);
		return;
	}
	if (line === chat.registered) return;
	chat.registered = line;
	send({ type: "registry", chat: chat.id, ...registry });
}

function allTools(chat) {
	const own = chat.runner.getAllRegisteredTools().map((tool) => ({ ...describe(tool), sourceInfo: tool.sourceInfo }));
	const builtins = (chat.state.builtinTools ?? []).map((tool) => ({
		...tool,
		exposure: "direct",
		sourceInfo: { path: `builtin:${tool.name}`, source: "builtin", scope: "temporary", origin: "top-level" },
	}));
	return [...builtins, ...own];
}

function sanitizedProvider(config) {
	// Data only: no functions, no key, no headers.
	const { apiKey, headers, oauth, streamSimple, refreshModels, ...rest } = config ?? {};
	return JSON.parse(JSON.stringify(rest));
}

function bind(chat) {
	const runner = chat.runner;
	const action = (name, fields) => send({ type: "action", chat: chat.id, action: name, ...fields });
	const contentText = (content) =>
		typeof content === "string" ? content : (content ?? []).filter((part) => part.type === "text").map((part) => part.text).join("\n");
	runner.bindCore(
		{
			sendMessage: (message, options) =>
				action("send_message", {
					message: { customType: message.customType, content: contentText(message.content), display: message.display, details: message.details },
					deliverAs: options?.deliverAs,
					triggerTurn: options?.triggerTurn === true,
				}),
			sendUserMessage: (content, options) => action("send_user_message", { text: contentText(content), deliverAs: options?.deliverAs }),
			appendEntry: (customType, data) => {
				const id = chat.session.appendCustomEntry(customType, data);
				action("append_entry", { entry: chat.session.getEntry(id) });
			},
			appendUsage: () => {},
			setSessionName: (name) => {
				chat.state.sessionName = name;
				action("set_session_name", { name });
			},
			getSessionName: () => chat.state.sessionName || undefined,
			setLabel: (entryId, label) => {
				chat.session.appendLabelChange?.(entryId, label);
			},
			getActiveTools: () => [...(chat.state.activeTools ?? [])],
			getAllTools: () => allTools(chat),
			getSettings: () => ({}),
			setActiveTools: (names) => {
				chat.chose = true;
				const known = new Set(allTools(chat).map((tool) => tool.name));
				chat.state.activeTools = names.filter((name) => known.has(name));
				action("set_active_tools", { names: chat.state.activeTools });
			},
			refreshTools: () => {
				let added = false;
				for (const tool of runner.getAllRegisteredTools()) {
					const name = tool.definition.name;
					if (chat.seenTools.has(name)) continue;
					chat.seenTools.add(name);
					if (tool.definition.defaultActive === false) continue;
					chat.state.activeTools = [...(chat.state.activeTools ?? []), name];
					added = true;
				}
				// Once an extension has chosen the tools, the launcher offers what was chosen: a new one has to be among them.
				if (added && chat.chose) action("set_active_tools", { names: chat.state.activeTools });
				register(chat);
			},
			getCommands: () =>
				runner.getRegisteredCommands().map((command) => ({
					name: command.invocationName,
					description: command.description,
					source: "extension",
					sourceInfo: command.sourceInfo,
				})),
			setModel: async () => false,
			getThinkingLevel: () => "off",
			setThinkingLevel: () => {},
		},
		{
			getModel: () => chat.state.model,
			getScopedModels: () => [],
			isIdle: () => chat.state.idle !== false,
			isProjectTrusted: () => false,
			getSignal: () => chat.signal?.signal,
			abort: () => action("abort", {}),
			hasPendingMessages: () => false,
			shutdown: () => diagnostic("An extension asked the launcher to shut down; it does not.", undefined, chat.id),
			getContextUsage: () => chat.state.contextUsage,
			compact: (options) => {
				chat.compactions.push(options ?? {});
				action("compact", {});
			},
			getSystemPrompt: () => chat.state.systemPrompt ?? "",
			getCallableTools: () => allTools(chat),
			executeTool: async (parentCallId, name, callArgs, options) => {
				const parent = chat.calls.get(parentCallId);
				const toolCall = { type: "toolCall", id: `${parentCallId}/${++sequence}`, name, arguments: callArgs ?? {} };
				const failed = (message) => ({ toolCall, result: { content: [{ type: "text", text: message }], details: {} }, isError: true });
				if (parent === undefined) return failed("The tool that asked has already ended.");
				if (options?.signal?.aborted) return failed("Cancelled.");
				try {
					const reply = await askJava(parent, chat.id, "execute_tool", { parentCallId, callId: toolCall.id, name, args: callArgs ?? {} });
					return { toolCall, result: { content: reply.content, details: reply.details ?? {} }, isError: reply.isError === true };
				} catch (error) {
					return failed(text(error));
				}
			},
		},
		{
			registerProvider: (name, config) => action("register_provider", { name, config: sanitizedProvider(config) }),
			registerNativeProvider: (provider) => action("register_provider", { name: provider.id, config: { native: true } }),
			unregisterProvider: (name) => action("unregister_provider", { name }),
			registerVirtualModel: (model) => action("register_provider", { name: `${model.provider}/${model.id}`, config: { virtual: true } }),
			unregisterVirtualModel: (provider, id) => action("unregister_provider", { name: `${provider}/${id}` }),
		},
	);
	runner.bindCommandContext({
		waitForIdle: async () => {},
		newSession: async () => ({ cancelled: true }),
		fork: async () => ({ cancelled: true }),
		navigateTree: async () => ({ cancelled: true }),
		switchSession: async () => ({ cancelled: true }),
		reload: async () => diagnostic("Reload is not supported; the launcher starts extensions again by itself.", undefined, chat.id),
	});
	runner.setUIContext(uiFor(chat), "rpc");
	runner.onError((error) => diagnostic(`${error.event}: ${error.error}`, error.extensionPath, chat.id));
}

/** The built-in MCP client of pi, over the Assistant's own mcp.json, every server's tools declared. */
async function mcpExtension(chat, path, runtime, bus) {
	const { createMcpExtension } = await piModule("extensions/mcp/index.js");
	const { loadMcpConfig } = await piModule("extensions/mcp/config.js");
	const factory = createMcpExtension({
		loadConfig: () => {
			const loaded = loadMcpConfig({ agentDir: dirname(path), cwd: chat.cwd, projectTrusted: false });
			for (const server of loaded.servers) {
				// There is no codemode and no tool_search here: a tool is declared or it is hidden.
				if (server.config.exposure !== "hidden") server.config = { ...server.config, exposure: "direct" };
				for (const [tool, exposure] of Object.entries(server.config.toolExposure ?? {})) {
					if (exposure !== "hidden") server.config.toolExposure[tool] = "direct";
				}
			}
			return { ...loaded, autoEnableCodemode: false };
		},
		logPath: join(dirname(path), "extension-host", "mcp.log"),
		openUrl: (url) => send({ type: "ui", chat: chat.id, method: "notify", message: `Open to sign in: ${url}`, level: "info" }),
		updateConfig: () => {},
	});
	return pi.loader.loadExtensionFromFactory(factory, chat.cwd, bus, runtime, "<mcp>");
}

async function open(params) {
	const old = chats.get(params.chat);
	if (old) await close(params.chat, "reload");
	const chat = {
		id: params.chat,
		cwd: params.cwd,
		state: params.state ?? {},
		calls: new Map(),
		compactions: [],
		seenTools: new Set(),
		queue: Promise.resolve(),
		registered: "",
	};
	loadSession(chat, params.header, params.entries);
	const runtime = pi.loader.createExtensionRuntime();
	const { createEventBus } = await piModule("core/event-bus.js");
	const bus = createEventBus();
	const loaded = await pi.loader.loadExtensions(params.paths, chat.cwd, bus, runtime);
	const errors = loaded.errors.map((error) => ({ path: error.path, error: error.error }));
	if (params.mcp) {
		try {
			loaded.extensions.push(await mcpExtension(chat, params.mcp, runtime, bus));
		} catch (error) {
			errors.push({ path: params.mcp, error: text(error) });
		}
	}
	chat.runner = new pi.runner.ExtensionRunner(loaded.extensions, runtime, chat.cwd, sessionView(chat), emptyModelRegistry());
	bind(chat);
	chats.set(chat.id, chat);
	for (const tool of chat.runner.getAllRegisteredTools()) chat.seenTools.add(tool.definition.name);
	const given = chat.state.activeTools ?? [];
	chat.state.activeTools = [...given, ...chat.runner.getAllRegisteredTools().filter((t) => t.definition.defaultActive !== false).map((t) => t.definition.name)];
	await within(chat.runner.emit({ type: "session_start", reason: params.entries.length > 0 ? "resume" : "startup" }), HANDLER_MS, "session_start", chat);
	register(chat);
	return { errors };
}

/** {@code work}, but no longer than {@code ms}: a hanging handler is left behind. */
async function within(work, ms, what, chat) {
	let timer;
	try {
		return await Promise.race([
			work,
			new Promise((resolve) => {
				timer = setTimeout(() => {
					diagnostic(`A ${what} handler took longer than ${ms / 1000} s and was left behind.`, undefined, chat.id);
					resolve(undefined);
				}, ms);
			}),
		]);
	} finally {
		clearTimeout(timer);
	}
}

async function close(id, reason) {
	const chat = chats.get(id);
	if (!chat) return {};
	chats.delete(id);
	for (const [ui, dialog] of dialogs) if (dialog.chat === id) dialog.answer({ cancelled: true });
	chat.signal?.abort();
	await within(pi.runner.emitSessionShutdownEvent(chat.runner, { type: "session_shutdown", reason }), HANDLER_MS, "session_shutdown", chat);
	chat.runner.invalidate();
	return {};
}

/** One event, answered with what the handlers came to. */
async function dispatch(chat, event, signal) {
	const runner = chat.runner;
	switch (event.type) {
		case "tool_call": {
			// pi fails safe: a handler that throws blocks the call.
			try {
				const verdict = await runner.emitToolCall(event);
				return { block: verdict?.block === true, reason: verdict?.reason, terminate: verdict?.terminate === true, input: event.input };
			} catch (error) {
				diagnostic(`tool_call: ${text(error)}`, undefined, chat.id);
				return { block: true, reason: `An extension's tool_call hook failed: ${text(error)}` };
			}
		}
		case "tool_result":
			return (await runner.emitToolResult(event)) ?? {};
		case "input": {
			const result = await runner.emitInput(event.text, undefined, event.source ?? "interactive");
			return { action: result.action, text: result.text };
		}
		case "before_agent_start": {
			const options = { forceSystemPrompt: event.systemPrompt, cwd: chat.cwd };
			const result = await runner.emitBeforeAgentStart({ messageType: "user", prompt: event.prompt }, options);
			const made = result.systemPromptOptions;
			let system = made.forceSystemPrompt ?? event.systemPrompt;
			if (system === event.systemPrompt) {
				const added = [made.appendSystemPrompt, ...made.promptGuidelines, ...Object.entries(made.sections).map(([name, body]) => `<${name}>\n${body}\n</${name}>`)];
				system = [system, ...added.filter(Boolean)].join("\n\n");
			}
			return { systemPrompt: system, messages: result.messages };
		}
		// Left as it was, nothing is sent back: a whole chat is a long line.
		case "context": {
			const before = JSON.stringify(event.messages);
			const messages = await runner.emitContext(event.messages);
			return JSON.stringify(messages) === before ? {} : { messages };
		}
		case "before_provider_request": {
			const before = JSON.stringify(event.payload);
			const payload = await runner.emitBeforeProviderRequest(event.payload);
			return JSON.stringify(payload) === before ? {} : { payload };
		}
		case "session_before_compact":
			return (await runner.emit({ ...event, signal })) ?? {};
		case "message_end":
			await runner.emitMessageEnd(event);
			return {};
		default: {
			await runner.emit(event);
			if (event.type === "session_compact") for (const options of chat.compactions.splice(0)) options.onComplete?.(event.compactionEntry);
			return {};
		}
	}
}

/** Events of a chat are handled in the order they came, as pi awaits them. */
function ordered(chat, abort, work) {
	const run = chat.queue.then(() => (abort.signal.aborted ? undefined : work()));
	chat.queue = Promise.race([run, new Promise((resolve) => abort.signal.addEventListener("abort", resolve, { once: true }))]).catch(() => {});
	return run;
}

async function execute(params, abort, id) {
	const chat = chats.get(params.chat);
	const definition = chat?.runner.getToolDefinition(params.name);
	if (!definition) throw new Error(`No extension has a tool named ${params.name}.`);
	const toolArgs = definition.prepareArguments ? definition.prepareArguments(params.args) : params.args;
	chat.calls.set(params.callId, id);
	chat.signal = abort;
	let last = 0;
	let pending;
	const partial = (result) => {
		last = Date.now();
		pending = undefined;
		send({ type: "update", id, content: light(result?.content) });
	};
	let timer;
	const onUpdate = (result) => {
		if (Date.now() - last >= UPDATE_MS) return partial(result);
		pending = result;
		timer ??= setTimeout(() => {
			timer = undefined;
			if (pending) partial(pending);
		}, UPDATE_MS);
	};
	try {
		const context = chat.runner.createToolContext(params.callId, abort.signal);
		const result = await definition.execute(params.callId, toolArgs, abort.signal, onUpdate, context);
		let details = result?.details;
		if (details !== undefined && (JSON.stringify(details)?.length ?? 0) > DETAILS_MOST) {
			details = undefined;
			diagnostic(`The details of ${params.name} are too large to keep.`, undefined, chat.id);
		}
		let content = light(result?.content, true);
		if (Buffer.byteLength(JSON.stringify({ content, details }) ?? "") > LINE_WITH_PICTURE_MOST) content = light(result?.content);
		return {
			content,
			details,
			isError: result?.isError === true,
			terminate: result?.terminate === true,
		};
	} finally {
		clearTimeout(timer);
		chat.calls.delete(params.callId);
	}
}

async function command(params, abort) {
	const chat = chats.get(params.chat);
	const found = chat?.runner.getCommand(params.name);
	if (!found) throw new Error(`No extension has a command named ${params.name}.`);
	chat.signal = abort;
	await found.handler(params.args ?? "", chat.runner.createCommandContext());
	return {};
}

async function handle(message, abort) {
	const params = message.params ?? {};
	const chat = chats.get(params.chat);
	if (chat && params.state) Object.assign(chat.state, params.state);
	switch (message.method) {
		case "open":
			return open(params);
		case "sync":
			if (chat) loadSession(chat, params.header, params.entries);
			return {};
		case "append":
			if (chat) for (const entry of params.entries) {
				if (entry.type === "message") chat.session.appendMessage(entry.message);
			}
			return {};
		case "event": {
			if (!chat) throw new Error("No extensions are open for this chat.");
			chat.signal = abort;
			const limit = message.id === undefined ? HANDLER_MS : undefined;
			const result = await ordered(chat, abort, () =>
				limit ? within(dispatch(chat, params.event, abort.signal), limit, params.event.type, chat) : dispatch(chat, params.event, abort.signal),
			);
			register(chat);
			return result;
		}
		case "execute": {
			const result = await execute(params, abort, message.id);
			register(chats.get(params.chat) ?? {});
			return result;
		}
		case "command": {
			const result = await command(params, abort);
			register(chats.get(params.chat) ?? {});
			return result;
		}
		case "close":
			return close(params.chat, params.reason ?? "quit");
		default:
			throw new Error(`Unknown method ${message.method}`);
	}
}

async function request(message) {
	const abort = new AbortController();
	const answered = message.id !== undefined;
	if (answered) inFlight.set(message.id, abort);
	const work = handle(message, abort);
	const settled = work.then(() => true, () => true);
	const cancelled = new Promise((resolve) => abort.signal.addEventListener("abort", resolve, { once: true })).then(async () => {
		let timer;
		const done = await Promise.race([settled, new Promise((resolve) => (timer = setTimeout(() => resolve(false), CANCEL_MS)))]);
		clearTimeout(timer);
		return { cancelled: true, stillRunning: !done };
	});
	try {
		const outcome = await Promise.race([work.then((result) => ({ result })), cancelled]);
		if (!answered) return;
		if (outcome.cancelled) send({ type: "response", id: message.id, error: "Cancelled.", stillRunning: outcome.stillRunning });
		else send({ type: "response", id: message.id, result: outcome.result ?? {} });
	} catch (error) {
		if (answered) send({ type: "response", id: message.id, error: text(error) });
		else diagnostic(`${message.method}: ${text(error)}`, undefined, message.params?.chat);
	} finally {
		inFlight.delete(message.id);
	}
}

async function receive(line) {
	let message;
	try {
		message = JSON.parse(line);
	} catch {
		diagnostic("A line that is not JSON was sent to the extension host.");
		return;
	}
	switch (message.type) {
		case "request":
			await request(message);
			return;
		case "cancel":
			inFlight.get(message.id)?.abort();
			return;
		case "reply": {
			const waiting = asked.get(message.call);
			asked.delete(message.call);
			if (message.error) waiting?.reject(new Error(message.error));
			else waiting?.resolve(message.result);
			return;
		}
		case "ui_response":
			dialogs.get(message.ui)?.answer(message);
			return;
		case "shutdown":
			await Promise.all([...chats.keys()].map((id) => close(id, "quit")));
			realExit(0);
	}
}

async function main() {
	let version;
	try {
		version = await loadPi();
	} catch (error) {
		send({ type: "ready", protocol: PROTOCOL, error: text(error) });
		setTimeout(() => realExit(1), 50);
		return;
	}
	send({ type: "ready", protocol: PROTOCOL, pi: version, node: process.version });
	let buffer = "";
	input.setEncoding("utf8");
	input.on("data", (chunk) => {
		let from = 0;
		for (let end = chunk.indexOf("\n"); end >= 0; end = chunk.indexOf("\n", from)) {
			const line = buffer + chunk.slice(from, end);
			buffer = "";
			from = end + 1;
			if (line) receive(line).catch((error) => diagnostic(text(error)));
		}
		buffer += chunk.slice(from);
	});
	// The launcher is gone: so is the reason to be here.
	input.on("end", () => realExit(0));
	input.on("error", () => realExit(1));
}

await main();
