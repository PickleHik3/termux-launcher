# Notifications
<!-- asked: how do i see my notifications on the home screen? | my app icons are not showing dots for notifications | notification dots -->

The launcher can show your Android notifications in four ways: dots on app icons, the Dock's
**Notifications** status item, two widgets, and a history your shell can search. Dots and history
are under **Settings → Home → Notifications**. Notification access itself is under **Settings →
System → Permissions & services**. (The pinned notification cards of 1.x sat in the status bar,
which 2.0 replaces with the Dock; they are not offered in 2.0.)

## Notification access
<!-- asked: how do i turn on notification access for the launcher? | my notifications are not showing up because access is off | turn on notification access -->

Everything on this page needs Android's notification access for the launcher. **Notification
access** on **Settings → System → Permissions & services** shows whether it is on and opens
Android's setting.

## Notification dots
<!-- asked: how do i show dots on apps with notifications? | i do not see any dots on my app icons | show notification dots -->

**Settings → Home → Notification dots** ("Show a dot on apps with
active notifications.") is off by default. A pinned app with a dot also answers the quick-reply
swipe; see [The Dock](Dock.md#pinned-apps).

## Notification widgets
<!-- asked: how do i put the notifications widget on my home screen? | my notifications widget is blank even though i have alerts | notifications widget -->

On Home, the **Notifications** widget lists recent notifications ("All clear" when there are none),
with **Clear all**. The **Media** widget shows what is playing. Both use the same notification
access, and ask for it on the card if it is off. See [Widgets](Widgets.md).

## Notification history
<!-- asked: how do i see old notifications i already dismissed? | my notification history is not saving anything -->

**Settings → Home → Notification history** records notifications so
commands and agents in Termux can read them. Nothing is recorded until you check an app.

- **Apps**: check each app whose notifications should be saved. **Search apps** filters the list.
- **Keep for**: **7 days**, **30 days** (the default), **90 days** or **1 year**.
- **Mask one-time codes**: "Codes are hidden before a notification is saved." On by default.
- **Clear history**: deletes every saved notification; the checked apps stay checked.

The history is stored on the phone, under `~/.launcherctl`. Query it from the shell:

```sh
launcherctl notifications --app com.whatsapp --since 7d
```

See [launcherctl](LauncherCtl.md) for the other options.

## Notifications from the shell
<!-- asked: how do i send a notification from the terminal? | my terminal app cannot post notifications to the phone | terminal notifications -->

Programs in the terminal can post their own Android notifications with `launcherctl notify`, or
with an OSC 99 escape sequence; buttons they send become notification actions. Those use the
launcher's **App notifications** permission under **Settings → System → Permissions & services**. See
[launcherctl](LauncherCtl.md).
