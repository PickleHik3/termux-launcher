# First launch: layouts, First time setup, Permissions and Getting around (2026-12-10, changed 2026-12-12)

Confirmed by the developer on the grill board on 2026-12-10 (session `.grill/first-launch`, five
rounds; pictures in `round-5.html`, on the board under Settled). On 2026-12-12 the developer read a
render of the flow, changed the cards, added the Getting around card, and settled the layout of
the cards and the decisions in this text as drawn. It replaces the setup wizard
(`setup-wizard-2026-10-29.md`) and its sheet of Setup cards. What exists today is recorded in
`docs/research/first-launch-questionnaire-2026-12-10.md`.

Not built, and waiting for the other changes in flight to land. The render, with a phone that can
be tapped through and every screen in order, is `~/reports/first-launch-flow-2026-12-12/index.html`
on the build host. The showcase that opens the flow and the demos inside rows are a separate
session. Lines that describe behaviour not yet checked on pong (Navigation, Keyboard, Overview,
Pane management) are settled when the screen recordings are taken.

## The flow

1. **Showcase.** Starts on the first open of a fresh install. The shell files install behind it;
   the blocking "Installing…" box goes.
2. **Pick a layout**, from pictures. The live launcher on top changes as the user taps.
3. **First time setup card**: the terminal engine, and what to download and install.
4. **Permissions card**: the grants the layout and the picks need. There is no Review step.
5. **Getting around card**: demos of how to move around. Its button is
   Finish.
6. The user is in their layout. Downloads and installs start after Finish, once the shell install
   has ended. One mark in the status counts the running jobs.

- **Skip** passes one step; earlier picks still count. Skipping every step leaves the Home screen
  layout with nothing set up.
- **Who sees it**: fresh installs. An update shows one notice that offers it.
- **Running it again**: from the notice or from Settings. A new layout replaces the arrangement
  only after one confirm, and Undo puts it back.
- **Written for** someone who knows a terminal and is new to this launcher.
- **Built for Terl only.**

## The three layouts

The developer named them on 2026-12-12 and said what each holds will be decided soon; the table
is the 2026-12-10 content under the new names.

| Layout | What it is to the phone | Opens on | Dock on a Workspace (2026-12-10; see 2026-12-13 below) |
|---|---|---|---|
| Home screen | The home screen | Home: pinned apps, then page marks with Search and the weather | New window, pinned apps, tool pill |
| Terminal Home screen | The home screen | A Workspace with two shell windows; Home is one move away | Pinned apps; the A-Z strip; Search, Keyboard, Mouse mode centred (2026-12-13) |
| Terminal only | An app beside the user's own launcher | A Workspace with one window; no Home page | Place, window marks, New window, tool pill |

- A layout sets: Use as, the place it opens on, the Dock rows, the status, the first windows. It
  places nothing on a Home page (2026-12-13: no clock in any shipped layout).
- A layout does not set: the Look (it follows the phone's tier), the wallpaper, keyboard, gestures,
  corners or margins.
- The Dock rows are the ones in `dock-defaults-2026-12-10.md`. Terminal Home screen (called
  Terminal Launcher on 2026-12-10) is new: Use as Home screen with the Terminal only set's
  Workspace row.

### Home's Dock and the Look (the developer, 2026-12-13)

Taken from pong (screenshot `Screenshot_20261213-205044.png`, 13 December, 20:50).

- **Home's Dock ships as pong's**: row 1 the pinned apps across the whole line; row 2 the page
  marks at the start, an empty stretch, then one group at the end holding Search, a divider and
  the weather. Home wears no status of its own: its Dock holds the marks and the weather. Built
  on `feat/home-dock-default` (`DockLayoutDefaults.home`).
- **What stands on Home's pages is the user's.** No layout places widgets on Home 1 or Home 2.
- **Status** keeps the expressive style, the only one left (the minimal or expressive switch is
  gone). Workspaces keep the shipped status.
- **The Look a new install wears is Clear where the phone passes the memory tier**; the memory
  gates stay, so a phone below them keeps the tier's Look (One phone tier, below). The preset
  numbers are being reworked in another session; corners on pong are 16 (24 ships today).
- **No shipped layout places a clock.** The first Home page starts empty.
- **Pinned apps two lines tall is refused on this Home** (the marks row stands under them): the
  developer accepts it.

### Terminal Home screen's Workspace (the developer, 2026-12-13)

- **Top bar**: the place chip and right after it the window marks, at the left; CPU, Memory and
  Weather at the right.
- **Dock**, top to bottom: the pinned apps; the A-Z strip; one group, centred, holding Search,
  Keyboard and Mouse mode.
- The A-Z strip may stand in any layout's Dock (merged `feat/az-on-workspaces`, 2026-12-13).
- **Built as a Use as choice** (the developer, 2026-12-13, until the first-launch flow takes it
  over; merged `feat/terminal-home-screen`): Settings › Use as and the setup card's first page
  offer Home screen, Terminal Home screen and Terminal only. Choosing it sets Start in to
  Workspace (leaving it sets Home); its Workspaces and Linux apps wear the Dock above; Home's Dock
  and the status are Home screen's. Not built: the two shell windows it opens with.
- **The demos and the hero video are recorded in pong's Look**, which becomes Prism (pong's
  Custom of 13 December: corners 16, Opacity 10, Blur 7, Depth 45, Shine 80).

## The First time setup card

Heading: "First time setup". It wears the in-app settings look: one tonal container per section
with hairlines between rows, the section name above it in the accent colour, split pills with a
tick for a two-way pick. A row with something inside has a downward chevron that extends the row
in place, one row at a time; its switch picks it.

| Section | Row | Line under it | Inside the row | Runs after Finish |
|---|---|---|---|---|
| (none, first on the card) | Terminal engine | (none) | A two-way pick, Termux or libghostty, in place of a switch. Starts on libghostty | Nothing |
| Recommended | GUI apps | Desktop apps from Termux, in a window | A two-way pick, Wayland or X11, right under the title, starting on Wayland. Then a demo: with Wayland, apps being tiled, moved and stacked; with X11, the one dedicated display window | Graphics packages from Termux |
| Recommended | Android integration | Replaces the need for Termux:API | Nothing | Tool install |
| AI features | Voice Dictate | Speak into any shell | A demo. Which language model | A 97 MB to 586 MB download |
| AI features | Read aloud | Hear text in four English voices | A demo | A 90 MB download |
| AI features | Coding agents | Claude Code, Codex and OpenCode, ready to sign in | Which ones, as pills. Switching the row on picks OpenCode, which has a free tier | Tool install; sign-in happens in the shell |
| AI features | Assistant | Local, or an external API | A demo. Local with one model line, or External API with a provider and a pasted key | A 2.4 GB or 3.7 GB download, or none |
| Quick start | Shell tools | fish shell with the Material theme | Nothing | Tool install |
| Quick start | fastfetch | fastfetch with .gif support | Nothing | Tool install |

- "Voice Dictate" is the row's name (it was Dictation). btop is off the card.
- A heavy feature: off, with the cost shown, still pickable.
- An impossible feature: visible in grey, with the reason. A model on a 32-bit phone is one. GUI
  apps is not: the X11 server ships for 32-bit phones (`e316e1f9ef`; the comment in
  `X11ServerSupport.java` is out of date). GUI apps is grey on the Nix edition.
- The Assistant row starts on External API on a phone that runs models slowly or not at all.
  Providers: Groq, OpenRouter, NVIDIA, Google, Custom. Groq is picked to start. "Where to get a
  free key" opens the picked provider's own key page in the browser, as Settings does today (the
  pages are in `app/src/main/assets/ai/free-assistant-providers.json`); Custom has no page.
- "GUI apps" replaces "Linux apps" everywhere in the app and the docs.
- The graphics packages install only when GUI apps is picked (today every fresh install on the
  Termux edition fetches them without asking).
- Left off the card: apps from a Linux distro, a full desktop, Layered photo wallpaper.

## The Permissions card

Heading: "Permissions", in the same settings look. Each row is titled with the permission; one
line under it says what it is for. The order is the developer's (2026-12-12).

| Row | Line under it | Shown when |
|---|---|---|
| All files access | Required for wallpaper and blur. Also sets up Termux storage links | Always |
| Allow notifications | Allows notifications from Trmx Launcher | Always |
| Notification access | Reads notifications for dots on app icons, quick reply and media controls | Layout is Home screen or Terminal Home screen |
| Location | For weather | The status shows weather (the default) |
| Privileged backend | Used for reading system stats and, optionally, locking the screen | Always |
| Default home app | Your Home button opens this launcher | Layout is Home screen or Terminal Home screen |
| Microphone | For Voice Dictate | Voice Dictate was picked on First time setup |

- Privileged backend holds a two-way pick, Shizuku or Root. A tap on either raises that one's own
  request (Shizuku's, or the superuser's); the row is ticked once one is granted.
- Every other row: a tap opens the phone's own screen at once. Back on the card, a tick shows
  what the phone now allows. After a "no" the row stays as it was and nothing asks again.
- Left off: battery exemption, Contacts, Calendar. Each is asked at the moment of use, as today.
- This reverses the October rule that kept the notification permission out of the wizard.

## The Getting around card

Added on 2026-12-12. It walks the user through the basics with demos only; the user is not made
to try each move.

Heading: "Getting around". Rows in the settings look, in sections; a chevron opens one row at a
time, the first open on arrival. Each opens to a demo and a few lines. Its button is Finish.

| Section | Row | Line under it | Inside |
|---|---|---|---|
| Trmx basics | Navigation | Swipe the Dock to move one step that way | A demo. Sideways goes through panes and windows; up and down goes through Workspaces; the row of pinned apps does not move you |
| Trmx basics | Keyboard | Bring it up and put it away | A demo of the handle on the keyboard's top edge. Up: tap a terminal, or pull up the card at the bottom. Away: tap the handle, swipe it down, or press Back. "It stays as you left it, on every page" |
| Home screen | Hold an empty spot | Edit, widgets, wallpaper and a floating terminal | A demo of the hold menu (Edit, Add widget, Wallpaper, Float terminal, Settings). Edit: tap anything to change its look or place. Float terminal: a shell in a window over Home |
| Workspace | Panes, windows, Workspaces | Definitions | A demo. Pane: one shell or one app. Window: one screen of panes. Workspace: a row of windows |
| Workspace | The Trmx key | Primary keybind / leader key | A demo of the swipe up and right on Ctrl. Three keys: the arrows Move between panes, Tab Overview, Space Search. "Hold the swipe to see every key" |
| Workspace | Overview | Every Workspace and window at once | A demo. Open: Trmx key, then Tab. Go: tap a window. Move: drag a window by its top bar. New: tap the + row for a new Workspace |
| Workspace | Pane management | Split, close, stack, move and resize | A demo. Split: Trmx key, then Enter. Close: Trmx key, then W. Minimise: tap the pill on the pane's top bar. Stack: drop a pane on another's middle. Unstack: drag its tab out. Move: drag the pill. Resize: drag the gap between panes |
| Search | Command palette | One search for apps, actions and open windows | A demo of the swipe up on the space bar. Type, then Enter runs the best match; start with > to list actions only; on Home, swipe up on an empty spot |

- Under the rows, one line: "You can open this again from Settings." Where in Settings is not
  decided.
- The developer's on 2026-12-12: the sections and their order, the row name "Navigation", the
  lines "Definitions" and "Primary keybind / leader key", the name "Pane management" (a window is
  a group of panes, so "window management" would contradict the definitions above it), and adding
  Keyboard, Overview and the foot line.
- The Home screen section is not shown on Terminal only, which has no Home page.
- "Stack" and "Unstack" are the developer's words; the glossary calls it a tab group.

## Settled as drawn on 12 December

The agent's choices in the render, which the developer settled with the rest on 2026-12-12.

- Default home app and Microphone stay on the Permissions card, after the five rows the developer
  listed.
- The Recommended rows start switched on. Every other row starts off.
- "Shell tools" keeps its title though it holds only fish.
- The card says Termux and libghostty for the engines. Settings says Standard and Fast; the build
  makes the two agree.
- A chevron only on rows with something inside: none on Android integration, Shell tools,
  fastfetch or Terminal engine.
- Getting around: the heading, its place after Permissions, the section name "Search", one Home
  row for both Edit and Float terminal, one way shown per move, Maximise and Float left off the
  Pane management list.
- The card says Stack and Unstack. The glossary says tab group; the build makes the two agree.
- Skip is a quiet word left of the button on every card; a download's size sits beside its switch.

## Settled at the recordings

- The lines under Navigation, Keyboard, Overview and Pane management, against what pong does.
- The Voice Dictate model lines (Whisper Base, Whisper Small, Parakeet) and which of 97 MB and
  586 MB belongs to which.

## After Finish

- One mark in the status counts the running jobs ("↓ 2 of 4"). A tap opens their list, with Retry
  on a failed one. The mark goes when the work is done. A failed shell install shows there too,
  and the other jobs wait for it.
- "All files access" makes `~/Downloads` (the phone's Download folder) and `~/Shared` (shared
  storage) beside the `~/storage` Termux makes. An existing file or folder with either name is
  never replaced.

## One phone tier

The wizard's `DeviceTier` and the AI card's `TaiDeviceTier` become one reading.

| Memory | Look | Assistant |
|---|---|---|
| 4 GB or less, or a weak chip | Solid | No model ticked |
| 6 GB | Frosted | Local says slow |
| 8 to 12 GB | Tinted | Local with Gemma 4 E2B |
| 16 GB or more | Tinted | Local with Gemma 4 E4B |

## The code rule

One path per job: old code is deleted in the merge that adds its replacement.

| Part of today's code | What happens to it |
|---|---|
| The wizard's seven sections, its stepper, Review and controller | Deleted |
| The sheet of twelve Setup cards | Deleted; the status mark and its list take over |
| The snapshot-and-undo store, the first-run gate, the model download run, the GUI apps install run | Kept, because the new flow calls them |
| Two phone-tier systems | One |
| The silent graphics install after the shell install | Moves under the GUI apps row |
| The blocking "Installing…" box | Gone |

No flag and no fallback. A source scan in `scripts/contract-tests.sh` fails if a deleted class
returns. `docs/en/Get_Started.md` is rewritten for this flow in the same merge.

## Not decided, on purpose

- What Terminal only's Workspace holds (Home's Dock and Terminal Home screen's Workspace settled
  2026-12-13, above).
- Where in Settings the Getting around card reopens.
- The showcase: its form, length and content. It must show these three layouts and the cards.
- The demos inside rows. What the two GUI apps demos show is decided (above); the rest is not.
- How the default wallpaper reaches a fresh install. The picture is chosen (the developer,
  2026-12-10): "Ridge", dark ridges under a teal-to-ember glow, drawn by Codex. The file is
  `~/reports/first-launch-wallpaper-2026-12-10/round-2/wallpaper-d-1440x3200.png`, not yet in the
  tree. What a fresh install shows today was not checked.
- Whether a pasted key is tested at once.
- The words on the update notice.
- Whether the store's tools install on the Nix and VAJ editions (not checked).
- The shell files' download check: the code has none today, though AGENTS.md says it verifies.
