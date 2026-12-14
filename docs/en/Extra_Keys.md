# Extra keys
<!-- asked: how do I add extra keys to the dock | my extra keys disappeared after the update | add dock buttons -->

From 2.0 the extra-keys row is gone: its keys are **Dock buttons**, placed in the Dock's rows like
any other item, and everything the old extra-keys editor did is in edit mode. See
[The Dock](Dock.md):

- [What it can hold](Dock.md#what-it-can-hold): keys, combinations, modifiers, text, commands,
  launcher actions and apps.
- [Arrange the Dock](Dock.md#arrange-the-dock): adding, moving, sizing and removing buttons, and
  giving a button a second action on a swipe up.
- [Three layouts](Dock.md#three-layouts): different keys for Home, terminals and Linux apps (Display).

Extra keys written in `~/.termux/termux.properties` (`extra-keys = …`) are no longer read by the
Dock. The Dock's Layout tab offers **Add them to the Dock** once, which turns them into a row of the
Terminal layout.
