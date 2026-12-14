# 비공개 캠페인 및 QA 재생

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
