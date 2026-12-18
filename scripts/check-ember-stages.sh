#!/bin/bash
# Run from the repository root with a pinned source tree and its test classpath.
set -euo pipefail
revision=$(git -C "$1" rev-parse HEAD)
base=com.shatteredpixel.shatteredpixeldungeon
src="$1/core/src/main/java/${base//.//}/CoopSession.java"
mkdir "$5"
dir=$(realpath "$5")
sed -e "s@^    void validateActorGraph()@    public void validateActorGraph()@" -e '/knowledge(i).load(b.getBundle("sight"+i));/a\            com.shatteredpixel.shatteredpixeldungeon.lan.EmberRestore.capture(this,i,1);
 /Actor.restoreSchedule(b.getBundle("schedule"),partyDefeated/a\        for(int i=0;i<2;i++) com.shatteredpixel.shatteredpixeldungeon.lan.EmberRestore.capture(this,i,2);
 /h.ready=i==activeSeat;/{n;a\            com.shatteredpixel.shatteredpixeldungeon.lan.EmberRestore.capture(this,i,3);
 n;a\            com.shatteredpixel.shatteredpixeldungeon.lan.EmberRestore.capture(this,i,4);
 }' "$src" >"$dir/CoopSession.java"
test "$(grep -c EmberRestore.capture "$dir/CoopSession.java")" = 4
javac --release 11 -cp "$2" -d "$dir" "$dir/CoopSession.java" scripts/verification/EmberRestore.java
list=$(realpath "$3")
inputs=$(realpath "$4")
out=$(realpath -m "$6")
cd core/src/main/assets
java -Xmx390m -cp "$dir:$2" "$base.lan.EmberRestore" "$revision" "$list" "$inputs" "$out"
