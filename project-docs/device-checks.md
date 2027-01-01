# Device checks (Agent)

What is built and merged but not yet seen on a device is listed by

    scripts/device-checks.sh

It sorts the checks by the device that can show them (Local 1 or 2, HP office, Omen, the HTC, Pong) and puts
the critical ones first. `scripts/device-checks.sh htc` lists one device. The top of the script says what each device is for
and what critical, normal and minor mean.

- **A check is added** with the merge it belongs to: `scripts/merge-gated.sh BRANCH --check "DEVICE IMPORTANCE: what to do: what is
  seen when it is right"`. One that belongs to no merge needs the developer's yes in chat, and goes along with the next merge, whichever that is.
- **A check is done** with `scripts/device-checks.sh --done ID...`, and `-m "what was wrong"` when it did not pass; then repair
  that or open an issue for it at once. The check leaves the list and moves to `device-checks-done.md` in this folder of the main checkout. That file is history for the
  developer, git ignores it, and agents don't read it.
- **What needs the developer's hand** goes to [`developer-checks.md`](developer-checks.md) instead.
