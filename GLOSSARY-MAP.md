# Glossary Map

The words the code, the docs and the developer use, one glossary file per area. Find the term
below and read only that file. A new term goes in the file for its area, alphabetically;
`scripts/check-docs.py --write` then adds it here.

**Trmx** is the desktop's name since 2026-12-12; it was **Terl** before, and older ADRs still say
Terl. Stored names keep the old spelling (`terl_*` and `terl.*` keys, the `terl+` chord prefix,
`terl-windows`). The multiplexer's three words, in code too: a **Workspace** holds **windows**
across, a window holds **panes**. The app is shown as **Trmx Launcher**.

<!-- made by scripts/check-docs.py --write: change docs/glossary/, not this table -->

| File | Terms |
|---|---|
| [desktop](docs/glossary/desktop.md) | AI page, Auto, Auto tile, A–Z index, Display, Display place, Drawer, Drawer capsule, Fit panes, Float, Full screen, Home, Home page, Landing frame, Navigation mode, Overview, Page transition, Pane, Pane picture, Place glyph, Row swipe, Saved Workspace, Section switch, Switcher, Tab group, Window, Workspace, Workspace place, Workspace Trackpad mode |
| [dock](docs/glossary/dock.md) | App deck, App page, Assistant's cursor, Assistant's line, Assistant's text field, Assistant's widget, Button hint, Button names, capsules, Control bar, Divider, Dock, Dock button, Dock chat, Dock cue, Dock editor, Dock folder, Dock layout, Dock size in landscape, Folded tabs, Frequent apps, Group, Icon size, Kept down, Keyboard handle, Keyboard mark, Navigation item, Page line, Peek card, Quick reply, Reflection and Background, Side Dock that scrolls, Status item, Status look, Status popover, Swipe on the Dock to move, Top row |
| [edit-mode](docs/glossary/edit-mode.md) | Add sheet, Board, Card, Catalogue, Edit Dock, Edit journal, Edit mode, Miniature, Number button, Own-value link, Pages view, Quick add, Status, Strip, Sub-page, Table, Thing, Workspaces capsule, Workspaces reel |
| [keys-and-settings](docs/glossary/keys-and-settings.md) | Edit keys, Field intake, Hint card, Leader, terl.conf, Trmx key |
| [local-ai](docs/glossary/local-ai.md) | Agent, Answer's state, Ask before, Assistant's terminal, Default model, Feature, Feature check, Feature group, Feature load plan, Feature request, GPU verdict, Guide index, Guided, Launcherctl, Local model, Model availability, On-device AI, Online model, Speculative decoding, Summary, TAI |
| [look-and-motion](docs/glossary/look-and-motion.md) | Adaptive legibility, Ambient effect, Backdrop layers, Backstop, Base chrome, Case, Content layer, Control style, Counter table, Demote, Display scaling, Edge, Effects preset, Element on glass, Event effect, Fancier Glass, First-layout helper, Frame pipeline, Frame step, Frost, Gate, Glass service, Global, Ground, Guard, Hold, Lazy mode, Legibility correction, Look, Material palette, Own layer, Own value, Page glass declaration, Physical surface, Plank, Promote, Raised, Screen veil, Shared frame, Slab, Thicker glass behind text, Tint amount, Vibrancy, Wearer |
| [panes-and-windows](docs/glossary/panes-and-windows.md) | Minimised pill, Pane card, Pane colour, Pane pill, Pane state mark, Separate terminal, Shell reports, Shell watch, Titlebar, Window pip |
| [project-and-process](docs/glossary/project-and-process.md) | Baseline, Budget, Companion apps, Edition, Hotfix, Integ branch, Janky, Lane, Memory step, Memory tier, Nightly, Pong, Pre-release, Release, Seams, Staging build, Tag, VAJ edition, You and the developer |
| [settings](docs/glossary/settings.md) | Setting declaration, Settings applier, Settings registry |
| [tlstore](docs/glossary/tlstore.md) | dawn, Facts strip, Featured item, Front, Header, Item, Part, Setup, Standfirst, tlstore, Upstream |
| [voice-input](docs/glossary/voice-input.md) | Cleanup, Command formatting, Dictation, Dictation key, Dictation pill, Dictation pill handle, Insert, Mic sensitivity, Panel, Pause / resume, Undo, × |
| [wallpaper-linux-apps-terminal](docs/glossary/wallpaper-linux-apps-terminal.md) | App menu, Command palette, Commit, Depth effects, Desktop, Echo, Foreign wallpaper, Framed picture, Framing, Home view, Keep moving, Layered photo, Lent buffer, Linux app, Managed wallpaper, Notice, Parallax, Reach, Read-out, Scene gallery, Scene package, Slide depth, Subject mask, Surface, Terminal engine, Terminal entry, Terminal palette, Use as, Wake, Wallpaper tilt, Wayland Display, Widget behind the subject, Window layer, X11 Display |
| [widgets](docs/glossary/widgets.md) | Bare, Calendar design, Clock face, Device, Glance, Notes, Open terminals, Widgets on glass |

<!-- end of the made table -->

Decisions are in [`docs/adr/`](docs/adr/README.md).
