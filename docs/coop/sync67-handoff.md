# SYNC68 인계와 SYNC67 재현

[측정 결과](sync67-results.md) · [이전 계보](sync66-handoff.md) · [비공개 자료 취급](replay-private-qa.md)

## 필요한 원본

Cloud 결과 경로는 `/workspace/shared/downloads/SPD-Coop-SYNC67/final/`이다. 인스턴스 교체 이후 파일 보존은 보장되지 않는다. 캠페인 재개에는 비공개 SYNC67-RESUME-private.zip 한 개가 필요하다. 1,359,771바이트이며 SHA-256은 `7d119628b4ab1884d840456dde0d95a64e310fc57d0baab14c855ba15229688a`다. SHA256SUMS.txt, 입력, 영수증, 구간별 안내기와 인자를 포함한다. 전체 실패 및 화면 감사는 별도 QA ZIP을 사용한다. Git만으로 소스 시험과 기대 목록을 복원할 수 있다. 같은 비공개 부모가 없다면 새 계보로 구별한다.

| 목적 | 저장 | 정규화 SHA-256 |
|---|---|---|
| 장비 선택 전 | rise-eight.bundle | `a9cf29f13cb78cd5eac7366d34f758f1dc755af2db80a65224138b98c0ef6486` |
| 단검 +1, 10층 도착 | blade-ten.bundle | `b66b7657354ec91b54e0592c6ab95c444b2303d446e6d8eb765ce681eacee4eb` |
| 권장, 문 직전 HP 35/22 | blade-gate.bundle | `cfab3a16d6389112dc9d69d78a6a3a1288a71f1353f9d5201b28e8cc018dab0a` |
| 패배 직전 HP 4/1 | blade-live.bundle | `3e7e9c0467a0503606477a210fdd11d6ac6a22ef8e4b62381fc8f83790d15bfa` |

## 독립 복원

JDK 21, Gradle 9.5.0, Android SDK 36, 프로젝트 의존성을 사용한다. ARCHIVES는 접근 가능한 비공개 결과 폴더다. 게임 ID는 게임용 작업 트리에서 고정한다. 문서 커밋은 검증 기준으로 쓰지 않는다.

```bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
game=57dcac53b1712bbdde49f0ba8b4d28c79c902c34
previous=06ec61be409ba128c29eb1be55c43709720677a4
audit=021afcd575a7e28535c1f2182e84819c6e692f52
tools=43c74a5352c3958cfb61e5e21a0866113b0734ff
tmp=$(mktemp -d)
for rev in game previous audit tools; do git worktree add --detach "$tmp/$rev" "${!rev}"; done
cd "$tmp/tools"
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -Duser.home=$tmp/home"
mkdir "$tmp/home"
for tree in game previous; do
  (cd "$tmp/$tree" && gradle -q --no-daemon --max-workers 1 -I scripts/test-classpath.gradle :core:coopTestClasspath | tail -1) >"$tmp/$tree.cp"
done
archive="$ARCHIVES/SYNC67-RESUME-private.zip"
python3 scripts/archive-qa-evidence.py verify "$archive"
python3 -m zipfile -e "$archive" "$tmp/run"
(cd "$tmp/run" && sha256sum --quiet -c SHA256SUMS.txt)
for leg in blade growth; do
  python3 scripts/replay-prison-chain.py "$tmp/run" "$(cat "$tmp/game.cp")" "$tmp/$leg" --reader "$game" --lineage "$leg.tsv"
done
python3 scripts/replay-prison-chain.py "$tmp/run" "$(cat "$tmp/previous.cp")" "$tmp/lineage" --reader "$previous" --lineage lineage.tsv
```

각 구간마다 직전 JVM의 출력을 넘긴다. 새 버전의 단검 경로 1,266요청은 첫 전투 불능 직전까지, 천 갑옷 경로 1,233요청은 보스 문 앞까지다. 기존 SYNC66 대조 경로 1,010요청은 이전 게임으로 읽는다. 앞 구간이 겹쳐 합산할 수 없다. 마지막 WAIT와 재전송을 확인한다. 원장마다 좌석별 요청 순번과 표시 번호가 다를 수 있다. `blade.tsv`의 행별 저장·입력 경로가 우선한다. 실행 후 저장 내부를 읽는 표는 안내기 입력에 제공하지 않는다.

## 회귀 자료 대조

```bash
archive="$ARCHIVES/SYNC67-QA-private.zip"
qa="$tmp/qa"
x="$tmp/audit/scripts"
python3 scripts/archive-qa-evidence.py verify "$archive"
python3 -m zipfile -e "$archive" "$qa"
(cd "$qa" && sha256sum --quiet -c SHA256SUMS.txt && sha256sum -c checks/{desktop,tcp}-index-digest.txt)
for m in desktop tcp; do
  python3 "$x/audit-content-evidence.py" "$qa" "$game" "$m" --verify-index "$qa/checks/$m-index.json" | cmp - "$qa/checks/$m-manifest.txt"
done
python3 "$x/check-watch-extras.py" "$qa"
python3 "$x/export-expected-cases.py" "$tmp/expected.csv" --game "$game"
python3 "$x/export-expected-cases.py" "$tmp/reviewed.csv" --game "$game" --review-root "$qa"
cmp "$tmp/expected.csv" "$qa/SYNC67-expected-cases.csv"
cmp "$tmp/reviewed.csv" "$qa/SYNC67-reviewed-cases.csv"
python3 scripts/compare-junit.py "$qa/baseline" "$qa/final/release-xml" --expect-baseline 623 | cmp - "$qa/checks/junit.tsv"
python3 scripts/summarize-insight.py "$qa/campaign" "$tmp/analysis"
```

단일 전체 JUnit을 재실행하려면 게임 트리에서 시험 전용 드라이버 한 파일만 적용한다. 최초 실행과 수정 후 XML을 합산하지 않는다.

```bash
fixture=core/src/test/java/com/shatteredpixel/shatteredpixeldungeon/TippedDartUseTest.java
git show "60ef0ba16acb9a69468f979ec54fdd1ac6acb0fb:$fixture" >"$tmp/game/$fixture"
(cd "$tmp/game" && gradle --no-daemon --max-workers 1 :core:test)
mkdir "$tmp/boundaries"
javac --release 11 -cp "$(cat "$tmp/game.cp")" -d "$tmp/boundaries" scripts/verification/{IdentifyBoundaries,RosterChoices}.java
(cd core/src/main/assets && java -cp "$tmp/boundaries:$(cat "$tmp/game.cp")" org.junit.runner.JUnitCore com.shatteredpixel.shatteredpixeldungeon.{IdentifyBoundaries,RosterChoices})
```

개인 자료와 자격 파일은 로컬에만 둔다. 이전 버전 목록은 해당 검증 도구를 고정한다. SYNC66은 `f901534dcd9acc09e0a0a23c94122b8ba3166e32`에서 `--game "$previous"`로 생성한다. SYNC67 목록 생성기에서 `--sync66-root`로 해당 도구의 루트를 지정할 수도 있다. 별도 주문은 이미 기본 목록에 있고, 열쇠와 장시간 선택은 별도다. checks 아래 명령 기록은 실행 당시 임시 경로 예시이므로 새 작업 경로에 맞춘다.

## 다음 개발 순서

1. 6~7층으로 돌아가 공개된 감정 수단과 추가 방어구를 확보한 경로를 먼저 비교한다. 8층에 들어간 뒤 무작위 물약을 음용하는 방식은 허용되지 않는다. 하위 가방을 바닥에서 줍는 시험은 거부되므로 상점이나 정상 획득 과정을 분리한다.
2. 단검 +1인 blade-gate를 기준으로 동료의 마지막 관측과 사선, 함정 회피 비용, 직접 공격 명중을 기록한다. 준비 42회 연장 경로에서 HP 124는 동료가 쓰러진 뒤다.
3. survey3와 survey5를 비교한다. QA의 survey5/unshipped.patch는 분노·자장가·두려움 효과의 시험 후보이며 추가 사망, 소환, 아이템 드롭과 전체 회귀를 거쳐 별도 버전으로 고정한다.
4. 지연 동결의 장기 차단 셀을 추적하고, 미승인 물약 파괴와 동료 피해는 현 정책을 유지한다. 시드 580 사망과 재시작 시간 초과는 최초 실패부터 추적한다.

사선 비교는 직전 계보와 분리한 진단이다. 기존 `stalk67/blade-100-0-false`와 `line67/lane0-16`의 인자·공개 기록을 비교한다. `-Dtrial.preserveLane=true`는 현재 보이는 동료가 직선 주문 경로에 있으면 안전한 인접 칸 후보를 찾는다. 새 옵션을 켜도 이전 원장은 자동 변경되지 않는다. 실제 발사 허용 여부는 서버가 검사한다.
