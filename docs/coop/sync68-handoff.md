# SYNC69 인계와 SYNC68 재현

[실측 결과](sync68-results.md) · [직전 인계](sync67-handoff.md) · [비공개 자료 취급](replay-private-qa.md)

## 원본과 계보

Cloud 결과 경로는 `/workspace/shared/downloads/SPD-Coop-SYNC68/final/`이다. 인스턴스가 바뀌면 이 폴더가 연결되지 않을 수 있다. 캠페인 재개에는 비공개 최소 ZIP, 원시 시험 감사에는 전체 QA, 독립 XML을 대조하려면 JUnit ZIP을 보관한다. 전체 QA의 `resume/`에서도 재개할 수 있다. 저장과 원장을 GitHub에 올리지 않는다. 공개 소스만 있으면 기대 목록 생성과 신규 시험부터 시작한다. 이전 원본 없이 새로 시작한 시드 1105는 별도 계보로 기록한다.

| 목적 | 저장 | 정규화 SHA-256 |
|---|---|---|
| 6층 구매 전 | `prison-nearest.bundle` | `d86819d87ce120f5559f8b70d0c25c07e1df0ff0e4080a414bc2f7f15d22a026` |
| 양쪽 식사와 힘 11 | `strong.bundle` | `644d76db8aaf142f629f2efa429ab5dc07c1197f3c5906bcf9aa4c348e0a9cc2` |
| 힘 11과 기본 갑옷 강화 | `study-armor.bundle` | `713ca2995738c970154ddc7afd1c333f34b5377435525239583a487c6d460e37` |
| 힘 11과 기본 무기 강화 | `study-weapon.bundle` | `3c5b114953b2ef0f7b00d01d59ebe8c6fb2af5a8ccabda5922a637abe0b0d27e` |
| 손도끼 +1 | `axe-strongR.bundle` | `c3982ebb945eaea8f1e482c573461907d600fc7d94c8477ecd63b7671d653531` |
| 가죽 갑옷 +1 | `leather.bundle` | `d7a760b361cd1d9c347a052698c63872c29fd321c18775ff05afdac44253ac8d` |
| 10층 보스전 재시도 | `blade-gate.bundle` | `cfab3a16d6389112dc9d69d78a6a3a1288a71f1353f9d5201b28e8cc018dab0a` |
| 10층 마지막 동시 생존 | `duo.bundle` | `170d5e40eeb9c983448ca47f7e64c8368c5cfae2f323cf6cd01e244b7e0e9cba` |

## 독립 복원

JDK 21, Gradle 9.5.0, Android SDK 36, 프로젝트 의존성을 사용한다. ARCHIVES는 접근 가능한 비공개 결과 폴더다. 게임 ID는 게임용 작업 트리에서 고정한다. 문서 커밋은 검증 기준으로 쓰지 않는다.

```bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
game=7c0b6a775d43b4a324a056f5cebb2ab14e7c6d38
previous=06ec61be409ba128c29eb1be55c43709720677a4
audit=04d4f9e44e736c329e36ff6e643fc53b0ae77979
tools=974f473b48b96e4b8540b97c7fe6eb635fc2fc3e
tmp=$(mktemp -d)
for rev in game previous audit tools; do git worktree add --detach "$tmp/$rev" "${!rev}"; done
cd "$tmp/tools"
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -Duser.home=$tmp/home"
mkdir "$tmp/home"
for tree in game previous; do
  (cd "$tmp/$tree" && gradle -q --no-daemon --max-workers 1 -I scripts/test-classpath.gradle :core:coopTestClasspath | tail -1) >"$tmp/$tree.cp"
done
archive="$ARCHIVES/SYNC68-RESUME-private.zip"
python3 scripts/archive-qa-evidence.py verify "$archive"
python3 -m zipfile -e "$archive" "$tmp/run"
(cd "$tmp/run" && sha256sum --quiet -c SHA256SUMS.txt)
for leg in strength dagger cloth weapon armor supply duel blade growth; do
  python3 scripts/replay-prison-chain.py "$tmp/run" "$(cat "$tmp/game.cp")" "$tmp/$leg" --reader "$game" --lineage "$leg.tsv"
done
python3 scripts/replay-prison-chain.py "$tmp/run" "$(cat "$tmp/previous.cp")" "$tmp/lineage" --reader "$previous" --lineage lineage.tsv
```

각 실행은 앞 JVM이 실제로 생성한 체크포인트를 이어받는다. 부모 원시 해시와 정규화 해시, 전체 원장, 각 영수증, 마지막 WAIT와 중복 요청을 확인한다. 검사에 `--prefix`를 쓰지 않는다. strength 289건, dagger·cloth 각 292건, weapon 77건, armor 60건, supply 311건, duel 1,270건, blade 1,266건, growth 1,233건은 공통 구간이 있다. lineage 1,010건은 SYNC66 게임으로 읽는다. SYNC68에서 과거 거부를 강제로 재현하거나 원장을 편집하지 않는다.

## 최종판 재시험

고정 게임 트리의 `InsightFormsTest.java`와 `SealArtsTest.java`에만 `0ce77e7c09918e5fbf7d47edc079260c1c21d015`의 시험 변경을 적용한다. 앱 소스와 빌드 ID는 유지한다. 긴 독립 호스트 시험은 다른 GUI·압축 작업과 분리한다.

```bash
(
  cd "$tmp/game"
  git diff "$game" 0ce77e7c09918e5fbf7d47edc079260c1c21d015 -- core/src/test | git apply
  git diff --exit-code "$game" -- core/src/main android
  gradle --no-daemon --max-workers 1 :core:test
)
```

## 회귀 자료 대조

```bash
archive="$ARCHIVES/SYNC68-QA-private.zip"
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
cmp "$tmp/expected.csv" "$qa/SYNC68-expected-cases.csv"
cmp "$tmp/reviewed.csv" "$qa/SYNC68-reviewed-cases.csv"
python3 scripts/compare-junit.py "$qa/baseline" "$qa/single/release-xml" --expect-baseline 632 | cmp - "$qa/checks/junit.tsv"
python3 scripts/compare-recovery-matrices.py "$qa/checks/baselines/SYNC67-expected-cases.csv" "$tmp/reviewed.csv"
python3 scripts/summarize-harvest.py "$qa/campaign" "$tmp/results" duel68 rotate68 caster68 market68 company68 spend68 scout68 retail68 hide68 next68 gear68 cooperate68 flank68 invest68 ready68 study68 lead68 care68
python3 scripts/audit-harvest-market.py "$tmp/run" "$tmp/results/market68.tsv" "$tmp/results"
python3 scripts/replay-tengu-exposure.py "$(cat "$tmp/game.cp")" "$qa/campaign" "$tmp/results/tengu68.tsv" "$tmp/lanes"
```

시작하기 전에 `ARCHIVES`를 다운로드 폴더의 절대 경로로 설정한다. `--review-root`는 실제 화면, 결과 로그, JSON이 있어야 한다. 새 버전을 등록할 때 이전 버전의 `since`와 발신 좌석 조건을 유지한다. 별도 열쇠·선택 84장은 기본 행에 합산하지 않는다. 실제 세션 자격 자료나 비공개 로컬 실행기는 배포하지 않는다.

## 다음 개입 지점

1. `strong.bundle`에서 먼저 두 영웅이 갈라지는 순간과 인접 해골의 처치 순서를 비교한다. `study68/armor`, `lead68/armor-1`, `care68/armor-44`에서 도적 은신과 제한된 회복을 분리해서 비교한다. 감정에 성공한 두 식사 갈래와 장비를 산 한 식사 갈래의 예산을 섞지 않는다. 상점의 비공개 물품명과 저장 분석 표를 안내기에 전달하지 않는다.
2. `blade-gate.bundle`에서 `harvest/duo.tsv`를 기준으로 마지막 망토·성서 사용 전후 공격 노출 구간을 비교한다. HP 125와 100, 전환 직전과 직후를 각각 보존한다. 사선은 투사체 도달 판정이며 적의 실제 표적 지정과 차이가 있다.
3. 원본 난수 주문의 동료 감전, 강제 이동, 지연 피해를 먼저 분류한다. 일반 방 전직과 추가 보상은 운영 결정을 기다린다. 장기 동결은 보류된 셀 수, 용량, 원인 물품 ID와 해제 조건을 함께 기록한다.
4. 시드 580은 똑같은 시작 저장과 새 게임을 분리한다. 사망이 다시 나오면 출구 배치 전에 피해자와 직전 입력, 공격자, 피격 전후 HP와 순서를 보존한다. LAN 시간 제한을 연장하지 않는다.
