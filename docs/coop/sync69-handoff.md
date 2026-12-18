# SYNC70 인계와 SYNC69 재검증

[SYNC69 결과](sync69-results.md) · [이전 계보](sync68-handoff.md) · [비공개 자료 관리](replay-private-qa.md)

## 재개 저장

시드 1105의 다음 성장 실험은 7층 `learn-weapon.bundle`에서 시작한다. 도적은 힘 11, 단검 +1, Lv4, HP 35이고 성직자는 Lv2, HP 21이다. 둘 다 직업 충전이 바닥났으므로 추가 전투보다 합류와 충전 회복을 먼저 살핀다. 10층 직행 경로의 도적은 Lv3이다. 이 두 저장은 독립된 갈래다.

| 목표 | 파일 | 정규화 SHA-256 |
|---|---|---|
| 직전 교전 개입 | `study-weapon.bundle` | `3c5b114953b2ef0f7b00d01d59ebe8c6fb2af5a8ccabda5922a637abe0b0d27e` |
| 경험치 확보 | `learn-weapon.bundle` | `438502789aea95069c0906e90330b4063e439a024fec012d3a0afeeac9d0dda3` |
| 문 앞의 부모 | `stride-ten.bundle` | `be06a2c1b15541deb0835b2be8b9f8e453585aa3503470cfb7a6f34e54f03b07` |
| 힘 11 보스 재시도 | `stride-gate.bundle` | `81caa6bb2849dcd9995e68e1e50602a91f5ec45a545d9a2fe48ac09746bf42c5` |
| Lv4·Lv3 대조 | `blade-gate.bundle` | `cfab3a16d6389112dc9d69d78a6a3a1288a71f1353f9d5201b28e8cc018dab0a` |
| 기존 최고 동시 생존 | `duo.bundle` | `170d5e40eeb9c983448ca47f7e64c8368c5cfae2f323cf6cd01e244b7e0e9cba` |

## 최소 ZIP만 있는 경우

Cloud 기본 위치는 `/workspace/shared/downloads/SPD-Coop-SYNC69/final`이다. 인스턴스가 바뀌면 이 경로의 자료는 유실될 수 있다. 최소 ZIP의 SHA-256은 `3c1b9c121accd79fbdaa7d32f4d6c2313a7fdb4511bc759d79c009dd42973400`이다. 전체 QA의 `resume/`도 같은 내용이다. 이전 안내기의 최종 소스만으로 앞 구간을 재구성하지 않는다. 원장과 옵션, 안내기 스냅샷은 비공개로 유지한다. 저장이 모두 없으면 새 시드 1105를 별도 계보로 표시한다.

저장소 최상위에서 Bash, JDK 21, Gradle 9.5.0, SDK 36, Python 3.10 이상을 사용한다. 도구의 로컬 파일 경로는 절대 경로로 지정한다. 전체 회귀나 APK는 반드시 게임 체크아웃에서 실행한다.

~~~bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
ARCHIVES="${ARCHIVES:-/workspace/shared/downloads/SPD-Coop-SYNC69/final}"
game=4cb1bf46a8b55103de5bfbbe18d5116ef47fc14d
audit=4c8207dea1e93eb75d1416bd7a280703221a0792
tools=55ae621c524a6d8f403b981608c98a0961c8df4c
tmp=$(mktemp -d)
mkdir "$tmp/home"
for rev in game audit tools; do git worktree add --detach "$tmp/$rev" "${!rev}"; done
cd "$tmp/tools"
export JAVA_TOOL_OPTIONS="-Duser.home=$tmp/home -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1"
(cd "$tmp/game" && gradle --no-daemon -q --max-workers 1 -I scripts/test-classpath.gradle :core:coopTestClasspath) >"$tmp/build.txt"
CP=$(grep '^/.*/core/build/classes/java/test:' "$tmp/build.txt" | tail -1)
z="$ARCHIVES/SYNC69-RESUME-private.zip"
python3 scripts/archive-qa-evidence.py verify "$z"
python3 -m zipfile -e "$z" "$tmp/run"
(cd "$tmp/run" && sha256sum -c --quiet SHA256SUMS.txt)
for leg in weapon-retreat armor-shield weapon-shield armor-retreat contact unspent xp-weapon xp-armor xp-cleric; do
  python3 scripts/replay-prison-chain.py "$tmp/run" "$CP" "$tmp/replay-$leg" --reader "$game" --lineage "$leg.tsv"
done
~~~

각 단계에서 직전 JVM이 쓴 저장을 전달한다. 원장에 기록된 거부까지 재생하고 최종 해시, 후속 WAIT와 동일 요청 재전송을 확인한다. 네 강화 계보는 각각 1,296요청이며 공통 구간이 길다. `contact`는 교전 전까지 318요청, `unspent`는 405요청이다. 경험치 실험은 직전 7층 저장에서 따로 출발한다. 앞선 9개 원장은 SYNC68, `lineage.tsv`는 SYNC66으로 [기존 명령](sync68-handoff.md)을 적용한다.

## 전체 QA 또는 공개 소스만 있는 경우

전체 QA 없이도 처음 세 명령과 `(cd "$tmp/game" && gradle --no-daemon --max-workers 1 :core:test)`를 실행할 수 있다. 사설 호스트 장애 주입 실행기와 실제 저장은 GitHub에 두지 않는다. 새 방의 인증 파일을 인덱스에 넣지 않는다.

~~~bash
x="$tmp/audit/scripts"
python3 "$x/export-expected-cases.py" "$tmp/expected.csv" --game "$game"
python3 "$x/audit-content-evidence.py" . "$game" desktop --list-only
python3 "$x/audit-content-evidence.py" . "$game" tcp --list-only
z="$ARCHIVES/SYNC69-QA-private.zip"
python3 scripts/archive-qa-evidence.py verify "$z"
q="$tmp/proof"
python3 -m zipfile -e "$z" "$q"
(cd "$q" && sha256sum --quiet -c SHA256SUMS.txt && sha256sum -c checks/{desktop,tcp}-index-digest.txt)
for m in desktop tcp; do
  python3 "$x/audit-content-evidence.py" "$q" "$game" "$m" --verify-index "$q/checks/$m-index.json" | cmp - "$q/checks/$m-manifest.txt"
done
python3 "$x/check-watch-extras.py" "$q"
python3 "$x/export-expected-cases.py" "$tmp/reviewed.csv" --game "$game" --review-root "$q"
for m in expected reviewed; do cmp "$tmp/$m.csv" "$q/SYNC69-$m-cases.csv"; done
python3 scripts/compare-junit.py "$q/baseline" "$q/complete/regression-xml" --expect-baseline 645 | cmp - "$q/checks/junit.tsv"
python3 scripts/audit-relay-migrations.py "$q" "$q/passes-1" "$q/checks/migration68.tsv" "$tmp/migration.tsv"
cmp "$q/migration69.tsv" "$tmp/migration.tsv"
python3 scripts/audit-sight-stages.py "$q/writer67-b" "$q/stages-1" "$tmp/sight.tsv"
cmp "$q/checks/sight1.tsv" "$tmp/sight.tsv"
~~~

APK는 별도 게임 트리에서 `androidComponents.finalizeDsl`에 `buildTypes.debug.signingConfig=null`을 적용하는 외부 Gradle 초기화 파일로 `:android:assembleDebug`를 실행했다. 키 생성과 저장소 서명 설정 변경은 하지 않는다.

## 다음 실험

1. `SYNC70-blob-candidate.patch`를 별도 게임 트리에 적용하고 다중 Blob이 있는 휴면층, 복원 뒤 첫 효과 틱과 사망 전리품까지 재검증한다. 후보는 저장 시 복사본에만 정렬을 적용한다. 기존 17개 차이와 추가 장비 두 경로의 원본 해시를 유지한다.
2. `learn-weapon`에서 안전하게 직업 충전을 회복하고 전격과 경비병의 첫 동시 노출 전에 진행 방향을 바꾼다. 경험치 없는 우회 경로와 같은 조건에서 비교한다. 미감정 주문서의 순간이동은 보장되지 않는다.
3. 빛의 방패가 열린 갈래에서 지연 시전과 유도광 후속 공격을 함께 비교한다. 후보의 실제 승인 여부는 `scripts/audit-guiding-light.py`의 `--revision 69` 및 별도 `--melee` 실행으로 확인한다. 실제 명중과 차감량을 확인한 뒤 성과를 집계한다.
4. 기존 마스크 보상과 일반 방 전직 제한, 무작위 주문의 동료 피해와 강제 이동은 운영 결정 전까지 유지한다. 자연 휴면 유령은 계단 동행과 구분한다. 실기기 결과는 별도 인수 후 갱신한다.
