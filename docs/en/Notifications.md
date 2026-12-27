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
swipe; see [The Dock](Dock.md#apps).

## Notification widgets
<!-- asked: how do i put the notifications widget on my home screen? | my notifications widget is blank even though i have alerts | notifications widget -->

On Home, the **Notifications** widget lists recent notifications ("All clear" when there are none),
with **Clear all**. Its apps look as they do on Home; to give it icons of its own, tap it in
[edit mode](Edit_Mode.md) and choose an **Icon pack**. The **Media** widget shows what is playing.
Both use the same notification access, and ask for it on the card if it is off. See
[Widgets](Widgets.md).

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

## The notification that keeps programs running
<!-- asked: why does trmx show a persistent notification | what is the permanent notification for | my build stops when I turn the screen off | how do I hide the keeping your programs running notification -->

While a program runs in a terminal and you leave the launcher or turn the screen off, a
notification saying **Keeping your programs running** appears after about ten seconds. It goes when
you come back, or within a minute of the last program ending. A shell waiting at its prompt does not
bring it up.

This is a rule of Android's, not of one phone maker's. Every few minutes Android checks what each
app in the background uses of the processor, the programs an app has started included. An app that
uses more than about a quarter of it, or after longer in the background only a few percent, is
closed, and a terminal takes every shell and program with it. Android leaves an app alone while it
shows a notification like this one.

- **To hide it,** hold the notification and turn it off in Android's settings. Your programs keep
  running.
- **Android may ask** to allow notifications the first time it is needed. Programs keep running if
  you say no.
- **For a long job with the screen off,** run `termux-wake-lock` first, so that the phone does not
  sleep, and `termux-wake-unlock` when it is done. The notification stays up meanwhile, and a cup marks that
  terminal in [Overview](Panes_Windows_And_Sessions.md#overview).
- **With Use as set to Terminal only,** the notification is always there.

Idle terminals have no such protection with a Home layout: when the phone runs short of memory, for a
large game say, Android may close Trmx and the terminals with it. Run `termux-wake-lock` when you
want them kept.

If programs still stop, see
[Linux apps or shells stop on their own](Launcher_Troubleshooting.md#linux-apps-or-shells-stop-on-their-own).
