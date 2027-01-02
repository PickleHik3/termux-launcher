# Restructure: the baseline (step 1.0)

Taken 2 January 2027 by an agent that has done none of the restructuring. Everything here is of
**9db9d417e8** (`restructure` before `trmx-edition` was merged, `com.termux`), except where a row says
**dac047d874**, #564's own baseline build, which was measured again beside it on the phone. No app code
was changed.

Raw data, outside git: `~/tl-restructure/baseline-raw/` (`RAW` below). The method is #564's; where it
differs, the section says so.

Every command below starts from a checkout of the measured commit, with:

```bash
export APK_STORE=$HOME/tl-restructure/apk-store ANDROID_HOME=$HOME/Android/Sdk
RAW=$HOME/tl-restructure/baseline-raw
```

## 1. Structure counts

Read from the tree, on amal-build. No build.

```bash
python3 project-docs/active/restructure-2027-01-01/structure.py  > $RAW/structure.txt
python3 project-docs/active/restructure-2027-01-01/boundaries.py > $RAW/boundaries.txt
```

| | 9db9d417e8 | #564, dac047d874 |
|---|---|---|
| `TermuxActivity` lines | 29,070 | 29,158 |
| `TermuxActivity` fields (that change) | 549 (375) | 558 (387) |
| `TermuxActivity` methods | 1,086 | not given |
| Methods that bring something up to date, in `TermuxActivity` (`update`) | 132 | 137 |
| Calls to them (`call`) | 384 | 422 |
| Fields that remember an earlier state (`state`) | 654 | 653 |
| Host, callback and listener interfaces (methods in them) | 331 (2,006) | 325 (1,946) |
| Questions back to a host (`question`) | 915 | 885 |
| Questions with the same name in 3 or more interfaces | 32 | 30 |
| Pairs of areas that use each other both ways (`pair`) | 82 | 82 |
| Classes over 3,000 lines | 12 | 13 |
| Files, lines | 2,943 files, 781,438 lines | not given |
| References that break the module layering | 1,743 of 4,695 | not measured then |

By module, the 1,743: settings-ui 207, editmode 193, dock 186, widgets 132, terminal 116, setup 114,
assistant 112, ui:glass 92, desktop 84, core:settings 73, service:apps 68, home 66, drawer 66,
wallpaper 63, linux 46, launcherctl 36, keyboard 20, ui:look 15, service:ai 12, help 10,
core:platform 8, voice 7, core:model 7, termux-shared 4, service:install 2, service:privileged 2,
terminal-view 1, core:notice 1.

## 2. Unit tests

amal-build, `testDebugUnitTest` of all modules, debug.

```bash
scripts/full-suite.sh $RAW/full-suite.log
```

| Module | Tests | Skipped | Failed |
|---|---|---|---|
| app | 20,902 | 75 | 0 |
| inapp-keyboard | 116 | 0 | 0 |
| terminal-emulator | 1,035 | 0 | 0 |
| terminal-view | 425 | 0 | 0 |
| termux-shared | 203 | 0 | 0 |
| x11-server | 38 | 0 | 0 |
| **All** | **22,719** | **75** | **0** |

No failing test. Gradle's time was 779 s (13 min), **on a busy machine**: load 22 to 31 on the machine,
with another session's builds and scoped tests running beside it. It is not a figure to hold a later
suite time against closely. #564: 22,227 run, 69 skipped, 0 failed, 14 min 30 s.

**Build time** was not taken, and #564 has none. 7.6 reports it, and the suite's: build and test
9db9d417e8 and the last commit in turns, in the same hours, rather than set a time of another day's load
beside these.

`full-suite.sh` refuses a branch that is not merged. It was started while this branch was still at
9db9d417e8 (the note of this step was committed while it ran; documents only).

## 3. Pictures

Emulator `hp-office` (x86_64, Android 16, API 36, 1080x2400 at 420 dpi, with a GPU), debug build of
9db9d417e8 from `apk-store`. The tour of `scripts/app-driver.sh` (Home, a terminal, the drawer,
Settings, every page of edit mode; light, dark, large text, turned), twice, each time on a wiped app.

**151 pictures a run; 151 of 151 are the same to the pixel between the two runs.** So the noise of
this tour, on this device and this day, is none: a pair that differs in 1.8 or 7.6 is a difference.
A tour took 14 minutes with the install.

Kept in `RAW/pictures/run1` and `run2` (151 PNG each, about 170 MB together); `RAW/pictures/tour.log`.

```bash
APK=$(apk-store get 9db9d417e8 --abi x86_64)
SLOT=hp-office; export SLOT      # after: ad -s hp-office lease acquire --for 60 "..."; ad -s hp-office emu start
for n in 1 2; do
  OUT=$RAW/pictures/run$n scripts/app-driver.sh fresh "$APK"
  OUT=$RAW/pictures/run$n scripts/app-driver.sh tour
done
python3 -I scripts/picture-pairs.py pairs $RAW/pictures/run1 $RAW/pictures/run2 $RAW/pictures/pairs
```

These are the steps `app-driver.sh compare` takes, written out so that nothing is kept in the clone's
`.git/tour`. A later build is held against these with:
`python3 -I scripts/picture-pairs.py pairs $RAW/pictures/run1 <new dir> <pairs dir>`. That holds only
while the emulator and the tour are as they were (`tour_key` in the script); otherwise tour the APK of
9db9d417e8 again.

Not the same pictures as #564's: those came from `smoke` and `smoke edit`, which `compare` has since
replaced, so the two sets cannot be compared.

## 4 and 5. The test phone

`htc` (HTC 5G Hub, arm64, Snapdragon 855, Android 15, LineageOS), shaped as a phone (1080x2340 at 420 dpi,
upright), night mode on, stock launcher (Launcher3) as home, volume muted. Both builds are **debug**
builds of `com.termux`, arm64:

- **new**: 9db9d417e8, `apk-store get 9db9d417e8 --abi arm64-v8a`
- **old**: dac047d874, `~/reports/hardening-2026-12-31/baseline/v2-dac047d874-arm64-v8a.apk`, #564's own
  baseline build

**How it was measured.** #564's comparison of 1 January (`night-perf/all.sh` and `base.sh`): builds in
turns, new 1, old 1, old 2, new 2, new 3, old 3; before each round the same saved launcher settings and
data are put back and Home gets a second page with a clock; each round is 10 cold starts after one
warm-up, then six movements by launcher action, each 4 times there and back to warm up and then 10
times there and back (20 movements). 05:47 to 06:52 on 2 January 2027. Battery 30.7 to 31.7 °C. Nothing
else of this session ran on the phone; builds of other sessions ran on amal-build, which does not time
anything here.

Another session used the phone by mistake from 05:12:30 to 05:13:15 on 2 January, during this one's
lease; nothing from that window is in the figures (the settings copy that ran across it was thrown away
and taken again at 05:15).

```bash
S=project-docs/active/restructure-2027-01-01/baseline
export RAW                  # a new, empty folder when this is repeated
export NEW_APK=$(apk-store get 9db9d417e8 --abi arm64-v8a)
export OLD_APK=$HOME/reports/hardening-2026-12-31/baseline/v2-dac047d874-arm64-v8a.apk
ad -s htc lease acquire --for 180 "restructure baseline"   # `ad` is ~/.claude/skills/android-control/ad
$S/before.sh                # what is on the phone, and its APK (htc/before.apk)
$S/keep.sh save             # its settings and data, without the key's file; `keep.sh back` puts them back
$S/phone.sh > $RAW/phone.log                        # all six rounds: htc/start.tsv, htc/frames.tsv
$S/swipes.sh > $RAW/htc-swipes.log                  # the finger swipes: htc-swipes/turns.tsv
python3 -I $S/summarize.py                          # the medians and means below
# then: install htc/before.apk, `keep.sh back`, `keep.sh forget`, and release the lease
```

For 1.8 and 7.6: the build that is measured goes into `NEW_APK` and 9db9d417e8 into `OLD_APK`, both
measured anew on the same day. Every lease is for 180 minutes, so that no other session takes the phone
in between. The scripts use the `app-driver.sh` of the checkout they are in.

The scripts in `baseline/` are the ones these figures were taken with (kept in `RAW/scripts/`), with the
fixed paths taken out and the parts no step used. Run against a stand-in for the phone, both send the
same commands in the same order; the ones in `baseline/` have not run on the phone itself.

Changes from #564's scripts:

- The stock launcher is home while measuring, and `com.termux` is home again afterwards. With
  `com.termux` as home, as this phone was found, Android restarts it right after the force-stop and `am
  start -W` reports no cold start (`UNKNOWN (0)`, 0 ms). A first run made that way was discarded whole
  (`RAW/htc-discarded-home/`). #564's starts all read `COLD`, so this is the condition they were taken in.
- `keep.sh` neither copies nor deletes nor writes `shared_prefs/tai_secrets.xml`, which holds the key.
- The copies write to `RAW` and drive the app with the measured commit's `app-driver.sh`.

**What the saved settings are.** Those the phone had that morning: written by a debug build of the branch
`fix/theme-once` (f614ee55fb), newer than both builds measured, with 20 Workspaces left over from other
checks. Both builds had the same, so the pair compares; the absolute figures are this day's and are not
to be set against another day's. (dac047d874 read 2374 ms on 1 January and 2341 ms here.)

## 4. Cold start

`am start -W`, `TotalTime`, force-stop before each; all 60 read `COLD`. Median, middle half in brackets
(quartiles as #564 computed them).

| Round | new, 9db9d417e8 | old, dac047d874 | new − old |
|---|---|---|---|
| 1 | 2421 ms (2402 to 2444) | 2340 ms (2328 to 2362) | +81 |
| 2 | 2441 ms (2421 to 2447) | 2341 ms (2312 to 2354) | +100 |
| 3 | 2421 ms (2412 to 2470) | 2338 ms (2320 to 2357) | +84 |
| **All 30** | **2426 ms (2412 to 2446)** | **2341 ms (2324 to 2356)** | **+85** |

The starting commit starts about 85 ms slower than dac047d874, in each of the 3 rounds; the middle
halves do not overlap. Causes were not looked for.

## 5. Frame times

`dumpsys gfxinfo`. **Late** is the number of frames that missed their deadline in a round of 20
movements: the mean of the 3 rounds, each round in brackets. **Drawn** is the mean number of frames
drawn in a round.

| Movement | new late | old late | new drawn | old drawn |
|---|---|---|---|---|
| Home and Workspace 1 | 139 (131, 150, 136) | 165 (156, 170, 169) | 309 | 345 |
| Home and the Assistant | 75 (73, 78, 74) | 114 (117, 116, 109) | 744 | 964 |
| Workspace 1 and 2 | 158 (166, 156, 151) | 141 (147, 138, 139) | 415 | 423 |
| Overview | 84 (83, 86, 84) | 78 (79, 77, 79) | 334 | 344 |
| Keyboard | 148 (157, 142, 145) | 136 (139, 131, 139) | 320 | 316 |
| Drawer | 45 (42, 44, 49) | 171 (177, 165, 172) | 554 | 651 |

Fewer late frames in new: the drawer, Home and the Assistant, Home and Workspace 1. More in new:
Workspace 1 and 2 (+17), Keyboard (+12), Overview (+6). For no movement do the three rounds of the two
builds overlap.
Where a build draws fewer frames for the same movement it has fewer chances to be late: read the late
count with the drawn one. No action was refused.


## Finger swipes

The ticket's second table: `night-perf/turns.sh`, one round for each build, 16 swipes for each movement
(8 there, 8 back), each measured on its own. Same phone, builds and settings; old first, 06:52 to 07:15.
`swipes.sh` above runs it. **Late** is frames that missed their deadline in one swipe: the mean, least to
most in brackets. **Drawn** is the mean frames drawn in a swipe, **middle** the middle swipe's median
frame time. One round, so the spread between rounds is not known.

| Movement | new, 9db9d417e8 | old, dac047d874 |
|---|---|---|
| Home page 1 and 2 | 3.8 (3 to 6), 44 drawn, middle 31 ms | 4.7 (3 to 7), 48 drawn, middle 29 ms |
| The Assistant and Workspace 1, upright | 8.1 (6 to 12), 34 drawn, middle 40 ms | not the same movement: 7.9 (4 to 13), 59 drawn, middle 34 ms |
| The same, on its side | 7.6 (3 to 11), 39 drawn, middle 38 ms | not the same movement: 10.2 (7 to 15), 62 drawn, middle 33 ms |

In dac047d874 the swipe from the Assistant goes to Home page 1, not to Workspace 1 (as the ticket says),
so the last two old figures are not to be set against the new ones; hold a later build against **new**.
All 32 swipes between the Home pages arrived, and all 32 of new's Assistant swipes.
