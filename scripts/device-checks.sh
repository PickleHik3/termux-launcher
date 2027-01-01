#!/usr/bin/env bash
# What is left to look at on a device: the checks that merges carry (merge-gated.sh --check), sorted by the
# device that can show them, the critical ones first.
#
#   scripts/device-checks.sh [DEVICE]                 what is left, for every device or for one
#   scripts/device-checks.sh --done ID... [-m SEEN]   these were looked at, so they leave the list. SEEN says what was wrong, if
#                                                     anything; the repair brings a check of its own with its merge
#   scripts/device-checks.sh --valid TEXT             whether TEXT is a check as below (merge-gated.sh asks)
#   scripts/device-checks.sh --missing COMMIT         says so when this merge changed the app and left no check
#
# A check is written "DEVICE IMPORTANCE: what to do: what is seen when it is right".
#
# DEVICE is the first of these that can show it:
#   local   Local 1 or 2, here: how a screen looks, text, settings, the keyboard, turning, going back and forth, a stand-in
#           model. Every other emulator can take these too.
#   office  HP office: what needs a graphics chip, such as glass and blur at rest, Shader and Video wallpapers. Omen can too.
#   omen    Omen 1 or 2: heavy things, such as Linux apps with windows, proot-distro, AI models that run on the device.
#   htc     HTC: smoothness, timings, glass while it moves, arm64 programs, agents on a real model. Never a first install.
#   pong    The developer's own phone, for what none of the others can show. Only on their word.
#
# IMPORTANCE:
#   critical  data, settings or work could be lost, the app could crash or not start
#   normal    people meet it in normal use
#   minor     rare, or small to look at
#
# What was looked at goes to device-checks-done.md, in project-docs/ of the main checkout: history for the developer, in no commit.
# Agents don't read it. refs/device-checked is where the list starts; it moves up as the oldest checks are done.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SELF=$ROOT/scripts/$(basename "$0")
cd "$ROOT" || exit 1
start=refs/device-checked
history=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")/project-docs/device-checks-done.md
S=$'\x1f'
devices=(local office omen htc pong)
titles=("Local 1 or 2 (any emulator can take these)" "HP office (Omen can take these too)" "Omen 1 or 2" "HTC" "Pong, only on the developer's word")
levels=(critical normal minor)
written='^(local|office|omen|htc|pong) (critical|normal|minor): *([^ ].*)$'
usage() { sed -n '2,/^set -u/p' "$SELF" | sed '$d'; exit 64; }
commit() { git rev-parse --verify --quiet "$1^{commit}" || { echo "no commit $1 here" >&2; exit 64; }; }
place() { local i=0 x; for x in "${@:2}"; do [ "$x" = "$1" ] && { echo $i; return; }; i=$((i + 1)); done; return 1; }
app_files() { # everything but what no user ever installs
    git diff --name-only "$1^1" "$1" -- . ':!docs' ':!project-docs' ':!scripts' ':!tools' ':!ci' ':!.github' ':!resources' \
        ':!screenshots' ':!.gitignore' ':!.gitattributes' ':!.editorconfig' ':!*.md' ':!*src/test/*' ':!*src/androidTest/*'
}
left() { # one line for each check not done yet, oldest first: device, importance (as numbers), id, text
    local seen h subject checks text n files
    seen=" $(awk -F ' · ' '/^- /{print $2}' "$history" 2> /dev/null | tr '\n' ' ') "
    git log --first-parent --reverse --abbrev=10 \
        --format="%h$S%s$S%(trailers:key=Device-check,valueonly,unfold,separator=%x1e)" "$from..$to" |
    while IFS=$S read -r h subject checks; do
        n=0
        while IFS= read -r -d $'\x1e' text; do
            [ -n "$text" ] || continue
            n=$((n + 1))
            case "$seen" in *" $h.$n "*) continue ;; esac
            if [[ $text =~ $written ]]; then
                echo "$(place "${BASH_REMATCH[1]}" "${devices[@]}")$S$(place "${BASH_REMATCH[2]}" "${levels[@]}")$S$h.$n$S${BASH_REMATCH[3]}"
            else
                echo "0${S}1$S$h.$n$S$text"   # written by hand, without a device
            fi
        done <<< "$checks"$'\x1e'
        [ $n = 0 ] || continue
        case "$seen" in *" $h.0 "*) continue ;; esac
        files=$(app_files "$h")
        [ -z "$files" ] || echo "9${S}9$S$h.0$S$subject: $(grep -c . <<< "$files") files, $(head -4 <<< "$files" | sed 's|.*/||' | paste -sd' ' -)"
    done
}
range() {
    from=$(git rev-parse --verify --quiet "$start^{commit}") \
        || { echo "no list has been started here: git update-ref $start COMMIT says after which commit it starts" >&2; exit 64; }
    to=$(commit "$(git config --get claude.mainBranch || echo HEAD)") || exit 64
}
only=
case "${1:-}" in
    --valid)
        [ $# -eq 2 ] || usage
        [[ $2 =~ $written ]] && exit
        echo "a check names its device and how important it is, \"DEVICE IMPORTANCE: what to do: what is seen when it is right\":" >&2
        sed -n '/^# DEVICE is/,/^#   minor/s/^# \{0,1\}//p' "$SELF" >&2
        exit 64 ;;
    --missing)
        [ $# -eq 2 ] || usage
        sha=$(commit "$2") || exit 64
        [ -n "$(git log -1 --format='%(trailers:key=Device-check,valueonly)' "$sha" | tr -d '\n')" ] || [ -z "$(app_files "$sha")" ] \
            || echo "no --check was given: fine when nobody sees a difference; otherwise tell the developer what is left to look at"
        exit ;;
    --done)
        shift; ids=() seen_as="as it should be"
        while [ $# -gt 0 ]; do
            case "$1" in -m) [ $# -eq 2 ] && [ -n "$2" ] || usage; seen_as=${2//$'\n'/ }; shift ;; -*) usage ;; *) ids+=("$1") ;; esac
            shift
        done
        [ ${#ids[@]} -gt 0 ] || usage
        exec 9> "$(git rev-parse --git-common-dir)/device-checks.lock"; flock 9   # one session after the other
        range; list=$(left); lines=
        for id in "${ids[@]}"; do
            line=$(awk -F "$S" -v id="$id" '$3 == id' <<< "$list")
            [ -n "$line" ] || { echo "$id is not in the list, so nothing was written down" >&2; exit 64; }
            IFS=$S read -r d l _ text <<< "$line"
            lines+="- $(date +%F) · $id · ${devices[$d]:-no check} ${levels[$l]:-} · $text · $seen_as"$'\n'
        done
        mkdir -p "$(dirname "$history")"
        [ -s "$history" ] || printf '%s\n' "# Device checks that are done" "" \
            "History for the developer, newest at the end. Agents: don't read this; \`scripts/device-checks.sh\` lists what is left." "" > "$history"
        printf '%s' "$lines" >> "$history" || exit 1
        oldest=$(left | head -1 | cut -d "$S" -f 3)
        if [ -n "$oldest" ]; then next=$(commit "${oldest%.*}^1"); else next=$to; fi
        git update-ref "$start" "$next" "$from"
        echo "${#ids[@]} done, $(left | grep -c .) left"
        [ "$seen_as" = "as it should be" ] || echo "Something was wrong, and no list holds it now: repair it, or open an issue for it, before you stop."
        exit ;;
    -*) usage ;;
    ?*) only=$(place "$1" "${devices[@]}") && [ $# -eq 1 ] || usage ;;
esac
range
list=$(left | sort -s -t "$S" -k1,1n -k2,2n) bare=
if [ -n "$only" ]; then
    bare=$(awk -F "$S" '$1 == 9' <<< "$list" | grep -c .); [ "$bare" = 0 ] && bare= || bare=" $bare merged without a check: see the whole list."
    list=$(awk -F "$S" -v d="$only" '$1 == d' <<< "$list")
fi
[ -n "$list" ] || { echo "Nothing is left to look at${only:+ on ${devices[$only]}}, up to ${to:0:10}.$bare"; exit; }
before=
while IFS=$S read -r d l id text; do
    [ "$d" = "$before" ] || echo "${titles[$d]:-Merged without a check: walk through what they touched, after the rest}"
    before=$d
    printf '  %-8s  %s  %s\n' "${levels[$l]:-}" "$id" "$text"
done <<< "$list"
echo "$(grep -c . <<< "$list") left, $(awk -F "$S" '$2 == 0' <<< "$list" | grep -c .) critical, up to ${to:0:10}. Seen one? scripts/device-checks.sh --done ID... [-m 'what was wrong']$bare"
