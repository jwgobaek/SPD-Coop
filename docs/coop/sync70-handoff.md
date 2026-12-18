# SYNC71 재개와 SYNC70 재검증

[이번 결과](sync70-results.md) · [이전 계보](sync69-handoff.md) · [비공개 증거 관리](replay-private-qa.md)

## 다음 정상 진행

시드 1105에서 두 영웅의 레벨 상승과 도적의 힘 증가를 함께 유지하려면 `veteran-front.bundle`에서 분기한다. 7층 Turn 3946, 도적 HP 15/35, 성직자 HP 30/30, 망토·성서 각 2충전이다. 도적의 허기가 이미 450이다. 식량을 찾거나 충전 대기 자체를 줄일 때는 직전 `veteran-rise.bundle` 또는 `learn-weapon.bundle`부터 비교한다.

- 바로 8층으로 이어갈 저장은 `high-eight.bundle`이다. 도적 Lv4 힘 11 단검 +1 HP 7, 성직자 Lv3 힘 10 곤봉 HP 23이다. `mist-eight.bundle`은 HP 7/18, 양쪽 충전 1인 비교점이다.
- 두 저장은 `learn-weapon`에서 시작하면서 호스트의 인트로 완료 설정을 켰다. 이 설정은 방 저장 밖에 있다. 이어갈 때도 `--completed-intro`를 사용한다. 직접 안내기를 돌릴 때는 JVM에 `-Dtrial.completedIntro=true`를 지정한다. 부모를 만들기 전에 거친 층까지 이 설정으로 검증한 것은 아니다.
- 기존 시험 홈의 기본 설정으로 이어가는 두 갈래는 `brook-eight`, `ferry-eight`다. 각각 `before-mob`, `relief`까지 재생한다. 이때는 위 인수를 생략한다. 기본 프로필의 정지된 허기로 측정한 회복량을 이미 인트로를 완료한 방의 기대값으로 쓰면 안 된다.
- 보스전 비교는 `blade-gate.bundle`에서 시작한다. `ember-live.bundle`은 단검 +1, 힘 10인 기존 레벨 경로의 최초 전투 불능 직전이다. 힘 11인 직행 경로는 `stride-gate.bundle`이다. 이전 성장과 장비 갈래의 명령은 [SYNC69 인계](sync69-handoff.md)에 있다.

## 고정 소스 준비

저장소 루트에서 Bash, JDK 21, Gradle 9.5.0, SDK 36, Python 3.10 이상을 쓴다. 먼저 `df -h`, `df -i`, 메모리와 캐시 여유를 확인한다. 이전 Cloud의 임시 경로나 파일은 인스턴스 교체 뒤 보존이 보장되지 않는다. 새 빈 임시 디렉터리와 접근 가능한 비공개 ZIP의 절대 경로를 사용한다.

~~~bash
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
ARCHIVES="${ARCHIVES:-/workspace/shared/downloads/SPD-Coop-SYNC70/final}"
game=619ac46e715e84653ee7f0c18bec820b119be2df
audit=73074dfdbf5aa76098b5ba07e2baef0ed75d8f24
tools=3d557ce9b19d0bc9e60237560d14cc1ae19e5aaa
tmp=$(mktemp -d)
mkdir "$tmp/home"
for rev in game audit tools; do git worktree add --detach "$tmp/$rev" "${!rev}"; done
cd "$tmp/tools"
export JAVA_TOOL_OPTIONS="-Duser.home=$tmp/home -XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1"
(cd "$tmp/game" && gradle --no-daemon -q --max-workers 1 -I scripts/test-classpath.gradle :core:coopTestClasspath) >"$tmp/build.txt"
CP=$(grep '^/.*/core/build/classes/java/test:' "$tmp/build.txt" | tail -1)
x="$tmp/audit/scripts"
python3 "$x/export-expected-cases.py" "$tmp/expected.csv" --game "$game"
python3 "$x/audit-content-evidence.py" . "$game" desktop --list-only
python3 "$x/audit-content-evidence.py" . "$game" tcp --list-only
~~~

공개 저장소만으로 이 단계와 `(cd "$tmp/game" && gradle --no-daemon --max-workers 1 :core:test)`를 실행할 수 있다. 시험 로그에는 새 방의 인증 자료를 포함하지 않는다. 실제 진행 원장, 저장, 과거 화면과 비공개 장애 주입 실행기는 GitHub에 없다.

## 최소 ZIP 재생

~~~bash
z="$ARCHIVES/SYNC70-RESUME-private.zip"
RUN="$tmp/run"
python3 scripts/archive-qa-evidence.py verify "$z"
python3 -m zipfile -e "$z" "$RUN"
(cd "$RUN" && sha256sum --quiet -c SHA256SUMS.txt)
python3 scripts/verify-ember-results.py "$RUN" "$tmp/replay" --resume-only --classpath "$CP"
~~~

한 갈래씩 검토하려면 위 마지막 줄 대신 필요한 이름을 골라 아래 루프를 실행한다.

~~~bash
for leg in high-eight mist-eight before-mob relief ember-live; do
  flags=()
  case "$leg" in high-eight|mist-eight) flags=(--completed-intro);; esac
  python3 scripts/replay-prison-chain.py "$RUN" "$CP" "$tmp/replay-$leg" --reader "$game" --lineage "ember-$leg.tsv" "${flags[@]}"
done
~~~

`EMBER.txt`에는 각 분기 명령, `ember/`에는 실제 원장과 구간별 안내기 버전 및 옵션이 있다. 공통 앞 구간을 중복 합산하지 않는다. 후속 JVM은 앞 JVM이 쓴 파일을 받는다. 정규화 해시, 영수증과 마지막 WAIT의 단일 처리를 확인한다. ZIP 안에 남아 있는 과거 표를 검증하려면 각 표의 작성 버전을 사용한다.

## 전체 QA 독립 검토

~~~bash
z="$ARCHIVES/SYNC70-QA-private.zip"
q="$tmp/proof"
python3 scripts/archive-qa-evidence.py verify "$z"
python3 -m zipfile -e "$z" "$q"
(cd "$q" && sha256sum --quiet -c SHA256SUMS.txt && sha256sum -c checks/{desktop,tcp}-index-digest.txt)
for m in desktop tcp; do
  python3 "$x/audit-content-evidence.py" "$q" "$game" "$m" --verify-index "$q/checks/$m-index.json" | cmp - "$q/checks/$m-manifest.txt"
done
python3 "$x/check-watch-extras.py" "$q"
python3 "$x/export-expected-cases.py" "$tmp/reviewed.csv" --game "$game" --review-root "$q"
for m in expected reviewed; do cmp "$tmp/$m.csv" "$q/SYNC70-$m-cases.csv"; done
python3 scripts/compare-junit.py "$q/baseline" "$q/complete/regression-xml" --expect-baseline 660 | cmp - "$q/checks/junit.tsv"
python3 scripts/verify-ember-results.py "$q" "$tmp/rebuilt" --classpath "$CP"
~~~

`first-failures/`와 `complete/`를 구분한다. 저장 원본과 최초 재저장 차이는 `survey/`, 후속 행동은 `action70.tsv`, SYNC69 작성기 추가분은 `writer-m1/`에서 확인한다. 같은 입력 직전의 행동 대안은 `scripts/audit-guiding-light.py "$CP" "$q" "$tmp/ray" --revision 70`으로 검사한다. 근접 대안은 출력 경로를 새로 정하고 `--melee`를 추가한다.

## 별도 배치 진단

공개 게임 소스의 현재 규칙으로 한 번의 인접 교전과 전환 직후의 화면 복원을 검증한다. 아래 시드는 시험방 전용이다.

~~~bash
mkdir "$tmp/probes" "$tmp/phase"
javac --release 11 -cp "$CP" -d "$tmp/probes" scripts/verification/{EmberContact,EmberPageTransitions}.java
(
  cd core/src/main/assets
  pkg=com.shatteredpixel.shatteredpixeldungeon
  java -Xmx384m -cp "$tmp/probes:$CP" "$pkg.EmberContact" "$tmp/contact.tsv" 10000
  java -Xmx384m -cp "$tmp/probes:$CP" "$pkg.lan.EmberPageTransitions" "$tmp/phase"
)
python3 scripts/trace-staged-yog.py "$CP" 572 --orders --vault > "$tmp/vault.log"
~~~

## 우선순위

1. 도적의 굶주림 진입 이전에 보급과 합류를 함께 비교한다. 망토의 부분 충전 및 성서 잔량, 첫 관측 이후 강령술사와 DM100의 동시 유입을 기록한다.
2. 보스전에서 동료가 투사체를 막으면 시야, 비용, 실제 영수증을 함께 본다. 전직 가면의 일반 방 사용 권한과 추가 전직은 정책 결정을 분리한다.
3. 변환 물품의 장면 의존성, 선택형 주문의 실제 입력, 오래된 저장의 첫 행동 후 바닥 기억을 별도로 검증한다. 새 콘텐츠 근거는 399개 원본 경로에 합집합으로만 추가한다.

## 재개 파일 확인값

| 저장 | 원시 SHA-256 | 정규화 SHA-256 |
|---|---|---|
| veteran-front.bundle | `0cc21cc9e7f1e84eefc241b7ec07fea6e6b7b374751260f1e50bef937db5f05f` | `47456ef6f19d4d55ef46e2c968f76879c0e57f9cb6ef31eddf38a3e037fc3732` |
| high-eight.bundle | `814ee67fe6973fec4c576e242f2c29b3d6d911913a96fbf679b9ec33cf5d9af6` | `826c9b522360be58b7f7b19d562b14f8fae4a513f1d36d1420ed03dff3f3e218` |

전체 QA와 APK는 이번 Cloud의 남은 기본 디스크보다 커서 다운로드 폴더에서 임시 메모리 파일을 가리킨다. 인스턴스가 종료되기 전에 별도로 보관한다. 새 환경에서 같은 캠페인을 이어갈 때는 최소 ZIP이 필요하다.
