# Decisions

<!-- made by scripts/check-docs.py --write: change the ADRs, not this page -->

Why the launcher is the way it is, one decision per record. A superseded record no longer holds: read
the one that replaced it. One that says "changed by" holds but for what the newer records say; the newest
wins. Some records name specs and research that are deleted since; find one with
`git log --all -- <path>`. How to add a record is in [CONTRIBUTING.md](../../CONTRIBUTING.md#docs).

| ADR | Decision | Status |
|---|---|---|
| [0001](0001-sizes-live-in-the-layout-store.md) | Keyboard height, keyboard chin and dock height live in the per-place, per-orientation layout store | accepted, changed by [0003](0003-one-layout-and-look-for-every-place.md) |
| [0002](0002-parallax-uses-a-pre-blurred-wide-frame.md) | Wallpaper parallax reads from a pre-blurred wide frame, not a real-time blur | superseded by [0004](0004-every-glass-surface-samples-the-shared-frame.md) |
| [0003](0003-one-layout-and-look-for-every-place.md) | One layout and one look for every place; places differ only in state | accepted, changed by [0008](0008-one-wall-two-halves.md) (superseded), [0012](0012-one-module-owns-a-crossing-from-begin-to-land.md), [0051](0051-the-dock-is-three-layouts-of-buttons.md) |
| [0004](0004-every-glass-surface-samples-the-shared-frame.md) | Every glass surface samples the shared frame at its live position; the frame is held at blur resolution | accepted, changed by [0005](0005-fancier-glass-refracts-the-shared-frame.md), [0006](0006-the-shared-frame-goes-live-for-generated-backgrounds.md) (superseded), [0017](0017-one-grid-for-every-look-value.md), [0018](0018-each-chrome-element-is-one-surface.md), [0021](0021-glass-records-what-is-beneath-it.md) |
| [0005](0005-fancier-glass-refracts-the-shared-frame.md) | Fancier Glass draws the shared frame through one AGSL refraction, as the paint shader | accepted, changed by [0102](0102-the-launcher-can-wear-a-wallpaper-of-its-own.md) |
| [0006](0006-the-shared-frame-goes-live-for-generated-backgrounds.md) | The shared frame goes live for generated backgrounds, and the system keeps the rest pose | superseded |
| [0007](0007-one-shape-model-for-chrome-and-canvas.md) | One shape model decides the chrome's shapes, for the live launcher and the layout canvas alike | accepted, changed by [0017](0017-one-grid-for-every-look-value.md) |
| [0008](0008-one-wall-two-halves.md) | One wall, two halves: Home drops the pane model, the Workspace keeps it | superseded by [0009](0009-one-chrome-across-the-wall.md), [0015](0015-the-wall-is-a-list-of-pages.md) |
| [0009](0009-one-chrome-across-the-wall.md) | One chrome across the wall: Home and the Workspace share one layout, bar and dock | accepted, changed by [0011](0011-one-owner-for-the-docks-measurements.md), [0015](0015-the-wall-is-a-list-of-pages.md), [0017](0017-one-grid-for-every-look-value.md), [0018](0018-each-chrome-element-is-one-surface.md) |
| [0010](0010-home-widgets-one-clock-measured-ink-smaller-set.md) | Home widgets: one Clock on the bar's faces, measured ink, and a smaller set | accepted |
| [0011](0011-one-owner-for-the-docks-measurements.md) | One owner for the dock's measurements and dressing, measured from a snapshot of both halves | accepted, changed by [0012](0012-one-module-owns-a-crossing-from-begin-to-land.md), [0017](0017-one-grid-for-every-look-value.md) |
| [0012](0012-one-module-owns-a-crossing-from-begin-to-land.md) | One module owns a crossing from begin to land, and the dock's dress morphs with the wall | accepted, changed by [0015](0015-the-wall-is-a-list-of-pages.md), [0016](0016-the-wall-lays-out-one-cell-per-page.md), [0018](0018-each-chrome-element-is-one-surface.md), [0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md), [0030](0030-pages-sides-and-the-bottom-stack.md) |
| [0013](0013-each-half-wears-its-own-look.md) | Each half of the wall wears its own Look | superseded by [0015](0015-the-wall-is-a-list-of-pages.md), [0017](0017-one-grid-for-every-look-value.md), [0031](0031-the-chrome-wears-one-look-a-page-carries-what-differs.md) |
| [0014](0014-legibility-is-one-contract.md) | Legibility is one contract: a pair table, solved against a bounded ground | accepted, changed by [0029](0029-each-glass-surface-keeps-one-picture.md) |
| [0015](0015-the-wall-is-a-list-of-pages.md) | The wall is a list of pages | accepted, changed by [0016](0016-the-wall-lays-out-one-cell-per-page.md), [0017](0017-one-grid-for-every-look-value.md), [0020](0020-one-layout-per-page-kind.md), [0022](0022-the-assistant-is-a-page-kind.md), [0049](0049-one-item-model.md) |
| [0016](0016-the-wall-lays-out-one-cell-per-page.md) | The wall lays out one cell per page, with stills | accepted, changed by [0018](0018-each-chrome-element-is-one-surface.md) |
| [0017](0017-one-grid-for-every-look-value.md) | One grid for every look value | accepted, changed by [0018](0018-each-chrome-element-is-one-surface.md), [0020](0020-one-layout-per-page-kind.md), [0023](0023-the-chrome-stays-put-pages-carry-their-own.md), [0031](0031-the-chrome-wears-one-look-a-page-carries-what-differs.md) |
| [0018](0018-each-chrome-element-is-one-surface.md) | Each chrome element is one surface, owned by one module | accepted, changed by [0020](0020-one-layout-per-page-kind.md), [0023](0023-the-chrome-stays-put-pages-carry-their-own.md), [0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md), [0029](0029-each-glass-surface-keeps-one-picture.md), [0031](0031-the-chrome-wears-one-look-a-page-carries-what-differs.md), [0032](0032-a-glass-card-keeps-its-rest-size.md), [0038](0038-one-control-bar.md), [0057](0057-the-pinned-apps-have-one-design.md), [0063](0063-glass-is-resolved-per-wearer-and-handed-out-by-the-service.md) |
| [0019](0019-a-pane-resizes-on-pause-not-live.md) | A pane resizes when the drag pauses, not live, and always draws inside its frame | accepted |
| [0020](0020-one-layout-per-page-kind.md) | One layout per page kind | accepted, changed by [0022](0022-the-assistant-is-a-page-kind.md), [0023](0023-the-chrome-stays-put-pages-carry-their-own.md), [0025](0025-the-workspace-is-terminal-display-and-assistant.md) (superseded), [0057](0057-the-pinned-apps-have-one-design.md) |
| [0021](0021-glass-records-what-is-beneath-it.md) | Glass records what is beneath it | accepted, changed by [0029](0029-each-glass-surface-keeps-one-picture.md) |
| [0022](0022-the-assistant-is-a-page-kind.md) | The Assistant is a page kind | accepted, changed by [0025](0025-the-workspace-is-terminal-display-and-assistant.md) (superseded), [0027](0027-ai-requests-go-through-one-feature-request.md), [0035](0035-the-model-chooses-the-app-does.md), [0043](0043-the-assistant-is-the-ai-page.md), [0075](0075-the-assistants-terminal-is-its-own.md), [0079](0079-the-assistants-text-field-is-part-of-its-dock.md) |
| [0023](0023-the-chrome-stays-put-pages-carry-their-own.md) | The chrome stays put; pages carry their own | accepted, changed by [0030](0030-pages-sides-and-the-bottom-stack.md), [0057](0057-the-pinned-apps-have-one-design.md) |
| [0024](0024-the-wallpaper-moves-in-glsl.md) | The wallpaper moves in GLSL, fed by the user | accepted, changed by [0044](0044-a-photo-wallpaper-can-be-layered.md), [0066](0066-a-shader-wallpaper-rests-until-something-wakes-it.md) |
| [0025](0025-the-workspace-is-terminal-display-and-assistant.md) | The Workspace is Terminal, Display and Assistant pages | superseded by [0037](0037-every-shell-is-a-window.md) |
| [0026](0026-both-terminal-cores-serve-rows-through-one-interface.md) | Both terminal cores serve rows through one interface | accepted |
| [0027](0027-ai-requests-go-through-one-feature-request.md) | AI requests go through one Feature request | accepted |
| [0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md) | One frame pipeline; a view property has one writer | accepted |
| [0029](0029-each-glass-surface-keeps-one-picture.md) | Each glass surface keeps one picture for its life | accepted, changed by [0031](0031-the-chrome-wears-one-look-a-page-carries-what-differs.md), [0063](0063-glass-is-resolved-per-wearer-and-handed-out-by-the-service.md) |
| [0030](0030-pages-sides-and-the-bottom-stack.md) | Pages, sides and the bottom stack | accepted, changed by [0032](0032-a-glass-card-keeps-its-rest-size.md) |
| [0031](0031-the-chrome-wears-one-look-a-page-carries-what-differs.md) | The chrome wears one look; a page carries what differs | accepted, changed by [0033](0033-glass-is-a-physical-material.md), [0040](0040-looks-are-edited-where-they-are.md) |
| [0032](0032-a-glass-card-keeps-its-rest-size.md) | A glass card keeps its rest size; what differs between rests is two cards | accepted |
| [0033](0033-glass-is-a-physical-material.md) | Glass is a physical material; its controls scale physical parameters | accepted |
| [0034](0034-a-home-press-clears-then-goes-home.md) | A home press clears what is open, then goes home | accepted, changed by [0056](0056-one-owner-for-a-home-press-motion.md) |
| [0035](0035-the-model-chooses-the-app-does.md) | The model chooses, the app does | accepted, changed by [0075](0075-the-assistants-terminal-is-its-own.md), [0078](0078-a-capable-model-gets-plain-tools.md) |
| [0036](0036-every-shell-shares-one-runtime-folder.md) | Every shell shares one runtime folder | accepted |
| [0037](0037-every-shell-is-a-window.md) | Every shell is a window | accepted, changed by [0043](0043-the-assistant-is-the-ai-page.md), [0045](0045-auto-is-the-one-layout.md), [0055](0055-the-display-has-a-place-of-its-own.md), [0101](0101-a-separate-terminal-is-an-activity-of-its-own.md) |
| [0038](0038-one-control-bar.md) | One control bar; windows keep every touch | accepted, changed by [0042](0042-the-terl-key-is-the-leader.md), [0048](0048-a-workspace-is-a-row-of-bays.md), [0051](0051-the-dock-is-three-layouts-of-buttons.md), [0073](0073-the-dock-is-how-you-move.md) |
| [0039](0039-terl.md) | Terl: a new name and a new repository for v2 | accepted |
| [0040](0040-looks-are-edited-where-they-are.md) | Looks are edited where they are; Settings holds behaviour | accepted |
| [0041](0041-the-settings-store-is-the-truth.md) | The settings store is the truth; terl.conf applies once | accepted |
| [0042](0042-the-terl-key-is-the-leader.md) | The Terl key is the leader | accepted |
| [0043](0043-the-assistant-is-the-ai-page.md) | The Assistant is the AI page | accepted, changed by [0079](0079-the-assistants-text-field-is-part-of-its-dock.md) |
| [0044](0044-a-photo-wallpaper-can-be-layered.md) | A photo wallpaper can be layered, by an effect the launcher ships | accepted, changed by [0047](0047-a-wallpaper-is-a-home-view-with-reach.md), [0052](0052-one-edit-mode.md), [0064](0064-one-widget-stands-behind-the-subject.md), [0097](0097-a-place-is-a-column-and-a-row.md) |
| [0045](0045-auto-is-the-one-layout.md) | Auto is the one layout | accepted, changed by [0048](0048-a-workspace-is-a-row-of-bays.md) |
| [0046](0046-trackpad-is-a-workspace-mode.md) | Trackpad is a Workspace mode | accepted, changed by [0073](0073-the-dock-is-how-you-move.md) |
| [0047](0047-a-wallpaper-is-a-home-view-with-reach.md) | A wallpaper is a home view with reach around it | accepted, changed by [0097](0097-a-place-is-a-column-and-a-row.md) |
| [0048](0048-a-workspace-is-a-row-of-bays.md) | A Workspace is a row of bays | accepted, changed by [0050](0050-new-windows-split-where-you-are.md), [0069](0069-a-resize-trades-space-and-pushing-is-a-switch.md) |
| [0049](0049-one-item-model.md) | Home, the dock and folders are one item model | accepted |
| [0050](0050-new-windows-split-where-you-are.md) | New windows split where you are | accepted, changed by [0054](0054-three-words-one-action-set.md), [0073](0073-the-dock-is-how-you-move.md) |
| [0051](0051-the-dock-is-three-layouts-of-buttons.md) | The Dock is three layouts of buttons | accepted, changed by [0052](0052-one-edit-mode.md), [0079](0079-the-assistants-text-field-is-part-of-its-dock.md) |
| [0052](0052-one-edit-mode.md) | One edit mode | accepted, changed by [0053](0053-edit-mode-shows-a-miniature.md) |
| [0053](0053-edit-mode-shows-a-miniature.md) | Edit mode shows a miniature | accepted |
| [0054](0054-three-words-one-action-set.md) | Three words, one action set | accepted |
| [0055](0055-the-display-has-a-place-of-its-own.md) | The Display can have a place of its own | accepted |
| [0056](0056-one-owner-for-a-home-press-motion.md) | One owner for a home press's motion | accepted |
| [0057](0057-the-pinned-apps-have-one-design.md) | The Pinned apps have one design | accepted |
| [0058](0058-linux-windows-at-rest-own-a-layer.md) | A Linux window at rest stands on its own layer | accepted |
| [0059](0059-linux-apps-draw-into-buffers-the-host-owns.md) | Linux apps draw into buffers the host owns | accepted |
| [0060](0060-lent-buffers-on-every-turnip-adreno-and-on-mali-through-the-wrapper.md) | Lent buffers on every Turnip Adreno, and on Mali through the wrapper | accepted |
| [0061](0061-virgl-apps-draw-into-cpu-writable-lent-buffers.md) | Virgl apps draw into CPU-writable lent buffers | accepted |
| [0062](0062-windows-with-shadows-rounded-corners-or-a-content-subsurface-stand-on-their-own-layers.md) | Windows with shadows, rounded corners or a content subsurface stand on their own layers | accepted |
| [0063](0063-glass-is-resolved-per-wearer-and-handed-out-by-the-service.md) | Glass is resolved per wearer and handed out by the Glass service | accepted |
| [0064](0064-one-widget-stands-behind-the-subject.md) | One widget stands behind the subject, as a picture of itself | accepted |
| [0065](0065-the-launcher-judges-memory-pressure-itself.md) | The launcher judges memory pressure itself, and every pixel store's budget follows the phone's tier | accepted |
| [0066](0066-a-shader-wallpaper-rests-until-something-wakes-it.md) | A shader wallpaper rests until something wakes it, and its knobs tune it without code | accepted |
| [0067](0067-glass-goes-live-only-where-something-is-beneath-it.md) | Glass goes live only where something other than a still wallpaper is beneath it | accepted |
| [0068](0068-a-character-is-fitted-to-its-cells-never-stretched.md) | A character is fitted to its cells, never stretched | accepted |
| [0069](0069-a-resize-trades-space-and-pushing-is-a-switch.md) | A resize trades space, and pushing is a switch | accepted |
| [0070](0070-a-screen-effect-is-one-layer-over-the-screen.md) | A screen effect is one layer over the screen, and each pane bends and lights its own picture | accepted, changed by [0074](0074-a-crt-makes-the-chrome-a-television-set.md), [0077](0077-every-screen-effect-dresses-the-controls.md) |
| [0071](0071-an-effects-preset-names-the-switches.md) | An effects preset names where the switches stand, and never locks one | accepted |
| [0072](0072-a-graphics-driver-is-used-once-this-phone-has-tested-it.md) | A graphics driver is used only once this phone has tested it | accepted |
| [0073](0073-the-dock-is-how-you-move.md) | The Dock is how you move; the edge hold retires | accepted, changed by [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [0074](0074-a-crt-makes-the-chrome-a-television-set.md) | A CRT makes the chrome a television set, and only the panes are screens | accepted, changed by [0077](0077-every-screen-effect-dresses-the-controls.md), [0080](0080-a-screen-effect-reaches-the-assistants-page.md), [0100](0100-a-screen-effects-controls-are-as-see-through-as-their-glass.md) |
| [0075](0075-the-assistants-terminal-is-its-own.md) | An online model works in a terminal of its own, and asks before each command | accepted, changed by [0078](0078-a-capable-model-gets-plain-tools.md), [0090](0090-the-assistant-is-a-chat-and-colour-says-what-a-step-did.md) |
| [0076](0076-notifications-are-summed-up-when-asked.md) | Notifications are summed up when asked, and leave the phone only on a yes | accepted |
| [0077](0077-every-screen-effect-dresses-the-controls.md) | Every screen effect dresses the controls, and a CRT's have a style of their own | accepted, changed by [0080](0080-a-screen-effect-reaches-the-assistants-page.md), [0100](0100-a-screen-effects-controls-are-as-see-through-as-their-glass.md) |
| [0078](0078-a-capable-model-gets-plain-tools.md) | A capable model gets plain tools, a small one stays guided | accepted, changed by [0081](0081-pi-extensions-run-in-a-node-process-of-their-own.md), [0082](0082-what-the-agent-can-do-stands-where-it-is-used.md), [0083](0083-launcherctl-speaks-of-workspaces-windows-and-panes.md), [0084](0084-the-assistant-keeps-what-the-user-said-and-made.md), [0085](0085-what-waits-for-the-user-stands-over-their-chats.md), [0086](0086-an-agent-calls-its-terminals-by-name.md), [0090](0090-the-assistant-is-a-chat-and-colour-says-what-a-step-did.md) |
| [0079](0079-the-assistants-text-field-is-part-of-its-dock.md) | The Assistant's text field is part of its Dock | accepted, changed by [0082](0082-what-the-agent-can-do-stands-where-it-is-used.md), [0096](0096-a-chat-says-where-it-works-and-takes-any-file.md), [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [0080](0080-a-screen-effect-reaches-the-assistants-page.md) | A screen effect reaches the Assistant's page | accepted, changed by [0090](0090-the-assistant-is-a-chat-and-colour-says-what-a-step-did.md) |
| [0081](0081-pi-extensions-run-in-a-node-process-of-their-own.md) | pi's extensions run in a Node process of their own | accepted |
| [0082](0082-what-the-agent-can-do-stands-where-it-is-used.md) | What the agent can do stands where it is used | accepted, changed by [0096](0096-a-chat-says-where-it-works-and-takes-any-file.md) |
| [0083](0083-launcherctl-speaks-of-workspaces-windows-and-panes.md) | launcherctl speaks of Workspaces, windows and panes, and is made for the agent first | accepted, changed by [0086](0086-an-agent-calls-its-terminals-by-name.md) |
| [0084](0084-the-assistant-keeps-what-the-user-said-and-made.md) | The Assistant keeps what the user said and made, and lets the rest go | accepted |
| [0085](0085-what-waits-for-the-user-stands-over-their-chats.md) | What waits for the user stands over their chats | accepted, changed by [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [0086](0086-an-agent-calls-its-terminals-by-name.md) | An agent calls its terminals by name, and what it has launcherctl do is asked about when it arrives | accepted |
| [0087](0087-the-assistant-uses-other-apps-under-a-stop-button.md) | The Assistant uses other apps under a Stop button | accepted, changed by [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [0088](0088-releases-get-a-key-of-their-own.md) | Releases get a key of their own, and every one of them carries the old key's word for it | accepted |
| [0089](0089-the-launcher-writes-its-own-skill.md) | The launcher writes the skill that tells coding agents about it | accepted |
| [0090](0090-the-assistant-is-a-chat-and-colour-says-what-a-step-did.md) | The Assistant is a chat, and colour says what a step did | accepted, changed by [0092](0092-the-page-holds-what-was-said-the-field-what-is-done.md), [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [0091](0091-the-assistant-gives-work-to-coding-agents.md) | The Assistant gives work to the coding agents that are installed | accepted, changed by [0094](0094-the-user-talks-with-a-coding-agent-and-signs-in-from-the-page.md), [0098](0098-every-model-stands-in-one-list.md) |
| [0092](0092-the-page-holds-what-was-said-the-field-what-is-done.md) | The page holds what was said, the field says what the Assistant is doing | accepted, changed by [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [0093](0093-the-assistant-uses-the-web-in-a-browser-of-its-own.md) | The Assistant uses the web in a browser of its own | accepted |
| [0094](0094-the-user-talks-with-a-coding-agent-and-signs-in-from-the-page.md) | The user talks with a coding agent on the Assistant page, and signs in there | accepted, changed by [0098](0098-every-model-stands-in-one-list.md) |
| [0095](0095-a-shell-reports-to-the-service.md) | A shell reports to the service, and one activity decides the colours | accepted |
| [0096](0096-a-chat-says-where-it-works-and-takes-any-file.md) | A chat says where it works, and takes any file | accepted, changed by [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| [0097](0097-a-place-is-a-column-and-a-row.md) | A place is a column and a row, and the wallpaper shows where it is | accepted |
| [0098](0098-every-model-stands-in-one-list.md) | Every model stands in one list, an agent's too | accepted |
| [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) | The Assistant is one piece of glass, and a cursor | accepted |
| [0100](0100-a-screen-effects-controls-are-as-see-through-as-their-glass.md) | A screen effect's controls are as see-through as their glass | accepted |
| [0101](0101-a-separate-terminal-is-an-activity-of-its-own.md) | A separate terminal is an activity of its own | accepted |
| [0102](0102-the-launcher-can-wear-a-wallpaper-of-its-own.md) | The launcher can wear a wallpaper of its own | accepted |
| [0103](0103-a-chat-can-work-in-a-separate-linux-folder.md) | A chat can work in a separate Linux folder | accepted |
