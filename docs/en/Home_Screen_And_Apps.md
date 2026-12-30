# Home screen and apps
<!-- asked: how do I find my installed apps | where are all my apps on Home | find my apps -->

This page covers Home and launching apps: Home pages, app icons and folders, the app drawer, the
Terminal entry, searching from the shell prompt and binding an app to a key. Widgets have their own
page, [Widgets](Widgets.md); the pinned apps and the A–Z are items in [the Dock](Dock.md).

## Home pages
<!-- asked: how do I add another Home page | I accidentally deleted a Home page | add Home page -->

Home is the top of the stack (see [Learn the launcher](Learn_The_Launcher.md)). It is one or more
pages, each holding app icons, folders and widgets on one grid. Swipe sideways anywhere on a page to
turn pages; the page numbers sit in the Dock beside the house, where a tap or a slide also turns
them.

**Touch and hold an empty area** of a Home page for its menu:

- **Edit**: [edit mode](Edit_Mode.md), opened on this page.
- **Widgets**: the widget picker, straight over Home. While Home is locked, **Unlock Home** stands
  here instead. See [Lock Home](#lock-home).
- **Wallpaper**: the wallpaper card in edit mode. See [Wallpaper](Wallpaper.md).
- **Float terminal**: a new terminal floating on this Home page. See
  [Floating panes](Panes_Windows_And_Sessions.md#floating-panes).
- **Settings**.

Add, move, rename and remove Home pages in [Overview](Panes_Windows_And_Sessions.md#overview): tap
**+** after the last page, hold a page and drag it, or hold it for its menu.

With **Settings → System → Use as → Terminal only**, Home leaves the stack and its settings are
hidden.

## Lock Home
<!-- asked: how do I unlock Home | I can't move my icons or widgets | stop icons moving by accident -->

**Settings → Home → Lock Home layout** keeps icons, folders, widgets and pages where they are, so a
stray touch cannot move them. Taps still open them. Trying to change something says "Home is locked".

To change Home again, **touch and hold an empty area** and tap **Unlock Home**, or turn **Lock Home layout**
off.

## App icons and folders
<!-- asked: how do I make a folder on Home | my app icon is missing from Home | make app folder -->

- **Add an app to Home**: hold it in the drawer and choose **Add to home**, or use **Add** in edit
  mode. It goes on the page you are on, in its first free cell, or on the first page with room.
- **Tap** an icon to open the app; **hold** it for the app's menu: its notifications, its
  shortcuts, **Widgets**, **App info**, **Add to home**, **Pin** or **Unpin**, **Change icon** and
  **Uninstall**.
- **Move** icons and folders in edit mode: drag one, or carry it to the page's edge to take it to
  another page. Several apps can be picked at once.
- **Make a folder**: in edit mode, rest one icon on another. Folders can be carried between Home
  and the Dock.
- **Remove an icon**: hold it, then drag it onto **Remove**, just above the Dock. The notice that
  follows brings it back with a tap. **Uninstall** stands beside it for apps you installed.
- An app you uninstall leaves Home by itself.

**Settings → Home → Icons and labels** holds **Labels**, **Label size**, **Two-line labels**,
**Label shadow**, **Folders** (how tightly an open folder packs its apps) and **Monochrome icons**.
The icon pack and icon size are on edit mode's Home card.

## App drawer
<!-- asked: how do I open the app drawer | the app drawer won't swipe up | open app drawer | how do I hide an app from the drawer | how do I get a hidden app back -->

Swipe up on an empty area of Home for the drawer, or tap a Drawer item if you placed one in the
Dock. It is a sheet. By default the search field and an **Apps** and **Categories** switch share one
capsule at its bottom, in thumb reach; the capsule folds to a small pill as you scroll, and the
best match of a search sits nearest it. Turn **Bottom search bar** off and the switch and the
search bar stand at the top instead.

**Settings → Home → Drawer → Grid** picks how the apps are laid out:

- **Default**: Apps and Categories as two sections you switch between, with the A–Z strip beside
  the apps.
- **Vertical**: one scrolling list of apps, with the A–Z strip (hide it with **A–Z column**).
- **Pages**: apps in pages you swipe sideways, with page dots.
- **Categories**: your categories as cards you open.

Only Default has the Apps and Categories switch.

- Hold an app for its menu; **Add to home** puts it on a Home page.
- Beside your Android apps, the drawer lists, under **Linux apps**, the Linux apps installed in
  Termux or in a distro. A distro's app wears its distro's logo. See [The Linux display](X11_Display.md).
- To hide an app, Android or Linux, hold it in the drawer and tap **Hide**. A pinned app stays pinned.
  **Settings → Home → Drawer → Hidden apps** lists the ones you hid; **Show** brings one back.

**Settings → Home → Drawer** holds **Grid** (**Default**, **Vertical**, **Pages** or
**Categories**), **Icon size**, **Columns**, **Rows** (with **Pages** only), **A–Z column**,
**Use system keyboard**, **Bottom search bar**, **Sort apps into categories**,
**Re-sort apps** and **Hidden apps**. **Settings → Home → Auto-open keyboard** brings the keyboard up
with the drawer, and **Reset usage ranking** below it clears the learned
app order without changing your pinned apps.

### Categories
<!-- asked: how do I sort apps into categories | on-device AI sorting won't start | sort app categories -->

Well-known apps, and apps whose name says what they are ("VPN", "Bank", "Camera"), are placed for
you. **Sort apps into categories** is for the rest, and offers these ways:

- **On this device**: a local model sorts your apps, and nothing leaves your phone. The first time, a
  tap downloads the model. Sorting takes a few minutes; keep the phone plugged in. On phones that
  cannot run the model it says why. See [On-device AI](On_Device_AI.md). When **App categories** uses your
  online model, this row is **Online model** instead and sends your app list to that service.
- **Use an API key**: a free online service sorts them, with nothing to download. This sends your app
  list to that service.
- **Copy a prompt for an AI chat**: copies a prompt with your installed-app list to paste into any
  AI chat, then you paste its answer back. This sends your app list to that service.

**Re-sort apps** shows when it last ran and how many new apps wait to be sorted.

Browsers, file managers, VPNs and other tools are in **Utilities**. **Devices & Home** holds headphone,
watch, smart home, TV remote, printer and car apps, and **Personalisation** holds launchers, icon
packs, wallpapers, widgets, themes and keyboards.

A row above the categories says when some of your apps have a better place: in a category that arrived
after your drawer was set up, or where a model would put them after you delete a category, fill one, or
keep suggested categories. Tap **Review** to see them all on one card, each app under the category it would
go to, with where it is now. Categories you don't have yet are marked **New**. Untick any app you want to
keep where it is, or a whole category at its heading, and tap **Move**. Moves that look wrong come first,
under **Check these**, and only happen if you tick them. **Don't move** turns everything down, and a new
category with no app ticked isn't offered again. The cross closes the card and keeps the row for later. Apps
you placed by hand stay where you put them. If a sort didn't finish, the row offers **Try again**.

## The Terminal entry
<!-- asked: how do I open the terminal from Home | the Terminal entry won't open | open terminal -->

**Terminal**, **Assistant** and **Display** are the launcher's own entries. They are not in the app
drawer: add them to the [Dock](Dock.md) or to Home from edit mode, or find them by name in the
[command palette](Command_Palette_And_Actions.md).

With **Terminal** on the Dock or Home:

- **Tap** it to go to the terminal at the pane you left, or to open one if there is none.
- **Hold** it to open a new terminal floating over the page you are on.

## Search from the shell prompt
<!-- asked: how do I search apps from the shell prompt | the percent search isn't finding apps | search from shell -->

At an idle prompt, type the app-search prefix and a query:

```text
%settings
%camera
```

Tap a match to launch it. Clear the query to go back.

- **Settings → Workspace → Search → App search prefix** changes the `%` if it clashes with your
  shell. Turn **Search apps from the terminal** off there and the prefix types like any other
  character; the app drawer and the Command palette still search.
- **Open the only match** opens the app by itself when a search finds just one.

The [command palette](Command_Palette_And_Actions.md) lists installed apps too: tap Search in the
Dock and type an app's name.

## Bind an app to a key
<!-- asked: how do I bind an app to a key | my app keybinding won't work | bind app key -->

1. Open the command palette and find the app.
2. Long-press its row, then press a key combination with a modifier.
3. Confirm. The binding is written to `~/.termux/termux-launcher-bindings.conf` and works at once.

A bare letter is refused so normal typing is never swallowed. See
[Custom keybindings](Custom_Keybindings.md).

## Make it your home app
<!-- asked: how do I make Trmx my home app | Trmx isn't set as the default home app | set default home -->

The last page of setup offers it. Otherwise open **Settings → System →
Default home app** and pick Trmx Launcher. Pick another app there to go back to it. See
[Get started](Get_Started.md).
