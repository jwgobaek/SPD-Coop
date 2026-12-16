# 비공개 캠페인 및 QA 재생

## SYNC63 감옥 재진입 재현

게임 `ebc177b2475bf8d66df9802a7a7cc0e65cef4066`과 도구 `0934301c6d784958e5975e71851ebb57adcc8329`를 구분한다. 정상 진행의 빠른 검증은 QA 복원 루트를 `QA`, 위 게임에서 만든 core 테스트 런타임 클래스 경로를 `CP`로 두고 저장소 루트에서 수행한다. 출력 파일은 새 임시 경로를 사용한다.

```bash
set -eu
out=$(mktemp -d)
python3 scripts/compare-play-experience.py "$CP" --seeds 1105 --policies last \
  --front ROGUE --partner CLERIC --resume-game "$QA/campaign/normal-1105-depth3.bundle" \
  --replay-inputs "$QA/checks/bound/requests.tsv" --budget 1737 --save-game "$out/prison.bundle"
python3 scripts/check-campaign-continuity.py "$CP" \
  "$QA/campaign/normal-1105-depth3.bundle" "$QA/checks/continuous.tsv" "$out/diagnostic"
```

첫 명령은 3층부터 6층까지 확정·거부가 기록된 원장을 변경 없이 검사한다. 두 번째는 여러 시작점의 선택 번호를 하나의 연결에서 재구성하는 별도 진단이다. 좌석·차례·행동·목적지와 영수증은 같아야 한다. 자기 화면에서 해당 칸의 맨 위 물품과 유일한 망토·성서만 다시 선택한다. 이후 기존 검사기를 별도 JVM에서 다시 실행한다. 최초 생성된 6층의 바이트 동일성을 전제하지 않는다. 이미 생성된 6층에서 이어가려면 `campaign/prison-nearest.bundle`을 사용한다.

각 구간의 과거 안내기 재생에는 `checks/guides.tsv`의 matching_guide 열을 사용한다. 당시 기록 시점의 HEAD와 실제 소스가 다른 경우가 있어 `checks/guide.py`가 세 파일의 해시를 직접 대조한다. 해당 도구 버전의 별도 작업 트리에서 `scripts/campaign-checkpoint.py replay "$CP" <부모> <경로 디렉터리> <새 출력> --prefix <요청 수>`를 사용한다. prefix는 구간 처음부터 포함할 요청 개수다. 전체 구간의 정규화 해시까지 검사할 때는 prefix를 생략한다. 생성 차이가 났던 survey-nearest의 전체 비교는 실패 자료에 포함했다.

QA 원본을 먼저 검증하고 결과 생성 스크립트는 별도 사본에서 실행한다. `checks/identities.py`는 양쪽 XML을, `checks/index63.py <루트> 20`은 작성기·손상 대조를 검사한다. `checks/paths.py`는 공개 관측의 통계를 만들고 `checks/campaign63.py`는 저장과 원장 해시를 대조한다. 기준 증거를 바꾸지 않고 인덱스를 검증하려면 다음을 사용한다.

```bash
(cd "$QA" && sha256sum --check --quiet SHA256SUMS.txt && sha256sum -c checks/*-index-digest.txt)
for suite in desktop tcp; do
  python3 scripts/audit-content-evidence.py "$QA" ebc177b2475bf8d66df9802a7a7cc0e65cef4066 "$suite" \
    --verify-index "$QA/checks/$suite-index.json" > "$out/$suite.txt"
  cmp "$out/$suite.txt" "$QA/checks/$suite-manifest.txt"
done
```

`AllyProjectionComparison`과 `FieldSpellBoundaries`는 scripts/verification의 별도 진단이다. 전자는 VaultPublicRoute, ExperienceProgress와 함께 컴파일한다. 각각 lan 및 items.spells 패키지에서 JUnitCore로 실행한다. 후자의 충전 단계 검사는 WildEnergy의 무작위 발사를 실행하지 않는다. 일반 방 검증과 구분한다.

## SYNC58 재현

게임·시험 클래스 경로 CP58은 `b410a57a5f1f45ee1a2fa0b0372777082074dcb6`에서
별도로 빌드한다. 검증 스크립트는 `a9cbcda76678bb3ecbf11169f4c5bb70a89e10be`
기준이다. escort 비교에는 `ae64c80143abaaf971e5ee18523de1fc47334a4b`를 사용했다.
두 안내기의 소스 해시가 다르므로 각 manifest의 해당 커밋에서만 재생한다.
Desktop 시험 진입점 수정은 `4ede59a8843c3f175a69fd8929f27af42aac8a10`에 있다.
원본 QA를 수정하지 않도록 OUT 아래에 새 경로를 사용한다.
이전 세대 21–30은 아래 SYNC57 방식으로 준비한 실제 저장을 각각 새 JVM에서 읽는다.

```bash
mkdir -p "$OUT/probes" "$OUT/bundles"
PK=com.shatteredpixel.shatteredpixeldungeon
javac --release 11 -cp "$CP58" -d "$OUT/probes" scripts/verification/{Fuse31Evidence,FuseBindingChecks,DartBranches,DartLoadouts,BombFundingComparison,ArtifactEquipComparison,RoseTransferBoundary,UpperMissileComparison}.java
(
  cd core/src/main/assets
  for mode in write read; do
    java -cp "$OUT/probes:$CP58" "$PK.Fuse31Evidence" "$mode" "$OUT/bundles"
  done
  java -cp "$OUT/probes:$CP58" "$PK.FuseBindingChecks" "$OUT/bundles"
  for probe in DartBranches DartLoadouts BombFundingComparison ArtifactEquipComparison RoseTransferBoundary UpperMissileComparison; do
    java -cp "$OUT/probes:$CP58" "$PK.$probe"
  done
)
for suite in fuse more-darts stances upper armband darts passage transmutation reading; do
  python3 scripts/verify-prison-content-recovery.py "--$suite" --evidence-dir "$OUT/$suite" "$CP58"
done
```

`31-*.bundle`과 옆의 `.bundle.txt`는 한 쌍이다. 이후 엔진에서 31을 이행할
때는 위 게임 커밋으로 쓴 원본을 보존하고 새 클래스 경로의 read만 실행한다.
캠페인은 `campaign/seen-176.bundle`과 각 기록의 `inputs.tsv`, `manifest.json`을
함께 사용한다. `--adjacent-exit`은 직접 본 출구의 인접 칸을 목적지로 삼는
별도 안내 옵션이다. 캠페인 재생과 배치형 승리는 별도로 집계한다.

## SYNC57 재현 환경

게임과 시험 클래스는 `599038b323aefd775d4168da324aa9acce10289d`에서 빌드한다.
추가 격리 시험과 안내기는 `0d7ef5d29df5619bfe852cd6e5f25dd03f56802d`를 사용한다.
이전 작성기들은 각각 별도 체크아웃과 클래스 경로에서 실행한다.
CP56은 `79d8e769b19b53360c11de305b2461cfb9f758de`의 실제 시험 클래스 경로이고
CP57은 새 게임의 경로다. 스키마 30 시험의 첫 단계는 이전 작성기로만 실행한다.
모든 경로는 절대 경로로 설정하고 새 출력 폴더를 지정한다.

```bash
mkdir -p "$OUT/old" "$OUT/new" "$OUT/bundles"
PK=com.shatteredpixel.shatteredpixeldungeon
javac --release 11 -cp "$CP56" -d "$OUT/old" scripts/verification/Passage30Writer.java
(cd "$SRC56/core/src/main/assets" && java -cp "$OUT/old:$CP56" "$PK.Passage30Writer" "$OUT/bundles")
javac --release 11 -cp "$CP57" -d "$OUT/new" scripts/verification/{Passage30Reader,ShopStockComparison,ArtifactOutcomeComparison,BombHeapComparison}.java
(
  set -e
  cd core/src/main/assets
  for stage in pending declined withdrawn; do
    for seat in 0 1; do
      java -cp "$OUT/new:$CP57" "$PK.Passage30Reader" "$stage" "$seat" "$OUT/bundles/30-$stage-$seat.bundle"
    done
  done
  for test in ShopStockComparison ArtifactOutcomeComparison BombHeapComparison; do
    java -cp "$OUT/new:$CP57" "$PK.$test"
  done
)
for suite in armband darts; do
  python3 scripts/verify-prison-content-recovery.py "$CP57" "--$suite" --evidence-dir "$OUT/$suite"
done
```

Desktop의 입력 모음은 `scripts/verify-rose-guest-ui.py --armband`에 정의했다.
방장은 같은 기능명 뒤에 `-input`을 붙여 CoopRenderSmoke에 전달한다.
캠페인에서 `--sewer-rally meet`는 각자 지도에서 입구를 찾는다.
`--sewer-rally cover`는 합류 후 동료가 직접 보이고 적이 없는 경우에만 동행을 추가한다.
이전 입력에서 합류 지점을 얻는 시험은 `4c3652e38f27f9f0675c23b12fe72aaa0b8cff68`의
`--sewer-rally recall`이다. `campaign/crab-218.bundle` 옆에 대응하는
`crab-218.manifest.json`과 `crab-218.history/`의 `manifest.json`, `inputs.tsv`,
`public.log`가 필요하다. 부모와 원본 공개 기록의 해시를 대조하고 입력 218 이전의
마지막 직접 관측만 좌석별로 사용한다. 재생은 보존한 입력만 사용한다.

```bash
python3 scripts/campaign-checkpoint.py replay "$CP57" "$QA/campaign/crab-218.bundle" \
  "$QA/campaign/recall" "$OUT/seen-176.bundle" --prefix 176
```

시간 정지와 장미의 추가 격리 시험은 `403aff5bad05133c8148b6018625dc549f653ec3`에 기록한
`scripts/verification/`의 `ClockTravelComparison.java`, `RoseTransferBoundary.java`를
CP57로 컴파일한 뒤 위의 격리 비교와
동일하게 실행한다. Desktop은 같은 커밋의 `CoopRenderSmoke.java`를 별도 폴더에 컴파일해
기존 Desktop 시험 클래스 경로보다 앞에 둔다. 원본 앱을 다시 빌드할 필요가 없다.
`checks/probe-hashes.txt`와 시험 도구 원본을 대조한다.

과거 901요청은 당시의 `9f8a70f` 엔진과 당시 안내기 해시로 검증한다.
원시 입력과 생성한 시험 저장은 비공개 QA에만 보관한다.

## SYNC56 읽기와 귀환 재현

`scripts/archive-qa-evidence.py verify`로 ZIP을 검사한다. 압축을 푼 비공개 디렉터리를 TRIAL로,
비어 있는 출력 디렉터리를 RESULT_DIR로 지정한다. 기존 방장이나 손님의 자격 파일은 사용하지 않는다.
아래 별도 엔진 시험에는 `9f8a70f53acab436b62bc2f70d4be094c633c27a`를 사용했다.
앞선 실패 빌드는 `7840f0f`다. 계단 표시 수정과 최종 APK는
`79d8e769b19b53360c11de305b2461cfb9f758de`에 대응한다. 보존한 `game-junit`과
`hud-junit`은 각각 두 성공 빌드의 결과다. `build/screen-hud56.sh`는 실행 당시의
경로와 전용 시험 환경을 전제로 한다. 두 Desktop 실행의 판정과 게임 화면 목록은
`python3 "$TRIAL/checks/ui-matrix.py" "$TRIAL"`로 대조한다.
각 커밋을 서로 다른 디렉터리에서 새로 컴파일한다. `cp_game`과 `cp55`는 각각 게임과
기준 `9d5cdac`의 core 시험 런타임 전체 경로다. 기준 회귀와 새 회귀는 모두
`-XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1` 및 단일 Gradle worker를 썼다.

```sh
python3 scripts/trace-city-save.py "$cp_game" > "$RESULT_DIR/trace.log"
python3 "$TRIAL/checks/trace-metrics.py" "$RESULT_DIR/trace.log"
python3 scripts/verify-prison-content-recovery.py "$cp_game" --passage --evidence-dir "$RESULT_DIR/passage"
python3 scripts/verify-prison-content-recovery.py "$cp_game" --transmutation --evidence-dir "$RESULT_DIR/morph"
python3 scripts/verify-prison-content-recovery.py "$cp_game" --reading --evidence-dir "$RESULT_DIR/reading"
python3 scripts/trace-staged-yog.py "$cp_game" 580
```

`Reading29Writer.java`는 기준 게임의 `cp55`에 대해서만 별도 컴파일한다. 새 디렉터리에
7개 상태를 두 역할로 기록한다. `Reading29Reader.java`는 게임 빌드 쪽에서 컴파일하고
각 파일마다 새 프로세스로 읽는다. 이전 21–28은 동봉된 작성기 표본으로 검증한다.
`build/old56.sh`와 `build/migrate56.sh`는 당시 환경에 대한 실행 예다.
`scripts/trace-cave-cloud.py "$cp_game" --shock-only --initial 169132984724103`은 진단용
임시 클래스에만 시험 고정을 풀어, 다섯 번째 대기 시점의 이전 단언 실패를 의도적으로 재현한다.

**정상 캠페인**에서는 3층 생존 저장이 `campaign/last-pair.bundle`이다.
`yield`와 `next`를 녹화한 당시 엔진은 7840f0f이며, 수정 중이던 안내기 세 파일의 실제 해시는
`guides/9f8a70f`와 같다. 당시 HEAD만으로 재생하지 않는다. `next`의 새 JVM 재생은
정규화 불일치의 최초 증거다. 그 입력 901개와 같은 `ordered`는 9f8a70f 게임과
동일 리비전 안내기로 검증한다. 이 체크포인트가 4층의 공통 부모다.

```sh
python3 scripts/campaign-checkpoint.py replay "$cp_game" \
  "$TRIAL/campaign/yield/checkpoint.bundle" "$TRIAL/campaign/ordered" "$RESULT_DIR/arrival.bundle"
```

이 명령은 9f8a70f 소스 트리에서 실행한다. 다음 명령은 안내기만 `62030be`인 트리에서
실행한다. 엔진은 동일한 `cp_game`을 쓴다. 압축 파일 해시와 정규화 해시는 별도로 대조한다.

```sh
python3 scripts/campaign-checkpoint.py replay "$cp_game" \
  "$TRIAL/campaign/ordered/checkpoint.bundle" "$TRIAL/campaign/crab" "$RESULT_DIR/pre-contact.bundle" --prefix 218
```

## SYNC55 실제 독자·전송·정상 시작 재생

`scripts/archive-qa-evidence.py verify`로 비공개 ZIP을 검사하고 빈 비공개 폴더에 풀어 TRIAL로 지정한다. 재생은 캠페인 엔진 `aea5c2b25819548069ea0fdcbe93875590ea6afd`의 주·시험 클래스와 당시 안내기 소스를 사용한다. `continuation`과 `withdraw`의 부모는 둘 다 `campaign/1105/replay.bundle`이다. 시드에서 처음 생성한 `final.bundle`, 다른 901입력 표본 또는 SYNC54 감옥 저장을 부모로 바꾸지 않는다. `withdraw`는 아카이브의 `guides/withdraw`에서 manifest와 해시가 같은 소스를 사용한다. 새 체크아웃에서 명령을 실행하고 결과를 보존 디렉터리 밖의 새 경로에 쓴다.

```sh
python3 scripts/campaign-checkpoint.py replay "$cp_campaign" \
  "$TRIAL/campaign/1105/replay.bundle" "$TRIAL/campaign/continuation" \
  "$RESULT_DIR/pair.bundle" --prefix 918
```

마지막 양쪽 생존은 3층 Turn 1800, HP 25/2다. 12,018바이트 파일의 SHA-256은 `6b9a7f01aae4c1c8f361b3ecb21922ea34a9f7040bb2010e568c29c7bae15e78`, 정규화 값은 `9066463fe7fc9d66546de993fb95f227aaeab7d65cd96a4a48310ef331dc9f60`이다. 첫 생성과 시드 재생에서 영수증은 일치해도 저장의 난수 상태와 투척물 세트 ID 차이가 있었다. 고정 부모 이후의 재생과 구분한다.

새 게임 검증은 `7d33ad0f9ab6a79ab4d20476293dbf42510037c5`로 별도 컴파일한 core 시험 런타임을 사용한다. 검증용 Java 파일은 별도 임시 폴더로 컴파일한다. 저장 이행은 SYNC54 `a8945fc`의 주·시험 클래스에 `PreviousReadingWriter`를 연결해 생성한 `migration/21-0.bundle`부터 `28-1.bundle`까지를 한 파일마다 새로운 `ArchivedGrowthReader` 프로세스로 읽는다.

```sh
python3 scripts/verify-prison-content-recovery.py "$cp_game" --reading \
  --evidence-dir "$RESULT_DIR/reading"
python3 scripts/trace-staged-yog.py "$cp_game" 580 580 580
```

첫 명령은 각 단계에 독립 호스트와 실제 좌석 두 개를 사용한다. commit과 read에서 공개 명령 본문, 원래 영수증과 HEAD·버전을 비교한다. 두 번째 명령은 별도 임시 클래스에서 25층 영웅 피해 직전·직후 HP와 원인 클래스를 출력한다. 게임 배포본에 진단 출력을 추가하지 않는다. 최초 시드 580 사망은 `checks/last-routes.log`에 남았다.

## SYNC54 감옥 재생과 확정 영수증

게임 엔진은 `c2869aef5eb4b6015ec0b50fa759899e28cbef99`다. 새 JVM에서 `campaign/snapshot-corridor`의 입력을 재생할 때는 `campaign/shop-history-before-366.bundle`을, `campaign/partner-hold`에는 `campaign/sync51-before-swarm.bundle`을 부모로 사용한다. 후자는 366 이전부터 공개 관측을 순서대로 쌓는다. 각 manifest의 guide_commit과 입력 파일 해시를 확인한다. 다른 부모와 전략 사이에서 prefix를 교환할 수 없다.

```sh
python3 scripts/campaign-checkpoint.py replay "$cp_runtime" \
  "$TRIAL/campaign/shop-history-before-366.bundle" "$TRIAL/campaign/snapshot-corridor" \
  "$RESULT_DIR/replayed.bundle"
python3 scripts/verify-prison-content-recovery.py "$cp_runtime" --spellbook \
  --evidence-dir "$RESULT_DIR/new-receipts"
```

재생 결과의 LAST_BOTH_ALIVE_PREFIX는 입력을 모두 대조한 뒤 보고하는 마지막 양쪽 생존 입력 수다. 해당 값으로 `--prefix`를 주어 그때의 번들을 다시 만든다. 증거 디렉터리는 새 경로를 사용한다. 호스트 종료 직후와 두 좌석 재인증·후속 행동 뒤 각 HEAD, State Version, 요청 본문과 영수증만 내보낸다.

## SYNC53 감옥 부모와 재생

SPD-Coop-rose-outfit/campaign 아래의 sync51-before-swarm.bundle이 부모다. entrance-rally의 inputs.tsv와 manifest.json을 사용해 prefix 24 또는 103을, partner-cover의 입력으로 prefix 241 또는 329를, full-history-shop의 입력으로 prefix 294, 366 또는 390을 새 JVM에서 재생한다. 게임 커밋 be80b654b의 클래스패스와 실행 당시 안내기 소스 해시를 사용한다. [SYNC53 실행 기록](rose-outfit-results.md)

필요한 자료는 두 비공개 아카이브, 해당 SHA-256, 게임·안내기 리비전, JDK 및 프로젝트의 Gradle 의존성이다. 새 환경에서 두 아카이브를 먼저 읽어 모든 멤버를 확인한다. 개인 방 데이터나 인증 및 서명 비밀은 필요하지 않다.

```sh
python3 scripts/archive-qa-evidence.py verify "$BASELINE_ARCHIVE"
python3 scripts/archive-qa-evidence.py verify "$TRIAL_ARCHIVE"
```

보관 목록의 파일명·종류를 확인하고 두 자료를 서로 다른 빈 비공개 디렉터리에 풀어 BASE와 TRIAL로 지정한다. 아래 예시는 게임·안내기 버전이 같은 434입력 표본이다. 최근 도구 체크아웃과 당시 엔진 체크아웃은 각자 보존한다. QA_ENGINE·RESULT_DIR는 새 경로다. 재생에는 부모 번들과 입력 목록이 필요하며 결과 번들을 부모로 사용하면 검사가 실패한다.

```sh
tools_dir=$(pwd)
git worktree add --detach "$QA_ENGINE" bc8b917386d7ac06d0f177cfbbbfbc33fb937cbc
cd "$QA_ENGINE"
cp_runtime=$(./gradlew -q -I "$tools_dir/scripts/test-classpath.gradle" :core:coopTestClasspath | tail -1)
mkdir -m 700 "$RESULT_DIR"
python3 scripts/campaign-checkpoint.py replay "$cp_runtime" \
  "$BASE/campaign/normal-1105-depth6.bundle" "$TRIAL/campaign/stable-shop434" \
  "$RESULT_DIR/replayed.bundle"
sha256sum "$RESULT_DIR/replayed.bundle" "$TRIAL/campaign/stable-shop434/checkpoint.bundle"
```

재생 도구는 고정 버전의 안내기와 원본 엔진을 사용한다. 압축된 바이트까지 검증하려면 두 sha256sum 결과를 비교한다. 아카이브의 434입력 원본과 같은 컴파일 경로의 새 JVM 재생은 모두 `222a4b95e7a89c6bc44a78afd3891c5670cef5709f7f99ea1e70e0cfd574fb4f`였다. 위 명령을 별도 worktree와 Gradle 클래스 경로에서 실제 실행하면 434개 영수증과 정규화 SHA-256 `e25c25d1d61b826c366a0c42ef5b758d24da2a7076b42f73949a19875ca59443`이 재현됐다. 이때 파일 자체는 22,001바이트, SHA-256 `3fd6a85052a86f8b77ff7ee4b9a20237b00d526bcdee6295297c48851c92e84c`였다. 첫 차이는 schedule JSON 객체의 키 순서였다. 원래 파일의 바이트 복구에는 해시를 검증한 아카이브 멤버를 사용한다. 성직자 구입 분기는 같은 부모와 `campaign/cleric-recovery` 입력에서 `--prefix 141`로 복원한다. 기록기 `record`는 새 디렉터리에 원본 시드, 역할, 정책, 게임·안내기 커밋, 안내기 소스 해시, 입력/영수증, 파일·정규화 해시를 남긴다. 이전 실행에서 정확한 입력이나 생성 빌드가 빠진 자료는 이력에 그 한계를 함께 기록한다.

현 엔진의 회귀에는 새 체크아웃에서 주 소스와 모든 시험을 컴파일한다. JUnit XML은 실제 전체 실행에서 수집한다. 별도 검증 도구는 아래처럼 임시 클래스 디렉터리로 컴파일한다. READERS는 새 디렉터리, TRIAL은 앞에서 해제한 비공개 QA 자료 디렉터리다.

```sh
cd "$tools_dir"
cp_runtime=$(./gradlew -q -I scripts/test-classpath.gradle :core:coopTestClasspath | tail -1)
python3 scripts/verify-prison-content-recovery.py "$cp_runtime"
mkdir -m 700 "$READERS"
javac -cp "$cp_runtime" -d "$READERS" scripts/verification/{ArchivedGrowthReader,DeathlessMigration}.java
cd core/src/main/assets
for schema in {21..28}; do
  for seat in 0 1; do
    java -cp "$READERS:$cp_runtime" com.shatteredpixel.shatteredpixeldungeon.ArchivedGrowthReader \
      "$schema" "$seat" "$TRIAL/cloud/previous-writers/schema-$schema-seat-$seat.bundle"
  done
done
```

Cloud 빌드 이후 인스턴스 교체를 거친 비공개 저장소 복원은 승인된 별도 목적지가 준비됐을 때 같은 절차로 확인한다.
