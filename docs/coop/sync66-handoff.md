# SYNC67 인계와 SYNC66 검증 재현

[결과](sync66-results.md) · [이전 작성기](sync65-handoff.md) · [비공개 보존 지침](replay-private-qa.md)

## 원본과 재개 지점

기준 게임은 `06ec61be409ba128c29eb1be55c43709720677a4`다. CSV와 인덱스 생성 도구는 `f901534dcd9acc09e0a0a23c94122b8ba3166e32`, 전투 분석은 `c88b30c9e09cbc3cb77a57a1a417a47a6d3548c9`로 고정한다. 체크아웃 시 빌드 ID가 달라지므로 문서 HEAD에서 게임을 다시 빌드하지 않는다.

Cloud 원본 위치는 `/workspace/shared/downloads/SPD-Coop-SYNC66/final/`이다. 서버 교체 후 보존은 보장되지 않는다. 동일 경로 재개에 필요한 비공개 원본은 SYNC66-RESUME-private.zip 한 개다. 671,588바이트, SHA-256 `7459e63762d0563c34f314588941c5ea1471ec6fb3dd6ccf1de8300e919bddbe`다. 화면·영수증·실패 비교에는 별도 전체 QA가 필요하다. 공개 Git에는 저장, 자격, 원시 원장이 없다. 파일이 없다면 Git으로 기대 목록과 시험을 생성하고 새 정상 진행은 새 계보로 표시한다.

| 목적 | 부모 → 재개 | 재개 정규화 SHA-256 |
|---|---|---|
| 성장 실험 | regroup-1 → rise-eight | `a9cf29f13cb78cd5eac7366d34f758f1dc755af2db80a65224138b98c0ef6486` |
| 보스 대조 | prison-ten → lock-1 | `87c6cfb8da37f874c7ff05b6d0a1b26a13340e93859a67f781160ae7b9dfe429` |

## 복원 절차

JDK 21, Gradle 9.5.0, Android SDK 36 및 프로젝트 의존성을 사용했다. 아래에서 ARCHIVES는 접근 가능한 비공개 결과 디렉터리다. 기존 경로로 덮어쓰지 않는다.

```bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
game=06ec61be409ba128c29eb1be55c43709720677a4
audit=f901534dcd9acc09e0a0a23c94122b8ba3166e32
tools=c88b30c9e09cbc3cb77a57a1a417a47a6d3548c9
tmp=$(mktemp -d)
for rev in game audit tools; do git worktree add --detach "$tmp/$rev" "${!rev}"; done
cd "$tmp/tools"
export JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1 -Duser.home=$tmp/home"
mkdir "$tmp/home"
CP=$(cd "$tmp/game" && gradle -q --no-daemon --max-workers 1 -I scripts/test-classpath.gradle :core:coopTestClasspath | tail -1)
zip="$ARCHIVES/SYNC66-RESUME-private.zip"
python3 scripts/archive-qa-evidence.py verify "$zip"
python3 -m zipfile -e "$zip" "$tmp/run"
(cd "$tmp/run"; sha256sum --quiet -c SHA256SUMS.txt)
for leg in lineage growth; do
  python3 scripts/replay-prison-chain.py "$tmp/run" "$CP" "$tmp/$leg" --reader "$game" --lineage "$leg.tsv"
done
```

주 계보 1,010건, 성장 512건이다. 각 구간에서 직전 JVM이 쓴 실제 결과를 다음 JVM에 넘기며 최종 WAIT와 재전송을 검사한다. 각 guide.txt의 옵션, 파일 해시와 원장을 함께 사용한다. 새 안내기로 과거 입력을 대신 생성하면 다른 경로가 될 수 있다.

```bash
zip="$ARCHIVES/SYNC66-QA-private.zip"
qa="$tmp/qa"
python3 scripts/archive-qa-evidence.py verify "$zip"
python3 -m zipfile -e "$zip" "$qa"
(cd "$qa"; sha256sum --quiet -c SHA256SUMS.txt; sha256sum -c checks/{desktop,tcp}-index-digest.txt)
python3 scripts/compare-junit.py "$qa/baseline" "$qa/complete/regression-xml" --expect-baseline 614 | cmp - "$qa/checks/junit.tsv"
python3 scripts/export-watch-scope.py "$tmp/pools"
cd "$tmp/audit"
for kind in desktop tcp; do
  python3 scripts/audit-content-evidence.py "$qa" "$game" "$kind" --verify-index "$qa/checks/$kind-index.json" | cmp - "$qa/checks/$kind-manifest.txt"
done
python3 scripts/check-watch-extras.py "$qa"
python3 scripts/export-expected-cases.py "$tmp/expected.csv" --game "$game"
python3 scripts/export-expected-cases.py "$tmp/reviewed.csv" --game "$game" --review-root "$qa"
cmp "$tmp/expected.csv" "$qa/SYNC66-expected-cases.csv"
cmp "$tmp/reviewed.csv" "$qa/SYNC66-reviewed-cases.csv"
```

## 재시험과 우선순위

1. 성장 실험은 8층 도적 Lv4 HP 28/35, 성직자 Lv3 HP 20/30에서 시작한다. 진행 전용 표식과 원장으로 8층 두 번째 교전을 대조하고, 미감정 물약을 추측하지 말고 정상 식별·장비 경로를 먼저 확보한다. 망토 진입은 한 시드의 결과다.
2. `campaign/cover/s50r24B`의 입력과 `campaign/blind`를 사용해 공포와 별도로 응보 실명 순서를 대조한다. 유효 대상, 피해와 난수, 사망·드롭, 이전 작성기 이행을 검사하기 전 진단 패치를 운영에 적용하지 않는다.
3. `TransferOverlapTest`, `ArrivalOrderTest`, `FrostMixtureTest`를 먼저 실행한 뒤 독립 홈에서 전체 `:core:test`를 실행한다. 미지원 동결은 지연 틱 사전 검사에서 아직 예외다. 정상 세계 진행과 일관된 중단·복구를 시험한다.
4. 텐구 준비 중 대기와 접근 비용, 동료 사망 후 이동 정체를 줄인다. 가면 보상과 동료 권리는 일반 방에서 변경하지 않는다. Mind·Spirit 및 마법 채찍과 보조무기, 자연 휴면 장미를 다음 콘텐츠 후보로 둔다.
5. 과거 감사는 각 커밋의 실행기로 수행한다. 기존 별도 시험방 주문 16/8은 이제 기본 목록 안에 있다. pair-b와 idle-a는 계속 별도다. 확인하지 않은 콘텐츠는 범위를 승격하지 않는다.
