#!/usr/bin/env bash
# x11-gpu-setup.sh — find the graphics setting that works best on this phone for Linux apps.
#
# Run this from a Termux shell on the phone, once, before you start using Linux apps on the
# display. It tries every way this phone's graphics chip can be used, keeps the one that works
# best, and puts everything else back the way it was. It writes what it decided to
# ~/.config/termux-launcher/x11-gpu.env in plain words.
#
# What it does, in order (the same numbering you see while it runs):
#   1. Looks at which graphics chip the phone has.
#   2. Lists the ways that chip can be used, from the most promising to "no acceleration".
#   3. Brings the installed packages up to date, then installs the small test program and the
#      driver packages for each way (remembering which were already there). The Vulkan wrapper
#      is in no Termux repository: it is downloaded from termux-desktop's release and installed
#      only if it is exactly the file expected.
#   4. Starts a display of its own for the tests, on the first free number from :7 up. It is
#      never shown and the launcher leaves it alone, so a display you have open stays exactly as
#      it was. However the run ends, this display is stopped again.
#   5. Tries every way with a short 3D test, hardest scenes first. A way passes only if it
#      really uses the graphics chip, finishes without crashing, and is clearly faster than
#      the no-acceleration baseline. When Linux apps open in Windows, each way that passed is
#      then tried the same way in a native window and in an X11 window, with what the launcher
#      gives an app in a window; those windows show on screen for a few seconds each.
#      A driver that does not suit a phone can freeze it. So before each way is tried, its name
#      is written to ~/.config/termux-launcher/x11-gpu-trying and removed afterwards: found there
#      after a forced restart, it tells the launcher which one did it, and that one is not used
#      or tried again. A way that keeps taking memory is stopped before the phone runs out.
#   6. Chooses among those that passed and saves it, with every way's result for the launcher's
#      Graphics acceleration page (~/.config/termux-launcher/x11-gpu-results.tsv). Steady frames
#      are the aim: a way whose frames reach the screen in step with it comes first, then the
#      first that keeps up with the screen's refresh rate, and only then the fastest.
#   7. If a Debian container (proot-distro) is installed, repeats the test inside it.
#   8. Removes the test program and the drivers that lost, unless you asked to keep them.
#      Only what this run installed goes, with the dependencies nothing else needs any more;
#      nothing that was there before is touched. A run that stops early (an error, Ctrl-C, a
#      closed terminal) puts things back the same way, keeping only the display's own packages.
#
# Options:
#   --keep        leave every installed package in place afterwards
#   --skip-proot  do not test inside the Debian container
#   --yes         do not pause for confirmation before installing anything
#   --display=N   look for a free display number for the tests from :N up (default :7)
#   --profiles=FILE  read the ways to try from FILE (the launcher's page writes one) instead of
#                 asking the launcher with launcherctl
#   --install-wrapper  only install the Vulkan wrapper (vulkan-wrapper-android), then stop
#   --lent-only   change nothing on the phone: skip the upgrade, the installs and the scored test,
#                 and only check, for each way whose packages are already here, that its frames
#                 reach the screen without a copy (Linux apps open in Windows, Android 12 or
#                 newer, the graphics add-on installed). Replaces only the "less battery" lines of
#                 the results file; the rest of it stays as the last full run left it.
#   --on-home     the launcher runs this with its home screen in front and keeps two files in
#                 $TMPDIR up to date: tl-bench-home-front (there while it is in front) and
#                 tl-bench-home-left (made when it left the front), and tl-bench-tracking while it
#                 does so. The test in a window waits for the first (and forgets a departure
#                 before it), a run that finds the second afterwards drops its window and
#                 less-battery results (a hidden window scores near zero) and keeps the earlier
#                 ones, writing tl-bench-interrupted for the launcher. Without the third file the
#                 test in a window is skipped: nobody is watching the home screen.
#   --estimate    change nothing; work out how much a run would download and need, and print
#                 four lines on stdout (progress goes to stderr), sizes in bytes:
#                   download_bytes=N   to download: the upgrade plus the new packages
#                   install_bytes=N    extra disk space while the run is going
#                   removable_bytes=N  at most what is given back at the end (the winner is not
#                                      known in advance, so it is "up to")
#                   upgrade_count=N    packages the upgrade would touch
#                 Exits 0, or non-zero with a one-line reason on stderr when it cannot tell (no
#                 network, say). Reads --profiles like a normal run. The Debian container (step 7)
#                 is not counted: its sizes would need a second package database behind proot.
#
# Which ways fit the phone, and what each needs, is the launcher's list (launcherctl x11 gpu
# --table), not this script's. Nothing here changes the launcher's settings: with the choice on
# Automatic the launcher reads the results and chooses by the same rule (pick_winner), so the
# drawer uses the winner on its own.

set -uo pipefail

KEEP=0; SKIP_PROOT=0; YES=0; DISPLAY_FROM=7; PROFILES=""; INSTALL_WRAPPER=0; ESTIMATE=0; LENT_ONLY=0; ON_HOME=0; CARRY=0; INTERRUPTED=0; WINDOWS_SKIPPED=0
for arg in "$@"; do
  case "$arg" in
    --keep) KEEP=1 ;;
    --skip-proot) SKIP_PROOT=1 ;;
    --yes) YES=1 ;;
    --display=*) DISPLAY_FROM=${arg#--display=}; DISPLAY_FROM=${DISPLAY_FROM#:} ;;
    --profiles=*) PROFILES=${arg#--profiles=} ;;
    --install-wrapper) INSTALL_WRAPPER=1 ;;
    --estimate) ESTIMATE=1 ;;
    --lent-only) LENT_ONLY=1; KEEP=1 ;;
    --on-home) ON_HOME=1 ;;
    -h|--help) sed -n '2,/^$/p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "Unknown option: $arg (try --help)"; exit 2 ;;
  esac
done
case $DISPLAY_FROM in ''|*[!0-9]*) echo "--display wants a number, such as --display=7"; exit 2 ;; esac
if [ $ESTIMATE = 1 ] && [ $INSTALL_WRAPPER = 1 ]; then echo "--estimate and --install-wrapper do not go together"; exit 2; fi
if [ $LENT_ONLY = 1 ] && { [ $ESTIMATE = 1 ] || [ $INSTALL_WRAPPER = 1 ]; }; then echo "--lent-only goes with neither --estimate nor --install-wrapper"; exit 2; fi
# An estimate prints its four lines and nothing else on stdout: fd 3 keeps the real stdout for
# them, and everything else the script says goes to stderr.
if [ $ESTIMATE = 1 ]; then exec 3>&1 1>&2; fi

# The installed copy is in the prefix's bin.
PREFIX=${PREFIX:-$(cd "$(dirname "$0")/.." && pwd)}
# X programs in Termux look for the display's socket in the prefix's tmp, whatever TMPDIR a shell
# has set, so the display the script starts must put it there too.
export TMPDIR=$PREFIX/tmp
ICD_DIR=$PREFIX/share/vulkan/icd.d
OUT_DIR=$HOME/.config/termux-launcher
OUT_FILE=$OUT_DIR/x11-gpu.env
# One line per way tried, tab-separated: name, outcome, score, renderer. The launcher reads it.
RESULTS_FILE=$OUT_DIR/x11-gpu-results.tsv
LOG=$TMPDIR/x11-gpu-setup.log
# proot-distro 5.x keeps a container's root under containers/<name>/rootfs; older versions
# used installed-rootfs/<name>. Take whichever is there.
DISTRO_ROOT=$PREFIX/var/lib/proot-distro/containers/debian/rootfs
[ -d "$DISTRO_ROOT" ] || DISTRO_ROOT=$PREFIX/var/lib/proot-distro/installed-rootfs/debian
# The test display, picked in step 4.
DISPLAY_NO=""; TEST_DISPLAY=""

# The short 3D test. Off-screen so the display does not pace it, three heavy scenes so software
# rendering cannot keep up, five seconds each. About 20 seconds per attempt.
TEST_CMD="glmark2-es2 --off-screen -s 1280x720 -b shadow:duration=5 -b refract:duration=5 -b terrain:duration=5"
TEST_TIMEOUT=120

# The way being tried now, for the launcher to find should the phone freeze (GraphicsTryNote reads it).
TRY_NOTE=$OUT_DIR/x11-gpu-trying
# What this run has added so far, for the next run to take out should this one never end.
ADDED_FILE=$OUT_DIR/x11-gpu-added

say()    { printf '\n%s\n' "$*"; }
step()   { printf '\n== Step %s of 8: %s ==\n' "$1" "$2"; }
detail() { printf '   %s\n' "$*"; }
result() { printf '   -> %s\n' "$*"; }

# Two runs at once would measure each other and remove each other's packages. The pid of the last
# run is kept and believed only while that process is this script.
already_running() {
  local pid
  pid=$(cat "$1" 2>/dev/null) && [ -n "$pid" ] && [ "$pid" != $$ ] &&
    { tr '\0' ' ' < "/proc/$pid/cmdline"; } 2>/dev/null | grep -q 'gpu-setup'
}
# What installs nothing (an estimate, the launcher's own --lent-only check) or only the wrapper goes on.
if [ $INSTALL_WRAPPER = 0 ] && [ $ESTIMATE = 0 ] && [ $LENT_ONLY = 0 ]; then
  RUN_PID="${TMPDIR:-$PREFIX/tmp}/tl-gpu-setup.pid"
  if already_running "$RUN_PID"; then
    say "The graphics setup is already running. Wait for it to finish, then run this again if you still need to."
    exit 1
  fi
  echo $$ > "$RUN_PID"
fi
[ $ON_HOME = 1 ] && rm -f "${TMPDIR:-/tmp}/tl-bench-interrupted"

# A fresh log per benchmark run; installing only the wrapper adds to the last run's.
[ $INSTALL_WRAPPER = 1 ] || [ $ESTIMATE = 1 ] || : > "$LOG"

# ---------------------------------------------------------------------------------------------
# Termux comes with either apt (the default) or pacman. Both are driven the same way here, and
# neither ever gets to ask a question.
#
# Which one is decided as Termux's own pkg decides it, not by which tools happen to be installed
# (a pacman Termux can have the dpkg package too): the prefix's termux-setup-package-manager, which
# reads TERMUX_APP_PACKAGE_MANAGER, then TERMUX_MAIN_PACKAGE_FORMAT, then the bootstrap's default.
# Without it, those variables, then the package database that holds packages. The launcher's
# install scripts use this same test (PrefixPackageManager.SHELL_PACMAN_TEST); keep them equal.
detect_pm() {
  if if [ -f "$PREFIX/bin/termux-setup-package-manager" ]; then ( . "$PREFIX/bin/termux-setup-package-manager" >/dev/null 2>&1; [ "${TERMUX_APP_PACKAGE_MANAGER-}" = pacman ] ); else case "${TERMUX_APP_PACKAGE_MANAGER:-${TERMUX_MAIN_PACKAGE_FORMAT:-}}" in pacman) true ;; apt|debian) false ;; *) ( for tl_e in "$PREFIX/var/lib/pacman/local"/*; do [ -d "$tl_e" ] && exit 0; done; exit 1 ) ;; esac; fi; then echo pacman; else echo apt; fi
}
PM=$(detect_pm)
# apt never asks: no debconf dialogs, and a configuration file the user edited is kept without
# the dpkg question about it. Packages go straight through apt-get, not "pkg", whose wrapper
# would pick a mirror and refresh the lists again on every call.
export DEBIAN_FRONTEND=noninteractive
# Another install (the launcher's own, or one in another terminal) may hold the package manager. Each
# step is tried until it gets its turn (pm_waits), so apt is told not to wait on its own.
LOCK_WAIT=600
LOCK_POLL=5
APT_OPTS=(-y -o DPkg::Lock::Timeout=0 -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold)
# pacman's lock with no pacman running was left by a stopped run: not one to wait for.
pacman_runs() {
  local c x
  for c in /proc/[0-9]*/cmdline; do
    x=; { IFS= read -r -d '' x < "$c"; } 2>/dev/null; [ "${x##*/}" = pacman ] && return 0
  done
  return 1
}
# pm_waits [--own] CMD... — runs a package command, again every few seconds while another install
# holds the lock. The lock is never taken away. With --own, the packages it adds are counted as this
# run's (MINE): the list is read again before each try, so what another install added while this one
# waited is never among them, and never removed at the end.
MINE=""; INSTALLING=0; BEFORE=""
# note_added: keeps on disk what a run that is never finished (the phone froze) leaves behind: its
# packages, the drivers and test program among them, and the graphics add-on if it brought it.
note_added() {
  [ $KEEP = 0 ] && [ -n "${ALL_PKGS:-}" ] || return 0
  mkdir -p "${ADDED_FILE%/*}" &&
    printf '%s\n' "$MINE $LEFT_ADDED" "$ALL_PKGS $LEFT_NAMED" "${ADD_ON_NEW:-}" >"$ADDED_FILE" 2>/dev/null
  true
}
LEFT_ADDED=""; LEFT_NAMED=""; ADD_ON_NEW=""
pm_waits() {
  local own=0 err n=0 rc refused
  [ "$1" = --own ] && { own=1; shift; }
  err=$(mktemp "${TMPDIR:-/tmp}/tl-pm.XXXXXX") || err=/dev/null
  while :; do
    if [ $own = 1 ]; then BEFORE=$(set_minus "$(installed_now)" "$MINE"); INSTALLING=1; fi
    LC_ALL=C "$@" 2>"$err"; rc=$?
    refused=0
    if [ $rc != 0 ]; then
      if grep -q 'Could not get lock' "$err"; then refused=1
      elif grep -q 'unable to lock database' "$err"; then refused=2; fi
    fi
    # A refused try installed nothing: what appeared meanwhile is the other install's.
    if [ $own = 1 ] && [ $refused = 0 ] && [ -n "$BEFORE" ]; then
      MINE=$(set_minus "$(installed_now)" "$BEFORE")
      note_added
    fi
    INSTALLING=0
    [ $refused != 0 ] && [ $n -lt $((LOCK_WAIT / LOCK_POLL)) ] || break
    # pacman's: wait while a pacman runs, or try again when the lock went meanwhile.
    [ $refused = 1 ] || pacman_runs || [ ! -e "$PREFIX/var/lib/pacman/db.lck" ] || break
    [ $n = 0 ] && detail "Another install is running. Waiting for it to finish."
    n=$((n + 1)); sleep $LOCK_POLL
  done
  cat "$err" >&2; [ "$err" = /dev/null ] || rm -f "$err"
  return $rc
}
installed_before() {
  if [ $PM = pacman ]; then pacman -Qq "$1" >/dev/null 2>&1
  else dpkg -s "$1" 2>/dev/null | grep -q '^Status: install ok installed'; fi
}
# A full upgrade before anything is added, so packages are installed onto current libraries. It
# is tried, not required: a repository can be mid-rebuild and the upgrade fail for a while, and
# the callers then go on and install on their own. That can leave a package built against newer
# libraries than the installed ones (pacman's -Sy without -u), a harm accepted here because a
# candidate that then does not run scores as failed, and the run's output says what happened.
# This is the one refresh of the package lists; installs after it never refresh again (apt:
# x11-repo's own list is the exception, see pm_refresh).
pm_upgrade() {
  if [ $PM = pacman ]; then pm_waits pacman -Syu --noconfirm
  else pm_waits apt-get update && pm_waits apt-get "${APT_OPTS[@]}" full-upgrade; fi
}
# apt only: the lists of a repository that was added as a package arrive with another update.
pm_refresh() { if [ $PM = pacman ]; then true; else pm_waits apt-get update; fi; }
pm_install() { if [ $PM = pacman ]; then pm_waits --own pacman -S --needed --noconfirm "$@"; else pm_waits --own apt-get install "${APT_OPTS[@]}" "$@"; fi; }
# With apt the X11 packages live in a repository that is itself a package; pacman has it built in.
REPO_PKG=""; [ $PM = apt ] && REPO_PKG=x11-repo

# Installed package names, space-separated. With apt, a package that an install cut off halfway
# left unpacked counts as installed, so it goes again like the rest. Given "pd": the Debian
# container's (proot-distro quotes each word, so the format string arrives intact).
installed_now() {
  if [ $# = 0 ] && [ $PM = pacman ]; then pacman -Qq 2>/dev/null | tr '\n' ' '; return; fi
  # shellcheck disable=SC2016
  "$@" dpkg-query -W -f '${Status} ${Package}\n' 2>/dev/null | awk '{ sub(/\r$/, "") }
    $1 ~ /^(unknown|install|hold|deinstall|purge)$/ && $3 != "not-installed" && $3 != "config-files" {
      sub(/:.*/, "", $4); printf "%s ", $4 }'
}
# Set arithmetic on space-separated names; each prints one space-separated line, no repeats.
set_minus() {
  local -A drop=(); local w out=()
  for w in $2; do drop[$w]=1; done
  for w in $1; do [ -n "${drop[$w]:-}" ] || { drop[$w]=1; out+=("$w"); }; done
  echo "${out[*]}"
}
set_and() {
  local -A have=(); local w out=()
  for w in $2; do have[$w]=1; done
  for w in $1; do [ "${have[$w]:-}" = 1 ] && { have[$w]=2; out+=("$w"); }; done
  echo "${out[*]}"
}
# apt_sim [pd] ARGS... -> the names an "apt-get -s ARGS" would take out. Fails when apt cannot
# even plan, e.g. after an install was cut off and dpkg first wants "dpkg --configure -a".
apt_sim() {
  local run=(); [ "$1" = pd ] && { run=(pd); shift; }
  "${run[@]}" apt-get -s "$@" 2>/dev/null |
    awk '{ sub(/\r$/, "") } $1 == "Remv" || $1 == "Purg" { sub(/:.*/, "", $2); printf "%s ", $2 }'
}

# ---------------------------------------------------------------------------------------------
# The Vulkan wrapper. vulkan-wrapper-android is in no Termux repository, so it comes from the
# prebuilt termux-desktop publishes, pinned here by version and checksum: a download that is not
# byte for byte the file below is refused. Installed from the file, it is an ordinary package of
# that name, so the clean-up takes it out by name like any other if it loses.
# Credit: the wrapper driver is xMeM's (Mesa, MIT core licence; the package installs its
# license.rst), this build was packaged by lfdevs and is published by sabamdarif/termux-desktop.
# None of termux-desktop's scripts are used here. See THIRD_PARTY_NOTICES.md.
WRAPPER_PKG=vulkan-wrapper-android
WRAPPER_VERSION=25.0.0-3
WRAPPER_URL=https://github.com/sabamdarif/termux-desktop/releases/download/${WRAPPER_PKG}_$WRAPPER_VERSION
declare -A WRAPPER_SHA256=(
  [${WRAPPER_PKG}_$WRAPPER_VERSION-aarch64.pkg.tar.xz]=407a024fe25c37e34e83d32a199eb82e204aa1c80f391c5eecc88d5d4ca98f96
  [${WRAPPER_PKG}_$WRAPPER_VERSION-arm.pkg.tar.xz]=dec9d90eed2cb4d5e21acd665661e3f20476d13711b9c27eb38d9c276a3d4890
  [${WRAPPER_PKG}_${WRAPPER_VERSION}_aarch64.deb]=fc11784fee6a553eae78b30a4bff267981b735be7b1d4fac4e894e09be8058ca
  [${WRAPPER_PKG}_${WRAPPER_VERSION}_arm.deb]=2fbbf12d692534e640d270faa8f840c08ef0d38a65cbb191dd1bf896a32b923f
)
WRAPPER_DIR=""

# The file for this phone's package manager and processor; fails where there is none.
wrapper_file() {
  local arch=""
  if [ $PM = pacman ]; then
    arch=$(pacman-conf Architecture 2>/dev/null | head -n 1)
    case $arch in ''|auto) arch=$(uname -m) ;; esac
  else
    arch=$(dpkg --print-architecture 2>/dev/null)
  fi
  case $arch in
    aarch64|arm64) arch=aarch64 ;;
    arm|armhf|armel|armv7*|armv8l) arch=arm ;;
    *) return 1 ;;
  esac
  if [ $PM = pacman ]; then echo "${WRAPPER_PKG}_$WRAPPER_VERSION-$arch.pkg.tar.xz"
  else echo "${WRAPPER_PKG}_${WRAPPER_VERSION}_$arch.deb"; fi
}

drop_wrapper_download() {
  [ -n "$WRAPPER_DIR" ] && rm -rf "$WRAPPER_DIR"
  WRAPPER_DIR=""
  true
}

# The pinned pacman file is not one pacman reads as it is: its entries start with "./", so pacman
# finds no metadata in it, and its version has no release number. Once the checksum has matched,
# it is packed again the way makepkg packs, with the release added and nothing else changed.
# Prints the new file's path.
repack_wrapper() {
  local dir=$WRAPPER_DIR/pkg out=$WRAPPER_DIR/$WRAPPER_PKG-$WRAPPER_VERSION.pkg.tar
  mkdir "$dir" && tar -xf "$1" -C "$dir" || return 1
  [ -f "$dir/.PKGINFO" ] || return 1
  sed -i "s/^pkgver = ${WRAPPER_VERSION%-*}\$/pkgver = $WRAPPER_VERSION/" "$dir/.PKGINFO"
  (cd "$dir" && tar -cf "$out" .PKGINFO .BUILDINFO .MTREE data) || return 1
  echo "$out"
}

# Downloads the wrapper into a folder of its own under TMPDIR, checks it, installs it with the
# package manager (which brings its dependencies from the official repositories) and deletes the
# download again, whatever happened.
install_wrapper() {
  local name file sum rc repacked
  if ! name=$(wrapper_file); then
    detail "The Vulkan wrapper has no build for this phone's processor."
    return 1
  fi
  WRAPPER_DIR=$(mktemp -d "$TMPDIR/vulkan-wrapper.XXXXXX") || { WRAPPER_DIR=""; return 1; }
  file=$WRAPPER_DIR/$name
  detail "Downloading the Vulkan wrapper ($name)."
  if command -v curl >/dev/null; then curl -fL --retry 2 -o "$file" "$WRAPPER_URL/$name"
  elif command -v wget >/dev/null; then wget -O "$file" "$WRAPPER_URL/$name"
  else false; fi || {
    detail "The download did not work."
    drop_wrapper_download
    return 1
  }
  sum=$(sha256sum "$file" 2>/dev/null | awk '{ print $1 }')
  if [ -z "$sum" ] || [ "$sum" != "${WRAPPER_SHA256[$name]:-}" ]; then
    detail "The download is not the expected file, so it was not installed."
    printf '\n### %s: sha256 %s, expected %s\n' "$name" "${sum:-?}" "${WRAPPER_SHA256[$name]:-?}" >>"$LOG"
    drop_wrapper_download
    return 1
  fi
  if [ $PM = pacman ]; then
    repacked=$(repack_wrapper "$file") && pm_waits --own pacman -U --noconfirm "$repacked"
  else pm_waits --own apt-get install "${APT_OPTS[@]}" "$file"; fi
  rc=$?
  drop_wrapper_download
  return $rc
}

# Keep track of what we install, for the summary in step 3. What is removed again at the end is
# worked out from the package list itself (see take_out below), so an install that was cut off
# or only partly worked is covered too. The Vulkan wrapper comes from its own download, the rest
# from the package manager's repositories.
WE_INSTALLED=(); NOT_AVAILABLE=()
install_pkgs() {
  local missing=() from_repo=() p wrapper=0
  for p in "$@"; do installed_before "$p" || missing+=("$p"); done
  [ ${#missing[@]} -eq 0 ] && return 0
  for p in "${missing[@]}"; do
    if [ "$p" = "$WRAPPER_PKG" ]; then wrapper=1; else from_repo+=("$p"); fi
  done
  detail "Installing: ${missing[*]}"
  # On the terminal, not in the log: an install can take minutes and must not look stuck.
  if [ ${#from_repo[@]} -gt 0 ]; then
    if ! pm_install "${from_repo[@]}"; then
      NOT_AVAILABLE+=("${missing[@]}")
      detail "Could not install ${missing[*]} (see the output above)."
      return 1
    fi
    WE_INSTALLED+=("${from_repo[@]}")
  fi
  if [ $wrapper = 1 ]; then
    if ! install_wrapper; then
      NOT_AVAILABLE+=("$WRAPPER_PKG")
      detail "Could not install $WRAPPER_PKG."
      return 1
    fi
    WE_INSTALLED+=("$WRAPPER_PKG")
  fi
  return 0
}

# ---------------------------------------------------------------------------------------------
# --estimate: the sizes a run would need, worked out without changing anything on the phone.
# The package set is the run's own: ALL_PKGS minus what is installed, plus the upgrade. Dry runs
# only: apt-get -s / --print-uris, and for pacman a package database synced into a temporary
# folder (as checkupdates does), so the real databases are not touched. Not counted: the Debian
# container, and the dependencies of the Vulkan wrapper (they are ordinary repository packages
# that the drivers usually need already).
#
# The Vulkan wrapper is no repository package, so its size is a constant, measured on the pinned
# files above on 2026-10-25: download = the file's length in bytes; installed = the .deb's
# Installed-Size field (KiB * 1024), and for the pacman files the summed sizes of the archive's
# entries (tar -tv).
declare -A WRAPPER_DL_BYTES=(
  [${WRAPPER_PKG}_$WRAPPER_VERSION-aarch64.pkg.tar.xz]=383832
  [${WRAPPER_PKG}_$WRAPPER_VERSION-arm.pkg.tar.xz]=344704
  [${WRAPPER_PKG}_${WRAPPER_VERSION}_aarch64.deb]=383300
  [${WRAPPER_PKG}_${WRAPPER_VERSION}_arm.deb]=344364
)
declare -A WRAPPER_INST_BYTES=(
  [${WRAPPER_PKG}_$WRAPPER_VERSION-aarch64.pkg.tar.xz]=1658932
  [${WRAPPER_PKG}_$WRAPPER_VERSION-arm.pkg.tar.xz]=1216248
  [${WRAPPER_PKG}_${WRAPPER_VERSION}_aarch64.deb]=1712128
  [${WRAPPER_PKG}_${WRAPPER_VERSION}_arm.deb]=1269760
)
EST_TMP=""; EST_DB=""; EST_X=()
est_cleanup() { [ -n "$EST_TMP" ] && rm -rf "$EST_TMP"; true; }
est_fail() { echo "x11-gpu-setup: $*" >&2; exit 1; }

# apt, x11-repo not installed yet: its package lists arrive only once it is. For the estimate,
# fetch that one package (a download, not an install), unpack it in the temporary folder and let
# apt read a copy of its sources, keys and lists from there. Sets EST_X, the options that point
# apt at the copies.
est_apt_x11() {
  local d=$EST_TMP/x11
  mkdir -p "$d/dl" "$d/x" "$d/sources.list.d" "$d/trusted.gpg.d" "$d/lists"
  ( cd "$d/dl" && apt-get download x11-repo ) || return 1
  dpkg-deb -x "$d"/dl/x11-repo_*.deb "$d/x" || return 1
  cp -a "$PREFIX/etc/apt/sources.list.d/." "$d/sources.list.d/" 2>/dev/null
  cp -a "$PREFIX/etc/apt/trusted.gpg.d/." "$d/trusted.gpg.d/" 2>/dev/null
  find "$d/x" -path '*/etc/apt/sources.list.d/*' -type f -exec cp {} "$d/sources.list.d/" \;
  find "$d/x" -path '*/etc/apt/trusted.gpg.d/*' -type f -exec cp {} "$d/trusted.gpg.d/" \;
  cp -a "$PREFIX/var/lib/apt/lists/." "$d/lists/" 2>/dev/null
  EST_X=(-o "Dir::Etc::SourceParts=$d/sources.list.d" -o "Dir::Etc::TrustedParts=$d/trusted.gpg.d" -o "Dir::State::Lists=$d/lists")
  apt-get "${EST_X[@]}" update
}

# pacman -Si/-Qi ARGS -> "name bytes" (Installed Size, first block per name).
est_pacman_inst() {
  LC_ALL=C pacman "$@" 2>/dev/null | awk -F' *: *' '
    $1 == "Name" { name = $2; seen = (name in done); done[name] = 1 }
    $1 == "Installed Size" && !seen {
      split($2, v, " "); m = 1
      if (v[2] ~ /^KiB/) m = 1024; else if (v[2] ~ /^MiB/) m = 1048576; else if (v[2] ~ /^GiB/) m = 1073741824
      printf "%s %d\n", name, v[1] * m + 0.5 }'
}

# Prints the four lines on fd 3 (the real stdout) and exits.
estimate() {
  local p name kind rc cand=() fresh=() avail=() a_names=() b_names=() wrap=0 file d
  local -A is_a=() kinds=() size_new=() size_old=()
  local dl=0 inst=0 rem=0 upg=0 keep=" x11-repo xkeyboard-config "
  trap est_cleanup EXIT
  EST_TMP=$(mktemp -d "$TMPDIR/x11-gpu-estimate.XXXXXX") || est_fail "could not make a temporary folder"
  for p in $ALL_PKGS; do installed_before "$p" || fresh+=("$p"); done
  for p in "${fresh[@]}"; do if [ "$p" = "$WRAPPER_PKG" ]; then wrap=1; else cand+=("$p"); fi; done

  if [ $PM = apt ]; then
    detail "Refreshing the package lists (nothing is installed)."
    pm_waits apt-get update || est_fail "could not refresh the package lists (is there a network connection?)"
    if ! installed_before x11-repo; then
      est_apt_x11 || est_fail "could not read the X11 repository's package list"
    fi
    for p in "${cand[@]}"; do apt-cache "${EST_X[@]}" show --no-all-versions "$p" >/dev/null 2>&1 && avail+=("$p"); done
    apt-get "${EST_X[@]}" -s full-upgrade >"$EST_TMP/a.out" 2>/dev/null || est_fail "apt could not plan the upgrade"
    while read -r name kind; do a_names+=("$name"); is_a[$name]=1; done < <(awk '$1 == "Inst" { sub(/:.*/, "", $2); print $2, "x" }' "$EST_TMP/a.out")
    upg=${#a_names[@]}
    if [ $((${#avail[@]} + ${#a_names[@]})) -gt 0 ]; then
      apt-get "${EST_X[@]}" -s install "${avail[@]}" "${a_names[@]}" >"$EST_TMP/b.out" 2>/dev/null || est_fail "apt could not plan the installation"
      while read -r name kind; do b_names+=("$name"); kinds[$name]=$kind; done < <(awk '$1 == "Inst" { sub(/:.*/, "", $2); print $2, ($3 ~ /^\[/ ? "U" : "N") }' "$EST_TMP/b.out")
      d=$(apt-get "${EST_X[@]}" -y --print-uris install "${avail[@]}" "${a_names[@]}" 2>/dev/null | awk '$1 ~ /^'"'"'/ { s += $3 } END { printf "%d", s }') || est_fail "apt could not list the downloads"
      dl=$((dl + d))
      while read -r name d; do size_new[$name]=$((d * 1024)); done < <(apt-cache "${EST_X[@]}" show --no-all-versions "${b_names[@]}" 2>/dev/null |
        awk '$1 == "Package:" { n = $2 } $1 == "Installed-Size:" { print n, $2 }')
      # shellcheck disable=SC2016
      while read -r name d; do size_old[$name]=$((d * 1024)); done < <(dpkg-query -W -f '${Package} ${Installed-Size}\n' "${b_names[@]}" 2>/dev/null)
    fi
  else
    local dbp
    dbp=$(pacman-conf DBPath 2>/dev/null); dbp=${dbp:-$PREFIX/var/lib/pacman/}
    EST_DB=$EST_TMP/db
    mkdir -p "$EST_DB" && ln -s "${dbp%/}/local" "$EST_DB/local" || est_fail "could not set up a temporary package database"
    detail "Syncing a temporary copy of the package databases (the real ones are not touched)."
    pacman -Sy --dbpath "$EST_DB" --logfile /dev/null || est_fail "could not sync the package databases (is there a network connection?)"
    for p in "${cand[@]}"; do pacman -Si --dbpath "$EST_DB" "$p" >/dev/null 2>&1 && avail+=("$p"); done
    while read -r name; do a_names+=("$name"); is_a[$name]=1; done < <(pacman -Sup --dbpath "$EST_DB" --print-format '%n' 2>/dev/null)
    upg=${#a_names[@]}
    pacman -Sup --needed --dbpath "$EST_DB" --print-format '%n %s' "${avail[@]}" >"$EST_TMP/b.out" 2>/dev/null || est_fail "pacman could not plan the installation"
    while read -r name d; do
      [ -n "$name" ] || continue
      b_names+=("$name"); dl=$((dl + ${d:-0}))
      if installed_before "$name"; then kinds[$name]=U; else kinds[$name]=N; fi
    done <"$EST_TMP/b.out"
    if [ ${#b_names[@]} -gt 0 ]; then
      while read -r name d; do size_new[$name]=$d; done < <(est_pacman_inst -Si --dbpath "$EST_DB" "${b_names[@]}")
      while read -r name d; do size_old[$name]=$d; done < <(est_pacman_inst -Qi --dbpath "$EST_DB" "${b_names[@]}")
    fi
  fi

  # An upgraded package costs its growth; a new one its whole installed size. Only new packages
  # that the upgrade did not bring in itself, and that the run does not keep, are given back.
  for name in "${b_names[@]}"; do
    if [ "${kinds[$name]}" = U ]; then
      d=$(( ${size_new[$name]:-0} - ${size_old[$name]:-0} ))
      [ $d -gt 0 ] && inst=$((inst + d))
    else
      inst=$((inst + ${size_new[$name]:-0}))
      if [ -z "${is_a[$name]:-}" ] && [ "${keep#* $name }" = "$keep" ]; then rem=$((rem + ${size_new[$name]:-0})); fi
    fi
  done
  if [ $wrap = 1 ] && file=$(wrapper_file); then
    dl=$((dl + ${WRAPPER_DL_BYTES[$file]:-0}))
    inst=$((inst + ${WRAPPER_INST_BYTES[$file]:-0}))
    rem=$((rem + ${WRAPPER_INST_BYTES[$file]:-0}))
  fi
  printf 'download_bytes=%s\ninstall_bytes=%s\nremovable_bytes=%s\nupgrade_count=%s\n' "$dl" "$inst" "$rem" "$upg" >&3
  exit 0
}

# Only the wrapper, for someone who picked it on the launcher's page without a benchmark run.
if [ $INSTALL_WRAPPER = 1 ]; then
  trap drop_wrapper_download EXIT
  if installed_before "$WRAPPER_PKG"; then echo "The Vulkan wrapper is already installed."; exit 0; fi
  detail "Bringing the installed packages up to date first."
  pm_upgrade || detail "Packages couldn't be updated right now, so the wrapper is added on its own."
  if install_wrapper; then say "The Vulkan wrapper is installed."; exit 0; fi
  say "The Vulkan wrapper could not be installed."
  exit 1
fi

# Background helpers we start and must stop again.
SERVER_PID=""; VIRGL_PID=""
# A --lent-only run stops only the server it started: the launcher's own, which running apps share, stays.
stop_virgl()   { [ -n "$VIRGL_PID" ] && kill "$VIRGL_PID" 2>/dev/null; VIRGL_PID=""; [ $LENT_ONLY = 1 ] || pkill -f virgl_test_server_android 2>/dev/null; true; }

# virgl_server_kind: "angle" or "plain" for the virgl render server already running (told by its
# --angle-gl argument), empty when none runs.
virgl_server_kind() {
  local cmd
  cmd=$(ps -A -o args 2>/dev/null | grep '[v]irgl_test_server_android' | head -1)
  case $cmd in '') echo "" ;; *--angle-gl*) echo angle ;; *) echo plain ;; esac
}

# Whether process PID is a termux-x11 server for display :N, read off its command line: the
# server names itself "termux-x11 <package> <its arguments>", and until it has started it is the
# termux-x11 script with the same arguments; should the name not have been set, it is the bare
# app_process running the loader. A process of another user, or one that is gone, is not.
is_x11_server() {
  local args
  args=$(tr '\0' ' ' 2>/dev/null <"/proc/$1/cmdline") || return 1
  case " $args" in *termux-x11*|*app_process*) ;; *) return 1 ;; esac
  case " $args " in *" :$2 "*|*" :$2."*) return 0 ;; esac
  return 1
}

# Whether an X client gets an answer on :N.
display_answers() {
  if command -v xdpyinfo >/dev/null; then
    DISPLAY=":$1" timeout 5 xdpyinfo >/dev/null 2>&1
  else
    DISPLAY=":$1" timeout 10 glmark2-es2 --off-screen -s 64x64 -b build:duration=0.2 >/dev/null 2>&1
  fi
}

# Whether something already holds display :N: a termux-x11 server for it, a live lock, or any
# server answering on its socket. A socket alone proves nothing: a display that was killed
# leaves its socket behind.
display_in_use() {
  local p lpid=""
  for p in /proc/[0-9]*; do is_x11_server "${p#/proc/}" "$1" && return 0; done
  if [ -f "$TMPDIR/.X$1-lock" ]; then
    read -r lpid <"$TMPDIR/.X$1-lock" 2>/dev/null
    lpid=${lpid//[!0-9]/}
    [ -n "$lpid" ] && kill -0 "$lpid" 2>/dev/null && return 0
  fi
  [ -S "$TMPDIR/.X11-unix/X$1" ] && display_answers "$1" && return 0
  return 1
}

# Stops the test display this run started, and nothing else. termux-x11 replaces itself with the
# server, so the pid "&" gave is the server's own; it is checked to still be that server (a pid is
# reused once its process is gone), asked to stop, and killed if it has not within three seconds.
# Its socket and lock go once it has.
stop_display() {
  [ -n "$SERVER_PID" ] || return 0
  local pid=$SERVER_PID
  SERVER_PID=""
  if is_x11_server "$pid" "$DISPLAY_NO"; then
    kill "$pid" 2>/dev/null
    for _ in 1 2 3 4 5 6; do is_x11_server "$pid" "$DISPLAY_NO" || break; sleep 0.5; done
    if is_x11_server "$pid" "$DISPLAY_NO"; then
      kill -9 "$pid" 2>/dev/null
      sleep 0.5
    fi
  fi
  is_x11_server "$pid" "$DISPLAY_NO" ||
    rm -f "$TMPDIR/.X11-unix/X$DISPLAY_NO" "$TMPDIR/.X$DISPLAY_NO-lock" "$HOME/.tmp/.X11-unix/X$DISPLAY_NO"
  true
}

# ---------------------------------------------------------------------------------------------
# Putting things back. MINE is what this run's own installs added, BEFORE the package list taken
# just before the install going on now (pm_waits),
# PROOT_BEFORE the container's, taken just before its install (step 7). Whatever is installed at
# the end and was not in that list is this run's. Empty means "nothing to put back".
PROOT_BEFORE=""; PROOT_TEST_PKGS="glmark2-es2 libgl1-mesa-dri"
ALL_PKGS=""; CHOSEN=""; PROOT_WINNER=""; FINISHED=0; CLEANED=0; TOOK_OUT=0

# take_out WHERE NEW NAMED KEEP — remove this run's packages from WHERE ("" = Termux, "pd" = the
# Debian container). NEW: this run's packages there; NAMED: the ones the script asks for by
# name; KEEP: names that stay. What goes:
#   targets = NAMED that are NEW, minus KEEP (pacman: plus NEW packages left as dependencies of
#             nothing, which an install cut off halfway can leave)
#   plan    = what the package manager's own dry run takes out with the targets: them, plus the
#             dependencies nothing that stays needs (pacman -Rsp, apt-get -s --auto-remove)
#   remove  = plan that is NEW, minus KEEP
# A package that was there before is never NEW, so it stays, even an unneeded one the user
# already had. A kept package's dependencies are needed by something that stays, so they are
# never in the plan. apt would also take out whatever depends on a removed package, so its
# exact removal is dry-run once more and refused if it reaches anything outside "remove".
take_out() {
  local where=$1 new=$2 named=$3 keep=$4 verb=remove hand targets plan remove extra
  [ -n "$where" ] && verb=purge   # inside Debian, purge as before: nothing of these was there
  if [ -z "$where" ] && [ $PM = pacman ]; then
    hand="pacman -R"
    targets=$(set_minus "$(set_and "$named" "$new") $(set_and "$(pacman -Qdtq 2>/dev/null)" "$new")" "$keep")
    [ -z "$targets" ] && return 0
    # shellcheck disable=SC2086
    plan=$(pacman -Rsp --print-format %n $targets 2>/dev/null | tr '\n' ' ') || plan="?"
  else
    hand="apt-get $verb"; [ -n "$where" ] && hand="proot-distro login debian -- apt-get $verb"
    targets=$(set_minus "$(set_and "$named" "$new")" "$keep")
    # With no named target left, there may still be dependencies of an install that was cut off.
    # shellcheck disable=SC2086
    if [ -n "$targets" ]; then plan=$(apt_sim $where --auto-remove $verb $targets) || plan="?"
    else plan=$(apt_sim $where autoremove) || plan="?"; fi
  fi
  TOOK_OUT=1
  if [ "$plan" = "?" ]; then
    detail "The package manager could not work out what to remove (it may still be busy, or an"
    detail "install was cut off). Once it works again, remove these by hand: $hand $targets"
    return 1
  fi
  remove=$(set_minus "$(set_and "$plan" "$new")" "$keep")
  [ -z "$remove" ] && { TOOK_OUT=0; return 0; }
  if [ $PM = apt ] || [ -n "$where" ]; then
    # shellcheck disable=SC2086
    extra=$(set_minus "$(apt_sim $where $verb $remove)" "$remove")
    if [ -n "$extra" ]; then
      detail "Not removing $remove: apt would take $extra with it, and that stays."
      return 1
    fi
  fi
  if [ -n "$where" ]; then detail "Removing the test program from Debian again: $remove"
  else detail "Removing what was only needed for the tests: $remove"; fi
  printf '\n### %s: removing %s; left in place: %s\n' "${where:-termux}" "$remove" "$(set_minus "$new" "$remove")" >>"$LOG"
  # A held lock (another install running) or a half-done install makes this fail cleanly with
  # the package manager's own message; nothing is removed then, and the line below says what to.
  # shellcheck disable=SC2086
  if [ -n "$where" ]; then "$where" env DEBIAN_FRONTEND=noninteractive apt-get purge "${APT_OPTS[@]}" $remove
  elif [ $PM = pacman ]; then pacman -R --noconfirm $remove
  else apt-get remove "${APT_OPTS[@]}" $remove; fi || {
    detail "Some packages could not be removed (see the output above). If another install was"
    detail "running or was cut off, finish it first (apt: dpkg --configure -a), then: $hand $remove"
    return 1
  }
}

cleanup_container() {
  [ -n "$PROOT_BEFORE" ] || return 0
  local before=$PROOT_BEFORE; PROOT_BEFORE=""   # once only
  take_out pd "$(set_minus "$(installed_now pd)" "$before")" "$PROOT_TEST_PKGS" ""
}

# What stays: the display's own packages, the winner's drivers and, when the container chose
# virgl, its helper. A run that stops before step 6 has written its result has no winner, and
# keeps only x11-repo and xkeyboard-config: the script says up front that those stay, the
# display needs them, and the launcher would install them for it anyway.
cleanup_prefix() {
  [ -n "$BEFORE" ] || return 0
  local before=$BEFORE new keep_new; BEFORE=""   # once only
  KEEP_PKGS="$REPO_PKG xkeyboard-config"
  # The way apps are started with now stays, whatever won.
  [ "${IN_USE:-software}" != software ] && KEEP_PKGS="$KEEP_PKGS ${PKGS[$IN_USE]:-}"
  [ -n "$CHOSEN" ] && KEEP_PKGS="$KEEP_PKGS ${PKGS[$CHOSEN]}"
  [ "$PROOT_WINNER" = virgl ] && KEEP_PKGS="$KEEP_PKGS virglrenderer-android"
  # An install cut off halfway has not been added to this run's yet.
  if [ $INSTALLING = 1 ]; then new=$(set_minus "$(installed_now)" "$before")
  else new=$(set_and "$MINE" "$(installed_now)"); fi
  # A kept package that first came in as another's dependency is marked as wanted for itself, so
  # neither this dry run nor a later autoremove counts it, or what it needs, as left over.
  keep_new=$(set_and "$KEEP_PKGS" "$new")
  if [ -n "$keep_new" ]; then
    # shellcheck disable=SC2086
    if [ $PM = pacman ]; then pacman -D --asexplicit $keep_new >/dev/null 2>&1
    else apt-mark manual $keep_new >/dev/null 2>&1; fi
  fi
  TOOK_OUT=0
  if [ -n "$new" ]; then take_out "" "$new" "$ALL_PKGS" "$KEEP_PKGS"; fi
  # Then what a run the phone froze in left, on its own: a refusal there must not keep this run's.
  if [ -n "$LEFT_ADDED" ]; then
    take_out "" "$(set_and "$LEFT_ADDED" "$(installed_now)")" "$LEFT_NAMED" "$KEEP_PKGS ${PKGS[software]:-}"
  fi
  cleanup_add_on
  rm -f "$ADDED_FILE"
  [ $FINISHED = 1 ] && [ $TOOK_OUT = 0 ] && detail "Nothing to remove."
  [ $FINISHED = 1 ] && detail "Kept:$( for p in $KEEP_PKGS; do printf ' %s' "$p"; done )"
  true
}

# The graphics add-on this run brought goes again unless the way chosen, or in use, draws through it.
cleanup_add_on() {
  local way
  [ -n "$ADD_ON_NEW" ] || return 0
  for way in "$CHOSEN" "${IN_USE:-}"; do case $way in turnip-zink|virgl|virgl-angle) return 0 ;; esac; done
  detail "Removing the graphics add-on again: nothing here uses it."
  tlstore -y remove "$ADD_ON_NEW" || detail "It could not be removed. By hand: tlstore remove $ADD_ON_NEW"
  ADD_ON_NEW=""
}

# Runs once: at the end of step 8, or on the way out of a run that stopped early. While it
# runs, Ctrl-C and the like are ignored (and so by the package manager it starts), so a
# removal is never cut in half. A package manager interrupted earlier has already exited by
# then: the shell runs this only after the foreground command is gone, and apt and pacman
# release their locks when they stop on a signal.
cleanup() {
  [ $ESTIMATE = 1 ] && return 0   # an estimate starts and installs nothing, and stops nothing
  [ $CLEANED = 1 ] && return 0; CLEANED=1
  trap '' INT TERM HUP
  # A test window first (defined with step 5; a run that stopped before has none open).
  if declare -F stop_client >/dev/null; then stop_client; fi
  stop_virgl; try_ended; stop_display; drop_wrapper_download
  if [ $FINISHED = 0 ] && { [ -n "$BEFORE" ] || [ -n "$PROOT_BEFORE" ]; }; then
    if [ $KEEP = 1 ]; then say "Stopped before the end. Leaving every installed package in place, as asked."; return 0; fi
    say "Stopped before the end. Putting back what this run installed."
  fi
  if [ $KEEP = 1 ]; then
    [ $FINISHED = 1 ] && detail "Keeping every package, as asked."
    return 0
  fi
  cleanup_container
  cleanup_prefix
}

# try_begins WAY: the note that WAY is at work, on disk before it starts; fails when it cannot be
# written, and then the way is not tried. try_ended: it did not freeze the phone.
try_begins() {
  [ "$1" != software ] && [ -n "${BOOT:-}" ] || return 0
  mkdir -p "$OUT_DIR" && printf '%s\t%s\t%s\t%s\n' "$1" "$BOOT" "$$" "${BUILD:-}" >"$TRY_NOTE" 2>/dev/null &&
    sync "$TRY_NOTE" "$OUT_DIR" 2>/dev/null
}
try_ended() {
  [ -e "$TRY_NOTE" ] && rm -f "$TRY_NOTE" && sync "$OUT_DIR" 2>/dev/null
  true
}
trap cleanup EXIT
# Ctrl-C, a kill, or a closed terminal end the run through the EXIT trap above, with the usual
# exit codes. With the terminal gone, what cleanup says goes to the log instead.
trap 'exit 130' INT
trap 'exit 143' TERM
trap 'exec </dev/null >>"$LOG" 2>&1; exit 129' HUP

# ---------------------------------------------------------------------------------------------
step 1 "Looking at the phone's graphics chip"
# The launcher's list of the ways that fit this chip, best first: CANDIDATES, and per way its
# packages (PKGS), the settings that select it (ENV), a helper to keep running or "-" (HELPER),
# why (WHY), and, for a way known to freeze phones with this chip, why it is not tried (SKIP).
# The launcher owns that list (X11GpuProbe); this script only measures.
declare -A PKGS ENV HELPER WHY SKIP
# ROUTE: where Linux apps open, windows or single-screen. About this phone: BOOT and BUILD (its boot
# count and Android build, for the note above), REFRESH (its screen's refresh rate), IN_USE (the
# way apps are started with now) and ADD_ON (the store's graphics add-on, when it is wanted for the
# test in a window and not here yet).
CANDIDATES=(); GPU_NAME=unknown; ROUTE=single-screen
BOOT=""; BUILD=""; REFRESH=0; IN_USE=""; ADD_ON=""
if [ -n "$PROFILES" ]; then
  TABLE=$(cat "$PROFILES" 2>/dev/null) || TABLE=""
else
  TABLE=$(launcherctl x11 gpu --table 2>/dev/null) || TABLE=""
fi
case $TABLE in
  *"PKGS['software']="*) eval "$TABLE" ;;
  *) say "Could not get the list of graphics settings from the launcher. Open Settings > Workspace >"
     say "Graphics acceleration and tap Run benchmark there."
     exit 1 ;;
esac
detail "Graphics chip: $GPU_NAME"
detail "Package manager: $PM"

AVAILABLE=()
declare -A SCORES STATUSES RENDERERS
# A lent-only run (--lent-only) installs nothing and starts no test display of its own: steps 2 to 4 are
# for the scored test.
if [ $LENT_ONLY = 0 ]; then
# ---------------------------------------------------------------------------------------------
step 2 "Deciding what to try"
detail "Will try, in this order:"
n=1
detail "  $n. software — ${WHY[software]} (the baseline)"
for c in "${CANDIDATES[@]}"; do
  n=$((n+1))
  if [ -n "${SKIP[$c]:-}" ]; then detail "  $n. $c — not tried: ${SKIP[$c]}."
  else detail "  $n. $c — ${WHY[$c]}"; fi
done
[ ${#CANDIDATES[@]} -eq 0 ] && detail "(Nothing on this graphics chip can be accelerated, so only software rendering will be checked.)"

ALL_PKGS="$REPO_PKG xkeyboard-config glmark2 ${PKGS[software]}"
for c in "${CANDIDATES[@]}"; do [ -n "${SKIP[$c]:-}" ] || ALL_PKGS="$ALL_PKGS ${PKGS[$c]}"; done
# shellcheck disable=SC2086
ALL_PKGS=$(printf '%s\n' $ALL_PKGS | awk '!seen[$0]++' | tr '\n' ' ')
detail "Packages needed for the tests: $ALL_PKGS"
[ $ESTIMATE = 1 ] && estimate
if [ $KEEP = 0 ]; then
  detail "The test program and the drivers that lose will be removed again at the end."
  detail "(xkeyboard-config${REPO_PKG:+ and $REPO_PKG} stay: the display itself needs them.)"
fi
detail "Your installed packages are brought up to date first; that can take a few minutes."
if [ $YES = 0 ]; then
  printf '\nContinue? [Y/n] '; read -r answer
  case "$answer" in n|N|no|NO) echo "Stopped. Nothing was changed."; exit 0 ;; esac
fi

# ---------------------------------------------------------------------------------------------
step 3 "Installing the test program and drivers"
detail "Bringing the installed packages up to date."
# A repository can be mid-change, so the upgrade can fail for a while. That stops nothing: what is
# installed is tested, and what is missing is tried on its own (the install says if it cannot).
pm_upgrade || detail "Packages couldn't be updated right now, so the test uses what is installed and adds only what is missing."
# What is on the phone now stays, whatever happens next. Taken after the upgrade, not before it:
# a dependency an upgraded package newly pulled in belongs to that package, and taking it out
# again would break it. Without this list nothing could be told apart, so nothing is removed.
BEFORE=$(installed_now)
if [ -f "$ADDED_FILE" ]; then
  { read -r LEFT_ADDED; read -r LEFT_NAMED; read -r ADD_ON_NEW; } <"$ADDED_FILE"
  detail "An earlier test was cut off by a restart. What it added is removed at the end too."
fi
[ -z "$BEFORE" ] && detail "Could not list the installed packages, so nothing will be removed at the end."
if [ $PM = apt ]; then
  install_pkgs x11-repo || { say "The X11 package repository could not be added, so the drivers cannot be installed."; exit 1; }
elif ! grep -q '^\[x11\]' "$PREFIX/etc/pacman.conf"; then
  say "pacman.conf has no [x11] repository, so the display's packages cannot be installed. Add it and run again."; exit 1
fi
# The X11 repository is a package on apt, so its list arrives only with another refresh; pacman's
# came with the upgrade.
if [ $PM = apt ]; then
  detail "Refreshing the package lists."
  pm_refresh || detail "Refreshing the package lists failed; trying with what is cached."
fi
# shellcheck disable=SC2086
install_pkgs xkeyboard-config glmark2 ${PKGS[software]} || { say "The display's own packages could not be installed, so the tests cannot run."; exit 1; }
AVAILABLE=()
declare -A SCORES STATUSES RENDERERS
for c in "${CANDIDATES[@]}"; do
  if [ -n "${SKIP[$c]:-}" ]; then STATUSES[$c]=skipped; continue; fi
  # shellcheck disable=SC2086
  if install_pkgs ${PKGS[$c]}; then AVAILABLE+=("$c")
  else STATUSES[$c]=unavailable; detail "Skipping $c: its packages are not available here."; fi
done
# In a window the drivers draw through the store's graphics add-on, so they are tested with it.
if [ -n "$ADD_ON" ] && [ ${#AVAILABLE[@]} -gt 0 ] && command -v tlstore >/dev/null; then
  detail "Installing the graphics add-on."
  if tlstore -y install "$ADD_ON"; then ADD_ON_NEW=$ADD_ON; note_added
  else detail "It could not be installed, so the test in a window runs without it."; fi
fi
# With more than one Vulkan driver installed, Turnip has to be named explicitly. The launcher
# adds the same setting when it starts an app, once it sees the second driver.
if [ -n "${ENV[turnip-zink]:-}" ] && [ "$(ls "$ICD_DIR" 2>/dev/null | wc -l)" -gt 1 ]; then
  case " ${ENV[turnip-zink]} " in
    *" VK_ICD_FILENAMES="*) ;;
    *) ENV[turnip-zink]="${ENV[turnip-zink]} VK_ICD_FILENAMES=$ICD_DIR/freedreno_icd.aarch64.json" ;;
  esac
fi
ALREADY=""
for p in $ALL_PKGS; do case " ${WE_INSTALLED[*]} ${NOT_AVAILABLE[*]} " in *" $p "*) ;; *) ALREADY="$ALREADY $p" ;; esac; done
result "newly installed: ${WE_INSTALLED[*]:-none}; already on the phone:${ALREADY:- none}; not available here: ${NOT_AVAILABLE[*]:-none}"

# ---------------------------------------------------------------------------------------------
step 4 "Starting a display of its own for the tests"
if ! command -v termux-x11 >/dev/null; then
  say "The display command (termux-x11) is not installed. Turn the Linux display on in the launcher's settings first."; exit 1
fi
# Never one that is already there: that may be the display you use, and it stays as it is.
for n in $(seq "$DISPLAY_FROM" $((DISPLAY_FROM + 56))); do
  display_in_use "$n" || { DISPLAY_NO=$n; break; }
done
if [ -z "$DISPLAY_NO" ]; then
  say "Every display number from :$DISPLAY_FROM to :$((DISPLAY_FROM + 56)) is in use, so the tests have nowhere to run."; exit 1
fi
TEST_DISPLAY=":$DISPLAY_NO"
SOCKET=$TMPDIR/.X11-unix/X$DISPLAY_NO
if [ -e "$SOCKET" ] || [ -e "$TMPDIR/.X$DISPLAY_NO-lock" ]; then
  detail "Removing what an earlier display $TEST_DISPLAY left behind."
  rm -f "$SOCKET" "$TMPDIR/.X$DISPLAY_NO-lock" "$HOME/.tmp/.X11-unix/X$DISPLAY_NO"
fi
# Headless: the launcher is never told about it, so its own display window is left alone. And no
# fcitx5 beside it, however the real display is set up.
TERMUX_X11_HEADLESS=1 TERMUX_X11_IM=0 termux-x11 "$TEST_DISPLAY" -ac >>"$LOG" 2>&1 &
SERVER_PID=$!
for _ in $(seq 1 20); do
  [ -S "$SOCKET" ] && break
  kill -0 "$SERVER_PID" 2>/dev/null || break
  sleep 0.5
done
if [ ! -S "$SOCKET" ]; then
  say "The test display did not start. Its messages are in $LOG."; exit 1
fi
detail "Test display $TEST_DISPLAY is up. Nothing is shown on screen; the tests draw off-screen."
export DISPLAY=$TEST_DISPLAY
fi

# ---------------------------------------------------------------------------------------------
step 5 "Trying each way with a short 3D test"
# run_test NAME ENV-STRING HELPER  -> sets RENDERER, SCORE, STATUS (ok / crashed / timed out / not accelerated)
run_test() {
  local name=$1 envs=$2 helper=$3
  RENDERER=""; SCORE=0; STATUS="crashed"
  try_begins "$name" || { STATUS=skipped; return; }
  read_free; MEM_START=$MEM_FREE
  if [ "$helper" != "-" ]; then
    # shellcheck disable=SC2086
    $helper >>"$LOG" 2>&1 & VIRGL_PID=$!; sleep 1
  fi
  CLIENT_OUT=$(mktemp "$TMPDIR/x11-gpu-test.XXXXXX") || CLIENT_OUT=/dev/null
  # shellcheck disable=SC2086
  env $envs timeout $TEST_TIMEOUT $TEST_CMD >"$CLIENT_OUT" 2>&1 &
  CLIENT_PID=$!
  client_ends
  stop_virgl
  try_ended
  printf '\n### %s (exit %s)\n%s\n' "$name" "$CLIENT_RC" "$CLIENT_TEXT" >>"$LOG"
  classify "$name" "$CLIENT_RC" "$CLIENT_TEXT"
}

# read_free -> MEM_FREE, the memory the phone can still give, and MEM_ALL, all it has (KiB).
read_free() {
  local key value _
  MEM_FREE=0
  while read -r key value _; do
    case $key in MemTotal:) MEM_ALL=$value ;; MemAvailable:) MEM_FREE=$value; break ;; esac
  done </proc/meminfo
}
# too_much_memory FREE START ALL -> true when a test must stop: it has taken more than 1 GiB, or
# more than 256 MiB with less than a twentieth of the phone's memory left.
too_much_memory() {
  local taken=$(( $2 - $1 ))
  [ "$2" -gt 0 ] || return 1
  [ $taken -gt 1048576 ] || { [ $taken -gt 262144 ] && [ "$1" -lt $(( $3 / 20 )) ]; }
}
# client_ends: waits for the test program started last (CLIENT_PID, writing to CLIENT_OUT) and stops
# it when it takes too much memory -> CLIENT_RC (its exit code, or "memory") and CLIENT_TEXT.
client_ends() {
  local pid=$CLIENT_PID full=0
  while kill -0 "$pid" 2>/dev/null; do
    read_free
    if too_much_memory "$MEM_FREE" "$MEM_START" "$MEM_ALL"; then full=1; stop_client_program; break; fi
    sleep 0.5
  done
  wait "$pid" 2>/dev/null; CLIENT_RC=$?
  [ $full = 1 ] && CLIENT_RC=memory
  CLIENT_PID=""
  CLIENT_TEXT=$(cat "$CLIENT_OUT" 2>/dev/null)
  drop_client_output
}

# classify NAME EXIT OUTPUT -> RENDERER, SCORE, STATUS: one rule for every test, off-screen or in
# a window. A way other than software passes only if the graphics chip drew it.
classify() {
  local name=$1 rc=$2 out=$3
  RENDERER=$(echo "$out" | sed -n 's/^ *GL_RENDERER: *//p' | head -1)
  SCORE=$(echo "$out" | sed -n 's/^ *glmark2 Score: *//p' | head -1 | tr -d ' \r'); SCORE=${SCORE:-0}
  case $SCORE in *[!0-9]*) SCORE=0 ;; esac
  if [ "$rc" = 124 ]; then STATUS="timed out"
  elif [ "$rc" = memory ]; then STATUS="too much memory"
  elif [ "$rc" != 0 ] || [ -z "$SCORE" ] || [ "$SCORE" = 0 ]; then STATUS="crashed"
  elif [ "$name" != software ] && echo "$RENDERER" | grep -qiE 'llvmpipe|lavapipe|softpipe'; then STATUS="not accelerated"
  else STATUS="ok"; fi
}

# ---------------------------------------------------------------------------------------------
# The test in a window, when Linux apps open in Windows (ROUTE=windows in the launcher's table).
# The off-screen test above never presents a frame, and a way can pass it and still fail in a
# window, or rank differently there. So each way that passed off-screen, and software as the
# baseline, opens one native window and one X11 window through the X server the windows share,
# each with exactly what the launcher gives an app picked to that way (launcherctl x11 gpu
# --wayland-env, the launcher's one owner of those lines). These windows are visible, so the pass
# is short and every window is closed again however the run ends (stop_client, from cleanup).
# vblank_mode=0 is the one line added: it keeps a window from waiting on the screen's refresh, so
# a hidden or slow screen cannot stall a test and a fast way is not capped at the refresh rate.
WL_SOCKET=$TMPDIR/wayland-0
WINDOW_TIMEOUT=45
WINDOW_TEST="-s 800x600 -b shadow:duration=2 -b refract:duration=2 -b terrain:duration=2"
# no: not tried; void: software did not finish in a window, so nothing there can be compared; yes.
WINDOWED=no; X_CLIENT=""
CLIENT_PID=""; CLIENT_OUT=""; CLIENT_RC=0; CLIENT_TEXT=""; MEM_FREE=0; MEM_ALL=0; MEM_START=0
declare -A W_STATUS W_SCORE W_RENDERER X_STATUS X_SCORE X_RENDERER ROUTE_FAIL
LENT_PROVEN=; LENT_RAN=0; LENT_UNSURE=

# Stops the test program this run has going (and with it its window): the timeout leads a process
# group of its own, so the group goes, then the pid alone where there is no such group.
stop_client() {
  stop_client_program
  drop_client_output
}
drop_client_output() {
  [ -n "$CLIENT_OUT" ] && [ "$CLIENT_OUT" != /dev/null ] && rm -f "$CLIENT_OUT"
  CLIENT_OUT=""
  true
}
stop_client_program() {
  if [ -n "$CLIENT_PID" ]; then
    local pid=$CLIENT_PID
    CLIENT_PID=""
    kill -TERM -- "-$pid" 2>/dev/null || kill -TERM "$pid" 2>/dev/null
    pkill -TERM -P "$pid" 2>/dev/null
    for _ in 1 2 3 4; do kill -0 "$pid" 2>/dev/null || break; sleep 0.5; done
    if kill -0 "$pid" 2>/dev/null; then
      kill -KILL -- "-$pid" 2>/dev/null || kill -KILL "$pid" 2>/dev/null
      pkill -KILL -P "$pid" 2>/dev/null
    fi
  fi
  true
}

# The number of the X server the windows share (Xwayland), read off its command line or its lock
# file; fails while none runs. A desktop's own rootful server is not it.
xwayland_number() {
  local d a w pid l n
  for d in /proc/[0-9]*; do
    [ -O "$d" ] || continue
    a=$(tr '\0' ' ' 2>/dev/null <"$d/cmdline") || continue
    case "$a" in Xwayland|Xwayland\ *|*/Xwayland|*/Xwayland\ *) ;; *) continue ;; esac
    case " $a " in *" -rootful "*) continue ;; esac
    for w in $a; do case $w in :[0-9]*) echo "${w#:}"; return 0 ;; esac; done
    pid=${d#/proc/}
    for l in "$TMPDIR"/.X*-lock; do
      [ -f "$l" ] || continue
      [ "$(tr -dc 0-9 <"$l")" = "$pid" ] && { n=${l##*/.X}; echo "${n%-lock}"; return 0; }
    done
  done
  return 1
}

# wl_exports WAY [X-NUMBER] -> the launcher's export lines for an app picked to WAY in a window.
wl_exports() {
  local out
  out=$(launcherctl x11 gpu --wayland-env "$1" "${2:-}" 2>/dev/null) || return 1
  case $out in *WAYLAND_DISPLAY=*) printf '%s\n' "$out" ;; *) return 1 ;; esac
}

# run_window NAME native|x11 EXPORTS -> RENDERER, SCORE, STATUS, like run_test.
run_window() {
  local name=$1 kind=$2 exports=$3 cmd
  if [ "$kind" = native ]; then cmd="glmark2-es2-wayland $WINDOW_TEST"; else cmd="$X_CLIENT $WINDOW_TEST"; fi
  CLIENT_OUT=$(mktemp "$TMPDIR/x11-gpu-window.XXXXXX") || { CLIENT_OUT=""; classify "$name" 1 ""; return; }
  read_free; MEM_START=$MEM_FREE
  # The test display's DISPLAY goes; the launcher's lines bring the shared X server's, if any.
  # shellcheck disable=SC2086
  ( unset DISPLAY; eval "$exports"; export vblank_mode=0; exec timeout $WINDOW_TIMEOUT $cmd ) >"$CLIENT_OUT" 2>&1 &
  CLIENT_PID=$!
  client_ends
  printf '\n### %s in a window (%s, exit %s)\n%s\n' "$name" "$kind" "$CLIENT_RC" "$CLIENT_TEXT" >>"$LOG"
  classify "$name" "$CLIENT_RC" "$CLIENT_TEXT"
}

# window_fails NATIVE-STATUS NATIVE-SCORE NATIVE-BASE X-STATUS X-SCORE X-BASE -> prints 1 when a
# way fails in a window: it must finish on the graphics chip and be at least twice software in
# each window that has a software baseline (X-BASE 0: the X11 window was not compared).
window_fails() {
  [ "$1" = ok ] && [ "${2:-0}" -ge $(( ${3:-0} * 2 )) ] || { echo 1; return; }
  if [ "${6:-0}" -gt 0 ]; then
    [ "$4" = ok ] && [ "${5:-0}" -ge $(( $6 * 2 )) ] || { echo 1; return; }
  fi
  echo 0
}

# The launcher's two files (--on-home): the home screen is in front / has left the front since the
# run began. Without --on-home nothing is tracked and the home screen counts as in front.
HOME_FRONT_FILE=${TMPDIR:-/tmp}/tl-bench-home-front
HOME_LEFT_FILE=${TMPDIR:-/tmp}/tl-bench-home-left
HOME_TRACK_FILE=${TMPDIR:-/tmp}/tl-bench-tracking
HOME_INTERRUPTED_FILE=${TMPDIR:-/tmp}/tl-bench-interrupted
HOME_WAIT_SECONDS=${TL_HOME_WAIT_SECONDS:-1200}
home_left() { [ $ON_HOME = 1 ] && [ -e "$HOME_LEFT_FILE" ]; }
# wait_home: until the home screen is in front (the test windows draw there), then forget any
# earlier departure (leaving during the upgrade, or to look at the progress, spoils nothing): only
# a departure from here on counts. Returns 2 when the launcher is not tracking the home screen
# (a run started again from the install screen), 1 after HOME_WAIT_SECONDS.
wait_home() {
  local waited=0
  [ $ON_HOME = 1 ] || return 0
  [ -e "$HOME_TRACK_FILE" ] || return 2
  if [ ! -e "$HOME_FRONT_FILE" ]; then
    detail "Waiting for the home screen to come to the front: the test windows draw there."
    while [ ! -e "$HOME_FRONT_FILE" ] && [ $waited -lt "$HOME_WAIT_SECONDS" ]; do sleep 2; waited=$((waited + 2)); done
  fi
  [ -e "$HOME_FRONT_FILE" ] || return 1
  rm -f "$HOME_LEFT_FILE"
  [ -e "$HOME_FRONT_FILE" ]
}
# interrupted: the home screen left the front while windows were being tested, so what they
# scored says nothing about the ways: drop it (and the less-battery results), keep the earlier ones,
# and tell the launcher.
interrupted() {
  INTERRUPTED=1; CARRY=1; WINDOWED=no; LENT_PROVEN=""; ROUTE_FAIL=()
  [ $ON_HOME = 1 ] && touch "$HOME_INTERRUPTED_FILE" 2>/dev/null
  return 0
}
# windows_skipped: nobody is watching the home screen, or no test window can open, so the windows
# and the less-battery check are not run; the earlier results stay.
windows_skipped() {
  WINDOWS_SKIPPED=1; CARRY=1; WINDOWED=no; LENT_PROVEN=""; ROUTE_FAIL=()
}

windowed_pass() {
  local c xnum="" exports base_w base_x=0
  [ "$ROUTE" = windows ] || return 0
  if [ ! -S "$WL_SOCKET" ]; then
    detail "Linux apps open in Windows, but the windows are not ready yet; skipping the test in a window."
    windows_skipped; return 0
  fi
  if ! command -v glmark2-es2-wayland >/dev/null; then
    detail "The test program has no window version here; skipping the test in a window."
    windows_skipped; return 0
  fi
  command -v glmark2 >/dev/null && X_CLIENT=glmark2
  xnum=$(xwayland_number) || xnum=""
  if ! exports=$(wl_exports software "$xnum"); then
    detail "Could not ask the launcher what apps in Windows get; skipping the test in a window."
    windows_skipped; return 0
  fi
  wait_home; case $? in
    0) ;;
    2) detail "The test in a window needs the home screen: run the benchmark from Settings > Workspace > Graphics acceleration to include it."
       windows_skipped; return 0 ;;
    *) detail "The home screen did not come to the front, so the test in a window was skipped."
       interrupted; return 0 ;;
  esac
  detail "Testing in a window, as Linux apps open: software first. Windows open for a few seconds each."
  run_window software native "$exports"
  if home_left; then interrupted; return 0; fi
  W_STATUS[software]=$STATUS; W_SCORE[software]=$SCORE; W_RENDERER[software]=$RENDERER
  if [ "$STATUS" != ok ]; then
    WINDOWED=void; CARRY=1
    result "software in a window: $STATUS. Nothing can be compared in a window this time."
    return 0
  fi
  WINDOWED=yes; base_w=$SCORE
  result "software in a window: score $base_w"
  # The first window started the window host if it was not running; the shared X server follows it.
  if [ -z "$xnum" ] && [ -n "$X_CLIENT" ]; then
    for _ in $(seq 1 20); do xnum=$(xwayland_number) && break; xnum=""; sleep 0.5; done
  fi
  if [ -n "$xnum" ] && [ -n "$X_CLIENT" ] && exports=$(wl_exports software "$xnum"); then
    run_window software x11 "$exports"
    if home_left; then interrupted; return 0; fi
    X_STATUS[software]=$STATUS; X_SCORE[software]=$SCORE; X_RENDERER[software]=$RENDERER
    if [ "$STATUS" = ok ]; then base_x=$SCORE; result "software in an X11 window: score $base_x"
    else result "software in an X11 window: $STATUS; X11 windows are not compared."; fi
  else
    detail "No X server for Linux windows is running, so only native windows are tested."
  fi
  for c in "${AVAILABLE[@]}"; do
    [ "${STATUSES[$c]:-}" = ok ] || continue
    if ! exports=$(wl_exports "$c" "$xnum"); then detail "Could not get $c's settings for a window; not tested there."; continue; fi
    detail "Trying $c in a window ..."
    try_begins "$c" || { detail "Its name could not be noted first, so it is not tried."; ROUTE_FAIL[$c]=1; W_STATUS[$c]=skipped; continue; }
    if [ "${HELPER[$c]}" != "-" ]; then
      # shellcheck disable=SC2086
      ${HELPER[$c]} >>"$LOG" 2>&1 & VIRGL_PID=$!; sleep 1
    fi
    run_window "$c" native "$exports"
    W_STATUS[$c]=$STATUS; W_SCORE[$c]=$SCORE; W_RENDERER[$c]=$RENDERER
    if [ "$base_x" -gt 0 ] && ! home_left; then
      run_window "$c" x11 "$exports"
      X_STATUS[$c]=$STATUS; X_SCORE[$c]=$SCORE; X_RENDERER[$c]=$RENDERER
    fi
    stop_virgl
    try_ended
    if home_left; then interrupted; return 0; fi
    ROUTE_FAIL[$c]=$(window_fails "${W_STATUS[$c]}" "${W_SCORE[$c]}" "$base_w" \
      "${X_STATUS[$c]:-}" "${X_SCORE[$c]:-0}" "$base_x")
    if [ "${ROUTE_FAIL[$c]}" = 1 ]; then
      result "$c in a window: ${W_STATUS[$c]}, score ${W_SCORE[$c]}${X_STATUS[$c]:+; X11 window: ${X_STATUS[$c]}, score ${X_SCORE[$c]}} — does not work well enough in a window."
    else
      result "$c in a window: score ${W_SCORE[$c]}${X_STATUS[$c]:+, X11 window: score ${X_SCORE[$c]}} — works."
    fi
  done
}

# lent_verdict POSTS LENT PATTERN -> prints 1 when the frames of the test picture were lent with
# no copy and drawn right: at least 60 lent, at least half of all posted, the picture exact.
# Not the score rule of window_fails: nothing here is measured by speed.
lent_verdict() {
  local posts=${1:-0} lent=${2:-0}
  case $posts$lent in *[!0-9]*) echo 0; return ;; esac
  if [ "$lent" -ge 60 ] && [ $(( lent * 2 )) -ge "$posts" ] && [ "${3:-}" = ok ]; then echo 1; else echo 0; fi
}

# lent_field LINE NAME -> the value of NAME= in the host's answer line.
lent_field() {
  local w
  for w in $1; do case $w in "$2"=*) echo "${w#*=}"; return ;; esac; done
}

# lent_label WAY -> the name the page gives the way.
lent_label() {
  case $1 in
    turnip-zink) echo "Adreno driver" ;;
    virgl) echo "Phone's OpenGL" ;;
    virgl-angle) echo "Phone's OpenGL, compatible" ;;
    *) echo "$1" ;;
  esac
}

# lent_check WAY: does an app picked to WAY get lent frames on this phone, shown with no copy,
# and is the picture right? Adds WAY to LENT_PROVEN when yes (write_results records each). It
# runs the add-on's test program in a window with exactly what an app picked to that way gets
# (for virgl, with its render server running as in the windowed pass), lets the launcher promote
# it to its own layer, then asks the window host (launcherctl x11 gpu --lent-check) what it
# posted and what the frame on screen looks like.
lent_check() {
  local way=$1 label exports prog xnum="" line posts lent pattern try proven="" need USE_RUNNING
  # Only a way that ran well in a window here: one that crashed, failed or was too slow there is
  # not offered as the better choice for battery, whatever this check says.
  if [ $LENT_ONLY = 0 ]; then
    [ "${W_STATUS[$way]:-}" = ok ] || return 0
    case "${X_STATUS[$way]:-ok}" in ok) ;; *) return 0 ;; esac
    # Nor one too slow there (window_fails): the run does not choose it, so it is not marked either.
    [ "${ROUTE_FAIL[$way]:-0}" = 1 ] && return 0
  else
    # The last benchmark in a window found this way failing: it is not re-proven, nor picked.
    last_window_failed "$way" && return 0
  fi
  label=$(lent_label "$way")
  prog=$PREFIX/opt/tl-mesa-wayland/bin/tl-gl-check
  xnum=$(xwayland_number) || xnum=""
  exports=$(wl_exports "$way" "$xnum") || return 0
  # A render server the launcher left running (apps share it, and it is never stopped) is used as
  # it is when it is the kind this way needs, and left alone; the other kind is not started over
  # it, so that way keeps what an earlier run proved. Looked at once, before the first way.
  USE_RUNNING=0
  if [ $LENT_ONLY = 1 ] && [ "${HELPER[$way]:--}" != "-" ]; then
    [ -n "${LENT_SERVER_SEEN+x}" ] || { LENT_SERVER_SEEN=1; LENT_SERVER_KIND=$(virgl_server_kind); }
    case "${HELPER[$way]}" in *--angle-gl*) need=angle ;; *) need=plain ;; esac
    if [ -n "$LENT_SERVER_KIND" ]; then
      if [ "$LENT_SERVER_KIND" = "$need" ]; then
        USE_RUNNING=1
      else
        LENT_UNSURE="$LENT_UNSURE $way"
        detail "$label: a Linux app is using the other render server, so it is not checked now."
        return 0
      fi
    fi
  fi
  detail "Checking that Linux apps using $label reach the screen without a copy ..."
  try_begins "$way" || return 0
  CLIENT_OUT=$(mktemp "$TMPDIR/x11-gpu-lent.XXXXXX") || { CLIENT_OUT=""; try_ended; return 0; }
  read_free; MEM_START=$MEM_FREE
  if [ "${HELPER[$way]:--}" != "-" ] && [ $USE_RUNNING = 0 ]; then
    # shellcheck disable=SC2086
    ${HELPER[$way]} >>"$LOG" 2>&1 & VIRGL_PID=$!; sleep 1
  fi
  ( unset DISPLAY; eval "$exports"; exec timeout 30 "$prog" --seconds 14 ) >"$CLIENT_OUT" 2>&1 &
  CLIENT_PID=$!
  line=""
  for try in 1 2 3; do
    sleep $(( try == 1 ? 6 : 3 ))
    line=$(launcherctl x11 gpu --lent-check tl-gl-check 2>/dev/null | head -1)
    posts=$(lent_field "$line" posts); lent=$(lent_field "$line" lent); pattern=$(lent_field "$line" pattern)
    [ "$(lent_verdict "$posts" "$lent" "$pattern")" = 1 ] && { proven=1; break; }
  done
  client_ends
  [ $USE_RUNNING = 1 ] || stop_virgl
  try_ended
  printf '\n### lent-frames check with %s (answer: %s)\n%s\n' "$way" "$line" "$CLIENT_TEXT" >>"$LOG"
  if [ -n "$proven" ]; then
    LENT_PROVEN="${LENT_PROVEN:+$LENT_PROVEN }$way"
    result "$label: $lent of $posts frames reached the screen without a copy and the picture was right — less battery, same smoothness."
  else
    # No frame posted at all: the window was not on screen (the launcher is not in front), so this
    # says nothing about the way. A --lent-only run keeps what an earlier run proved for it.
    case ${posts:-0} in 0|"") LENT_UNSURE="$LENT_UNSURE $way" ;; esac
    detail "$label: frames were not shown without a copy here (${line:-no answer}), so it is not marked for less battery."
  fi
}

# lent_pass: lent_check for every way that can be lent (the Adreno driver and the two virgl
# ways) and is available here. Skipped without a word of blame where it cannot run: older
# Android, the add-on without the program.
lent_pass() {
  local ready way
  [ "$ROUTE" = windows ] || return 0
  [ -S "$WL_SOCKET" ] || return 0
  ready=$(launcherctl x11 gpu --lent-ready 2>/dev/null) || return 0
  if [ "$ready" != ready ]; then
    detail "Not checking whether frames reach the screen without a copy here ($ready)."
    return 0
  fi
  [ -x "$PREFIX/opt/tl-mesa-wayland/bin/tl-gl-check" ] || return 0
  LENT_RAN=1
  for way in turnip-zink virgl virgl-angle; do
    case " ${AVAILABLE[*]} " in *" $way "*) lent_check "$way" ;; esac
  done
}

# pick_winner -> WINNER, WINNER_SCORE: what the launcher's Automatic takes from the results just
# written, read from that file by the launcher's own rule (GraphicsEvidence.best; keep them equal).
# A way passes when it finished on the graphics chip at least twice as fast as software, and also
# in a window when Linux apps open in them (not tried there: not passed). Among those, in the launcher's
# order: the first whose frames reach the screen in step with it (a battery line, windows only);
# the first at the screen's refresh rate or above, where apps open; the fastest there. Else software.
pick_winner() {
  WINNER=$(awk -F'\t' -v windows="$ROUTE" '
    function ok(outcome, score) { return outcome == "ok" && score > 0 }
    function passed(c) {
      if (!ok(out["software"], own["software"]) || !ok(out[c], own[c]) || own[c] < 2 * own["software"]) return 0
      if (windows != "windows") return 1
      if (!ok(wout["software"], win["software"]) || !ok(wout[c], win[c]) || win[c] < 2 * win["software"]) return 0
      if (xout[c] != "" && ok(xout["software"], xwin["software"]) &&
          (!ok(xout[c], xwin[c]) || xwin[c] < 2 * xwin["software"])) return 0
      return 1
    }
    /^#/ { next }
    $1 == "phone" { rate = $3 + 0; next }
    $1 == "versions" { next }
    $1 == "battery" { if ($3 == "proven") proven[$2] = 1; next }
    { way[++n] = $1; out[$1] = $2; own[$1] = $3 + 0
      wout[$1] = $5; win[$1] = $6 + 0; xout[$1] = $8; xwin[$1] = $9 + 0 }
    END {
      for (i = 1; i <= n; i++) {
        c = way[i]
        if (c == "software" || !passed(c)) continue
        if (windows == "windows" && proven[c]) { print c; exit }
        frames = windows == "windows" ? win[c] : own[c]
        if (steady == "" && rate > 0 && frames >= rate) steady = c
        if (fastest == "" || frames > most) { fastest = c; most = frames }
      }
      print steady != "" ? steady : fastest != "" ? fastest : "software"
    }' "$RESULTS_FILE")
  WINNER_SCORE=${SCORES[$WINNER]:-0}
}

# way_versions WAY -> "name=version ..." of its installed packages and the graphics add-on, as the
# launcher writes them (GraphicsGuard.versions), so it can tell when a driver has changed since.
way_versions() {
  local p v out=()
  for p in ${PKGS[$1]:-}; do
    if [ "$PM" = pacman ]; then v=$(pacman -Q "$p" 2>/dev/null | awk '{ print $2 }')
    else v=$(dpkg-query -W -f '${Version}' "$p" 2>/dev/null); fi
    [ -n "$v" ] && out+=("$p=$v")
  done
  v=$(awk -F'\t' '$1 == "mesa-wayland-egl" { print $3; exit }' "$HOME/.local/share/tlstore/installed.tsv" 2>/dev/null)
  [ -n "$v" ] && out+=("mesa-wayland-egl=$v")
  echo "${out[*]}"
}

# own_results: the results file is this phone's: its phone line names this one, whatever its Android
# version. Another one's may have come with a restored home folder, and an older script named none.
own_results() {
  [ -f "$RESULTS_FILE" ] && [ -n "$BUILD" ] && awk -F'\t' -v phone="${BUILD%%:*}" '
    $1 == "phone" { split($2, was, ":"); same = was[1] == phone; exit }
    END { exit same ? 0 : 1 }' "$RESULTS_FILE"
}

# write_results -> RESULTS_FILE: software first, then every way in the launcher's order, each
# "name<TAB>outcome<TAB>score<TAB>renderer", the outcome one word (ok, crashed, timed-out,
# too-much-memory, not-accelerated, skipped, unavailable). When the test in a window ran, six more columns: the
# native window's outcome, score and renderer, then the X11 window's, empty where not measured.
# A launcher that reads only the first four still reads the line.
write_results() {
  local c tab=$'\t' cr=$'\r' s r old= line w tail_ windowed=${WINDOWED:-no}
  local -A OLD_TAIL=()
  mkdir -p "$OUT_DIR"
  # An interrupted run (CARRY) has no window or less-battery result of its own, so what an earlier
  # run recorded stays: each way's window columns, and a battery proof for a way that worked in
  # a window then (or was never run in one: a file the setup's check wrote has only proofs). Only
  # from a file this phone wrote.
  if [ "${CARRY:-0}" = 1 ] && own_results; then
    while IFS= read -r line; do
      c=${line%%"$tab"*}
      tail_=$(printf '%s\n' "$line" | awk -F'\t' 'NF >= 8 { print $5 "\t" $6 "\t" $7 "\t" $8 "\t" $9 "\t" $10 }')
      [ -n "$tail_" ] && OLD_TAIL[$c]=$tail_
    done < <(grep -avE '^(#|(battery|phone|versions)'"$tab"')' "$RESULTS_FILE")
    while IFS= read -r line; do
      c=${line#battery"$tab"}; c=${c%%"$tab"*}
      w=${OLD_TAIL[$c]:-}; w=${w%%"$tab"*}
      if [ -z "${OLD_TAIL[$c]:-}" ] || [ "$w" = ok ]; then old="${old:+$old$'\n'}$line"; fi
    done < <(grep -a '^battery'"$tab" "$RESULTS_FILE" 2>/dev/null)
    # Software did not finish in its window this time: what was compared there before still holds.
    if [ "$windowed" = void ] && [ -n "${OLD_TAIL[software]:-}" ]; then windowed=no; fi
  fi
  {
    echo "# Written by x11-gpu-setup.sh on $(date '+%Y-%m-%d %H:%M'). Graphics chip: $GPU_NAME. Linux apps open in: ${ROUTE:-single-screen}."
    for c in software "${CANDIDATES[@]}"; do
      [ -n "${STATUSES[$c]:-}" ] || continue
      s=${STATUSES[$c]}; r=${RENDERERS[$c]:-}; r=${r//[$tab$cr]/ }
      printf '%s\t%s\t%s\t%s' "$c" "${s// /-}" "${SCORES[$c]:-0}" "$r"
      if [ "$windowed" != no ]; then
        s=${W_STATUS[$c]:-}; r=${W_RENDERER[$c]:-}; r=${r//[$tab$cr]/ }
        printf '\t%s\t%s\t%s' "${s// /-}" "${W_SCORE[$c]:-}" "$r"
        s=${X_STATUS[$c]:-}; r=${X_RENDERER[$c]:-}; r=${r//[$tab$cr]/ }
        printf '\t%s\t%s\t%s' "${s// /-}" "${X_SCORE[$c]:-}" "$r"
      elif [ -n "${OLD_TAIL[$c]:-}" ]; then
        printf '\t%s' "${OLD_TAIL[$c]}"
      fi
      printf '\n'
    done
    # The phone and its screen, and the versions each way was tested as.
    printf 'phone\t%s\t%s\t%s\n' "${BUILD:-}" "${REFRESH:-0}" "$(date +%s)"
    for c in "${CANDIDATES[@]}"; do
      case ${STATUSES[$c]:-unavailable} in unavailable|skipped) continue ;; esac
      printf 'versions\t%s\t%s\n' "$c" "$(way_versions "$c")"
    done
    # One line per way this phone shows without a copy of every frame (lent_pass).
    for c in ${LENT_PROVEN:-}; do printf 'battery\t%s\tproven\n' "$c"; done
    if [ -n "$old" ]; then printf '%s\n' "$old"; fi
  } > "$RESULTS_FILE"
}

# last_window_failed WAY: the results file's last benchmark ran WAY in a window and it did not work
# well enough there, by the rule of window_fails (finished, and at least twice software in each
# window that has a software baseline: columns 5-6 native, 8-9 X11). A way never run in a window is
# not held back.
last_window_failed() {
  [ -f "$RESULTS_FILE" ] || return 1
  awk -F'\t' -v w="$1" '
    $1=="software" && NF>=5 { bw=$6+0; bx=$9+0 }
    $1==w && NF>=5 { s5=$5; n6=$6+0; s8=(NF>=8 ? $8 : ""); n9=$9+0; seen=1 }
    END {
      if (!seen) exit 1
      f=0
      if (s5 != "" && (s5 != "ok" || n6 < 2*bw)) f=1
      if (s8 != "" && bx > 0 && (s8 != "ok" || n9 < 2*bx)) f=1
      exit f ? 0 : 1
    }' "$RESULTS_FILE"
}

# lent_only: --lent-only's whole run. The ways whose packages are all installed are checked, and
# the "less battery" lines of the results file are replaced by what this run proved; nothing else
# in the file changes. Nothing is written when the check could not run at all.
lent_only() {
  local c p have line tab=$'\t' tmp
  AVAILABLE=()
  for c in "${CANDIDATES[@]}"; do
    [ -n "${SKIP[$c]:-}" ] && continue
    have=1
    # shellcheck disable=SC2086
    for p in ${PKGS[$c]}; do installed_before "$p" || { have=0; break; }; done
    [ $have = 1 ] && AVAILABLE+=("$c")
  done
  lent_pass
  [ $LENT_RAN = 1 ] || { detail "The check could not run, so nothing was written."; return 0; }
  mkdir -p "$OUT_DIR"
  tmp=$(mktemp "$OUT_DIR/.x11-gpu-results.XXXXXX") || return 0
  {
    if [ -f "$RESULTS_FILE" ]; then
      while IFS= read -r line || [ -n "$line" ]; do
        case $line in
          battery"$tab"*)
            # A way the check could not see keeps the proof an earlier run gave it.
            p=${line#battery"$tab"}; p=${p%%"$tab"*}
            case " $LENT_UNSURE " in *" $p "*) printf '%s\n' "$line" ;; esac ;;
          *) printf '%s\n' "$line" ;;
        esac
      done <"$RESULTS_FILE"
    else
      echo "# Written by x11-gpu-setup.sh --lent-only on $(date '+%Y-%m-%d %H:%M'). Graphics chip: $GPU_NAME."
    fi
    for c in ${LENT_PROVEN:-}; do printf 'battery\t%s\tproven\n' "$c"; done
  } >"$tmp" && mv -f "$tmp" "$RESULTS_FILE" || rm -f "$tmp"
  FINISHED=1
  say "Less battery, same smoothness: ${LENT_PROVEN:-none}."
}
if [ $LENT_ONLY = 1 ]; then lent_only; exit 0; fi

detail "Baseline first: software rendering."
run_test software "${ENV[software]}" -
SCORES[software]=$SCORE; STATUSES[software]=$STATUS; RENDERERS[software]=$RENDERER
if [ "$STATUS" != ok ]; then
  # An earlier run that did compare something still holds.
  own_results && grep -q '^software'$'\t' "$RESULTS_FILE" || write_results
  say "Even software rendering did not finish ($STATUS). The display itself is not working, so no acceleration can be chosen. See $LOG."
  exit 1
fi
BASE=$SCORE
result "software: score $BASE, drawn by \"$RENDERER\""

# Every way is tried, so the launcher's page can show each one's result; pick_winner chooses.
for c in "${AVAILABLE[@]}"; do
  detail "Trying $c ..."
  run_test "$c" "${ENV[$c]}" "${HELPER[$c]}"
  SCORES[$c]=$SCORE; STATUSES[$c]=$STATUS; RENDERERS[$c]=$RENDERER
  case $STATUS in
    ok)
      if [ "$SCORE" -ge $((BASE * 2)) ]; then
        result "$c: score $SCORE, drawn by \"$RENDERER\" — works, and clearly faster than software."
      else
        result "$c: score $SCORE — works, but not faster enough than software ($BASE) to be worth it."
      fi ;;
    "not accelerated") result "$c: the graphics chip was not used (drawn by \"$RENDERER\"); a setting was ignored or a driver is missing." ;;
    *) result "$c: $STATUS." ;;
  esac
done
windowed_pass
[ $INTERRUPTED = 1 ] || [ $WINDOWS_SKIPPED = 1 ] || lent_pass
# The home screen may have left the front during the less-battery check too.
if [ $INTERRUPTED = 0 ] && [ $WINDOWS_SKIPPED = 0 ] && home_left; then interrupted; fi
if [ $INTERRUPTED = 1 ]; then
  say "Interrupted: the home screen was not in front for the test windows, so their results were not kept. Run the benchmark again and leave the home screen in front."
fi
write_results
pick_winner
if [ "$WINDOWED" = yes ]; then
  for c in "${AVAILABLE[@]}"; do
    [ "${ROUTE_FAIL[$c]:-0}" = 1 ] && [ "${SCORES[$c]:-0}" -gt "$WINNER_SCORE" ] &&
      detail "$c was faster off-screen but does not work well enough in a window, so it is not chosen."
  done
fi

# ---------------------------------------------------------------------------------------------
step 6 "The result"
if [ "$WINNER" = software ] && [ "$ROUTE" = windows ] && [ "$WINDOWED" != yes ]; then
  say "No accelerated way is chosen: one is used only once it has also worked in a window, and that part of the test did not finish."
elif [ "$WINNER" = software ]; then
  say "Best choice for this phone: software rendering. None of the accelerated ways worked well enough."
else
  say "Best choice for this phone: $WINNER (score $WINNER_SCORE against $BASE for software)."
fi
mkdir -p "$OUT_DIR"
{
  echo "# Written by x11-gpu-setup.sh on $(date '+%Y-%m-%d %H:%M')."
  echo "# Graphics chip: $GPU_NAME. Chosen: $WINNER — ${WHY[$WINNER]}"
  echo "# Software baseline score: $BASE. Chosen score: $WINNER_SCORE."
  for c in "${AVAILABLE[@]}"; do
    [ -n "${STATUSES[$c]:-}" ] && echo "# Tried $c: ${STATUSES[$c]}, score ${SCORES[$c]}, renderer ${RENDERERS[$c]:-?}"
  done
  echo "# Use in a shell:  source $OUT_FILE"
  for kv in ${ENV[$WINNER]}; do echo "export $kv"; done
  [ "${HELPER[$WINNER]}" != "-" ] && echo "# Keep this running in Termux first:  ${HELPER[$WINNER]} &"
} > "$OUT_FILE"
CHOSEN=$WINNER   # from here on, a run that stops early keeps the winner's drivers too
detail "Saved to $OUT_FILE."
detail "Apps started from the launcher's drawer pick the installed drivers on their own; for a shell, run: source $OUT_FILE"

# ---------------------------------------------------------------------------------------------
step 7 "The Debian container"
PROOT_WINNER=""; PROOT_BASE=0; PROOT_SCORE=0
if [ $SKIP_PROOT = 1 ]; then
  detail "Skipped, as asked."
elif [ ! -d "$DISTRO_ROOT" ] || ! command -v proot-distro >/dev/null; then
  detail "No Debian container is installed (proot-distro install debian), so there is nothing to test here."
else
  detail "Found a Debian container. Testing inside it: software first, then virgl if this phone can offer it."
  detail "(Debian's own Adreno driver talks to the Linux kernel driver, not Android's, so Turnip does not apply inside.)"
  pd() { proot-distro login debian --shared-tmp -- "$@"; }
  if pd dpkg -s glmark2-es2 2>/dev/null | grep -q 'install ok installed'; then
    :
  else
    detail "Installing the test program inside Debian."
    # The container's own list, so only what this install adds is purged again.
    PROOT_BEFORE=$(installed_now pd)
    [ -z "$PROOT_BEFORE" ] && detail "Could not list Debian's packages, so the test program will stay there."
    pd sh -c "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install ${APT_OPTS[*]} $PROOT_TEST_PKGS" ||
      detail "Could not install it (see the output above); skipping the container."
  fi
  if pd sh -c 'command -v glmark2-es2' >/dev/null 2>&1; then
    # In the foreground: the program runs behind proot, where stopping it early is not reliable.
    pd_test() { # ENV-STRING -> RENDERER SCORE STATUS
      local envs=$1 out rc
      # shellcheck disable=SC2086
      out=$(pd env DISPLAY=$TEST_DISPLAY XDG_RUNTIME_DIR=/tmp $envs timeout $TEST_TIMEOUT $TEST_CMD 2>&1); rc=$?
      printf '\n### debian: %s (exit %s)\n%s\n' "$envs" "$rc" "$out" >>"$LOG"
      RENDERER=$(echo "$out" | sed -n 's/^ *GL_RENDERER: *//p' | head -1)
      SCORE=$(echo "$out" | sed -n 's/^ *glmark2 Score: *//p' | head -1 | tr -d ' \r'); SCORE=${SCORE:-0}
      if [ $rc = 124 ]; then STATUS="timed out"; elif [ $rc != 0 ] || [ "$SCORE" = 0 ]; then STATUS="crashed"; else STATUS="ok"; fi
    }
    pd_test "${ENV[software]}"
    if [ "$STATUS" != ok ]; then
      result "software rendering inside Debian did not finish ($STATUS). Check that the container has libgl1-mesa-dri."
    else
      PROOT_BASE=$SCORE; PROOT_WINNER=software
      result "Debian, software: score $PROOT_BASE"
      if [ -z "${ENV[virgl]:-}" ] || [ -n "${SKIP[virgl]:-}" ]; then
        detail "virgl is not tried on this graphics chip, so software is the only option inside Debian."
      elif [ "${STATUSES[virgl]:-}" != ok ]; then
        detail "virgl did not work in Termux on this phone, so it is not tried inside Debian."
      elif command -v virgl_test_server_android >/dev/null && try_begins virgl; then
        detail "Trying virgl inside Debian ..."
        virgl_test_server_android >>"$LOG" 2>&1 & VIRGL_PID=$!; sleep 1
        pd_test "${ENV[virgl]} VTEST_SOCKET_NAME=/tmp/.virgl_test"
        stop_virgl
        try_ended
        if [ "$STATUS" = ok ] && ! echo "$RENDERER" | grep -qiE 'llvmpipe|lavapipe' && [ "$SCORE" -ge $((PROOT_BASE * 2)) ]; then
          PROOT_WINNER=virgl; PROOT_SCORE=$SCORE
          result "Debian, virgl: score $SCORE, drawn by \"$RENDERER\" — works, and clearly faster."
        else
          result "Debian, virgl: $STATUS, score $SCORE, drawn by \"${RENDERER:-?}\" — staying with software inside the container."
        fi
      else
        detail "virgl's helper is not installed on the Termux side, so software is the only option inside Debian."
      fi
    fi
    [ $KEEP = 0 ] && cleanup_container
  fi
  if [ -n "$PROOT_WINNER" ]; then
    {
      echo
      echo "# Inside the Debian container: $PROOT_WINNER (score ${PROOT_SCORE:-$PROOT_BASE}, software $PROOT_BASE)."
      echo "# Run a Debian app on the display like this (replace :0 and the app):"
      if [ "$PROOT_WINNER" = virgl ]; then
        echo "#   virgl_test_server_android &"
        echo "#   proot-distro login debian --shared-tmp -- env DISPLAY=:0 ${ENV[virgl]} VTEST_SOCKET_NAME=/tmp/.virgl_test <app>"
      else
        echo "#   proot-distro login debian --shared-tmp -- env DISPLAY=:0 <app>"
      fi
    } >> "$OUT_FILE"
  fi
fi

# ---------------------------------------------------------------------------------------------
step 8 "Cleaning up"
FINISHED=1
cleanup

say "Done. Summary:"
detail "Graphics chip: $GPU_NAME"
detail "Linux apps in Termux: $WINNER"
[ -n "$PROOT_WINNER" ] && detail "Linux apps in the Debian container: $PROOT_WINNER"
detail "Details: $OUT_FILE   Full log: $LOG"
detail "Every way's result is on the launcher's Graphics acceleration page, where you can pick another one."
detail "If an app shows a black window or wrong colours, the launcher's Display options have two compatibility switches for that."
