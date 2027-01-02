#!/usr/bin/env bash
# What the tree says about the restructure. Reads only; run it in ~/tl-restructure/base.
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
ROOT=$(git -C "$HERE" rev-parse --show-toplevel)
cd "$ROOT"
echo "commit        $(git rev-parse --short=10 HEAD) on $(git symbolic-ref --quiet --short HEAD || echo detached), $(git log -1 --format=%ad --date=short)"
[ "$(git symbolic-ref --quiet --short HEAD)" = restructure ] || echo "              NOT on restructure: the figures below are this checkout's, not the base's"
V=$(git rev-parse -q --verify refs/remotes/origin/v2-redesign || git rev-parse -q --verify refs/heads/v2-redesign)
echo "v2-redesign   $(git rev-list --count HEAD.."$V") commits not merged here yet, the oldest from $(git log --reverse --format=%ad --date=short HEAD.."$V" | head -1)"
if git rev-parse -q --verify refs/tags/v2.0.0 > /dev/null; then echo "v2.0.0        tagged: restructure may be merged into v2-redesign when the developer says"
else echo "v2.0.0        not tagged: restructure stays apart from v2-redesign"; fi
echo "boundaries    $(python3 "$HERE/boundaries.py" 2> /dev/null | grep -m1 '^violating refs' || echo 'boundaries.py failed: its module map no longer fits the tree')"
echo "structure     $(python3 "$HERE/structure.py" 2> /dev/null | awk 'NR<=5{printf "%s%s %s", (NR>1?", ":""), $1, $2}')"
A=app/src/main/java/com/termux/app/TermuxActivity.java
if [ -f "$A" ]; then
    echo "activity      $(wc -l < "$A") lines, $(grep -cE '^    [a-z ]*(class|interface|enum) [A-Z]' "$A") nested types; named by $(($(grep -rl --include='*.java' '\bTermuxActivity\b' -- */src/main/java | wc -l) - 1)) other main files"
fi
echo "modules       $(grep -oE "':[a-z0-9:-]+'" settings.gradle | tr -d "'" | sort -u | tr '\n' ' ')"
echo "flavors       $(grep -cE '^\s*(termux|trmx)\s*\{' app/build.gradle) of 2 in app/build.gradle"
echo
echo "boxes ticked, by phase:"
awk '/^## Phase/{p=$0; sub(/^## /,"",p); order[++n]=p} /^ *- \[x\]/{d[p]++; t[p]++} /^ *- \[ \]/{t[p]++}
     END{for(i=1;i<=n;i++){p=order[i]; printf "  %3d of %-3d  %s\n", d[p]+0, t[p], p}}' "$HERE/STATUS.md"
echo
echo "next free steps (unticked, no branch; check their needs in STATUS.md):"
grep -E '^- \[ \] ' "$HERE/STATUS.md" | while read -r _ _ _ id rest; do
    git for-each-ref --format='%(refname)' "refs/heads/rs/$id-*" "refs/remotes/*/rs/$id-*" | grep -q . || echo "  $id $rest"
done | head -6
echo
echo "branches under way:"
git for-each-ref --sort=-committerdate --format='  %(refname:short)  %(committerdate:short)  %(subject)' 'refs/heads/rs/*' 'refs/remotes/*/rs/*' | grep . || echo "  none"
echo
echo "open notes on this checkout: $(ls "$HERE/notes" 2> /dev/null | tr '\n' ' ')"
echo "last audit: $(awk '/^## Audit log/{f=1;next} f&&NF' "$HERE/STATUS.md" | tail -1)"
