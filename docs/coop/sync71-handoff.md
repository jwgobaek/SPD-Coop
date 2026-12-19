# SYNC72 시작점과 SYNC71 Rations 복원

## 다음 정상 시도

시드 1105의 도적과 성직자다. 새로 시작한 경로는 `start71`에서 `paired`를 거쳐 `survey-seven`과 `survey-eight`에 이른다. 1층부터 인트로 완료 조건을 사용했다. 7층에서 장기 대기한 `rested-seven`은 같은 부모의 별도 갈래다. 앞서 만든 `fed`도 독립된 6층 보급 경로다. 두 경로의 원장을 직렬로 연결하지 않는다.

- 1층부터의 연속성 검사는 `survey-eight.bundle`에서 재개한다. 8층 Turn 2040, HP 9/24, 허기 290/450, 충전 0/1이다. 7층 진입 직후가 성직자의 식량을 확보하기 좋은 개입 지점이다.
- 성장 실험은 `rise-112.bundle`에서 재개한다. 7층 Turn 3906, HP 15/29, 허기 435/371이다. 성직자는 식사할 수 있으나 도적이 곧 굶주린다. 기존 7층 부모에서 이어진 `relay-eight.bundle`은 8층 Turn 4008, HP 8/30, 허기 450/52다. 이 갈래를 1층부터 동일 설정으로 검증한 것으로 간주하지 않는다.
- 텐구 대조군은 `blade-gate.bundle`에서 시작한다. `cell-live.bundle`은 아직 양쪽이 생존한 HP 8/1 시점이다. 다음 성과 목표는 텐구 HP 125다. 경로의 마지막 대체 시전 세 건은 동료가 사선을 막았다.

## 고정 소스와 별도 홈

JDK 21, Gradle 9.5.0, Android SDK 36을 사용했다. 저장소 최상위에서 아래 명령을 실행한다. 원본 ZIP을 따로 둔 경우 ARCHIVES만 바꾼다. 각 경로에는 충분한 여유가 있어야 한다. 실제 사용자 설정 홈은 쓰지 않는다.

~~~bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
ARCHIVES="${ARCHIVES:-/workspace/shared/downloads/SPD-Coop-SYNC71/final}"
game=071e6e02d679fa95b0315829678854cdcdab7183
tests=5b936a126310fbc4a158147589983b04760ce373
audit=4d8db02e9fe8f44f61f807f852e1f3a199615c1a
tools=893f506c62cb114d86310ee0e56739441689caaa
tmp=$(mktemp -d)
mkdir "$tmp/home"
for rev in game audit tools; do git worktree add --detach "$tmp/$rev" "${!rev}"; done
git diff --exit-code "$game" "$tests" -- core/src/main android
git diff "$game" "$tests" -- core/src/test | git -C "$tmp/game" apply
cd "$tmp/tools"
export JAVA_TOOL_OPTIONS="-Duser.home=$tmp/home -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1"
(cd "$tmp/game" && gradle --no-daemon -q --max-workers 1 -I scripts/test-classpath.gradle :core:coopTestClasspath) >"$tmp/build.txt"
CP=$(grep '^/.*/core/build/classes/java/test:' "$tmp/build.txt" | tail -1)
python3 "$tmp/audit/scripts/export-expected-cases.py" "$tmp/expected.csv" --game "$game"
~~~

## 최소 재개와 전체 QA

최소 ZIP의 SHA-256은 `cf87f2287a1c5f4005bd0fec573697ff1f73f9a29ea510b4e653a4aaa9029de0`이다. 아래 첫 블록만으로 재개할 수 있다. 검증기는 각 구간 직전 JVM이 쓴 저장을 이어받아 원장과 영수증, 정규화 상태, 마지막 WAIT를 확인한다. 직접 안내기를 실행할 때는 `-Dtrial.completedIntro=true`를 지정한다. 계절 음식은 날짜와 시간대의 영향도 받는다.

~~~bash
z="$ARCHIVES/SYNC71-RESUME-private.zip"
python3 scripts/archive-qa-evidence.py verify "$z"
python3 -m zipfile -e "$z" "$tmp/resume"
python3 scripts/verify-rations-results.py "$tmp/resume" "$tmp/replay" --resume-only --classpath "$CP"
~~~

전체 QA를 보유한 경우에는 새 디렉터리에서 아래 절차를 추가한다. 공개 저장소에 사용자 원장과 세션 자격, 비공개 장애 주입 실행기를 넣지 않는다.

~~~bash
z="$ARCHIVES/SYNC71-QA-private.zip"
python3 scripts/archive-qa-evidence.py verify "$z"
python3 -m zipfile -e "$z" "$tmp/qa"
(cd "$tmp/qa" && sha256sum -c checks/{desktop,tcp}-index-digest.txt)
python3 scripts/verify-rations-results.py "$tmp/qa" "$tmp/independent" --audit-root "$tmp/audit" --classpath "$CP"
cmp "$tmp/expected.csv" "$tmp/qa/SYNC71-expected-cases.csv"
(cd "$tmp/game" && gradle --no-daemon --max-workers 1 :core:test)
~~~

## 남은 개발

1. 7층 식량의 좌석별 소유권과 처음 공개된 미습득 전리품을 비교한다. 8층 첫 경비병을 지나기 전 도적이 노출되는 지점을 먼저 분석한다. 적의 사슬 사용 여부와 은신 동료의 좌표는 입력 판단에 쓰지 않는다.
2. 최초 START의 READ_TIMEOUT을 재접속 버전 동기화와 분리해 추적한다. 옛 모방자 원장의 91번째 요청을 인트로 조건별로 대조한다.
3. 시험방에서 선택 중인 주문을 포함한 신규 저장은 SYNC71 이상 판독기로 연다. 일반 방의 무작위 환경 효과, 동료 피해와 전직 권한은 계속 제한한다. 보스 전환과 선택 대기가 함께 있는 장시간 부하, 양쪽 기기 실기 인수는 별도 과제다.

## 보관 파일 확인값

| 자료 | 바이트 | SHA-256 |
|---|---:|---|
| SYNC71-RESUME-private.zip | 1,623,917 | `cf87f2287a1c5f4005bd0fec573697ff1f73f9a29ea510b4e653a4aaa9029de0` |
| SYNC71-QA-private.zip | 242,484,888 | `5ec53219340f236388cc51a745bffe1e7502f2e9e1abf2af496ed3bc1967e3a6` |
| survey-eight.bundle | 28,835 | `91888a177295004611b3cf9084ece12030b6ef7daa656b5ec74f3a3b468403ea` |
| relay-eight.bundle | 28,865 | `0ea145c3e05f41f155c8dae26d9559ce48ce105a0bdc4451377ff22a21b52f10` |

CSV의 verification_ref는 게임 커밋과 별도로 4d8db02로 고정한다. 기대와 검토 목록의 SHA-256은 각각 `b77c062cb73c80c52a7737a00b61a457062b6c14d6d0e1f1ced89610f3b936f7`, `51e3385bc7f592ee9e6901a376ed8941ecd3770d199e91c230f499046bba04e6`이다. 검증 디렉터리의 first/export에 있는 두 초기 CSV는 도구 참조 불일치 진단본이다.

| 증거 인덱스 | SHA-256 |
|---|---|
| Desktop | `bea42fe5d76052b256ed45512ce5af7c54aacd013a349617181458e62900ebf7` |
| TCP | `664e9c19cc06980f8fc65b10cdc817fd60e493cf6abb024486f12a8f6b7b4a27` |

공개 커밋에는 비공개 자료가 포함되지 않는다. 전체 QA와 APK는 이번 Cloud 메모리를 사용하므로 인스턴스 교체 전에 보관한다. 최소 ZIP에 포함된 각 저장과 원장의 실행 조건, 시험기 스냅샷, 해시는 RATIONS.txt와 rations 하위 경로에서 확인할 수 있다. 중간 개발판의 소스는 profiles71.tsv에서 SNAPSHOT으로 구별한다.
