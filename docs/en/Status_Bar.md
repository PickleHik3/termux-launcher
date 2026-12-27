# Status bar
<!-- asked: how do i add the clock and battery to the dock top row | the dock top row is not showing my weather widget | dock top row -->

From 2.0 the launcher draws no status bar of its own. Android's status bar keeps the clock and
notifications, and the launcher's readings are **status items** you place in the Dock or its top
row: the Workspaces, the window marks, CPU, Memory, GPU, Battery, Weather, Notifications, Clock and
Now playing. See [The Dock](Dock.md):

- [Status items and the popover](Dock.md#status-items-and-the-popover): what a tap on a reading
  shows.
- [Where you are](Dock.md#where-you-are): the Workspace numbers and window marks that replaced the
  session number and window chips.
- [The top row](Dock.md#the-top-row): up to three Dock rows standing at the top of the screen.

The weather uses Open-Meteo. With no place picked it uses the phone's location; tap the Weather
widget to pick a place instead, and then no location permission is needed. Now playing and the
notifications need **Notification access**; see [Permissions and Shizuku](Shizuku.md).
