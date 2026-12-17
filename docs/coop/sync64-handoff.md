# SYNC64 인계와 재현 절차

[측정 결과](sync64-results.md) · [기존 비공개 QA 복원 절차](replay-private-qa.md) · [LAN v1](lan-protocol.md)

## 시작점

| 구분 | 고정 커밋 |
|---|---|
| SYNC63 기준 | `7d4f8527af8ecc2f07471cb10ddce5435138b7df` |
| 이전 게임 | `ebc177b2475bf8d66df9802a7a7cc0e65cef4066` |
| 이전 검증기 | `0934301c6d784958e5975e71851ebb57adcc8329` |
| SYNC64 배포용 소스 | `14370111721ef35d8ba965fdc345fb80d0587cd9` |
| SYNC64 시험 도구 | `bcdaa218701113279c21ea262058aeefd349659b` |

개발은 `coop/phase8`의 최신 변경을 보존하면서 시작한다. 결과 비교는 위의 고정된 작업 트리에서 한다. 아래는 Bash, Git, Python 3.12, JDK 21, Gradle 9.5.0, Android SDK 36과 캐시된 의존성을 사용한 예시다. 출력은 저장소 밖에 둔다. 새 결과 디렉터리를 사용해야 원본을 보존할 수 있다.

```bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
export PATH="$JAVA_HOME/bin:$PATH"
git status -sb
git ls-remote origin refs/heads/coop/phase8
game=14370111721ef35d8ba965fdc345fb80d0587cd9
tools=bcdaa218701113279c21ea262058aeefd349659b
r=$(mktemp -d)
git worktree add --detach "$r/game" "$game"
git worktree add --detach "$r/tools" "$tools"
git worktree add --detach "$r/legacy" 0934301c6d784958e5975e71851ebb57adcc8329
cd "$r/tools"
python3 scripts/export-expected-cases.py "$r/SYNC63-expected-cases.csv" --legacy-root "$r/legacy"
echo "7204d3129ba9eab625d6c7658331e5bedfe02780faf8b77c8f8b55a271cbe44d  $r/SYNC63-expected-cases.csv" | sha256sum -c -
python3 scripts/export-expected-cases.py "$r/SYNC64-expected-cases.csv" --game "$game"
for mode in desktop tcp
do
    python3 scripts/audit-content-evidence.py . "$game" "$mode" --list-only >"$r/$mode.csv"
done
```

CSV는 처음에 UNVERIFIED다. 19열 중 처음 7개 열을 사례 식별자로 사용하고 경로는 `|`로 분할한다. SYNC63부터 실행기의 `--list-cases` 집합과 TSV를 자동 대조한다. 통로 동의와 거절의 실제 요청 좌석은 배치와 반대이고 폭탄 폭발은 두 좌석 모두 가능하다. 형상 설정별로 다른 폴더를 사용한다. 다음 버전에서는 소스 확정 후 전체 SHA를 `VERSIONS`에 추가하고 새 모음과 기대 화면 단계, 동사, TSV 도입 버전을 함께 추가한다. 이전 판을 감사할 때에는 해당 판 검증기로 전환한다.

## 재빌드와 시험

```bash
cd "$r/game"
export JAVA_TOOL_OPTIONS="-Duser.home=$r/home -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1"
mkdir -p "$r/home"
cat >"$r/unsigned.gradle" <<'GRADLE'
beforeProject { project ->
 project.pluginManager.withPlugin('com.android.application'){
  project.androidComponents.finalizeDsl { ext -> ext.buildTypes.debug.signingConfig=null }
 }
}
GRADLE
gradle -I "$r/unsigned.gradle" -I scripts/test-classpath.gradle --no-daemon --max-workers 1 :core:clean :core:coopTestClasspath :desktop:testClasses :desktop:release :android:assembleDebug >"$r/build.log"
cp=$(grep "^$r/game/core/build/classes/java/test:" "$r/build.log")
test -n "$cp"
gradle -I "$r/unsigned.gradle" --no-daemon --max-workers 1 :core:test
cd "$r/tools"
```

캐시가 있는 환경에서는 두 호출에 `--offline`을 붙일 수 있다. 유효한 SDK 환경 변수가 필요하다. 저장소에 개발 키를 넣지 않는다. 서명 없이 이 빌드만 생성한다. 그림 검증에는 그래픽 런타임과 Xvfb가 추가로 필요하다. 독립 TCP에는 루프백 통신이 필요하다. 세션 자격은 일시 디렉터리에만 둔다. 실행 인자와 클래스패스 생성은 QA의 `checks` 안에 보존한 실행 예를 참조한다. Cloud의 절대 경로는 해당 실행의 기록이다.

## 비공개 QA 재검증

원본 ZIP과 별도로 받은 SHA-256을 먼저 대조한다. `ARCHIVE`는 승인된 비공개 사본의 절대 경로다. 다음 명령은 보관한 증거의 무결성을 확인한다. 새 Desktop 입력이나 호스트 종료를 발생시키지 않는다.

```bash
python3 scripts/archive-qa-evidence.py verify "$ARCHIVE"
q="$r/restored"
python3 -m zipfile -e "$ARCHIVE" "$q"
(cd "$q" && sha256sum --check --quiet SHA256SUMS.txt)
for mode in desktop tcp
do
    (cd "$q" && sha256sum --check "checks/$mode-index-digest.txt")
    python3 scripts/audit-content-evidence.py "$q" "$game" "$mode" --verify-index "$q/checks/$mode-index.json" | cmp - "$q/checks/$mode-manifest.txt"
done
python3 scripts/export-expected-cases.py "$r/review.csv" --game "$game" --review-root "$q"
cmp "$r/review.csv" "$q/SYNC64-reviewed-cases.csv"
python3 "$q/checks/identities.py"
python3 scripts/audit-prison-market.py "$q/campaign" "$game" | cmp - "$q/checks/receipt-audit.tsv"
```

## 정상 진행

`prison-nearest.bundle`은 이미 생성된 SYNC63 감옥이다. 이 저장에서 만든 원장을 새로 생성한 6층에 그대로 이어 붙이지 않는다. `bought.bundle`은 구매 후 상태다. 새 실험은 출처를 기록한 사본에서 시작한다. 첫째 구간은 3층에서 5층의 전투가 끝난 `haul.bundle`까지이고 두 번째 구간은 계단을 통과할 때까지다. 전체 검증에 `--prefix`를 넣으면 마지막 해시 대조가 생략된다. 요청 일부만 검사할 때에는 따로 출력한 번들을 정규화해서 비교한다.

```bash
p="$q/campaign"
python3 scripts/campaign-checkpoint.py replay "$cp" "$p/haul.bundle" "$p/arrival64" "$r/first.bundle"
python3 scripts/campaign-checkpoint.py replay "$cp" "$p/prison-nearest.bundle" "$p/pair64-both" "$r/survivors.bundle"
python3 scripts/replay-prison-market.py "$cp" "$p/pair64-both/inputs.tsv" "$r/again" "$p/meal-35.bundle" "$p"/meal-{24,25,26,28,32,33}.bundle
python3 scripts/replay-prison-market.py "$cp" "$p/pair64-both/inputs.tsv" "$r/after" "$p/meal-36.bundle" "$p/meal-35.bundle"
```

위 슬라이스 검사는 새 접속의 표시 번호와 동일한 공개 대상이 유일하게 대응할 때만 연결하고 영수증과 상태를 대조한다. 세트 번호, 물리적 소유권 ID 및 연결별 표시 번호를 구분한다. 제어군은 `--shop-original`, 도적 우선은 `--shop-rogue`, 양쪽 식량 우선은 `--shop-both`로 기록한다. 각 군을 `--escort-market` 유무로 구분한다. 재시작 시 안내기 이력은 원장에 명시된 경우에만 복원한다.

## 비공개 원본 의존성과 다음 작업

* GitHub만으로 게임, 비교용 시험 도구와 기대 목록을 재생성할 수 있다. 과거의 정확한 캠페인에는 이전 부모, 실제 입력과 영수증, 안내기 해시와 실행 옵션이 필요하다. 새 시드는 별도 계보로 둔다. 새 세션이 이전 Cloud 경로를 볼 수 있다는 보장은 없다.
* 복구 우선 파일은 정상 3층과 `haul.bundle`, `prison-nearest.bundle`, `pair64-both-replay.bundle`, `checks/bound63.tsv`, `checks/guides.tsv`, 저장 이행용 `legacy`, `transfer`, `writer59`부터 `writer63`까지 및 감사 인덱스다. 동명인 이전 파일을 덮어쓰지 않는다. 실험용 Java는 QA의 `guides` 아래 문자 자료로 보관한다.
* 다음에는 두 영웅이 식사를 완료한 경로에서 합류 대기 상한과 교전 위치를 독립적으로 바꾸고, 생존 중 출구 발견 및 양쪽 계단 동의를 평가한다. 첫 사망 전 60경로 중 55경로에서 동료가 보였다. 특히 해골과 파리떼가 함께 보일 때 한 명이 낮은 HP로 전투를 계속하는 경우를 분리한다. 동료가 행동할 때도 적의 차례가 돌아오므로 후퇴 조건을 마지막 한 턴보다 일찍 평가한다. 실제 층 이동 후에는 첫 행동과 새 JVM 복원까지 기록한다.
* 시드 580은 1층 동일 표본과 새 시작을 구분한다. 새로운 첫 실패에서 피해자, 공격자와 실행 순서를 함께 기록한다. 정령에 의한 바닥 물품 동결과 후속 상태도 별도로 조사한다. 원본 피해, 보스 조건, TCP 제한과 운영 정책을 완화하지 않는다.
