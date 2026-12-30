---
status: accepted
date: 2026-12-30
---

# The Assistant uses other apps under a Stop button

Decided with the developer on 2026-12-30, from a proposal page with pictures: "an experimental section in the AI
settings page, where users can hard toggle some switches such as; Phone control (phone control using shizuku or su)
where agent can drive the device itself". It asks once for each app in a chat, and what stands over the apps while
it works is a round Stop button and no more.

## Decision

1. **A page named Experimental**, one row on the AI page. Its switches start off and are no launcher settings:
   `launcherctl` and the Assistant's own tools change those, and must not be able to switch this on.
2. **One tool, `phone`**, which is not in the model's list while its switch is off. The same thing done by hand,
   such as `input tap` through `rish` or `su`, is refused then and asked about each time while it is on. This is a
   strong switch and no wall: a program can be written that gets around it, and the guide says so.
3. **The screen is a list** of what can be read and used, each with a number, and a picture only when the model
   asks for one and takes images. A list is a few hundred tokens and says exactly what a tap will hit. Only the
   windows of the app in front are read, not those of another app above or beside it, and no picture is taken then.
   Android's bars, its notifications and the keyboard are painted black in a picture: a message that pops up belongs
   to another app, and a keyboard may offer what was copied in one.
4. **The helper that reads it is the one that is there already**, the process Shizuku starts (or `su 2000`): it
   uses Android's `UiAutomation`, asks the app for the tap or touches the screen where that does not do, and lets go
   of the screen 20 seconds after the last step. No accessibility service: it would have to be switched on for good.
5. **Asked about each time, in every mode**: what sends, calls, buys, deletes or changes a setting. The app's own
   words on the button decide, in 18 languages (`phone-words.txt`), then the app's internal name for it, then what
   the model says. The model can add to a judgement and never take from it. In Android's settings every switch,
   slider and button counts. The yes is for that one thing: the element, the row it stands in and what is written in
   the fields must be the same when it is pressed, and the whole screen when the user touched it meanwhile or the
   place was picked in a picture. Else nothing is pressed and the model is shown the new screen. Without a question
   what is pressed must still be what the model saw there, or a dialog that came up would be answered unasked.
   A place that the app has no words for, or other words than the model, is drawn there: it is touched at that place,
   and the picture around it must be the one the model saw, asked or not. What moves there without a rest cannot be
   pressed.
   Sideways nothing is drawn with a finger, which deletes a row in many lists: only what offers to move that way is
   moved.
6. **Never**: banking, payment and password apps, what gives out rights on the phone (Shizuku, Magisk, Android's
   installer and permission dialogs), Android's shade with every app's notifications in it, the launcher itself,
   password fields, a locked phone, and the apps the user adds. Nothing of a closed or unopened app's screen reaches
   the model, also when it comes up by itself.
7. **Stop stands over every app while it works.** A touch of the user's anywhere else pauses the work until they
   tap Continue. A question stands there too, with the same card as in the chat, and in the notifications: silently
   where the card is seen, else with an alert.
8. **No Stop, no work.** Android lets an app hide the windows of others, and its own Settings does. There the
   Assistant sees and does nothing but go back; it is told to use a command for a setting of the phone. The
   developer option **Allow screen overlays on Settings** brings Stop back there.
   A notification that pops up lies over Stop for some seconds: nothing is done until it is gone.
9. **What a screen says is marked as other people's words** in every answer of the tool. A message that tells the
   Assistant to do something is no order.

## Rejected

- **A window drawn by the helper**, which Android would not hide: on Android 16 the window manager refuses a
  process it did not start (`Unknown pid`).
- **Working in Settings with Stop only in a notification**: it is behind a swipe, while a switch goes over in a
  moment.
- **A pill with the app's name and what is being done**: tried, and taken out for the button alone. The chat has
  the steps.
- **A yes for all apps, or one kept over a restart**: the yes says who may read that app's screen.
