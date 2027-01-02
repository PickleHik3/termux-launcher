# Decisions

<!-- made by scripts/check-docs.py --write: change the ADRs, not this page -->

Why the launcher is the way it is, one decision per record. Each says what holds now: when a decision
changes, its record is rewritten, and one of which nothing holds is deleted, so a number can be missing.
What was decided before is in git history. How to add a record is in [CONTRIBUTING.md](../../CONTRIBUTING.md#docs).

| ADR | Decision |
|---|---|
| [0004](0004-every-glass-surface-samples-the-shared-frame.md) | Every glass surface samples one stored frame, where it stands |
| [0005](0005-fancier-glass-refracts-the-shared-frame.md) | One shader bends every glass surface |
| [0010](0010-home-widgets-one-clock-measured-ink-smaller-set.md) | The launcher's own widgets: one Clock, measured ink, a small set |
| [0014](0014-legibility-is-one-contract.md) | Legibility is one contract |
| [0015](0015-home-is-a-list-of-pages.md) | Home is a list of pages |
| [0019](0019-a-pane-resizes-on-pause-not-live.md) | A terminal is resized once, when the drag ends, and always draws inside its frame |
| [0020](0020-what-the-launcher-keeps-about-its-layout.md) | What the launcher keeps about its layout |
| [0024](0024-the-wallpaper-moves-in-glsl.md) | The wallpaper moves in GLSL, and a user can bring their own |
| [0026](0026-both-terminal-cores-serve-rows-through-one-interface.md) | Both terminal engines serve rows through one interface |
| [0027](0027-ai-requests-go-through-one-feature-request.md) | AI requests go through one Feature request |
| [0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md) | One frame pipeline; a view property has one writer |
| [0029](0029-each-glass-surface-keeps-one-picture.md) | Each glass surface keeps one picture for its life |
| [0030](0030-a-page-has-one-contract-and-its-own-rest.md) | A page has one contract, and is sized for its own rest |
| [0031](0031-one-look-and-what-may-differ.md) | There is one look; few things may differ from it |
| [0033](0033-glass-is-a-physical-material.md) | Glass is a physical material, and its controls are physical |
| [0034](0034-a-home-press-clears-then-goes-home.md) | A home press clears what is open, then goes home |
| [0035](0035-the-model-chooses-the-app-does.md) | The model chooses, the app does |
| [0036](0036-every-shell-shares-one-runtime-folder.md) | Every shell shares one runtime folder |
| [0037](0037-every-shell-and-app-is-a-pane.md) | Every shell and every Linux app is a pane in one stack of places |
| [0038](0038-one-dock.md) | One Dock; panes keep every touch |
| [0039](0039-the-app-is-trmx-launcher-and-keeps-termuxs-package.md) | The app is Trmx Launcher, and keeps Termux's package |
| [0040](0040-looks-are-edited-where-they-are.md) | Looks are edited where they are; Settings holds behaviour |
| [0041](0041-the-settings-store-is-the-truth.md) | The settings store is the truth; a settings file applies once |
| [0042](0042-the-trmx-key-is-the-leader.md) | The Trmx key is the leader |
| [0043](0043-the-assistant-is-a-page-beside-home.md) | The Assistant is a page beside Home |
| [0044](0044-a-photo-wallpaper-can-be-layered.md) | A photo can have depth, by an effect the launcher ships |
| [0046](0046-trackpad-is-a-workspace-mode.md) | Trackpad is a mode of the whole Workspace |
| [0047](0047-a-wallpaper-is-a-home-view-with-reach.md) | A wallpaper is a home view with room round it |
| [0048](0048-a-workspace-is-a-row-of-windows.md) | A Workspace is a row of windows |
| [0049](0049-one-item-model.md) | Home, the Dock and folders are one item model |
| [0050](0050-new-windows-split-where-you-are.md) | A new pane splits where you are |
| [0051](0051-the-dock-is-layouts-of-buttons.md) | The Dock is layouts of buttons, and they are the user's |
| [0052](0052-one-edit-mode.md) | One edit mode |
| [0053](0053-edit-mode-shows-a-miniature.md) | Edit mode shows a miniature |
| [0054](0054-three-words-one-action-set.md) | Three words, one action set |
| [0055](0055-the-display-has-a-place-of-its-own.md) | The Display can have a place of its own |
| [0056](0056-one-owner-for-a-home-press-motion.md) | One owner for a home press's motion |
| [0057](0057-the-pinned-apps-have-one-design.md) | The pinned apps have one design |
| [0058](0058-linux-windows-at-rest-own-a-layer.md) | A Linux window at rest stands on its own layer |
| [0059](0059-linux-apps-draw-into-buffers-the-host-owns.md) | Linux apps draw into buffers the host owns |
| [0060](0060-lent-buffers-on-every-turnip-adreno-and-on-mali-through-the-wrapper.md) | Lent buffers on every Turnip Adreno, and on Mali through the wrapper |
| [0061](0061-virgl-apps-draw-into-cpu-writable-lent-buffers.md) | Virgl apps draw into CPU-writable lent buffers |
| [0062](0062-windows-with-shadows-rounded-corners-or-a-content-subsurface-stand-on-their-own-layers.md) | Windows with shadows, rounded corners or a content subsurface stand on their own layers |
| [0063](0063-glass-is-resolved-per-wearer-and-handed-out-by-the-service.md) | Glass is resolved per wearer and handed out by the Glass service |
| [0064](0064-one-widget-stands-behind-the-subject.md) | One widget stands behind the subject, as a picture of itself |
| [0065](0065-the-launcher-judges-memory-pressure-itself.md) | The launcher judges memory pressure itself, and every pixel store's budget follows the phone's tier |
| [0066](0066-a-shader-wallpaper-rests-until-something-wakes-it.md) | A shader wallpaper rests until something wakes it, and knobs tune it without code |
| [0067](0067-glass-goes-live-only-where-something-is-beneath-it.md) | Glass goes live only where something other than a still wallpaper is beneath it |
| [0068](0068-a-character-is-fitted-to-its-cells-never-stretched.md) | A character is fitted to its cells, never stretched |
| [0069](0069-a-resize-trades-space-and-pushing-is-a-switch.md) | A border trades space, and pushing is a switch |
| [0070](0070-each-pane-is-a-screen-of-its-own.md) | Each pane is a screen of its own |
| [0071](0071-an-effects-preset-names-the-switches.md) | An effects preset names where the switches stand, and never locks one |
| [0072](0072-a-graphics-driver-is-used-once-this-phone-has-tested-it.md) | A graphics driver is used only once this phone has tested it |
| [0073](0073-the-dock-is-how-you-move.md) | The Dock is how you move |
| [0074](0074-a-crt-makes-the-chrome-a-television-set.md) | A screen effect dresses the controls as equipment, and only the panes are screens |
| [0075](0075-the-assistants-terminal-is-its-own.md) | The Assistant works in a terminal of its own |
| [0076](0076-notifications-are-summed-up-when-asked.md) | Notifications are summed up when asked, and leave the phone only on a yes |
| [0077](0077-every-screen-effect-dresses-the-controls.md) | Five styles for a screen effect's controls |
| [0078](0078-a-capable-model-gets-plain-tools.md) | A capable model gets plain tools, a small one stays guided |
| [0079](0079-the-assistants-text-field-is-part-of-its-dock.md) | The Assistant's text field is part of its Dock |
| [0080](0080-a-screen-effect-reaches-the-assistants-page.md) | A screen effect reaches the Assistant's page |
| [0081](0081-pi-extensions-run-in-a-node-process-of-their-own.md) | pi's extensions run in a Node process of their own |
| [0082](0082-what-the-agent-can-do-stands-where-it-is-used.md) | What the agent can do stands where it is used |
| [0083](0083-launcherctl-speaks-of-workspaces-windows-and-panes.md) | launcherctl speaks of Workspaces, windows and panes, and is made for the agent first |
| [0084](0084-the-assistant-keeps-what-the-user-said-and-made.md) | The Assistant keeps what the user said and made, and lets the rest go |
| [0085](0085-what-waits-for-the-user-stands-over-their-chats.md) | What waits for the user stands over their chats |
| [0086](0086-an-agent-calls-its-terminals-by-name.md) | An agent calls its terminals by name, and what it has launcherctl do is asked about when it arrives |
| [0087](0087-the-assistant-uses-other-apps-under-a-stop-button.md) | The Assistant uses other apps under a Stop button |
| [0088](0088-releases-get-a-key-of-their-own.md) | Releases get a key of their own, and every one of them carries the old key's word for it |
| [0089](0089-the-launcher-writes-its-own-skill.md) | The launcher writes the skill that tells coding agents about it |
| [0090](0090-the-assistant-is-a-chat-and-colour-says-what-a-step-did.md) | The Assistant is a chat, and colour says what a step did |
| [0091](0091-the-assistant-gives-work-to-coding-agents.md) | The Assistant gives work to the coding agents that are installed |
| [0092](0092-the-page-holds-what-was-said-the-field-what-is-done.md) | The page holds what was said, the field says what the Assistant is doing |
| [0093](0093-the-assistant-uses-the-web-in-a-browser-of-its-own.md) | The Assistant uses the web in a browser of its own |
| [0094](0094-the-user-talks-with-a-coding-agent-and-signs-in-from-the-page.md) | The user talks with a coding agent on the Assistant page, and signs in there |
| [0095](0095-a-shell-reports-to-the-service.md) | A shell reports to the service, and one activity decides the colours |
| [0096](0096-a-chat-says-where-it-works-and-takes-any-file.md) | A chat says where it works, and takes any file |
| [0097](0097-a-place-is-a-column-and-a-row.md) | A place is a column and a row, and the wallpaper shows where it is |
| [0098](0098-every-model-stands-in-one-list.md) | Every model stands in one list, an agent's too |
| [0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) | The Assistant is one piece of glass, and a cursor |
| [0100](0100-a-screen-effects-controls-are-as-see-through-as-their-glass.md) | A screen effect's controls are as see-through as their glass |
| [0101](0101-a-separate-terminal-is-an-activity-of-its-own.md) | A separate terminal is an activity of its own |
| [0102](0102-the-launcher-can-wear-a-wallpaper-of-its-own.md) | The launcher can wear a wallpaper of its own |
| [0103](0103-a-chat-can-work-in-a-separate-linux-folder.md) | A chat can work in a separate Linux folder |
| [0104](0104-the-x11-server-is-termux-x11-inside-the-app.md) | The X11 server is Termux:X11, inside the app |
| [0105](0105-the-first-time-the-assistant-asks-who-answers.md) | The first time it is opened, the Assistant asks who answers |
| [0106](0106-an-agent-sees-the-launcher-as-the-launcher-draws-it.md) | An agent sees the launcher as the launcher draws it |
| [0107](0107-what-a-chat-changes-of-the-launcher-can-go-back.md) | What a chat changes of the launcher can go back |
| [0108](0108-a-chat-shows-pictures-from-the-phone.md) | A chat shows pictures from the phone |
| [0109](0109-home-is-arranged-from-outside-as-one-file.md) | Home is arranged from outside as one file |
