#!/usr/bin/env bash
# CI only: puts the Android jars Robolectric runs the tests on where it looks first (~/.m2), before the tests.
#
# Robolectric otherwise fetches them itself while the tests run, from Maven Central, which turns GitHub's
# runners away for hours at a time: on 2026-12-27 one refused jar failed 8,868 tests. Here Google's mirror is
# asked first (as in central-mirror.init.gradle), each file is retried and checked against its sha512, and a
# failure is one line that says "download". A jar missing from this list is still fetched during the tests.
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 1

# org.robolectric.plugins.DefaultSdkProvider of this Robolectric version, for the SDKs the tests name.
LIST_IS_FOR=4.13
JARS="5.0.2_r3-robolectric-r0-i6
8.0.0_r4-robolectric-r1-i6
9-robolectric-4913185-2-i6
10-robolectric-5803371-i6
11-robolectric-6757853-i6
12-robolectric-7732740-i6
13-robolectric-9030017-i6
14-robolectric-10818077-i6
15-robolectric-13954326-i7"

grep -q "org.robolectric:robolectric:$LIST_IS_FOR\"" app/build.gradle ||
    { echo "app/build.gradle no longer has Robolectric $LIST_IS_FOR: update the list in $0" >&2; exit 1; }

NAME=android-all-instrumented
HOMES="${ROBOLECTRIC_REPOS:-https://maven-central.storage-download.googleapis.com/maven2 https://repo1.maven.org/maven2}"
INTO="${ROBOLECTRIC_M2:-$HOME/.m2/repository}/org/robolectric/$NAME"

fetch() { # <version>
    local v=$1 dir=$INTO/$1 repo f got
    [ ! -s "$dir/$NAME-$v.jar" ] || return 0
    mkdir -p "$dir"
    for repo in $HOMES; do
        for f in pom.sha512 pom jar.sha512 jar; do
            curl -fsS --retry 4 --retry-delay 5 --retry-all-errors --connect-timeout 20 --max-time 300 \
                -o "$dir/.$f" "$repo/org/robolectric/$NAME/$v/$NAME-$v.$f" || continue 2
        done
        for f in pom jar; do
            got=$(sha512sum < "$dir/.$f" | cut -d' ' -f1)
            [ "$got" = "$(cut -c1-128 < "$dir/.$f.sha512")" ] || { echo "$repo: $v.$f does not match its sha512" >&2; continue 2; }
        done
        # The jar last: Robolectric takes a jar that is there as whole.
        for f in pom.sha512 pom jar.sha512 jar; do mv "$dir/.$f" "$dir/$NAME-$v.$f"; done
        return 0
    done
    echo "download of $NAME-$v failed from every repository" >&2
    return 1
}
pids=()
for v in $JARS; do fetch "$v" & pids+=($!); done
bad=0
for p in "${pids[@]}"; do wait "$p" || bad=1; done
[ "$bad" = 1 ] || echo "Robolectric's Android jars are in $INTO"
exit "$bad"
