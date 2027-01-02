# LauncherCtl API (Local AI Endpoint)

## Overview
<!-- asked: how do i start the launcherctl api server | the local ai endpoint is not responding | launcherctl endpoint -->
LauncherCtl is a localhost HTTP server that exposes an OpenAI- and Ollama-compatible inference endpoint, model management for the On-device AI runtime (`tai` internal code prefix), the routes that list and launch apps, the Workspace, window and pane routes that let a program open and drive terminal panes of its own, the signal routes (a notification, progress, the clipboard) for a process that has no terminal to write the matching escape sequence into, and the opt-in notification history routes. It is not a general device-control or agent bridge.

- Server: in app process, isolated from native model work which runs in `:tai_runtime`.
- Bind mode: `localhost` (default, `127.0.0.1`) or opt-in `lan` (`0.0.0.0`).
- Auth: bearer token from `~/.launcherctl/token`, or `X-Api-Key: <token>` header. The token can be made optional for localhost (see [Auth](#auth)).
- Endpoint URL: `~/.launcherctl/endpoint`.
- CLIs: `$PREFIX/bin/tai` for local AI and `$PREFIX/bin/launcherctl` for everything else here. The launcher app installs both when `TermuxActivity` starts. The shell commands one by one: [launcherctl](LauncherCtl.md).
- Removed helpers: `launcherctl-mcp` and `launcher-restart` are no longer installed and are deleted on upgrade.

`tai` uses this authenticated server for the local On-device AI endpoint; native AI runtime work is isolated in `:tai_runtime`.

## Files and Components
<!-- asked: how do i find my launcherctl token file | the endpoint file is missing after reboot | launcherctl config folder -->

- Server implementation:
  - `app/src/main/java/com/termux/launcherctl/LauncherCtlApiServer.java`
- App startup wiring:
  - `app/src/main/java/com/termux/app/TermuxActivity.java`
- Manifest service entry:
  - `app/src/main/AndroidManifest.xml`

Runtime files under `$HOME/.launcherctl`:

- `token`: API bearer token.
- `endpoint`: local base URL (`http://127.0.0.1:<port>`).

On-device AI model packages live under app-private model storage, not under `~/.launcherctl`.

## Discovery
<!-- asked: how do i find my api endpoint address | i opened the launcher but no endpoint file was created | endpoint url file -->

Read the active endpoint and token from the two files the app writes on startup:

```sh
BASE=$(sed -n '1p' ~/.launcherctl/endpoint)   # e.g. http://127.0.0.1:41237
TOKEN=$(cat ~/.launcherctl/token)
```

The first line of `~/.launcherctl/endpoint` is the active base URL. OpenAI-compatible clients expect `/v1` appended; Ollama-compatible clients use the base address as-is.

If the files are missing, open Trmx Launcher once so the server starts and writes them.

## Auth
<!-- asked: how do i send my api bearer token | my api key is being rejected by the server | bearer token header -->

Authentication uses a bearer token. Send it with either header:

- `Authorization: Bearer <token>`
- `X-Api-Key: <token>`

The token is a startup-generated random secret stored owner-only at `~/.launcherctl/token`. Comparison is constant-time.

### Token-optional toggle (localhost only)
<!-- asked: how do i turn off the api token requirement | lan access turns itself off after twelve hours | require api token -->

A setting **Require API token** (default **on**) lives in **Settings → AI → Advanced → Local API**, beside **LAN access** (whose summary says it "turns itself off after 12 hours"). When turned **off**, requests from localhost need no token — any placeholder API key (or none) works. This is convenient for local CLI clients that cannot easily read the token file.

- `GET /` and `OPTIONS` never require auth, regardless of the toggle.
- **LAN bind mode always requires the token**, no matter the toggle state. Anyone who can reach a LAN-exposed endpoint and does not present the token gets `401`.

Rotate the token with `POST /v1/auth/rotate`, which rewrites `~/.launcherctl/token` and `~/.launcherctl/endpoint`.

## CORS, Host checks, and Health
<!-- asked: how do i check if the api server is healthy | i get a forbidden origin error from my browser | ollama is running -->

Browser clients are accepted only when the page itself came from loopback. A request carrying an
`Origin` header is served — and granted CORS by echoing that origin back — only if the origin host is
`localhost`, `127.0.0.0/8`, or `::1`; any other origin gets `403 forbidden_origin`, token or no token.
Requests with no `Origin` at all (curl, the OpenAI SDKs, the shell helpers) are unaffected: the bearer
token governs those.

The `Host` header must name an address the server actually bound — a literal IP, or `localhost`. A
request naming any other hostname gets `403 forbidden_host`. This is what stops DNS rebinding, where a
remote page points its own hostname at `127.0.0.1` so the browser treats the API as same-origin.

- `GET /` — returns `Ollama is running` with HTTP 200. No auth. Used by clients to detect a live Ollama-compatible server.
- `OPTIONS` — CORS preflight. No auth, but subject to the origin and host checks above.

## Endpoint Reference
<!-- asked: how do i see all available api routes | i cannot find a route to restart the launcher | api route list -->

The complete route surface is below. Besides the On-device AI routes there are app launch, the command palette's actions, the terminals by name, the web page of an agent's chat, the pane and window routes, the on-screen keyboard, the three signal routes (notification, progress, clipboard), the notification history routes, the device routes (vibrate, torch, battery, volume, toast, wallpaper), a picture of a place, agent status, the display's GPU probe and the media helper's reports. There are no resource, event, MCP or restart routes.

### Health and discovery
<!-- asked: how do i test that the server is reachable | the health check endpoint returns an error | server health check -->

| Method | Path | Auth | Purpose |
| --- | --- | :---: | --- |
| GET | `/` | no | Health check, body `Ollama is running` |
| OPTIONS | any | no | CORS preflight |

### App launch
<!-- asked: how do i launch an app through the api | my app launch query returned ambiguous matches | launch app by name -->

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/apps/launch` | Match and launch one app from the launcher's app catalog |

The request body contains one non-empty query:

```json
{"query":"maps"}
```

The query may be an app label, package name, activity name, or partial match. Exact package,
activity, and stable-id matches rank first. Exact labels rank next, followed by prefix and
substring matches. The best unique match launches and returns HTTP 200:

```json
{
  "ok": true,
  "query": "maps",
  "label": "Maps",
  "packageName": "com.example.maps",
  "activityName": "com.example.maps.MainActivity",
  "stableId": "com.example.maps/com.example.maps.MainActivity#user=0",
  "userId": 0,
  "clonedProfile": false
}
```

No match returns HTTP 404 with error code `not_found`. Several matches tied at the best rank return
HTTP 409 with error code `ambiguous` and a `candidates` array containing up to eight app records.
An empty query returns HTTP 400 with `bad_request`. A matched app that Android cannot start returns
HTTP 500 with `launch_failed`.

A query that matches a Linux (X11) desktop app runs it on the embedded display instead of starting
an Android component; the display starts first if it was off. This route never goes through the
terminal action dispatcher, so it does not need the launcher in the foreground either, and the X
server and any apps already running on it keep going whether or not the terminal is on screen — the
display's rendering surface simply detaches while the display's window is not on screen and
reattaches on its own once it is again.

The route allows 30 requests per minute. The installed shell client reads the endpoint and bearer
token from `~/.launcherctl`, then sends this request:

```sh
launcherctl launch maps
launcherctl launch com.example.maps
```

`GET /v1/apps` lists the apps of the app drawer, Linux apps included:
`{"ok": true, "apps": [{"label", "id", "packageName", "activityName", "clonedProfile"}]}`. `id` is what the
launch route takes to open just that one: the package, or the app's stable id where several have the
same package. `?query=` keeps the apps with every word of it in their name or package, and
`?format=text` answers one line per app, `label TAB id`. 60 requests a minute.

### Terminals by name
<!-- asked: run a command through the api and get its exit code | terminals by name api | v1 terminals -->

Commands in terminals that a program calls by a name of its own choice. `launcherctl run`, `start`, `status`,
`read`, `wait`, `send`, `stop` and `show` are these routes.

| Method | Path | Body | Purpose |
| --- | --- | --- | --- |
| GET | `/v1/terminals` | | The caller's terminals, and what the user looks at |
| POST | `/v1/terminals/{name}/run` | `command`, `cwd`, `timeout_ms` | Run a command there and wait for it |
| POST | `/v1/terminals/{name}/start` | `command`, `cwd` | The same without waiting |
| POST | `/v1/terminals/{name}/wait` | `for`, `timeout_ms` | Wait until the command has ended, or printed a text |
| POST | `/v1/terminals/{name}/read` | `lines` | What the last command printed |
| POST | `/v1/terminals/{name}/send` | `text` or `key` | Type at the program that runs there |
| POST | `/v1/terminals/{name}/stop` | | End it and close the terminal |
| POST | `/v1/terminals/{name}/show` | | Bring the terminal in front, or the Workspace of that number or name |

Every route takes a `caller`, in the body or the query: the id of the pane the program runs in, or a name of
its own. Terminals belong to their caller, and no caller sees those of another. `command` is an argv array, or
one string for the shell. `timeout_ms` is 60000 by default and at most 600000.

The answer to `run`, `start` and `wait` has the command's `output`, its `state` (`ended`, `running`, `asks`,
`closed`), and `exit` once it has ended, null when the shell gives none:

```json
{"ok": true, "name": "tests", "state": "ended", "output": "2 failed", "note": "exit 2 after 14 s",
 "exit": 2, "seconds": 14.2}
```

With `"format": "text"` the answer is the output, then one last line: the exit code for the shell, a space and
the note. Of the refusals, `busy` (409) says that a command still runs in that terminal, `no_such_terminal` (404)
that the caller has none of that name, and `too_many_terminals` (409) that the launcher runs as many as it can.
At most 12 of these requests are answered at once, those that wait included.

`POST /v1/ask` is where `launcherctl` says what it is about to do when the Assistant runs it: its words, each
with a NUL behind it, as the body, with `caller` and `cwd` in the query. It answers `{"ok": true}` when it may go
on, once the user has agreed where the Assistant has to ask, and 403 `not_allowed` when not. For any other caller
it answers at once.

### A web page for an agent's chat
<!-- asked: browser api for agents | v1 browser | let claude code open a web page through the api -->

`POST /v1/browser` does one step on the web page of a chat, for the coding agent that answers in it on the
[Assistant page](On_Device_AI.md#chat-with-claude-code-codex-opencode-or-pi). `chat` says which chat it is: the value of
`$LAUNCHERCTL_CHAT`, which only programs of that chat are given. `launcherctl browser` is this route, and
`launcherctl browser --help` says what each step does. The body has the `action` (`open`, `look`, `click`, `type`, `choose`,
`enter`, `scroll`, `back`, `wait`, `picture`, `answer`, `use`, `show`, `close`) and what that takes: `url` and `mine`; `find`
and `part`; `element`, `what`, `text`, `option`; `to`; `seconds`; `yes`; `name` and `args`; `why`; and `does` for what comes of it.

The answer comes once the step is done, and once the user has agreed where they are asked. It has the page as `text`, and
the path of a `picture`. With `"format": "text"` it is the text, then one last line with the exit code. The refusals are
`no_chat` (404) without a `chat` that is being answered in, `switched_off` (409), and `not_done` (409) with the reason.

### Workspaces, windows and panes
<!-- asked: how do i open a new terminal pane from a script | i get activity not running when trying to use panes | terminal pane api -->

A **Workspace** is a numbered screen, a row of windows. A **window** is one screenful of panes. A **pane** is
one terminal or Linux app. With these routes a program — a coding agent, the Assistant, a build — opens
panes of its own to show its work in, and drives them whether or not anyone is looking.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/workspaces` | The Workspaces |
| POST | `/v1/workspaces/{number or name}/focus` | Go to one |
| POST | `/v1/workspaces/{number or name}/name` | Name it: `{"name": "notes"}`, or `""` for no name |
| GET | `/v1/panes`, `/v1/windows` | Every window of every Workspace, with its panes |
| POST | `/v1/panes` | Open a pane beside another |
| POST | `/v1/windows` | Open a pane in a window of its own |
| GET | `/v1/panes/{id}` | One pane, and its window |
| POST | `/v1/panes/{id}/focus` | Go to the pane |
| POST | `/v1/panes/{id}/resize` | Resize it |
| POST | `/v1/panes/{id}/write` | Type into it (own panes only) |
| GET | `/v1/panes/{id}/text` | Read its last lines (own panes only) |
| POST | `/v1/panes/{id}/wait` | Wait until it shows a text (own panes only) |
| POST | `/v1/panes/{id}/close` | Close it (own panes only) |
| POST | `/v1/panes/{id}/text-field` | A text field in the pane's program took or lost the focus |
| POST | `/v1/windows/{id}/focus` | Go to a window |
| POST | `/v1/windows/{id}/close` | Close a window (all of its panes your own) |

**Ownership is the security boundary.** A pane opened here belongs to the API. `write`, `text`, `wait` and
`close` answer 403 `not_owned` for any other, which includes every shell the user opened. Listing, focus
and resize work on all panes. While **Let programs and agents control panes** is off, every route here
answers 403 `panes_api_disabled`.

**Ids.** A pane that runs a terminal has an `id`, a long text that is never used again, and every pane has a
`number`. `{id}` takes either. A window's `id` is the lowest number among its panes, and `{id}` of a window
also takes the id or number of any pane in it. A Workspace is named by its number as the user sees it, or
by its name, in any case and percent-encoded. Numbers move when an earlier Workspace closes.

**Background.** The launcher needs to be running, not in front. 409 `activity_not_running` means it is not
running at all.

`POST /v1/panes` and `POST /v1/windows` take a JSON object, every field optional:

```json
{"command": ["kitten", "icat", "out.png"], "cwd": "/data/data/com.termux/files/home/proj",
 "title": "preview", "focus": false, "direction": "down", "size": 0.3, "tag": "claude-code"}
```

- `command` — an argv array, or a string that is run through `sh -c`. Without it, a plain shell. It runs
  through the user's login shell, so their `PATH` applies.
- `keep` — whether the shell stays when the command ends. The default is `true` for a pane and `false` for a
  window, which closes with its command.
- `cwd` — the folder it starts in: by default that of the pane it starts from, else the home folder.
  `launcherctl` sends the folder it runs in.
- `title` — the pane's name, shown in its title bar.
- `focus` — `true` goes to the new pane; `false` leaves the user where they are, with their focus and a
  pane in full screen as they were. The default is `true`, and `false` for a program without a pane.
- `from` — the pane it starts from: a new pane splits it, a new window stands right of its window. An
  unknown one is 404 `pane_not_found`.
- `caller` — who is asking: the id of the pane the program runs in, or any name for a program with none.
  It is what `from` defaults to when it is a pane in a Workspace; one that has gone counts as none given. What a
  caller without a pane opens goes to the Workspace of the last pane it opened, and to a new one the first
  time; the Assistant's own terminal counts as its chat. `launcherctl` sends `$TERMUX_LAUNCHER_PANE`, else
  `$LAUNCHERCTL_CALLER`. Without `from` and `caller`
  a pane starts from the focused one.
- `workspace` — open it there instead: a number (404 `workspace_not_found` when there is none), `"new"`, or a
  name; a name there is none of makes a Workspace called so.
- `tag` — a label the list reports back.
- `print` — `"id"` answers a successful open with the new pane's id alone, one line of `text/plain`. A
  refusal is JSON either way, so check the status before using the body as an id.

For a pane only:

- `direction` — `right`, `left`, `down` or `up`; by default across the longer side.
- `size` — its part of the room, 0.1 to 0.9, by default half. Or `columns` or `rows`, one of the three. A
  size that would leave either pane too small stops at the least one.

A pane that has no room beside the one it starts from gets a window of its own, and so does one that
starts from a floating or minimised pane when the window in view is full. The answer says where it went:

```json
{"ok": true, "id": "6d3f…", "number": 12, "windowId": 9, "workspace": 2, "workspaceName": "notes",
 "pane": {…}}
```

409 `pane_open_failed` or `window_open_failed` means no terminal could start: the most the launcher runs
are open, or it is not ready yet, as `message` says.

A pane's record:

```json
{"id": "6d3f…", "number": 12, "kind": "shell", "name": "preview", "window": 9, "workspace": 2,
 "focused": false, "visible": true, "floating": false,
 "geometry": {"left": 0, "top": 24, "columns": 80, "rows": 24},
 "title": "~/proj", "cwd": "/data/data/com.termux/files/home/proj", "pid": 12345, "running": true,
 "columns": 78, "rows": 22,
 "agent": {"tag": "claude-code", "command": ["kitten", "icat", "out.png"], "openedAt": 1756569600000}}
```

`kind` is `shell`, `linux_app` or `display`. A pane without a terminal has `"id": null` and ends at
`geometry`: a Linux app, the display, or a shell nobody has gone to since the app started again, which starts
once someone does. `workspace` is `null` for one on Home or the display. `geometry` is the pane's place in its
window in cells, frames and title bars counted, and `null` for a pane that floats; `columns` and `rows` are
what the terminal itself has, which follows a moment after an open or a resize. `agent` is `null` for a pane the API did not open, and for every pane
that was there before the app started again. Where the panes fold into tabs, `geometry` is the place each
takes side by side.

`GET /v1/panes` answers `{"ok": true, "front": "Workspace 2", "windows": […], "activePane": "6d3f…",
"features": […]}`. `front` is what the person is looking at: a Workspace, `Home page 1`, `Display` or
`Assistant`. A window's entry:

```json
{"index": 0, "id": 9, "name": "preview", "workspace": 2, "workspaceName": "notes", "place": "Workspace 2",
 "current": true, "floating": false, "focusedPane": "6d3f…", "owned": false, "panes": […]}
```

`place` is `Workspace N`, `Home page N` or `Display`. A floating or minimised pane, and one on Home, is a
window of its own. `owned` says that every pane in it was opened here. `features` names what this
launcher's routes can do, for a caller that may meet an older one: `placement`, `resize`, `geometry`,
`windows`, `info`, `wait`, `print-id`, and `workspaces` for what this page says of Workspaces, `number`,
`caller`, `keep` and `format=text`.

`GET /v1/panes/{id}` answers `{"ok": true, "pane": {…}, "window": {…}}` for any pane. A program finds its own
with `$TERMUX_LAUNCHER_PANE`.

`GET /v1/workspaces` answers `{"ok": true, "front": "Workspace 2", "workspaces": [{"number": 2, "name":
"notes", "current": true, "windows": 1, "panes": 2}]}`, or with `?format=text` one line for each, `number TAB
name TAB windows TAB panes`, and `TAB current` for the one in front. `focus` and `name` answer
`{"ok": true, "workspace": {…}}`.

`resize` takes one of `{"size": 0.7}` (0.1 to 0.9, of the room the pane shares with its neighbour),
`{"columns": 60}` or `{"rows": 12}`, and answers the pane. 409 `no_split` means nothing stands beside it, or
above or below it, to give or take the room; 409 `pane_not_tiled` that it floats, is minimised or is the
display.

`write` takes `{"text": "…", "enter": true}`, at most 16 KiB a call (413 `text_too_long`); `enter` presses Enter
after the text. 409 `pane_not_running` means its shell has ended, and 409 `no_terminal` that the pane runs a
Linux app.

`text` takes `?lines=` from 1 to 500, 60 by default, and answers `{"ok": true, "id": "…", "text": "…",
"running": true}`, or just the lines with `&format=text`.

`wait` holds the request until one of the pane's last lines contains a text or matches a regular expression:

```json
{"match": "tests passed", "timeout_ms": 120000, "lines": 60}
```

- `match` — a literal text, or `regex` — a Java regular expression, matched against each line on
  its own (so `^` and `$` are the line's ends). Exactly one of the two.
- `timeout_ms` — 0 to 300000, default 30000. 0 looks once.
- `lines` — how many of the last lines to search, as for `text`.

The text already in the pane is searched first, so output that came before the wait counts; after that the
pane is looked at four times a second. A match answers `{"ok": true, "matched": true, "id": "…", "text":
"<the newest matching line>", "running": true}`. No match in time is 408 `timeout`. It does not mean the
command did not run, only that the text did not show up: read the pane before running anything again.
When the shell ends or the pane closes before a match, the answer is 409 `pane_not_running`. At most four
waits run at once; a fifth is 429 `too_many_waits`. A client must allow the request to take as long as
`timeout_ms`.

`close` answers `{"ok": true, "id": "…", "closed": true}`, for a window with its `id` and how many `panes` it
closed. 409 `not_closed` means the pane is still there.

`text-field` takes `{"focused": true}` or `{"focused": false}` and answers
`{"ok": true, "action": "raised"|"lowered"|"none"}`: a program that draws its own text fields in a
pane (a web browser) says when one took or lost focus, and the launcher's keyboard follows, as it
does for a text field in a Linux app. It works on any pane, owned or not, because it only moves the
keyboard, and only for the pane that is focused and on screen; any other answers `none`.
`focused: true` raises the keyboard when "Auto keyboard" is on and the keyboard is not already up.
`focused: false` lowers it one main-thread turn later, only if a field raised it and nobody raised or
lowered it by hand since, so a blur followed at once by a focus does not flicker. Focus moving to
another pane, the pane being hidden, or its shell ending forgets the field without lowering.

Rate limits per minute: opening 30; going to a pane, window or Workspace and resizing 120; closing and
naming 60; the rest 240.

```sh
id=$(launcherctl pane open --print-id --title tests --no-focus)
launcherctl pane write "$id" --enter 'make test'
launcherctl pane wait "$id" --regex 'passed|failed' --timeout 120000
launcherctl pane read "$id" --lines 40 --text
launcherctl pane close "$id"
```

### Command palette actions
<!-- asked: how do i go to a workspace over the api | actions run answers needs_user | list launcher actions -->

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/actions` | The actions a script may run, one per line: id, name and arguments, tab-separated. `?format=json` adds each one's description and argument schema |
| POST | `/v1/actions/run` | Run one: `{"id": "workspace.go.2", "arguments": {}}` |

Running an action does what picking it in the command palette does. 403 `needs_user` means the
action is not open to scripts: closing, pasting, copying, sharing, dictation, and new panes
and windows, which the pane and window routes open; 404
`no_action` means there is no such id, which includes the pane routes' own tools. An action that moves
the screen answers 409 `activity_not_running` while the launcher is not on screen. Rate limits: 60 a
minute for the list, 240 for running.

### The on-screen keyboard
<!-- asked: how do i show the on screen keyboard from a script | the keyboard will not appear even though i called show | show keyboard -->

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/keyboard/show` | Raise the in-app keyboard |
| POST | `/v1/keyboard/hide` | Put the in-app keyboard down |

Both take `{"source": "manual"}` (the default) or `{"source": "focus"}`. `manual` is the user
asking. `focus` says a text field took focus, which is a signal rather than an order: on the
Display place it goes through the same rules a tap there does — see
[The keyboard follows text fields](X11_Display.md#the-keyboard-follows-text-fields) — and
elsewhere it simply opens or closes the keyboard. Both put something on a screen, so a stopped
launcher answers 409 `activity_not_running`; 409 `unavailable` means the in-app keyboard is off.
If the user has switched the keyboard off with `keyboard.toggle_enabled`, a `manual` show turns it
back on, while a `focus` show is ignored and answers 409 `unavailable`.
Rate limit: 240 a minute each.

`hide` also takes `{"hold": true}`: the calling session keeps the keyboard down until it calls
`show` itself, instead of just for this one call. If that session ends first, the launcher shows
the keyboard again on its own — nothing is ever left stuck down. A full-screen program that wants
the keyboard out of its way while it runs (tlstore-ui) asks for a hold.

```sh
launcherctl keyboard show --source focus
launcherctl keyboard hide --source focus
launcherctl keyboard show          # source=manual
launcherctl keyboard hide --hold   # keep it down until this session shows it again or ends
```

### Notifications, progress and the clipboard
<!-- asked: how do i send a notification without a terminal window | my clipboard write did not show up on the phone | notification progress clipboard -->

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/notify` | A message in the phone's notification shade — what `OSC 99` sends |
| POST | `/v1/progress` | How far a pane's command has got — what `OSC 9;4` sets. An error marks the pane as needing you; no ring is drawn in 2.0 |
| POST | `/v1/clipboard` | Put text on the Android clipboard — what an `OSC 52` write does |
| GET | `/v1/clipboard` | Read the Android clipboard — what an `OSC 52` query answers |

A program that has a terminal sends these things as escape sequences and needs none of this. These
routes exist for a process that does not: a coding agent's tool runner is typically a service
parented to init with stdin on `/dev/null`, so nothing it prints can reach any terminal. Each route
runs the very same code its escape sequence does — the app has one implementation per signal
(`ShellSignals`), and the OSC handlers and these routes both call it — so a notification posted
either way is indistinguishable, and progress and the clipboard follow the same rules.

**Attribution.** None of these needs a pane id. The body's optional `pane` names the pane the
signal belongs to (the pane an error marks, the pane a tapped notification returns
to); without it the signal goes to the current pane. The shell client fills `pane` from
`$TERMUX_LAUNCHER_PANE` when that is set, so from an ordinary shell the result is exactly what the
escape sequence would have done; in an environment without it (opencode's tool runner) the current
pane is a sensible default. An unknown `pane` is HTTP 404 `pane_not_found`; no pane at all (no
session) is HTTP 409 `no_session`.

**Background.** Like the pane routes, these only need the launcher to be *running*, not on screen:
`activity_not_running` (409) means the process is gone. A notification sent while the user is in
another app is precisely the case the shade is for; a progress report is kept with the
pane until the terminal is next seen. A clipboard read is the exception, see below.

`POST /v1/notify` takes:

```json
{"title": "Build", "body": "42 tests passed", "id": "build", "urgency": "normal", "pane": "6d3f…"}
```

- `body` — the message; required unless `title` is given. Multi-line is fine.
- `title` — optional headline. As with `OSC 99`, a message with only a body uses it as the headline.
- `id` — optional name (up to 256 characters): sending the same name again replaces the earlier
  message instead of stacking another one.
- `urgency` — `low` (silent), `normal` (default), or `critical` (the urgent channel); the
  protocol's `0`/`1`/`2` are accepted too.

Answers `{"ok": true, "pane": "…", "id": "build", "shown": true}`. `shown` is false when nothing
reached the user: the launcher's notifications are turned off and it is not on screen either.
Rate limit: 60 a minute.

`POST /v1/progress` takes:

```json
{"state": "normal", "percent": 42, "pane": "6d3f…"}
```

- `state` — `clear`, `normal`, `error`, `indeterminate` or `paused` (`0`–`4` in `OSC 9;4` terms).
  May be omitted when `percent` is given, which means `normal`.
- `percent` — 0–100. Optional for `normal`, `error` and `paused`, in which case the pane keeps its
  last value, as the escape does.

Answers `{"ok": true, "pane": "…", "state": "normal", "percent": 42}`. A pane whose terminal has not
started yet is 409 `pane_not_ready`. Rate limit: 600 a minute, the same as agent status reports,
since a build prints a percentage often.

`POST /v1/clipboard` takes `{"text": "…"}` and answers `{"ok": true, "length": 12}`. The clipboard
holds 102,400 characters: of a longer text it gets the start, `length` says how much, and the answer
has `"truncated": true`.
`GET /v1/clipboard` answers `{"ok": true, "text": "…"}` (`""` when the clipboard holds no text).

The clipboard is the one place a signal can *take* something from the user or replace what they
just copied, so both directions follow the rules an `OSC 52` write and query already follow, and
answer with their own codes rather than a generic one:

- Writing works whether or not the launcher is on screen, as Termux:API's `termux-clipboard-set`
  always has: a script started from another app's foreground is asking on purpose. An `OSC 52`
  write from a pane keeps the on-screen rule, since any program printing to a pane can emit one.
- Reading needs the launcher on screen. Off screen, `GET /v1/clipboard` answers 409
  `launcher_not_visible` — Android only lets the focused app read the clipboard anyway.
- Reading also needs **Settings → Workspace → Clipboard & compatibility → Let programs read the clipboard** (on by default), the
  same switch that gates `OSC 52` queries. Off, `GET /v1/clipboard` is 403 `clipboard_read_disabled`.

There is no separate clipboard history to keep in step: the Android clipboard is the one clipboard
here, and the in-app keyboard's paste key, the terminal's own paste, the Linux display and every
other app all read it. Rate limit: 60 a minute each way.

The shell client wraps all of this:

```sh
launcherctl notify [--title T] [--id ID] [--urgency low|normal|critical] [--pane ID] <body>
printf 'line one\nline two' | launcherctl notify --title Report      # body from stdin
launcherctl progress 42            # normal, 42 %
launcherctl progress error         # keeps the last percentage
launcherctl progress indeterminate
launcherctl progress clear         # always clear when the work is done
launcherctl progress 70 --pane "$id"
launcherctl clipboard copy 'some text'
git diff | launcherctl clipboard copy
launcherctl clipboard paste        # {"ok":true,"text":"…"}
```

`POST /v1/notify` also takes `{"close": "build"}` in place of a body: it takes down the message
with that id, as `OSC 99`'s `p=close` does, and answers `{"ok": true, "pane": "…", "id": "build",
"closed": true}` (the same answer whether or not the message was still up). Shell:
`launcherctl notify --close ID [--pane ID]`.

### Notification history
<!-- asked: how do i view my saved notification history | no notifications are being recorded for my apps | notification history log -->

A per-app log of notifications that a process in the shell can query: an agent asked to "make a
task list from my work email notifications over the last week" runs one command. It is **opt-in
per app** and off until the user picks apps in the launcher's settings (the string set
`app_notification_history_packages`); notification access alone records nothing. Only apps in that
set are written, and a notification from any other app is never stored.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/notifications` | Recorded messages, newest first |
| GET | `/v1/notifications/apps` | Recorded apps with counts and last-seen time |
| GET | `/v1/notifications/active` | What is in the shade now, for enabled apps only |
| POST | `/v1/notifications/clear` | Delete recorded rows, all or one app's |

`GET /v1/notifications` takes these query parameters, all optional:

| Parameter | Meaning |
| --- | --- |
| `app` | A package name, or part of the app's name (case-insensitive) |
| `since`, `until` | `90m`, `12h`, `7d`, `2w` (counted back from now), an ISO date or date-time, or epoch milliseconds. A bare `until` date includes that whole day |
| `query` | Text to look for in title, text, sender, conversation and app name |
| `limit` | 1 to 1000, default 100 |
| `format` | `text` for one line per message instead of JSON |

The JSON answer is `{"ok": true, "count": N, "notifications": [...]}`; each row has `time` (ms),
`timeIso`, `package`, `app`, `conversation`, `title`, `sender`, `text`, `subText`, `category`,
`channel`, `key`, `postTime` and `removedTime` (null while it is in the shade). `/apps` answers
`{"apps": [{"package", "app", "count", "lastSeen", "lastSeenIso"}]}`. `/clear` takes an optional
`{"app": "..."}` (or `?app=`) and answers `{"ok": true, "removed": N}`. A bad `since`, `until` or
`limit` is a `400 bad_request` that says what it could not read.

Every read answers with a `hint` when there is nothing to read for a reason the caller can fix:
notification access is not granted, or no app is enabled. With `format=text` the hint is a first
line starting `# `.

```sh
launcherctl notifications --app "Work Mail" --since 7d
launcherctl notifications --since 2026-09-21 --until 2026-09-28 --query invoice --limit 50
launcherctl notifications --json --app com.google.android.gm
launcherctl notifications apps
launcherctl notifications active
launcherctl notifications clear --app com.google.android.gm
```

The text form is one line per message, `time · app · title — text`:

```
2026-09-28 14:03 · Work Mail · Ann — Invoice due Friday
2026-09-28 13:00 · Chat · Project · Ben: on my way
```

What is recorded, and what is not:

- One row per distinct message. An InboxStyle bundle (Gmail, Outlook) becomes a row per line and a
  MessagingStyle chat a row per message with its sender and time, all sharing the notification's
  key. The app label, conversation title, category and channel id are kept.
- Skipped as noise: ongoing and foreground-service notifications, progress bars, media controls, and
  group summaries (a summary is dropped when its children are in the shade or when it only counts).
- An identical re-post of the same notification is one row. Removal from the shade sets
  `removedTime` on the existing rows; it never adds a row.
- Rows are pruned by age (`app_notification_history_retention_days`, 1 to 365, default 30), when
  something is written and at most once an hour.
- Codes are masked at write time while `app_notification_history_mask_codes` is on (the default): a
  4-8 digit run next to a word like code, OTP, verification, passcode, one-time or PIN, in the app's
  languages or Arabic, is stored as `••••••`.

The history lives in `~/.launcherctl/launcher.db`, readable by anything running as the app's user;
that is why it is opt-in per app. The older `notifications.jsonl` mirror is gone and is deleted
the first time the new store opens.

### POST /v1/layout
<!-- asked: how do i change the home screen layout through the api | my layout update was rejected as invalid | set home layout -->

One layout document (ADR 0020). Body `{"op":"get","kind":"home"}` answers
`{"ok":true,"kind":"home","layout":{...}}`. Body `{"op":"set","kind":"home","layout":{...}}`
validates the document and writes it whole, then re-dresses the live chrome. `set` replaces the
document: fields left out fall back to their defaults. A known field whose value the launcher
cannot read (a bad placement edge, `icon_size` not s/m/l/xl, a negative
`*_order`, a size outside its range) answers 400 `invalid_layout` with the field named and the
stored document unchanged; fields this build does not know are accepted. An unknown kind
answers 400 `bad_kind`. Kinds:
`home`, `terminal`, `sizes`; `display` is accepted and is the Terminal's
document.

Body `{"op":"picture","place":"home","files":["bar.home.row.1 = search"]}` draws `place` with what `files` say and puts
nothing on. `place` is one of [`/v1/screenshot`](#a-picture-of-a-place)'s but `front`, and the answer and `"format": "text"` are that route's too. Each of `files` is the text of a
layout document, as `get` answers it, or lines of the Dock as in a settings file. What cannot be drawn answers 400
`invalid_layout` and says why.

### POST /v1/home
<!-- asked: arrange my home screen through the api | add a widget through the api | set the pinned apps with the api -->

What is on Home's pages, and the pinned apps. Body `{"op":"get"}` answers `{"ok":true,"locked":false,"grid":{"columns":4,"rows":5},"pages":[…],"pinned":[…]}`,
and `{"op":"widgets"}` the launcher's own widgets with their sizes and options. Body `{"op":"set","home":{"pages":[…],"pinned":[…]}}` has Home hold what it
says; either of the two can be left out. The items are described under [Home's pages and the pinned apps](Change_The_Launcher.md#homes-pages-and-the-pinned-apps).

`set` answers `{"ok":true,"added":["Chrome"],"removed":[],"changed":["clock"]}`, with `"pages":[{"id":1,"name":"Work"}]` if their order, names or number changed and `"pinned":[…]` if those changed. What it refuses it leaves as it was:
400 `bad_home`, with everything that is wrong in `message`; 409 `locked` while **Lock Home layout** is on and the pages would change; 409 `busy` while the user
has something on Home in hand or Home is not laid out yet; 503 `not_open` without the launcher. 60 requests a minute.

### Device routes: vibrate, torch, battery, volume, toast, wallpaper
<!-- asked: how do i change the wallpaper using the api | my torch api request keeps returning an error | set wallpaper -->

| Method | Path | Body | Answer |
| --- | --- | --- | --- |
| POST | `/v1/vibrate` | `{"duration_ms": 1000, "force": false}` (both optional) | `{"ok": true, "duration_ms": 1000, "force": false}` |
| POST | `/v1/torch` | `{"on": true}` | `{"ok": true, "on": true, "camera": "0"}` |
| GET | `/v1/battery` | none | `{"health": "GOOD", "percentage": 87, "plugged": "UNPLUGGED", "status": "DISCHARGING", "temperature": 29.5, "current": -312000}` |
| GET | `/v1/volume` | none | `{"ok": true, "streams": [{"stream": "music", "volume": 7, "max_volume": 15}, …]}` |
| POST | `/v1/volume` | `{"stream": "music", "volume": 7}` | `{"ok": true, "stream": "music", "volume": 7, "max_volume": 15}` |
| POST | `/v1/toast` | `{"text": "hi", "short": false}` | `{"ok": true, "length": 2}` |
| POST | `/v1/wallpaper` | `{"path": "/sdcard/a.jpg", "target": "both"}` (`target`: `home`, `lock`, `both`; default `both`) | `{"ok": true, "target": "both", "width": 2400, "height": 1080, "launcher_refresh": "live"}` |
| GET | `/v1/wallpaper` | none | `{"ok": true, "home_id": 12, "lock_id": 13, "live": false, "managed": true, "lock_slot": "same_as_home", "desired_width": 1080, "desired_height": 2400}` (`lock_slot`: `same_as_home` or `photo`) |

These are the answers `termux-vibrate`, `termux-torch`, `termux-battery-status`, `termux-volume`
and `termux-toast` give, so a compatibility script can pass them through. They need no pane and
no visible launcher; the same bearer token and a per-route rate limit apply (30 a minute for
vibrate and torch, 60 for toast and volume writes, 120 for battery and volume reads, 6 for wallpaper sets and 30 for the wallpaper read).

- `vibrate` calls `Haptics.vibrate(context, ms, force)`, so the user's haptics setting and
  silent mode apply unless `force` is true. Duration is capped at 10 s. 400 `bad_request` for a
  non-positive duration.
- `torch` uses the first camera that reports a flash, and needs no permission. 404 `no_torch`
  when no camera has one, 409 `torch_unavailable` when another app holds the camera.
- `battery` values are the `termux-battery-status` names: `health` is `GOOD`, `COLD`, `DEAD`,
  `OVERHEAT`, `OVER_VOLTAGE`, `UNSPECIFIED_FAILURE` or `UNKNOWN`; `plugged` is `PLUGGED_AC`,
  `PLUGGED_USB`, `PLUGGED_WIRELESS` or `UNPLUGGED`; `status` is `CHARGING`, `DISCHARGING`,
  `FULL`, `NOT_CHARGING` or `UNKNOWN`; `temperature` is degrees Celsius; `current` is
  microamperes (`CURRENT_NOW`, 0 when the device does not report it; the sign convention is the
  device's own).
- `volume` streams are `alarm`, `music`, `notification`, `ring`, `system` and `call`. The array
  `termux-volume` prints is wrapped under `streams`. A value above the maximum is clamped. 403
  `volume_refused` when Android refuses (ring and notification under Do Not Disturb).
- `toast` raises an in-app notice through `AppNotice` while the launcher is on screen and a
  stock system toast otherwise; long by default, `"short": true` for the brief one.
- `wallpaper` sets the system wallpaper through the same code the in-app picker uses
  (`ManagedWallpaper.apply`), so the launcher's stored wallpaper id and exact-picture copy follow
  and the glass treats it as its own picture; a wide picture is cut to the screen-sized centre
  exactly as after a pick. `path` must be absolute, readable, a decodable image of at most 48 MB,
  and under the Termux home or shared storage (`/sdcard`, `/storage/emulated`; symlinks are
  resolved first, so `~/storage/shared/...` works). Errors: 400 `bad_request`, 403
  `path_not_allowed` or `unreadable`, 404 `not_found`, 413 `too_large`, 415 `not_an_image`, 500
  `wallpaper_failed`. The call blocks until Android has taken the picture (seconds for a large
  one). It never needs the Activity: the wallpaper is always set. For `home` and `both` the
  launcher is also told to re-dress (wallpaper mode on, styling reload): `launcher_refresh` is
  `live` when the launcher is running, and `on_next_open` when it is not, in which case the
  reload happens the next time it opens. `lock` alone changes nothing in the launcher. `GET`
  reports the current ids, whether a live wallpaper is on, and whether the home wallpaper is the
  one the launcher set (`managed`).
- `wallpaper` with `builtin` is gone with the pre-made backgrounds: 400 `bad_request`
  ("'builtin' was removed; use 'path'"), and `GET /v1/wallpaper/builtins` no longer exists.

```sh
launcherctl vibrate -d 200 --force
launcherctl torch on; launcherctl torch off
launcherctl battery
launcherctl volume                 # list every stream
launcherctl volume music 7
launcherctl toast --short 'build done'
launcherctl wallpaper set ~/pics/a.jpg --lock   # --home | --lock | --both (default)
launcherctl wallpaper get
```

### A picture of a place
<!-- asked: screenshot of the launcher through the api | no_picture | picture of home from a program -->

`POST /v1/screenshot` takes `{"place": "home:1", "caller": "PANE-ID"}`, both optional. `place` is `front` (the default), `home`, `home:N`,
`workspace`, `workspace:N` or `display`. It answers

```json
{"ok": true, "file": "/data/data/com.termux/cache/sight/….png", "width": 720, "height": 1600, "left_out": true}
```

`file` is the launcher's own: take it at once, since a later picture deletes those older than an hour. `launcherctl screenshot` moves it to where it was asked for. With `"format": "text"`
the answer has the same as `text`. `left_out` says that a terminal or a Linux app was left empty: all are, but
`caller`'s own pane and those opened with its `launcherctl`. Errors: 400 `bad_request` for a name that is no place, 409
`no_picture` with the reason in `message`, 504 `no_picture` when it was not made in 12 seconds.

### Saved states of the launcher
<!-- asked: save and restore the launcher through the api | v1/state -->

`GET /v1/state` answers lines of `id TAB time TAB name`, newest first; with `?format=json` it answers

```json
{"ok": true, "states": [{"id": "1f0c2a9b", "name": "Before the chat “Darker”", "saved": "2027-01-02 04:10", "chat": 7, "changes": ["main/theme_mode"]}]}
```

`POST /v1/state` takes `{"name": "before the blue theme"}` and saves the launcher as it is. `POST /v1/state/restore` takes
`{"state": "ID OR NAME"}` and answers `{"ok": true, "put_back": 3, "changed_since": [], "failed": []}`: how many entries went back, which
stayed because they were changed again since, and which could not be written. Errors: 400 `invalid_name`, 404 `not_found`, 503 `not_ready` while
the launcher is too busy to say how it is set up. What a state holds is under [launcherctl state](LauncherCtl.md#state).

### Root system routes: lock, reboot, wifi, data, airplane, dnd
<!-- asked: how do i reboot the phone through the api | i get root unavailable when trying to toggle wifi | root reboot -->

| Method | Path | Body | Answer |
| --- | --- | --- | --- |
| POST | `/v1/root/lock` | none | `{"ok": true}` |
| POST | `/v1/root/reboot` | `{"target": "system"}` (`target`: `system`, `recovery`, `bootloader`; default `system`) | `{"ok": true}` |
| POST | `/v1/root/wifi` | `{"on": true}` | `{"ok": true}` |
| POST | `/v1/root/data` | `{"on": true}` | `{"ok": true}` |
| POST | `/v1/root/airplane` | `{"on": true}` | `{"ok": true}` |
| POST | `/v1/root/dnd` | `{"on": true}` | `{"ok": true}` |

System actions that Android only lets a root shell do. Each runs one command through the
launcher's root shell and waits up to 10 s for it. They need no pane and no visible launcher; the
same bearer token applies, with a per-route rate limit (30 a minute, 3 for reboot).

- `lock` turns the screen off.
- `reboot` restarts the phone, into recovery or the bootloader when asked. The answer comes back
  as soon as the command is sent, since the restart ends the shell. It is off until the user turns
  on "Let launcherctl restart the phone" under **Settings → System → Permissions & services → Shizuku**: 403
  `reboot_not_allowed` while it is off. An unknown `target` is 400 `bad_request`.
- `wifi`, `data`, `airplane` and `dnd` turn the setting on or off. `on` must be `true` or `false`,
  else 400 `bad_request`. `dnd` on means priority-only interruptions.
- Every route answers 409 `root_unavailable` when root access is not active, 500 `command_failed`
  (with the shell's message) when the command reports an error, and 504 `timeout` when it does not
  finish in time.

### Agent status and the display's GPU
<!-- asked: how do i check my coding agent status in a pane | the gpu profile endpoint does not list my phone | agent status -->

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/panes/{id}/agent` | `{"state": "working\|blocked\|idle\|clear", "agent": "name"}`: what the coding agent in that pane is doing, shown on the window titles (`launcherctl agent`) |
| POST | `/v1/agents/hooks` | Write the hooks that send those states: five for Claude Code into `~/.claude/settings.json`, Codex's into `~/.codex/hooks.json` and an OpenCode plugin file, leaving existing hooks alone (`launcherctl agent install-hooks`) |
| GET | `/v1/x11/gpu` | Which graphics profile fits this phone for Linux apps: `gpu`, `recommended`, every `profiles` entry with `reason`, `installed`, `packages`, `env` and `server`, and `env_text`. `?format=env` answers the exports as shell lines (`launcherctl x11 gpu [--env]`); `?format=wayland-env&profile=P&x=:N` the exports an app picked to `P` gets in a Linux window |

See [Agent status](Agent_Status.md) and [The Linux display](X11_Display.md#gpu-acceleration-for-your-apps).

### The media helper's reports
<!-- asked: how do i report media player changes to the launcher | my media player name was rejected by the api | media player status -->

The launcher's media helper reports what Linux media players and sound streams are doing through
these; nothing else needs them. Background-safe, and ignored while Media controls is off.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/media/player?name=N&pid=P` | Body: what `dbus-send --print-reply` printed for the MPRIS player's `Properties.GetAll`; `pid` owns the name (`launcherctl media player`) |
| POST | `/v1/media/gone?name=N` | The player left the bus (`launcherctl media gone`) |
| POST | `/v1/media/seeked?name=N&position=US` | The player jumped to `US` microseconds (`launcherctl media seeked`) |
| POST | `/v1/media/streams?playing=COUNT` | How many streams play through the launcher's sound server (`launcherctl media streams`) |

`name` must be an MPRIS bus name (`org.mpris.MediaPlayer2.*`); anything else is `400 bad_request`.
See [Sound for Linux apps](X11_Display.md#sound-for-linux-apps).

### OpenAI-compatible
<!-- asked: how do i chat with the local ai model | my openai compatible request is not getting a response | local ai chat -->

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/models` | List installed, loadable models with On-device AI metadata |
| GET | `/v1/models/{id}` | Return one model object (filtered from `/v1/models`) |
| POST | `/v1/chat/completions` | Chat completions: text, image/audio input, tools, SSE streaming |
| POST | `/v1/responses` | Stateless OpenAI Responses adapter (text/image input, function calls/results) |
| POST | `/v1/completions` | Legacy text completions, SSE streaming |
| POST | `/v1/embeddings` | Embeddings for models advertising `text_embeddings` |
| POST | `/v1/tokenize` | `{model, input}` in, `{tokens: n}` out, using the model's own tokenizer |
| POST | `/v1/audio/transcriptions` | Speech to text with the dictation speech model: multipart `file` (WAV or raw 16 kHz PCM16), `model`, `language`, `prompt`, `response_format` `json`\|`text`\|`verbose_json`; see [Dictation](Voice_Input.md) |
| POST | `/v1/audio/speech` | Speech output with the voice model (KittenTTS or Phonon): `wav` whole, `pcm` streamed as it is made; see [Text to speech](Text_To_Speech.md) |
| POST | `/v1/ai/speak` | `tai speak`: plays the text on the phone (JSON or plain-text body; `?voice=&speed=`; `?format=wav` returns audio instead) |
| POST | `/v1/ai/speak/stop` | Stops whatever the phone is reading aloud |
| POST | `/v1/ai/images/generations` | Text to image with an MNN diffusion model (Stable Diffusion 1.5, Taiyi, Sana); see [`POST /v1/ai/images/generations`](#post-v1aiimagesgenerations) |
| POST | `/v1/ai/images/cancel` | Discards the image generation in flight (the engine cannot stop mid-run) |
| POST | `/v1/ai/subject` | `tai subject`: downloads the subject model (ormbg, U-2-Net or the SAM encoder) when missing, then makes the mask of one photo; with no model named the phone's own choice is used; answers the run's result with its timings and memory figures |
| POST | `/v1/ai/subject/cancel` | Stops the subject model's download or run in flight |
| GET | `/v1/ai/layered` | `tai layered status`: the models a Layered photo needs on this phone, their sizes and what is installed |
| POST | `/v1/ai/layered/download` | `tai layered download`: downloads the whole set as one job with one progress figure |
| POST | `/v1/ai/layered/cancel` | Stops the set's download in flight |
| POST | `/v1/ai/layered/delete` | `tai layered delete`: removes the subject and tap-to-choose models (not the depth model) and forgets which subject model the phone runs |
| POST | `/v1/ai/layered/make` | `tai layered make`: makes a Layered photo of one photo (download, depth, subject, fill, save) and answers when it ends |
| POST | `/v1/ai/layered/make/cancel` | Stops the make in flight and removes its folder |
| GET | `/v1/ai/layered/photos` | `tai layered list`: the made Layered photos, newest first |
| POST | `/v1/ai/layered/remove` | `tai layered remove ID`: deletes a Layered photo's folder |
| POST | `/v1/ai/layered/apply` | `tai layered apply ID`: makes a made Layered photo the wallpaper, as a photo set from the picker |
| POST | `/v1/ai/layered/clear` | `tai layered clear`: keeps the same photo as the wallpaper, drawn without its layers |
| POST | `/v1/ai/layered/tap` | `tai layered tap ID X Y`: one tap-to-choose tap on a made Layered photo, its mask written to a file, not saved into the photo |

OpenAI `/v1/*` streaming uses Server-Sent Events (`text/event-stream`) and ends with `data: [DONE]`.

#### `GET /v1/models` metadata
<!-- asked: how do i check installed model capabilities | my model metadata shows wrong backend | model info list -->

Each entry in the standard OpenAI-shaped `data` array includes On-device AI metadata prefixed with an underscore so existing OpenAI clients ignore it:

- `_backend`: backend routing for the model, currently `litert-lm` (default LiteRT-LM runtime) or `mnn-llm` (bundled MNN backend).
- `_capabilities`: ordered list of endpoint capability strings, for example `text_chat`, `image_input`, `audio_input`, `tool_use`, or `code`. This is what the installed APK can currently serve and is identical to `_endpoint_capabilities`.
- `_source_capabilities`: informational upstream/package capabilities. Clients should not treat these as enabled endpoint features.
- `_default_max_output_tokens`, `_endpoint_context_window`, and `_source_context_window`: runtime default, the context window served on this device, and the model's own limit. The endpoint window grows with device RAM up to the model's limit and follows the **Context window** setting when one is set; see [On-device AI backends](On_Device_AI_Backends.md#context-window-sizing).
- `_tool_mode`: present for tool-capable models. MNN tool support is `prompt_fallback` (the model's own chat template renders the tools when it can, the server's prompt otherwise); LiteRT tool support is native when advertised.
- Package facts: `_format`, `_display_name`, `_architecture`, `_quantization`, `_size` (bytes), `_sha256` and `_license`.
- Where the capabilities came from: `_capabilities_verified` (true for catalog entries), `_capability_source` (`catalog` or `import_or_user_metadata`) and `_capability_verification` (`declared` until a device probe exists).

Every entry that advertises `text_embeddings` also carries the embedder fields:

| Field | Meaning |
| --- | --- |
| `_endpoint_dimensions` | The model's native output width (recognised families only) |
| `_endpoint_matryoshka_dims` | The only sizes `dimensions` accepts, largest first; any other value is `400 invalid_dimensions` |
| `_endpoint_normalized` | `true`: every vector is L2-normalised |
| `_endpoint_max_batch` | The largest `input` array `/v1/embeddings` takes, currently 64 |
| `_revision` | A cheap hash of the model file's name, size and mtime, for knowing when to rebuild an index |
| `_endpoint_throttle_while_generating` | `"priority"`: embeddings run at background priority while a chat generation runs |
| `_endpoint_windows` | The `.tflite` EmbeddingGemma's installed window graphs, ascending (absent for one graph) |

For an EmbeddingGemma 2 `.litertlm` embedder, `_endpoint_context_window` is `2048` and there is no `_endpoint_windows`.

Besides the OpenAI `data` array, the response has a top-level `models` array in the shape Codex reads: every chat model with `tool_use` and a context window of at least 16384 tokens. Image-generation models are never listed. A model's speculative-decoding probe is cached per model file, so `/v1/models` answers in about a second rather than re-probing every file.

`GET /v1/models/{id}` returns the single matching object (HTTP 404 if unknown).

#### `POST /v1/embeddings`
<!-- asked: how do i get text embeddings | embedding result missing token count | text embeddings -->

OpenAI-compatible embeddings endpoint. Only models that advertise `text_embeddings` in their `/v1/models` `_capabilities` array are accepted; others return `capability_not_supported`. `input` may be a string or an array of strings (at most `_endpoint_max_batch` entries, currently 64; a larger batch returns `413 batch_too_large` naming the limit, never a silent drop), and the response returns one OpenAI `embedding` item per input in the same order.

Request fields beyond the OpenAI basics (`model`, `input`, `dimensions`):

- `input_type`: `"query"` or `"document"` (default `"document"`). EmbeddingGemma was trained with a task prefix on every input; the server adds it, counted inside the model's window: `task: search result | query: ` for a query, `title: <title or none> | text: ` for a document. Other embedding families ignore this field.
- `title`: an optional document heading (for example a note's title), folded into the document prefix in place of `none`. Ignored for `input_type: "query"`.
- `encoding_format`: `"float"` (default) or `"base64"` (standard base64 of the vector's little-endian float32 bytes, OpenAI's shape).

Each `data[i]` also reports `tokens` (the token count before any truncation; body and prefix combined, BOS/EOS excluded) and `truncated` (whether the body had to be cut to fit the model's window — the prefix itself is never the part that is cut). A long input is trimmed, never a 500. EmbeddingGemma 2 `.litertlm` models and MNN embedders expose no token count: their items carry `truncated: false` and no `tokens` field, and `usage.prompt_tokens` is `0`, so treat a missing `tokens` as "length unknown".

For a client that indexes in the background: while a chat generation is running elsewhere in the process, embeddings run throttled (background thread priority) so they do not slow the live reply; every embedder's `/v1/models` entry states this policy as `_endpoint_throttle_while_generating: "priority"`, and `/v1/ai/runtime` `runtime.activeGeneration` says when it applies. A load that cannot fit in memory returns `503` with a `Retry-After` header and `code: "embedding_memory"`, distinct from the `429`/`Retry-After` a request over the 60/minute rate limit gets.

LiteRT EmbeddingGemma `.tflite` installs require `sentencepiece.model` in the same model directory. New downloads fetch that sidecar automatically. Older installs that only contain the `.tflite` return `409 embedding_tokenizer_missing` until the model is re-downloaded or the sidecar is added.

EmbeddingGemma 2 (`embeddinggemma-2-text-vision-440m`, the recommended embedder, and `embeddinggemma-2-text-270m`) ships as a single `.litertlm` bundle served by LiteRT-LM's embedding engine. The bundle carries its own tokenizer, so there is no sidecar, and the files need LiteRT-LM 0.18.0 or later. It answers in the same shape as above with `_runtime: "litertlm-embedding"`, text input only (the 440M's image input is not served yet), 768 dimensions with the same Matryoshka sizes, and the same `input_type`/`title` prefixes. The engine is built with a 2048-token input cap, which `/v1/models` reports as `_endpoint_context_window: 2048` (no `_endpoint_windows`). A `.litertlm` import whose file name contains `embeddinggemma` is classed as `text_embeddings` when no capabilities are given.

The embedder's `/v1/models` entry additionally carries `_endpoint_dimensions` (the model's native output width; recognised families only), `_endpoint_matryoshka_dims` (the only sizes `dimensions` accepts when listed, largest first; any other size gets `400 invalid_dimensions`), `_endpoint_normalized` (`true`: every vector is L2-normalised), `_endpoint_max_batch`, and a stable `_revision` (a cheap hash of the model file's name/size/mtime, never its bytes) a client can use to know when to rebuild its index.

EmbeddingGemma ships fixed-shape graphs per context window (`seq256`, `seq512`, `seq1024`, `seq2048`); every input costs the full window regardless of how short it is. When a new EmbeddingGemma download fetches a graph bigger than `seq512`, it also fetches the smaller `seq256`/`seq512` siblings alongside it, best effort. When more than one window graph is installed next to each other, TAI routes each input independently to the smallest installed window it fits in (prefix + body + BOS/EOS), only falling back to the largest window — and truncating the body, as always — when nothing fits; this is transparent to the request and response shape. `_endpoint_context_window` reports the largest installed window, and a new field, `_endpoint_windows`, lists every installed window ascending, for example `[256, 512, 1024]`, so a client can tell a single-graph install (`_endpoint_windows` has one entry) from a multi-window one.

#### `POST /v1/ai/images/generations`
<!-- asked: how do i generate ai images | image generation failed on my phone | generate image -->

Text-to-image through the MNN Diffusion engine, on the GPU (OpenCL) by default. The body follows OpenAI's
image generation shape, with a few additions:

| Field | Meaning |
| --- | --- |
| `model` | A registered image model id. Exactly one of `model` and `model_path`. |
| `model_path` | A model folder, under Termux home or shared storage: the way to try a package before it can be imported. |
| `model_type` | `sd15` (default for the Stable Diffusion file layout), `taiyi` or `sana`. Taiyi shares Stable Diffusion's files, so it must be said. |
| `prompt` | Required, up to 2000 characters. |
| `size` | `"WxH"`. Stable Diffusion and Taiyi: `512x512` only (the engine is fixed). Sana: multiples of 32 from 256 to 2048. Default `512x512`. |
| `n` | Only `1`. |
| `steps` | 1-100, default 20. |
| `seed` | Whole number; `-1` (default) picks one, reported back in `tai.seed`. |
| `cfg_scale` | Sana only; default 4.5, `0` turns guidance off. Stable Diffusion's guidance is fixed inside the engine. |
| `image` | Sana only: an input picture to edit. Needs `vae_encoder.mnn` in the package. |
| `backend` | `opencl` (default) or `cpu`. |
| `memory_mode` | `0` saves memory, `1` is fastest and keeps the model loaded (Stable Diffusion/Taiyi), `2` balances. Left out, the fastest mode whose estimate fits the memory free now is chosen, closing idle embeddings, speech models or an idle chat model if that is needed. |
| `output` | A `.png` path under Termux home or shared storage: the image is written there and `data[0].path` returned instead of base64. |
| `response_format` | `b64_json` (the only one). |
| `stream` | `true` answers with SSE progress events. |

Response: `{created, data: [{b64_json | path}], tai: {model, width, height, steps, seed, backend, memoryMode, modelType, loadMs, generateMs, evicted?}}`.
With `stream: true` each event is `{type: "image_generation.progress", progress: 0-100}`, then one
`{type: "image_generation.completed", ...}` carrying the response above (or an error object), then `data: [DONE]`.
A request that cannot run is refused with its own status before any stream starts: `400` for a bad field
(`missing_prompt`, `unsupported_n`, `invalid_size`, `invalid_steps`, `invalid_backend`, `invalid_memory_mode`,
`image_input_unavailable`), `400` with `tokenizer_mtok_missing` for a package that ships the raw tokenizer
(`vocab.json`/`merges.txt`) instead of `tokenizer.mtok`, `403` for a path outside the allowed roots, `404` for an
unknown model or folder, `409 image_generation_active` while another image is being made, `409 insufficient_memory`,
`501 mnn_image_unavailable` when the installed native library predates image support.

Only one image is generated at a time, on a lane of its own: chat and speech are not queued behind it.
The engine ignores the progress callback's return value, so a run cannot be stopped part-way:
`POST /v1/ai/images/cancel` (and a client that disconnects) discards the result when the engine returns.
Image models never appear in `/v1/models` or the chat lists, and `tai load` answers `400 image_model_not_loadable`.

`tai image "prompt" [--model ID | --model-dir DIR] [--type sd15|taiyi|sana] [--out FILE.png] [--steps N] [--seed N] [--size WxH] [--cfg X] [--image IN.png] [--cpu] [--memory-mode 0|1|2]`
calls this route (progress on stderr, the PNG saved to `--out`, default `./tai-image-<time>.png`; Ctrl-C and `tai image --stop` cancel; `tai --json image ...` prints the response).

#### `POST /v1/ai/subject`
<!-- asked: how do i remove photo background | subject mask not enough memory | subject mask -->

`POST /v1/ai/subject` takes `{photo, output, model: "ormbg"|"u2net"|"sam2-encoder", accelerator:
"cpu"|"gpu"|"auto", stream}` and makes the 8-bit grey mask of the photo's main subject (white = subject) at the photo's
aspect, downloading the model first when it is missing (mobile data allowed). With no `model` and no `accelerator` the
phone's own choice is used: ormbg on the GPU first; where the GPU cannot open it, or a run of it ends `insufficient_memory`,
U-2-Net on the CPU; where U-2-Net also ends `insufficient_memory` the phone has no subject model and the answer is
`no_subject_model` until the set is deleted or the app's version changes. What worked (or failed for want of memory) is
remembered, and the result's `model` says which ran. `model` forces a model (on the CPU unless `accelerator` says otherwise);
`accelerator` alone forces the path for the phone's model and tries nothing else. `floorMb` is a measurement option (CLI `--floor-mb N`, for measuring: lowers the free-memory floor for this run): the soft floor becomes N MB, clamped to 256..1536, the hard stop half of it, and the system low-memory flag alone no longer cancels; a value that is not a whole number is `bad_request`.
`sam2-encoder` only times the SAM 2.1 Tiny image encoder: it needs no `output`, writes no file and answers
`maskWritten: false`. `auto` opens the model on the GPU with the CPU beside it for the ops the GPU refuses
(`acceleratorUsed` is `gpu+cpu`); `gpu` never falls back. It answers the result object with status 200 whether the run worked or not: `ok`, `cancelled`, `code`, `message`,
`model`, `acceleratorRequested`, `acceleratorUsed` (empty when no graph was made; a GPU graph that cannot be made fails as
`gpu_unavailable` and never falls back to the CPU), `loadMs`, `inferenceMs`, `totalMs`, `rssBeforeBytes`, `hwmAfterBytes`
and `lowestAvailableBytes` (-1 when not measured), `floorBytes` and `hardFloorBytes` (the free-memory floors the run was guarded by). A run that would leave the phone under 1.5 GB of free memory is stopped
with `insufficient_memory`. With `stream` and `X-TAI-Output: text` the answer is lines: `download N`, `stage NAME N`, then
`done PATH`, `timed no mask written` or `error TEXT` and `measure TEXT` lines. The result also carries `maskWritten`.

`tai subject --image PHOTO --out MASK.png [--model ormbg|u2net|sam2-encoder] [--accelerator
cpu|gpu|auto]` (`tai subject --image PHOTO --model sam2-encoder` needs no `--out`) calls this route (`tai subject --stop` and Ctrl-C
cancel; `tai --json subject ...` prints the result object and exits non-zero unless `ok`).

#### `/v1/ai/layered`
<!-- asked: how do i make layered photo | layered model download failed | layered photo -->

The models a Layered photo needs are one set per phone: its depth model, the subject model it runs (ormbg, about 176 MB,
until the phone is known to need U-2-Net, about 88 MB, or to have no subject model) and the two tap-to-choose models.
About 328 MB with ormbg and 240 MB with U-2-Net; the depth model alone where no subject model runs.

`GET /v1/ai/layered` answers `{ok, ready, subject: "unknown"|"ormbg"|"u2net"|"none", totalBytes, missingBytes, models:
[{id, role: "depth"|"subject"|"tap_to_choose", sizeBytes, installed}]}`.

`POST /v1/ai/layered/download` takes `{allowMetered, stream}` and downloads what the set is missing as one job, answering
`{ok, cancelled, code, message, modelId, doneBytes, bytesToFetch, setBytes}` with status 200 whether it worked or not.
The size to fetch is known before the first byte (`bytesToFetch`). `allowMetered` (default false) lets a transfer
that was paused for the network go on over mobile data; without it the call ends as `download_paused` and the transfer
goes on by itself on an unmetered network. Codes: `download_failed`, `hash_mismatch` (a file failed its check; download
again), `no_space`, `download_paused`, `download_start_failed`, `download_busy` (one at a time), `cancelled`. An
interrupted download continues where it stopped when the call is made again. With `stream` and `X-TAI-Output: text` the answer
is lines: `size MB` (the whole megabytes to fetch), `download PERCENT`, then `done`, `cancelled` or `error CODE: message`.
`POST /v1/ai/layered/cancel` stops it. `POST /v1/ai/layered/delete` removes the subject and tap-to-choose models
(never the depth model, which photo shader wallpapers also use) and forgets the remembered subject choice: `{ok, deleted: [ids], failed: [ids]}`.

`POST /v1/ai/layered/make` takes `{photo, id, level, stream}` and makes a Layered photo of the photo at that path, in the
app's own process (the models run in the AI runtime process as for `tai subject`), as one job with the steps `download`,
`depth`, `subject`, `fill` and `save`. `id` instead of `photo` retries a failed make and skips the steps whose files are
already in its folder. `level` (0 to 1) is where the depth map is cut when the front is a depth cut: on a phone that runs no subject model, or
for a photo the subject model found no clear subject in. It answers
when the make ends, with status 200 whether it worked or not: `{ok, cancelled, code, message, id, folder, front:
"subject"|"depth"|"none", model, empty, level, ms: {download, depth, subject, fill, save}}`; `front` is `none` when the photo
has no usable front (the make still completes). One make at a time (`make_busy`); other codes are the depth and subject
runs' (`insufficient_memory`, `photo_unreadable`, `depth_busy`, `runtime_unavailable`, `run_failed` for a step that
crashed) and the download's. `message` is the sentence the launcher's own screens show for that failure; read `code` to
tell failures apart. Every failure is also one `layered_make_fail` line in the AI event log, with its step and code. The files are `photo.*`, `depth.png`, `subject.png`, `background.png` and `choices.json` under
`files/wallpaper/layered/<id>/`. With `stream` and `X-TAI-Output: text` the answer is lines: `step NAME STEPPERCENT PERCENT`,
then `done ID FOLDER` and `measure` lines, `cancelled` or `error CODE: message`; a client that leaves cancels the make.
`POST /v1/ai/layered/make/cancel` stops it and removes its folder. `GET /v1/ai/layered/photos` answers `{ok, photos: [{id,
folder, front, model, empty, level, createdAt}]}` and `POST /v1/ai/layered/remove` with `{id}` answers `{ok, removed, code, message}`.
`POST /v1/ai/layered/tap` takes `{id, x, y, add, out, remake}` (x and y 0 to 1 across the whole photo, `out` an absolute
path for the object's 256 x 256 grey mask, `remake` `cpu` or `gpu` to make the photo's features again first) and runs one
tap as Choose front does, without saving it into the photo. It answers `{ok, code, message, id, x, y, add, out, tap,
encoded, frontPercentBefore, frontPercentAfter}`: `tap` is the decoder's result with `detail` (its three `scores`, `best`,
`covered` and `coveredPercent`, `logitMin` and `logitMax`, `warm`, `readMs`, `heldBytes` and each feature map's
`min`, `max`, `meanAbs` and `nonFinite`), `encoded` the encoder's result when it ran. Rate limit: 30 a minute.

`tai layered [status|download|cancel|delete|list|remove ID|tap ID X Y [--remove] [--out MASK.png] [--remake cpu|gpu]|make --image PHOTO [--level 0-1] [--id ID]|make --stop]` calls these
routes (`tai layered download` and `make` allow mobile data, show their progress; Ctrl-C cancels; `tai --json layered ...`
prints the response).

#### `POST /v1/tokenize`
<!-- asked: how do i count text tokens | tokenize not supported for my model | count tokens -->

`{model, input}` in, `{tokens: n}` out: the installed embedding model's own tokenizer, with no task prefix and no BOS/EOS framing added — just the raw count, so a client can split long text on real token counts instead of estimating from characters. Only the `.tflite` EmbeddingGemma (`embeddinggemma-300m`) exposes a tokenizer; an EmbeddingGemma 2 `.litertlm` model and every other backend return `501 capability_not_supported` ("Tokenize is only available for .tflite embedding models; .litertlm models expose no tokenizer."). Rate limit: 120 a minute.

### Ollama-compatible
<!-- asked: how do i use ollama api | ollama pull returns 501 error | ollama api -->

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/version` | Compatibility version |
| GET | `/api/tags` | List installed models |
| POST | `/api/show` | Show one model's details and capabilities |
| GET | `/api/ps` | Show the loaded model |
| POST | `/api/chat` | Chat and tool calls, NDJSON streaming |
| POST | `/api/generate` | Prompt-style generation, NDJSON streaming |
| POST | `/api/embed` | Create embeddings when supported |
| POST | `/api/embeddings` | Legacy alias: `{model, prompt}` in, `{embedding: [...]}` out |
| POST | `/api/pull` `/api/create` `/api/push` `/api/copy` `/api/delete` | Return HTTP 501 (not emulated) |

Ollama `/api/chat` and `/api/generate` stream newline-delimited JSON (NDJSON) by default. Ollama registry operations (`pull`, `create`, `push`, `copy`, `delete`) are not emulated because Ollama/GGUF packages are not LiteRT-LM or MNN packages. Install models from the On-device AI catalog or import flow instead.

### Model management
<!-- asked: how do i import a local model | model download is stuck at 50 percent | manage models -->

These routes are used by the `tai` CLI and the Settings UI. They share the same auth as the inference routes.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/ai/status` | Overall status, settings, and limitations |
| GET | `/v1/ai/runtime` | Loaded model and runtime state |
| GET | `/v1/ai/models` | Detailed On-device AI model registry |
| GET | `/v1/ai/models/downloads` | Show download progress/history |
| POST | `/v1/ai/models/import` | Register a supported local package |
| POST | `/v1/ai/models/download` | Download a model from a URL |
| POST | `/v1/ai/models/download-catalog` | Download a catalog model |
| POST | `/v1/ai/models/downloads/cancel` | Cancel a download and delete its partial file |
| POST | `/v1/ai/models/downloads/pause` | Pause a download, keeping its partial file |
| POST | `/v1/ai/models/downloads/resume` | Continue a paused, failed or cancelled download from the bytes it has |
| POST | `/v1/ai/models/downloads/prioritize` | Move a queued download to the front ("start now") |
| POST | `/v1/ai/models/delete` | Delete an installed user model |
| POST | `/v1/ai/models/load` | Load a model into the registry slot |
| POST | `/v1/ai/models/unload` | Unload a model from the registry slot |
| POST | `/v1/ai/runtime/preflight` | Check whether a model can load safely |
| POST | `/v1/ai/runtime/load` | Load a model into the active runtime |
| POST | `/v1/ai/runtime/unload` | Unload the active model |
| POST | `/v1/ai/runtime/keep-warm` | Keep a model loaded temporarily |
| POST | `/v1/ai/runtime/cancel` | Cancel the active generation or benchmark |
| DELETE | `/v1/ai/runtime/history` | Clear the runtime history (`tai runtime --clear-history`) |
| GET | `/v1/ai/logs?lines=N` | The event log: loads, evictions, failures (`tai logs`; `lines` 1-5000) |
| DELETE | `/v1/ai/logs` | Clear the event log (`tai logs --clear`) |
| POST | `/v1/ai/benchmarks/run` | Run the benchmark (`tai benchmark`) |
| GET | `/v1/ai/benchmarks` | The stored results and leaderboard (`tai benchmark --results`) |
| DELETE | `/v1/ai/benchmarks` | Forget results, for one model or all (`tai benchmark --clear`) |
| POST | `/v1/ai/benchmarks/skip-wait` | End the running benchmark's cool-down now; the next result is marked "warm start" (`tai benchmark --skip-wait`) |
| POST | `/v1/ai/runtime/benchmark` | LiteRT-LM's own benchmark() (`tai benchmark --native`) |
| POST | `/v1/ai/tier` | Developer override of the RAM tier: `{"tier": "1\|2\|3\|auto"}`; no `tai` flag. The reply also carries `memoryMode` (`relaxed` or `unrestricted`, read-only) |
| POST | `/v1/auth/rotate` | Rotate the API token and rewrite discovery files |

A load that Android closes the runtime for (a `tai_runtime_crashed` error with `exitReason: "low_memory"`) is not held against the accelerator for good: automatic loads try it again once at the full window after a few minutes, and the load plan's `memoryBudget` reports that as `retriedAfterLowMemory: true`. A load that names its accelerator is tried right away at the smallest window.

`POST /v1/ai/models/import` takes the `path` of a package under Termux home or shared storage and, for a name of your own, a
`modelId`. It uses the package where it is and copies nothing. For a LiteRT model, an optional `runtimeProfile` object sets what it
starts with: `compatibleAccelerators`, `defaultMaxTokens`, `defaultTopK`, `defaultTopP`, `defaultTemperature` and
`minDeviceMemoryInGb`.

`POST /v1/ai/runtime/preflight` checks ABI, API level, bundled native libraries, model package readability/format, memory, accelerator policy, and known backend history without touching native LiteRT-LM/MNN runtime code.

`POST /v1/ai/benchmarks/run` takes:

```json
{"models": ["gemma-4-e2b-it-litert-lm"], "preset": "standard", "processors": ["gpu"],
 "compare": false, "eagle": false, "force": false, "stream": true}
```

- `models` — an array of ids (or a single `model`); omitted, the Default model. Each must be an installed chat model (`404 model_not_found`, `404 model_file_missing`, `400 capability_not_supported`).
- `preset` — `quick` (each test once) or `standard` (twice, the median kept; the default). Anything else is `400 bad_preset`.
- `processors` — `cpu`, `gpu` or both; omitted, the processor an automatic load would pick.
- `compare` — run both processors where the model and phone support them, each as its own entry.
- `eagle` — also bench MNN builds with their EAGLE-3 draft model.
- `force` — skip the battery and heat check at the start (`409 conditions_not_met` otherwise).
- `stream` — `true` answers with SSE events per phase; otherwise the run's summary.

A run already in progress is `409 benchmark_running`; a busy runtime is `409 runtime_busy`.

## Streaming Notes
<!-- asked: how do i read streaming chat responses | sse stream never ends | chat stream -->

- OpenAI endpoints (`/v1/chat/completions`, `/v1/completions`, `/v1/responses`) use SSE (`text/event-stream`) and terminate with `data: [DONE]`.
- Ollama endpoints (`/api/chat`, `/api/generate`) use NDJSON: one JSON object per line, final object flagged `done: true`.
- Non-streaming requests return a single JSON body.

## Rate Limiting
<!-- asked: how do i fix http 429 error | api keeps returning rate limited | rate limit -->

Each protected route has its own token-bucket rate limiter. When a bucket is exhausted the server returns HTTP `429 Too Many Requests` with a `Retry-After: <seconds>` header indicating when the bucket refills. The error body uses the standard error envelope (see below).

Limits are per-route, not global, so heavy generation traffic does not starve unrelated management calls. Requests per minute:

| Route | Limit |
| --- | ---: |
| `POST /v1/apps/launch` | 30 |
| `GET /v1/apps` | 60 |
| `POST /v1/auth/rotate` | 5 |
| `GET /v1/terminals`, `POST /v1/ask`, `POST /v1/browser`, and each verb of `POST /v1/terminals/{name}/…` | 240 each |
| `GET /v1/workspaces`, `GET /v1/windows`, `GET /v1/panes`, `GET /v1/panes/{id}`, `POST /v1/panes/{id}/write`, `GET /v1/panes/{id}/text`, `POST /v1/panes/{id}/wait`, `POST /v1/panes/{id}/text-field` | 240 |
| `POST /v1/panes`, `POST /v1/windows` | 30 |
| `POST /v1/panes/{id}/focus`, `POST /v1/panes/{id}/resize`, `POST /v1/windows/{id}/focus`, `POST /v1/workspaces/{id}/focus` | 120 |
| `POST /v1/panes/{id}/close`, `POST /v1/windows/{id}/close`, `POST /v1/workspaces/{id}/name` | 60 |
| `POST /v1/panes/{id}/agent` | 600 |
| `POST /v1/agents/hooks` | 10 |
| `POST /v1/keyboard/show`, `POST /v1/keyboard/hide` | 240 each |
| `POST /v1/notify` | 60 |
| `POST /v1/progress` | 600 |
| `POST /v1/clipboard`, `GET /v1/clipboard` | 60 each |
| `GET /v1/notifications`, `/apps`, `/active` | 120 each |
| `POST /v1/notifications/clear` | 10 |
| `POST /v1/vibrate`, `POST /v1/torch` | 30 each |
| `GET /v1/battery`, `GET /v1/volume` | 120 each |
| `POST /v1/volume`, `POST /v1/toast` | 60 each |
| `POST /v1/screenshot` | 30 |
| `GET /v1/state` | 60 |
| `POST /v1/state`, `POST /v1/state/restore` | 30 each |
| `POST /v1/wallpaper` | 6 |
| `GET /v1/wallpaper` | 30 |
| `POST /v1/root/lock`, `/wifi`, `/data`, `/airplane`, `/dnd` | 30 each |
| `POST /v1/root/reboot` | 3 |
| `GET /v1/models`, `GET /v1/ai/status`, `GET /v1/ai/runtime`, `GET /v1/ai/models`, `GET /v1/ai/models/downloads`, `GET /v1/ai/benchmarks` | 120 each |
| `POST /v1/chat/completions`, `/v1/responses`, `/v1/completions`, `/v1/embeddings` | 60 each |
| `POST /v1/tokenize` | 120 |
| `POST /v1/audio/transcriptions` | 240 |
| `POST /v1/audio/speech`, `POST /v1/ai/speak` | 60 each |
| `POST /v1/ai/speak/stop` | 120 |
| `POST /v1/ai/images/generations` | 12 |
| `POST /v1/ai/images/cancel` | 60 |
| `POST /v1/ai/subject` | 12 |
| `POST /v1/ai/subject/cancel` | 60 |
| `POST /v1/ai/models/import`, `/download`, `/download-catalog`, `/load`, `POST /v1/ai/runtime/load` | 20 each |
| `POST /v1/ai/models/downloads/cancel`, `/pause`, `/resume`, `/prioritize`, `POST /v1/ai/models/delete` | 30 each |
| `POST /v1/ai/models/unload`, `/v1/ai/runtime/unload`, `/preflight`, `/keep-warm`, `/cancel` | 60 each |
| `POST /v1/ai/benchmarks/run`, `POST /v1/ai/runtime/benchmark` | 6 each |
| `POST /v1/ai/benchmarks/skip-wait` | 60 |
| `DELETE /v1/ai/benchmarks` | 30 |
| `GET /v1/ai/logs` | 60 |
| `DELETE /v1/ai/logs`, `DELETE /v1/ai/runtime/history` | 30 each |
| `POST /v1/ai/tier` | 30 |
| `GET /api/version`, `/api/tags`, `/api/ps`, `POST /api/show` | 120 each |
| `POST /api/chat`, `/api/generate`, `/api/embed`, `/api/embeddings` | 60 each |

## Error Envelope
<!-- asked: how do i read api error envelope | got 401 unauthorized on local api | api error -->

The launcher's own routes answer a refusal with its `code`, a `message` in words, and whatever else the route
says of it (such as `candidates`):

```json
{"ok": false, "code": "pane_not_found", "message": "No pane with id 12; launcherctl pane list shows them",
 "error": {"code": "pane_not_found", "message": "No pane with id 12; launcherctl pane list shows them"}}
```

OpenAI-style routes (`/v1/models`, `/v1/chat/completions`, `/v1/ai/*` and the like), and every route's `401`
and `429`, return a nested OpenAI error object:

```json
{
  "error": {
    "message": "model not loaded",
    "type": "model_not_loaded",
    "code": null
  }
}
```

Ollama-style routes (`/api/*`) return a flat error string in the Ollama convention:

```json
{
  "error": "model not loaded"
}
```

Rate-limit errors use `type: "rate_limit_error"` on `/v1/*` and the same flat `error` string on `/api/*`. HTTP status codes follow OpenAI/Ollama conventions (`400`, `401`, `404`, `409`, `429`, `500`, `501`), plus `408` for a pane wait that timed out.

## Terminal LLM Client Configuration
<!-- asked: how do i set openai base url | terminal client cannot connect to api | api token -->

On-device AI exposes OpenAI-compatible HTTP endpoints so terminal clients such as `aichat`, `aider`, `tmuxai`, or any tool that reads `OPENAI_BASE_URL` / `OPENAI_API_KEY` can drive the local model runtime.

Default bind mode is `localhost` (server bound to `127.0.0.1`). With the **Require API token** setting on (default), the bearer token is required for every protected request. Token and endpoint URL are written to:

```sh
~/.launcherctl/token
~/.launcherctl/endpoint
```

Pass the endpoint as `OPENAI_BASE_URL` with `/v1` appended:

```sh
BASE=$(sed -n '1p' ~/.launcherctl/endpoint)
TOKEN=$(cat ~/.launcherctl/token)
export OPENAI_BASE_URL="$BASE/v1"
export OPENAI_API_KEY="$TOKEN"
```

Do not echo `$TOKEN` into shell history. Prefer reading it from the file at call time or storing it in a credentials manager.

If you turned **Require API token** off for localhost use, any placeholder key works:

```sh
export OPENAI_API_KEY="local"
```

### Example: list and call a LiteRT model
<!-- asked: how do i call a litert model | litert model chat request failed | call model -->

```sh
MODEL=$(curl -fsS -H "Authorization: Bearer $TOKEN" \
  "$OPENAI_BASE_URL/models" | jq -r '.data[] | select(._backend=="litert-lm") | .id' | head -n1)
curl -fsS -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d "{\"model\":\"$MODEL\",\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}]}" \
  "$OPENAI_BASE_URL/chat/completions"
```

### Example: call an MNN model
<!-- asked: how do i call an mnn model | mnn model was rejected by backend | mnn model -->

MNN models route through the bundled MNN backend. Only models whose `_backend` field equals `mnn-llm` should be requested via MNN. Current MNN catalog models are chat/code models; image, audio, and embeddings requests are rejected unless the model advertises that endpoint capability.

```sh
MODEL=$(curl -fsS -H "Authorization: Bearer $TOKEN" \
  "$OPENAI_BASE_URL/models" | jq -r '.data[] | select(._backend=="mnn-llm" and (._capabilities | index("text_chat"))) | .id' | head -n1)
[ -n "$MODEL" ] && curl -fsS -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d "{\"model\":\"$MODEL\",\"messages\":[{\"role\":\"user\",\"content\":\"Reply exactly OK\"}]}" \
  "$OPENAI_BASE_URL/chat/completions"
```

Inspect `/v1/models` first to confirm both `_backend == "mnn-llm"` and the endpoint capability you intend to use are present.

## Security Model

### Attack Surface
<!-- asked: how do i protect my api token | token theft exposed local api | api security -->
- Localhost API reachable from local device processes.
- Token theft enables API calls.
- Inference output may reflect model/package content.

### Bind Mode
<!-- asked: how do i enable lan mode | lan session expired too soon | lan mode -->
- Default: `localhost` — server bound to `127.0.0.1`. Only processes on the device can reach the API.
- Opt-in: `lan` — server bound to `0.0.0.0`. Any device on the local network can reach the API. **LAN mode always requires the token** even when the localhost token-optional toggle is off.
- LAN exposure is time-boxed: 12 hours after it is enabled the server rebinds to `127.0.0.1` and rotates the API token. Requests arriving after the window closes get `403 lan_session_expired`. The endpoint settings JSON carries `lanSessionStartedAt`, `lanSessionExpiresAt`, and `lanSessionExpired`.

### Mitigations Implemented
<!-- asked: how do i secure bearer token | cors blocked my browser request | bearer token -->
- Bearer token auth (or `X-Api-Key`), startup-generated random token.
- Constant-time token comparison.
- Token-optional toggle only loosens localhost auth; LAN always enforces.
- Bounded worker pool (prevents unbounded thread growth).
- HTTP parser limits:
  - request line size,
  - header line size/count,
  - max body size.
- Per-route token-bucket rate limiting (`429` with `Retry-After`).
- Token rotation endpoint.
- Sensitive files written owner-only.
- CORS grants only to loopback origins (echoed back, never a wildcard); cross-origin browser requests are refused outright.
- `Host` header validated against the bound address, which closes the DNS-rebinding path into the loopback listener.
- LAN exposure expires after 12 hours and rotates the token on the way out.
- Media referenced by chat requests is bounded: local paths must resolve under the Termux home or shared storage (never `~/.launcherctl`), and remote URLs must resolve to public addresses, re-checked at every redirect hop.

### LAN Opt-In Considerations
<!-- asked: how do i use lan mode safely | lan mode sends token in plain text | lan security -->
- LAN mode (`bindMode: lan`) is opt-in and surfaces a `lanWarning` field in the endpoint settings JSON plus the `tai` CLI help text.
- Treat the bearer token as a network secret whenever LAN mode is active. Do not paste it into shell history, screenshots, or shared notes.
- Rotate the token (`POST /v1/auth/rotate`) after temporarily enabling LAN mode if the token may have been observed.
- A firewall on the LAN, a per-call `Authorization: Bearer <token>` header, and short-lived sessions are recommended for any non-trivial LAN use.
- LAN mode is unencrypted: requests are plain HTTP, so the bearer token is visible to anyone on the network. Treat every LAN session as one where the token has already been observed — that is why the window expires and rotates on its own.

### Remaining Security Considerations
<!-- asked: how do i limit localhost access | same app can read my token | localhost trust -->
- Localhost token auth still depends on local process trust.
- If same app UID ecosystem is compromised, token can be read.
- LAN mode trusts every device on the local network; it does not implement per-device authentication, and it carries the token in cleartext.
- Consider Unix domain sockets for tighter local access boundaries in future.
- The pane routes' exposure window is now the launcher process's lifetime, not just its time on
  screen. This does not add capabilities — ownership still confines `write`/`text`/`wait`/`close` to panes
  opened through the API, and nothing here can bring the launcher to the Android foreground on its
  own — but the same token now reaches a pane for longer.
- The signal routes give the token what any program in a shell already has through escape
  sequences, no more: the clipboard read keeps the on-screen requirement and the read setting
  that gate `OSC 52` (a write works off screen, as Termux:API's always has), and a notification or a pane marked as needing you is something
  the user sees, not something the caller learns.

## Troubleshooting

### Token errors (`401`)
<!-- asked: how do i fix 401 token error | token rotation did not work | fix 401 -->
- Read the current token: `cat ~/.launcherctl/token`.
- Rotate it with `POST /v1/auth/rotate` or from **Settings → AI → Advanced → Local API → API base URL → Recreate token**, then re-run your command.
- If you turned **Require API token** off, confirm you are still on `localhost` bind mode — LAN mode always requires the token.

### `Connection refused`
<!-- asked: how do i fix connection refused | api server is not running -->
- Reopen Trmx Launcher so the server starts.
- Check `~/.launcherctl/endpoint` for the current port.
- Run `tai status`.

### Rate limited (`429`)
<!-- asked: how do i handle 429 rate limit | api keeps saying too many requests | wait and retry -->
- Wait for the `Retry-After` interval and retry.
- Space out polling loops; limits are per-route.

## Performance Notes
<!-- asked: how do i switch ai models | only one model loads at a time | model switching -->

- The server is request-driven and avoids polling loops.
- Inference is offloaded to the isolated `:tai_runtime` process; the launcher UI/API process stays alive if the native runtime crashes.
- Only one chat/generation model is resident at a time; switching models unloads the previous one.
