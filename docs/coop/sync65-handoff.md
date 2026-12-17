# SYNC66 인계와 SYNC65 검증 재현

[이번 결과](sync65-results.md) · [이전 이행 기준](sync64-handoff.md) · [비공개 자료 정책](replay-private-qa.md)

| 역할 | 커밋 |
|---|---|
| 이전 게임 | `14370111721ef35d8ba965fdc345fb80d0587cd9` |
| 이전 도구 | `bcdaa218701113279c21ea262058aeefd349659b` |
| 감옥 중간 시험판 | `cdbb93aae3cd3f576ea59277177b9bbb4f3fcd96` |
| 최종 게임 | `7c2087f36eddc6f9beac883fd433bb1bd60d2dc5` |
| 안내기·검증 도구 | `094ba7060196c61f4e66920d6ff8128a065f7a47` |
| Desktop 수정과 CSV 기준 | `c1caf240666e86973f9a3f0e8f6d740161a35ee8` |
| 별도 주문·분류 감사 | `e9883e4e3f1d0b6d84e078d5310bf0590a388ab3` |

## 복원

Java 21, 프로젝트용 Android SDK와 Gradle 의존성이 필요하다. 저장소 루트에서 시작한다. `ARCHIVES`는 보존한 파일을 담은 디렉터리다. 캠페인만 재생할 때는 RESUME만 있으면 된다. 로그 및 비교용 원본 파일은 재생성한 파일과 구분한다.

```bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
game=7c2087f36eddc6f9beac883fd433bb1bd60d2dc5
tools=c1caf240666e86973f9a3f0e8f6d740161a35ee8
tmp=$(mktemp -d)
git worktree add --detach "$tmp/game" "$game"
git worktree add --detach "$tmp/tools" "$tools"
python3 scripts/archive-qa-evidence.py verify "$ARCHIVES/SYNC65-RESUME-private.zip"
python3 -m zipfile -e "$ARCHIVES/SYNC65-RESUME-private.zip" "$tmp/run"
(cd "$tmp/run" && sha256sum -c --quiet SHA256SUMS.txt)
```

`$tmp/game`에서 `-I scripts/test-classpath.gradle :core:coopTestClasspath`를 실행해 출력한 절대 클래스 경로를 `CP`에 지정한다. 소스에 내장된 게임 빌드가 다르면 입력 검사를 중단한다. 안내기의 마지막 버전만으로 과거 입력을 다시 선택하면 같아진다고 가정하지 않는다. ZIP 안의 `lineage.tsv`, 구간별 `guide.txt`와 원장을 사용한다.

```bash
python3 "$tmp/tools/scripts/replay-prison-chain.py" "$tmp/run" "$CP" "$tmp/replayed"
python3 scripts/archive-qa-evidence.py verify "$ARCHIVES/SYNC65-QA-private.zip"
qa="$tmp/proof"
python3 -m zipfile -e "$ARCHIVES/SYNC65-QA-private.zip" "$qa"
(cd "$qa" && sha256sum -c --quiet SHA256SUMS.txt && sha256sum -c checks/{desktop,tcp}-index-digest.txt)
python3 scripts/check-watch-extras.py "$qa"
python3 scripts/export-watch-scope.py "$tmp/pools"
python3 scripts/compare-junit.py "$qa/baseline/regression-xml" "$qa/complete/clean-final-xml" --expect-baseline 605 > "$tmp/compared.tsv"
cmp "$tmp/compared.tsv" "$qa/checks/junit.tsv"
(
 cd "$tmp/tools"
 for mode in desktop tcp; do
   python3 scripts/audit-content-evidence.py "$qa" "$game" "$mode" --verify-index "$qa/checks/$mode-index.json" | cmp - "$qa/checks/$mode-manifest.txt"
 done
 python3 scripts/export-expected-cases.py "$tmp/expected.csv" --game "$game"
 python3 scripts/export-expected-cases.py "$tmp/reviewed.csv" --game "$game" --review-root "$qa"
 cmp "$tmp/expected.csv" "$qa/SYNC65-expected-cases.csv"
 cmp "$tmp/reviewed.csv" "$qa/SYNC65-reviewed-cases.csv"
)
```

CSV에 도구 커밋이 들어가므로 바이트 비교에는 표에 적은 정확한 커밋을 사용한다. SYNC63과 64는 각각 당시의 검증기 루트와 함께 `--legacy-root`, `--sync64-root`로 내보낸다. 기본 표는 624개 사례다. `checks/field-trials.tsv`의 시험방 주문과 `pair-b`, `idle-a`는 별도 검증한다. 신규 주문 화면 시험은 기존 소환 방을 준비하는 시험 코드를 재사용하고 `watch.scenario`로 실제 시나리오를 구분한다. 성공 근거는 각 결과 화면, 요청 동사, 상태 소비와 일치한 영수증이다. 공개 코드의 표 생성만으로 재실행을 증명할 수 없다.

## 결투가 집계 대조

위에서 생성한 `melee65.tsv`를 사용한다. `CP64`는 이전 게임에서 얻은 절대 경로다. 아래 결과는 기본 무기의 기술 허용 조건이다. 능력 실사용은 별도의 전투와 회귀 증거로 확인한다.

```bash
javac --release 11 -cp "$CP" -d "$tmp/roster" scripts/verification/WatchMeleeRoster.java
for cp in "$CP64" "$CP"; do
 (cd core/src/main/assets && java -cp "$tmp/roster:$cp" WatchMeleeRoster "$tmp/pools/melee65.tsv")
done
```

## 다음 시작점

1. 정상 텐구 재개에는 `lock-1.bundle`을 사용한다. 정규화 SHA-256은 `87c6cfb8da37f874c7ff05b6d0a1b26a13340e93859a67f781160ae7b9dfe429`이다. 초반부터 바꾸려면 `prison-ten.bundle` 또는 `regroup-1.bundle`에서 시작한다. 각자의 공개 지식만으로 장비, 경험치와 회복 수단을 먼저 확보한다.
2. LAN 페이지 경합은 QA의 `diagnostics/TransferOverlap.java.txt`와 `paging.patch`를 별도 작업 트리에서 재현한다. 전송 만료와 연결 교체 때 이전 페이지가 차단되는지 유지한다. 원래 게임의 전체 회귀와 패치 실험을 섞지 않는다.
3. 9층은 `campaign/generation/up282.tsv`와 `prison-eight.bundle`을 쓴다. 공포의 다중 대상 순서를 협동에서만 고정하는 방안을 검증한다. 모방자 물품의 물리적 ID 차이는 별도 원인으로 조사한다.
4. 냉기와 혼합 바닥 효과의 지연 실패, 장미의 자연 휴면 상태, 남은 무작위 주문과 소환수 피해 정책을 검증한다. 미승인 효과는 일반 방에 노출하지 않는다.

Cloud 임시 파일은 인스턴스 교체 뒤 보존이 보장되지 않는다. Git에는 플레이 원장·게임 저장·좌석 자격·비공개 화면을 두지 않는다. 같은 계보의 정상 캠페인을 이어가려면 최소 RESUME 원본을 별도 비공개 경로에 보관해야 한다. 이전 패배 원장을 처음부터 다시 실행할 때는 SYNC64 QA 원본도 필요하다.
