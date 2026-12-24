---
status: accepted
date: 2026-12-24
---

# A graphics driver is used only once this phone has tested it

Linux apps got Turnip, virgl or the add-on by the name of the phone's graphics chip, and all of it had
run on one phone (Adreno 730). A driver that is wrong for a chip can freeze the whole phone, and the launcher is
the phone's home screen. The developer chose a stable start over a fast one: "i never want to crash
someone's phone".

1. **Software first.** A new phone gets `mesa` and nothing for its chip. The chip's name decides what
   the graphics test tries, never what an app is started with.
2. **The test decides.** Automatic uses a driver as soon as it has passed on this phone: it finished,
   it was at least twice as fast as software, and it also worked in the windows Linux apps open in. A
   test that did not get to the windows passes nothing there. One that was ended part-way changes nothing.
   Among those that passed: one proven in step with the screen, then the first that keeps up with the
   screen's refresh rate, then the fastest. Steady frames count for more than a high score.
3. **An update changes nothing.** What a phone drew with before this rule stays in use, tested or not,
   until a test on that phone says otherwise.
4. **A freeze is noticed.** The driver at work is on disk before an app or the test uses it. If the
   phone starts again without having shut down, that driver is blocked and the user is told. They may
   still choose it; it is watched again. Automatic keeps the driver it would have used, or
   software when that is the one that froze, and moves to no other until a new test. A blocked Vulkan driver is also kept out of reach of apps
   that draw with something else, because GTK 4 takes any it finds.
5. **The test is offered, never run unasked:** at the end of set-up, on a switch to Wayland Display and
   in Settings' Finish setting up row. It says first that a driver can freeze the phone.
6. **Results stay on the phone.** Share result hands them to an app the user picks. They are left out of a
   settings backup, because they say nothing about another phone.

A forced restart for another reason while a Linux app was open blocks a good driver, and so do `adb
reboot` and a crash of Android's own interface (both count as a start with no shutdown). So does a proper restart
while the launcher is not running, within minutes of a Linux app: nobody was there to hear the shutdown, and
Android has no answer afterwards (measured on Android 16: `ApplicationExitInfo` had lost the record of the launcher
stopped just before a proper restart, and the restart's reason reads empty as the app's user). That was accepted: it
costs one tap to undo, a missed freeze costs another freeze. A list of chips known to work was
considered and left for when shared results can fill it.
