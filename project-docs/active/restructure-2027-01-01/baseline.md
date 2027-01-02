# Restructure: the baseline (step 1.0)

Taken 2 January 2027 by an agent that has done none of the restructuring. Everything here is of
**9db9d417e8** (`restructure` before `trmx-edition` was merged, `com.termux`), except where a row says
**dac047d874**, #564's own baseline build, which was measured again beside it on the phone. No app code
was changed.

Raw data, outside git: `~/tl-restructure/baseline-raw/` (`BASE` below). **It is the only copy: never
empty it, and never write a later run into it.** The method is #564's; where it differs, the section
says so.

**To repeat a measurement, set `RAW` to a new, empty folder** (for 1.8, say `~/tl-restructure/1.8-raw`).
The scripts and the tour add to or replace the files of the folder they are given.

The two measured builds of 9db9d417e8 are kept in `BASE/apks/`, since `apk-store` drops old builds:
`9db9d417e8-arm64-v8a.apk` (md5 7d3e40fc858d7109dd52b04a7a229be4, the phone) and
`9db9d417e8-x86_64.apk` (md5 007992f81ad568b4596e8ac244d56bf9, the emulator).

Every command below starts from a checkout of the measured commit, and those for the phone from a later
one, which has `baseline/`, with:

```bash
export APK_STORE=$HOME/tl-restructure/apk-store ANDROID_HOME=$HOME/Android/Sdk
BASE=$HOME/tl-restructure/baseline-raw      # this baseline: read, never write
export RAW=$HOME/tl-restructure/<new folder> && mkdir -p $RAW      # where a repeat writes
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
beside these. The same holds for step 7.2's "full-suite time is under the baseline of 1.0": 779 s is no
limit to judge it by, so 7.2 times 9db9d417e8 again beside its own head, on the same machine, in turns.

`full-suite.sh` refuses a branch that is not merged. It was started while this branch was still at
9db9d417e8 (the note of this step was committed while it ran; documents only).

## 3. Pictures

Emulator `hp-office` (x86_64, Android 16, API 36, 1080x2400 at 420 dpi, with a GPU), debug build of
9db9d417e8 from `apk-store`. The tour of `scripts/app-driver.sh` (Home, a terminal, the drawer,
Settings, every page of edit mode; light, dark, large text, turned), twice, each time on a wiped app.

**151 pictures a run; 151 of 151 are the same to the pixel between the two runs.** So the noise of
this tour, on this device and this day, is none: a pair that differs in 1.8 or 7.6 is a difference.
A tour took 14 minutes with the install.

Kept in `BASE/pictures/run1` and `run2` (151 PNG each, about 170 MB together); `RAW/pictures/tour.log`.

```bash
APK=$BASE/apks/9db9d417e8-x86_64.apk
SLOT=hp-office; export SLOT      # after: ad -s hp-office lease acquire --for 60 "..."; ad -s hp-office emu start
for n in 1 2; do
  OUT=$RAW/pictures/run$n scripts/app-driver.sh fresh "$APK"
  OUT=$RAW/pictures/run$n scripts/app-driver.sh tour
done
python3 -I scripts/picture-pairs.py pairs $RAW/pictures/run1 $RAW/pictures/run2 $RAW/pictures/pairs
```

These are the steps `app-driver.sh compare` takes, written out so that nothing is kept in the clone's
`.git/tour`. A later build is held against these with:
`python3 -I scripts/picture-pairs.py pairs $BASE/pictures/run1 <new dir> <pairs dir>`. That holds only
while the emulator and the tour are as they were (`tour_key` in the script); otherwise tour the APK of
9db9d417e8 again.

Not the same pictures as #564's: those came from `smoke` and `smoke edit`, which `compare` has since
replaced, so the two sets cannot be compared.

## 4 and 5. The test phone

`htc` (HTC 5G Hub, arm64, Snapdragon 855, Android 15, LineageOS), shaped as a phone (1080x2340 at 420 dpi,
upright), night mode on, stock launcher (Launcher3) as home, volume muted. Both builds are **debug**
builds of `com.termux`, arm64:

- **new**: 9db9d417e8, `BASE/apks/9db9d417e8-arm64-v8a.apk`
- **old**: dac047d874, `~/reports/hardening-2026-12-31/baseline/v2-dac047d874-arm64-v8a.apk`, #564's own
  baseline build

**How it was measured.** #564's comparison of 1 January (`night-perf/all.sh` and `base.sh`): builds in
turns, new 1, old 1, old 2, new 2, new 3, old 3; before each round the same saved launcher settings and
data are put back and Home gets a second page with a clock; each round is 10 cold starts after one
warm-up, then six movements by launcher action, each 4 times there and back to warm up and then 10
times there and back (20 movements). 05:47 to 06:52 on 2 January 2027. Battery 31.7 °C at every reading in the rounds (#564's rounds of 1 January: 38.5 °C). Nothing
else of this session ran on the phone; builds of other sessions ran on amal-build, which does not time
anything here.

Another session used the phone by mistake from 05:12:30 to 05:13:15 on 2 January, during this one's
lease; nothing from that window is in the figures (the settings copy that ran across it was thrown away
and taken again at 05:15).

```bash
S=project-docs/active/restructure-2027-01-01/baseline
export RAW                  # a new, empty folder when this is repeated
export NEW_APK=$BASE/apks/9db9d417e8-arm64-v8a.apk
export OLD_APK=$HOME/reports/hardening-2026-12-31/baseline/v2-dac047d874-arm64-v8a.apk
ad -s htc lease acquire --for 180 "restructure baseline"   # `ad` is ~/.claude/skills/android-control/ad
$S/before.sh                # what is on the phone, and its APK (htc/before.apk)
$S/keep.sh save             # its settings and data, without the key's file; `keep.sh back` puts them back
$S/phone.sh > $RAW/phone.log                        # all six rounds: htc/start.tsv, htc/frames.tsv
$S/swipes.sh > $RAW/htc-swipes.log                  # the finger swipes: htc-swipes/turns.tsv
python3 -I $S/summarize.py                          # the medians and means below
python3 -I $S/swipe-table.py                        # the finger-swipe table
ad -s htc install $RAW/htc/before.apk && $S/keep.sh back && $S/keep.sh forget      # forget only after a good back
ad -s htc lease release
```

**A run that stopped half way** can leave the phone with a measured build, a second Home page, the stock
launcher as home, its screen turned on its side, and a readable copy of the settings in
`/data/local/tmp`. The saved copy in `RAW/keep/` is then the only whole one, so do not run `forget` yet.
With the lease, run the lines below and after them the last two above. `htc/before.txt` has the home app
and the rotation as they were found.

```bash
ad -s htc shell cmd package set-home-activity com.termux/.app.TermuxActivity
ad -s htc shell wm user-rotation lock 0
ad -s htc shell 'cd /data/local/tmp && rm -f keep.tar wall_pages.xml launcher_widget_repository.xml'
```

For 1.8 and 7.6: the build that is measured goes into `NEW_APK` and 9db9d417e8 into `OLD_APK`, both
measured anew on the same day. Every lease is for 180 minutes, so that no other session takes the phone
in between. The scripts use the `app-driver.sh` of the checkout they are in.

For the second series, with `com.termux` as home (section 5), the same steps with another new `RAW` and
`AS_HOME=1 $S/phone.sh`; only its frame times are used.

The scripts in `baseline/` are the ones the first series was taken with (kept in `BASE/scripts/`), with the
fixed paths taken out and the parts no step used. Run against a stand-in for the phone, both sent the
same commands in the same order. Since then `keep.sh` also refuses a copy or a put-back that is not
whole, `phone.sh` and `swipes.sh` look at the copy before they start, and `turns.sh` turns the screen
upright however it ends; only the stand-in has seen that. The second series ran `before.sh`, `keep.sh`,
`pages.sh`, `base.sh`, `phone.sh` and `summarize.py` from `baseline/` on the phone; `swipes.sh` and
`turns.sh` from there have not run on it.

Changes from #564's scripts:

- The stock launcher is home while measuring, and `com.termux` is home again afterwards. A first run
  with `com.termux` as home, as this phone was found, read no cold start at all (`UNKNOWN (0)`, 0 ms,
  30 of 30), and was discarded whole (`BASE/htc-discarded-home/`; its one full round of each build is
  given in section 5). The second series, also with `com.termux` as home, read `COLD` in all 60, at
  about 1.7 s (medians: new 1743 ms, old 1666 ms). So why the first run read zeros is not known, and
  what a start times with the launcher as home is not known either: those figures are not counted. #564's
  own (2374 ms) are of the size of the stock-home ones, which section 4 keeps.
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

Two series, which differ in which app is home: **stock home** (05:47 to 06:52, the table next below)
and **`com.termux` home**, as on a phone in use (07:27 to 08:20, the one after it). `dumpsys gfxinfo`.
**Late** is the number of frames that missed their deadline in a round of 20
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

No action was refused. Where a build draws fewer frames for the same movement it has fewer chances to be
late: read the late count with the drawn one.

### With `com.termux` as home

The same builds, rounds and movements (`AS_HOME=1`, `RAW=BASE/as-home`). Besides the home app, two things
differed from the first series: another session had used the phone in between (its build was installed
at 07:19), so the saved preferences file was not the same one (the model settings file was; 20 Workspaces
and two Home pages in both); and the battery rose from 31.7 to 34.0 °C during new 3, so old 3 ran at 34.0.

| Movement | new late, stock home | new late, `com.termux` home | old late, stock home | old late, `com.termux` home |
|---|---|---|---|---|
| Home and Workspace 1 | 139 (131, 150, 136) | 150 (138, 135, 176) | 165 (156, 170, 169) | 167 (157, 175, 169) |
| Home and the Assistant | 75 (73, 78, 74) | 80 (75, 73, 92) | 114 (117, 116, 109) | 115 (116, 118, 112) |
| Workspace 1 and 2 | 158 (166, 156, 151) | 188 (144, 206, 214) | 141 (147, 138, 139) | 138 (121, 150, 143) |
| Overview | 84 (83, 86, 84) | 108 (75, 127, 123) | 78 (79, 77, 79) | 75 (73, 76, 75) |
| Keyboard | 148 (157, 142, 145) | 169 (146, 193, 167) | 136 (139, 131, 139) | 140 (143, 145, 132) |
| Drawer | 45 (42, 44, 49) | 82 (44, 154, 47) | 171 (177, 165, 172) | 163 (166, 161, 161) |

Frames drawn with `com.termux` home, mean of a round, new and old: Home and Workspace 1 297 and 351; Home
and the Assistant 743 and 954; Workspace 1 and 2 388 and 432; Overview 328 and 346; keyboard 296 and 322;
drawer 518 (548, 460, 546) and 652.

The discarded first run, with `com.termux` home, has one full round of each build. Late, new and old:
Home and Workspace 1 137 and 186; Home and the Assistant 75 and 142; Workspace 1 and 2 151 and 139;
Overview 130 and 83; keyboard 211 and 139; drawer 176 and 174.

**What holds in both series**, new against old:

- Home and the Assistant: fewer late, in every round.
- Drawer: fewer late in every round of the two tables. With `com.termux` home round 2 is only 7 fewer (154
  against 161), and a larger share of the frames drawn (33% against 25%).
- Keyboard: more late, in every round (with `com.termux` home by as little as one frame).
- On the mean only: Home and Workspace 1 fewer late; Workspace 1 and 2 and Overview more. With `com.termux`
  home the rounds of the two builds overlap for all three.

**What does not hold:**

- The sizes of the differences. The drawer's is 126 frames with stock home and 81 with `com.termux` home;
  Workspace 1 and 2 goes from +16 to +50, Overview from +6 to +34, the keyboard from +12 to +29.
- New's steadiness. With stock home its three rounds lie within 19 frames of each other. With `com.termux`
  home they do not: drawer 44, 154, 47; Workspace 1 and 2 144, 206, 214; Overview 75, 127, 123; keyboard
  146, 193, 167. The high values come in different rounds for different movements, and the discarded
  round has them too (drawer 176, keyboard 211, Overview 130). Old stays within 29 frames for every
  movement in both series. **This is a finding about 9db9d417e8; its cause was not looked for.** #564's
  59eabea12f read 121, 41, 41 on the drawer on 1 January.

So for 1.8 and 7.6: one round of new's drawer anywhere from 40 to 180 is within what the starting commit
itself does with `com.termux` home. Take both series, with 9db9d417e8 measured again beside the later
build, and compare all rounds, not one.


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
so the last two old figures are not to be set against the new ones; hold a later build against
9db9d417e8, measured again beside it.
All 32 swipes between the Home pages arrived, and all 32 of new's Assistant swipes.
