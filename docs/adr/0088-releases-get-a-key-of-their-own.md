---
status: accepted, waiting for the key
date: 2026-12-30
---

# Releases get a key of their own, and every one of them carries the old key's word for it

Every release so far is signed with `app/testkey_untrusted.jks`, which is public: it is in this repository and in
upstream Termux's. Android tells an update from a forgery by that key alone, so anyone can make an APK that installs
over the launcher with its data in place, or an add-on that runs under the launcher's user id and reads its files.

The developer decided on 2026-12-30 to change the key during the 2.0.0 pre-releases.

## Decision

1. **The Termux and Trmx editions and their add-ons move to a private release key.** Nix and VAJ keep the test key:
   they retire after v2.
2. **The change goes through a lineage** (`app/release-lineage.bin`), in which the old key vouches for the new one.
   With the new key alone Android refuses the update, and the user can only uninstall and lose their files.
3. **Every release from the switch on carries the lineage, stables included, with no end date.** See the table.
4. **The test key may hand over an installed app and nothing else.** It can't join the shared user id or take an app
   back. It keeps the permission capability: without that, Android 16 refused the update of an app that defines a
   permission. The launcher and its add-ons all carry the one lineage file.
5. **The new key counts from Android 14 on; Android 8 to 13 go on with the test key**, which every APK also carries.
   Android 9, 12 and 13 refused the launcher's update under such a lineage while an add-on with the test key was
   installed. Android 14 is the first whose source lets an app leave a revoked key behind that way
   (`canJoinSharedUserId`). A lineage that lets the test key into the shared user id would pass everywhere and leave
   the add-on hole open everywhere, since an APK holds only one lineage to a key.
6. **Gradle goes on signing with the test key, and `scripts/sign-apk.sh` signs over it.** The X11 loader trusts a
   certificate hash fixed when it is built, and Android reports the oldest certificate to such checks.
7. **Committing the lineage is the switch.** Before it, everything is signed as it was. After it, a release of these
   editions without the key, or from a commit without the lineage, stops in the workflow.

## Who updates from what

| From | To | What it needs |
|---|---|---|
| v1 stable (test key) | v2 stable | the lineage in the **stable** |
| v2 pre-release from before the switch (test key) | v2 stable | the lineage in the **stable** |
| v2 pre-release from before the switch (test key) | a later pre-release | the lineage in that pre-release |
| v2 pre-release from after the switch | v2 stable | the release key from Android 14 on; the test key, which comes with the lineage, below that |
| upstream Termux's GitHub build (test key) | any v2 | the lineage |

The fourth row is the trap. On Android 14 and later a stable signed with the right key and no lineage updates every
pre-release tester, so nobody who tries it there sees anything wrong, and it is refused by everyone who comes from
v1. That is why `sign-apk.sh` checks the finished APK.

Tried on 2026-12-30 on emulators with Android 9, 12, 13, 14, 15 and 16, with the published APKs of v1.3.0,
v2.0.0-pre.17, Termux:API and Termux:Boot, upstream's 0.118.3 and a throwaway key. pre.17 signed anew stood in for the
later pre-release and the stable. Build-tools 35 signed them; 37, which GitHub's runners have, marks the boundary in
another way, so 13 and 14 were done again with it, with the same results.

- Every row went through with the app's files kept. v1.3.0 and pre.17 to the stable were tried with an add-on still on
  the test key, v1.3.0 also across a restart and with the add-on updated first; launcher and add-on kept one user id.
- The same stable without the lineage was refused over v1.3.0 and over pre.17 on all six.
- On Android 16 v1.3.0 was used first: its Bash and files worked after the update, and the X11 loader ran. With the
  new key alone the loader refused the launcher.
- A phone that goes from Android 13 to 14 meets the new key at its first start. That start was imitated on Android 15,
  by putting an APK with the new key in the installed one's place: apps and data stayed. A real system upgrade was not
  tried, nor Android 8, 10 and 11, a real phone, or an update through Obtainium.

## Making the switch

`scripts/cut-prerelease.sh` cuts no Termux or Trmx drop from a commit without the lineage. It prints the steps for the
developer instead, who can let one more drop out with the test key (`--test-key-ok`). A stable without the lineage stops
in the release workflow, with no such option.

The switch is made in one sitting, with no test build put on a phone in between:

| State | Termux and Trmx releases |
|---|---|
| no key made | go out with the test key |
| GitHub has the key, the lineage is not committed and pushed | stop at signing |
| the lineage is made here, not committed | go out with the test key, but `dev-install.sh` already signs with the new one, and a phone on Android 14 or later that took such a build refuses them |
| GitHub has the key, the lineage is committed | go out with the release key |

The first drop with the key is held between `--prepare`, where GitHub signs its APKs, and `--publish` (`--key-ok`): those
APKs are first tried as an update on a real phone and through Obtainium, and the add-ons' releases are made ready to go
out with it. At least one pre-release carries the key
before 2.0.0, so that testers meet a mistake before everybody on v1 does.

## Consequences

- Losing the key, or its password, ends updates for everyone. It is kept in a second place besides GitHub's secrets.
- Phones on Android 8 to 13 are as open to a forged update as before.
- From Android 14 on, an add-on signed with the test key keeps working while it stays installed, but can't be
  installed anew beside a launcher with the release key. The add-ons are released together with the first launcher
  that has it.
- Upstream's GitHub add-ons, which carry the test key, can't be added there any more either.
- A release from before the switch can't be put back there over one from after it.
- A build for a test phone goes over a release only when the release key and its password are on the machine that builds it
  (`scripts/dev-install.sh`, `scripts/pong-install.sh`).
