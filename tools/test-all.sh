#!/usr/bin/env bash
# Builds the jar and runs every GameTest of each supported version, one after the other, and collects the jars.
#
#   tools/test-all.sh                         all six branches, as they are on GitHub
#   tools/test-all.sh main fabric-1.21.1      only these
#   REF_PREFIX= tools/test-all.sh main        the local branch instead of origin/main (committed changes only)
#
# Needs JDK 21 and JDK 25 (set JAVA21_HOME and JAVA25_HOME if they are not found). On Windows, run it in Git Bash.
# It works in build/test-all, never in your working copy, and publishes nothing.
set -u
cd "$(dirname "$0")/.." || exit 1
ROOT=$PWD
WORK=$ROOT/build/test-all
JARS=$WORK/jars
PREFIX=${REF_PREFIX-origin/}
ALL=(main fabric-1.21.1 forge-1.20.1 fabric-1.20.1 mc-26.3 fabric-26.3)
[ $# -gt 0 ] && BRANCHES=("$@") || BRANCHES=("${ALL[@]}")

find_jdk() { # major version
    local var="JAVA$1_HOME" dir
    if [ -n "${!var:-}" ]; then echo "${!var}"; return; fi
    for dir in /usr/lib/jvm/*"$1"* "$HOME"/.gradle/jdks/*"$1"* "$HOME"/.jdks/*"$1"* \
               "/c/Program Files/Eclipse Adoptium"/jdk-"$1"* "/c/Program Files/Java"/jdk-"$1"* \
               "/c/Program Files/Microsoft"/jdk-"$1"*; do
        if { [ -x "$dir/bin/javac" ] || [ -x "$dir/bin/javac.exe" ]; } \
           && grep -q "^JAVA_VERSION=\"$1[.\"]" "$dir/release" 2>/dev/null; then echo "$dir"; return; fi
    done
}

[ -n "$PREFIX" ] && { git fetch -q origin || echo "Could not fetch: testing the last known state of the branches."; }
mkdir -p "$JARS" "$WORK/logs"
rows=(); failed=0
for branch in "${BRANCHES[@]}"; do
    name=${branch//\//-}; dir=$WORK/$name; log=$WORK/logs/$name.log; tests=-; perf=-; result=FAILED
    echo "== $branch (log: $log)"
    if [ -e "$dir/.git" ]; then git -C "$dir" -c core.autocrlf=false checkout -q --force --detach "$PREFIX$branch"
    else git worktree prune; git -c core.autocrlf=false worktree add -q --detach "$dir" "$PREFIX$branch"; fi || { rows+=("$branch|no such branch|-|-"); failed=1; continue; }
    # (autocrlf is off above: gradlew does not run with Windows line ends.)
    # Gradle 8 does not start on JDK 25, and Minecraft 26 needs it.
    grep -q 'gradle-8' "$dir/gradle/wrapper/gradle-wrapper.properties" && jdk=21 || jdk=25
    home=$(find_jdk $jdk)
    if [ -z "$home" ]; then rows+=("$branch|JDK $jdk not found|-|-"); failed=1; continue; fi
    rm -rf "$dir/build/libs"
    (cd "$dir" && JAVA_HOME=$home "${GRADLE:-./gradlew}" build runGameTestServer --console=plain) > "$log" 2>&1
    code=$?
    tests=$(sed -nE 's/.*All ([1-9][0-9]*) required tests passed.*/\1/p' "$log" | tail -1)
    perf=$(sed -nE 's/.*Bubie perf: .* ([0-9.]+) us per Bubie per tick.*/\1 us/p' "$log" | tail -1)
    # A run that finds no test ends well too, so the count has to be there.
    if [ $code -eq 0 ] && [ -n "$tests" ]; then result=ok; cp "$dir"/build/libs/*.jar "$JARS/"
    else failed=1; grep -nE 'went wrong|error:|FAILED|failed!' "$log" | head -5 || true; echo "   See $log"; fi
    rows+=("$branch|$result|${tests:--}|${perf:--}")
done
echo; printf '%-16s %-20s %-6s %s\n' BRANCH RESULT TESTS PERF
for row in "${rows[@]}"; do IFS='|' read -r a b c d <<< "$row"; printf '%-16s %-20s %-6s %s\n' "$a" "$b" "$c" "$d"; done
[ $failed -eq 0 ] && echo "All good. Jars: $JARS" || echo "Do not release: something above did not pass."
exit $failed
