# SYNC58 바닥 폭탄, 다트, 무기 변환

게임과 전체 JUnit의 커밋은 `b410a57a5f1f45ee1a2fa0b0372777082074dcb6`이다.
원격 기준은 SYNC57 `cfd4ec8fc11c027ad6defd7171260ca72bdaf3e4`였다.
[검증 재현](replay-private-qa.md) · [이전 저장 규격](save-format.md) · [기존 공개 필드](state-sync.md)

## SYNC58 저장과 전송 규격

기폭 시계를 기록하는 방은 저장 번호 31을 사용한다. 이전 1–30의 실제 번호를
`fuse_schema`에 둔다. 기존 귀환과 읽기 단계의 내부 형식을 유지했다.
`fuse_trial`은 격리 방 표시다. `floor_schema` 1–15 및 LAN v1도 유지한다.

- 물품에 저장된 원본 `fuse`가 실제 시계다. `coop_caster`는 실제 투척자의 Actor ID이며
  환경은 0이다. `items.f<칸>_<순번>.armed`에는 `actor`, `item`, `owner`, `caster`,
  `path`, `depth`, `branch`, `time`을 둔다. 원본 물품 및 스케줄과 교차 검사한다.
  협동에서는 단일 물품을 읽는 도중 시계를 등록하지 않는다. 현재층만 장부 대조 후 등록한다.
  Noisemaker의 `triggered`와 `left`, ArcaneBomb의 별도 Fuse 클래스를 구분한다.
- 개인 스냅샷의 `DART` 스택 `family`에 `rotdart`, `healingdart`, `adrenalinedart`,
  `cleansingdart`, `holydart` 접두어를 추가했다. 기존 32자리 참조는 그대로 쓴다.
  `TIP_DART`, `TIP_ALL`의 순번은 해당 좌석의 같은 버전 소지품에서만 해석한다.
  자기 칸의 `WEAPON_ABILITY`로 SwordDance와 Guard를 사용한다.
- 자기 일반 폭탄의 `trialthrow<공개 ID>=1`은 격리 메뉴의 `THROW` 표시다.
  내부 물리 ID, 시계 원장과 휴면층은 사용자 요청에 담지 않는다. 대상, 소유권과
  활성 상태는 호스트가 다시 확인한다. 세대 4 MiB, 휴면층당 1,500,000 UTF-8바이트
  상한을 유지했다.

## 바닥의 실제 물품과 시계

SYNC57의 단일 물품 복원은 작동 중인 시계를 방 전체 예상 Actor에 연결하지 못했다.
`BombHeapComparison`의 같은 두 역할에서 이제 방 전체를 저장하고 복원했다.
지연 2의 원래 시계가 연쇄 폭발을 일으켰다. 쥐 HP는 200에서 각각 183, 185가 됐다.
문과 바닥 물품도 검사했다. 새 동료 피해 정책이 필요한 투척은 격리 방에서만 실행했다.

1. 호스트는 소유 스택에서 분리한 물품의 투척자와 물리 ID를 기록한다.
   `CoopFuses`가 실제 HEAP에 남은 한 물품과 그 물품의 원본 Fuse만 허용한다.
   방의 나머지 Actor 집합 비교와 스케줄 검사는 그대로 실행한다.
2. 시계가 등록되기 전 원본 시계와 장부를 대조한다. 보통 계단과 광산 분기에서
   출발층을 떠난 동안 그 층의 시계는 활성 집합에 없었다. 복귀하면 같은 ID로
   한 번 나타났다. 냉기, 회수, 직접 소화, 예정 폭발과 연쇄 폭발을 구분했다.
3. 연쇄의 최초·직전 물품 ID와 공격 원인을 구분했다. 다른 영웅이 던진 두 번째
   폭탄은 그 투척자 ID를 유지했다. 상대 차례에 최초 폭탄이 연쇄로 쥐를 처치했을 때
   최초 원인의 경험치만 올랐다. 외부 열로 발생한 폭발은 행동 중인 좌석으로
   돌리지 않았다. 모든 후속 화염·가스·지형 사망과 전리품 조합까지 확인하지는 않았다.
4. `Fuse31Evidence`가 양쪽의 점화, 소화, 연쇄, 휴면, 복귀 표본을 썼다.
   다른 JVM에서 열어 후속 입력까지 10/10을 확인했다. 이는 신구 버전 이행과 별도다.
   `FuseBindingChecks`는 활성·휴면 원본 네 개를 매번 다시 읽었다.
   Actor·물품 ID 충돌, 층, 분기, 상대 시전자, 점화 누락, 수량, Heap 종류,
   연결 누락, 음수 시간의 조작본을 40/40 거부했다. 원본 4/4는 다시 저장됐다.
   `FuseTest`는 별도로 분리된 시계, 제거된 시계, 잘못된 경로와 스케줄도 검사했다.

## 강화 폭탄과 연금술의 격리 시험

| 원본 비용 | 일반 폭탄에 더한 원본 재료와 결과 |
|---|---|
| 0 | Frost → FrostBomb, MirrorImage → WoollyBomb |
| 1 | LiquidFlame → Firebomb, Rage → Noisemaker |
| 2 | Invisibility → SmokeBomb, Recharging → FlashBangBomb |
| 3 | Healing → RegrowthBomb, RemoveCurse → HolyBomb |
| 6 | GooBlob → ArcaneBomb, MetalShard → ShrapnelBomb |

`EnhancedBombTest`는 두 좌석에서 원본 `Bomb.EnhanceBomb`에 물품을 건네고
결과의 시계와 물리 ID를 복원한 뒤 실제 작동과 소멸 후 저장을 확인했다.
냉기, 화염, 마비, 연막, 양, 식생과 피해를 구분한다. Noisemaker는 발동 이후
남은 카운터와 소화 제한을 별도로 검사했다. 모든 종의 특수 대상과 연쇄 조합을
망라하지 않았다.

`BombFundingComparison`은 동일한 원본 레시피와 기존 결제·수령 함수를 격리 호출했다.
두 좌석 × 10종 × 솥·휴대 도구 40건에서 실물 재료 두 스택이 각각 2→1이 됐다.
솥은 공유 에너지에서 비용을 전액 지불했다. 도구는 개인 잔액 2를 먼저 썼고
비용 6일 때 공유 6→2, 개인 2→0이었다. 휴대 사례에서는 가방을 채우고
자기 발밑으로 떨어진 결과의 ID와 상대 습득 제한을 복원했다. 일반 방의 제작 메뉴,
권위 조합 요청, 강화 폭탄 투척과 동료 피해 정책은 열지 않았다.

## 특수 다트

| 씨앗 | 원본 다트 | 실제 확인한 효과 | 일반 방 범위 |
|---|---|---|---|
| Icecap | Chilling | 냉기, ChargedShot | 적 대상 |
| Earthroot | Paralytic | 마비 | 적 대상 |
| Stormvine | Shocking | 전기 피해 | 적 대상 |
| Blindweed | Blinding | 실명 | 적 대상 |
| Sorrowmoss | Poison | 독 | 적 대상 |
| Rotberry | Rot | 원래 투척자의 부식, 고정 5회 | 적 대상 |
| Sungrass | Healing | 독 제거와 회복, 적에게도 적용 | 일반 적 투척, ChargedShot 거부 |
| Swiftthistle | Adrenaline | 적 불구, 아군 몬스터 가속 | 일반 적 투척, ChargedShot 거부 |
| Mageroyal | Cleansing | 적의 긍정 효과 제거, 아군 몬스터 정화 | 일반 적 투척, ChargedShot 거부 |
| Starflower | Holy | 일반 적 축복, 해골 추가 피해 | 일반 적 투척, ChargedShot 거부 |
| Firebloom | Incendiary | 명중 시 발화 | 격리 |
| Fadeleaf | Displacing | 실제 적 이동과 착지 | 격리 |

`TippedDartUseTest`는 자기 물품으로 직접 제작한다. 기존 한 개·두 개, 홀수 전량,
가방 초과를 공통 경로에서 확인한다. 공유 에너지와 도구 충전을 쓰지 않는다.
추가 다섯 종류는 실제 적 명중과 Focus 회피, 마모, 꽂힌 물품, 사망 뒤 회수와
상대 습득 차단을 검사한다. 일반 다트가 되는 경우 물리 ID를 이어받는다.
소이와 변위는 원본 재료 소비와 명중 함수를 시험에서만 호출했다.
빈칸 점화, 이동 함정, 자연 퀘스트 중 Rotberry 소비까지 전수 검증하지 않았다.

`DartBranches`는 타락한 아군 몬스터의 네 가지 원본 proc와 해골의 추가 피해,
소이·변위 빗나감과 복원을 검사했다. 실제 협동 플레이어를 대상으로 열지 않았다.
`DartLoadouts`는 양쪽에서 내구도 특성 3과 명사수 반지 +1을 함께 착용했다.
새 다섯 종류 중 네 종류는 내구도 83.33234가 남았고 Rot는 80이 남았다.
ChargedShot 상태에서 지원 효과 네 종류를 거부해도 차례, 다트 수량과 충전 효과가 유지됐다.
Rot 명중 뒤 원래 시전자와 부식이 복원됐다. Adrenaline을 던져 석궁의 Blocking과
SHARED_ENCHANTMENT 3의 영혼의 활 Blocking을 별도 표본으로 발동했다.
실제 공격자만 보호막 2를 받았다. 모든 다트의 장비 조합을 검사한 것은 아니다.

## 상위 변환과 결투가

- `WeaponFamilyTest`는 3·4·5티어 근접 무기의 양의 가중치 결과 6·7·7종을
  두 역할에서 관측했다. 시드별 한 번의 원본 추첨, 착용 슬롯, 강화, 속도 증강,
  Blocking, ID, 소유권, 복원과 실제 일반 타격을 검사했다. 기습 불가인 철퇴
  Flail은 빗나가면 별도 실제 공격을 사용했다. 모든 새 결과에 대해 보조 슬롯,
  퀵슬롯과 저주 조합을 전수 검사하지 않았다.
- Scimitar의 SwordDance와 Greatshield의 Guard를 추가했다. 자기 칸에 사용하고
  착용자의 원본 충전과 효과를 검사한다. 기존 Heavy Blow의 Daze와 Spike의 사거리,
  제한된 밀치기 회귀를 유지했다.
- `UpperMissileComparison`은 2–5티어 각 세 종류의 원본 세트 교체와 소유자별
  추적기, 수량·내구도·ID 복원을 비교했다. 수리검의 즉시 투척, 부메랑의 귀환,
  ForceCube의 범위 등 전체 특수 사용이 남아 있어 일반 변환에서 제외한다.
- `ArtifactEquipComparison`은 허용 목록 아래의 실물 교체 함수를 격리 호출해
  감정한 실물 주문서와 비착용 소스를 소모하고 읽기 시간 1을 확인했다.
  11종 모두 소유자 가방에 들어갔다. 10종은 실제 장착·복원·해제를 통과했다.
  SkeletonKey는 OTHER로 투영되고 장착이 거부된다. 결과 풀을 줄이거나 다시
  추첨하지 않는다. 일반 유물 변환과 모든 null 반환 경로는 미완료다.
- `RoseTransferBoundary`는 활성·보관 중 거부, 실제 사망 뒤 하위 장비 반환,
  장미 ID와 소환자 ID가 남은 휴면 레코드의 거부를 검사했다. 정상 이동 시
  유령을 동반하므로 잔류 레코드는 실제 유령 번들로 구성한 격리 경계다.
  자연 캠페인에서 유령을 남긴 사례로 세지 않는다.

## 콘텐츠 장부

[기존 원본 장부](stasis-warp-content.tsv)는 그대로 유지했다. 기존 `native_use` 164행과
이번에 처음 확인한 아래 26종의 합집합은 190/399행이다. 아래 표는 새 사용 근거만 기록하며
과거 항목의 판정을 변경하지 않는다.
새 다트 7, 강화 폭탄 10, 상위 근접 무기 9행을 더했다. 격리 사용과 일반 적 대상 사용을
구분하며 기존 VERIFIED/PARTIAL 95행과 합산하지 않는다. 기존 Android 열은 유지했다.
유물 장착 가능성이나 상위 투척물의 변환만 확인한 경우 새 사용으로 세지 않았다.

| 새 원본 클래스 | 확인한 사용 경로 |
|---|---|
| `ArcaneBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `Firebomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `FlashBangBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `FrostBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `HolyBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `Noisemaker` | ISOLATED_RECIPE+FUSE+DETONATE |
| `RegrowthBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `ShrapnelBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `SmokeBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `WoollyBomb` | ISOLATED_RECIPE+FUSE+DETONATE |
| `Flail` | MELEE+TRANSMUTED |
| `Gauntlet` | MELEE+TRANSMUTED |
| `Greataxe` | MELEE+TRANSMUTED |
| `Greatshield` | MELEE+GUARD |
| `Katana` | MELEE+TRANSMUTED |
| `RunicBlade` | MELEE+TRANSMUTED |
| `Sai` | MELEE+TRANSMUTED |
| `Scimitar` | MELEE+SWORD_DANCE |
| `Whip` | MELEE+TRANSMUTED |
| `AdrenalineDart` | TIP+CRIPPLE+WEAR |
| `CleansingDart` | TIP+DISPEL+WEAR |
| `DisplacingDart` | ISOLATED_TIP+DISPLACE |
| `HealingDart` | TIP+CURE_HEAL+WEAR |
| `HolyDart` | TIP+BLESS+WEAR |
| `IncendiaryDart` | ISOLATED_TIP+BURN |
| `RotDart` | TIP+CORROSION+WEAR |

## 운영 범위

개인 기억과 갑옷 형상을 추가하지 않았다. Trinity는 Body 5/48, Mind 11/41,
Spirit 9/24, 합계 25/113이다. 일반 방은 BOOK_ADD만 허용하고 시험방 READ 및
통로 동의·철회·거절·종료 규칙은 분리한다. 실물 통로, 동료 피해, 부식 지팡이,
위험 물약 네 종류, 시간 정지, 공유 상점 절도는 확대하지 않았다.
`ClockTravelComparison`과 `ShopStockComparison`은 격리 검증이다.
공유 상점의 독립 TCP 구매·절도 경쟁은 미실시다. 마지막 타격 경험치, 가면·왕관 OFF,
두 도적의 비축 식량 제한, 부활 공식과 단일 Actor 스케줄러를 유지한다.

## 정상 캠페인 1105

SYNC57의 저장 두 개를 실물로 대조했다. 입력 원장은 0부터 세며 턴과 구분한다.

| 부모 | 바이트 | 실제 SHA-256 | 정규화 SHA-256 |
|---|---:|---|---|
| seen-176 | 14,597 | `06ae4a6026df8f0d6b37f97b64856e5dbe0c22c4599e9d22275f802d67996087` | `b7b1447a58f92468c488b90140fb2acf77af6f32abab4e1fd73751d9a73974d6` |
| seen-199 | 14,950 | `4697aec59e9e8edf1ed4e9a797fe25006227351e3e958b13427eae7e6f3c527e` | `84882ecd63792b912d0abbb38c5f07e8ac189cafd0406dadffb4432404e968f8` |

재개한 부모는 4층 Turn 3289, HP 24/7인 seen-176이다. 기존 월드와 각자 탐험 기억은
저장 그대로 썼고 안내기의 관측 이력은 새로 시작했다. HP, 위치, 장비, 보상과 세계 RNG를
설정하지 않았다. 두 좌석 사이에 출구나 숨은 위치를 전달하지 않았다.

| 경로 | 요청 / 확정 | 방장·게스트 고유 이동 칸 | 실제 주요 행동 | 결과 |
|---|---|---|---|---|
| approach와 cover | 각각 190 / 189 | 16 / 64 | 망토 3, Guiding Light 5 | 방장 첫 쓰러짐 67, 전멸 189 |
| escort | 72 / 72 | 31 / 13 | 망토 3, Guiding Light 2 | 게스트 첫 쓰러짐 43, 전멸 71 |

- 첫 두 원장의 해시는 동일한 `fb8b51a78f4b143fed3544e7427f11be1cd1dd89a3f677d57673f0f90a0bcc7f`다.
  두 번째 결과를 독립적인 개선 근거로 세지 않았다. 요청 103의 물품 습득 거부 한 번이 있었다.
- 세 번째 경로에서 처음 달라진 입력은 성직자가 출구를 직접 본 요청 21이다.
  위치 683에서 728로 돌아가지 않고 직접 보이는 637로 움직였다. 다음 이동은
  637→592였다. 요청 25에 자기 위치 592에서 출구 545와 동료 683을 함께 봤다.
  이후 게스트가 출구 근처였던 차례 6회 중 양쪽 계단 신호, 동의, 실제 이동은 없었다.
  각 경로 모두 출구 칸으로 직접 MOVE하지 않았다. 식량과 치유 물약 사용은 없었다.
  서로 다른 길이의 이동 수로 탐험 효율을 비교하지 않는다.
- 원장 세 개의 영수증 및 정규화된 최종 상태를 재생했다. 추가 보존한
  `escort-25.bundle`은 4층 Turn 3314, HP 13/7, 14,913바이트,
  실물 `915edd78bf1b291a390e91fb583b9e3d50d4d7f84b14cc618eb96b32556828ab`,
  정규화 `a4ef228f3089d71f4412c8a58a2fb5362bb51893c4264e679947d4ed1d2de9d1`이다.
  `escort-43.bundle`은 Turn 3332 HP 12/1, `approach-67.bundle`은 Turn 3356 HP 2/7이다.
- 다음 비교는 escort-25의 공동 시야에서 성직자가 혼자 슬라임 사선으로 가기 전에
  도적이 직접 관측한 동료에게 접근할 수 있는지 확인한다. 출구 위치를 도적에게
  전달하지 않는다. 5층, Goo 재격파, 감옥, Tengu, 전직 가면은 이번에 미달이다.
  과거 6층은 역사적 기록으로만 유지한다.

## 빌드와 회귀

게임 체크아웃에서 독립 홈, `-XX:ActiveProcessorCount=2 -XX:TieredStopAtLevel=1`,
Gradle worker 1개와 기존 시간 제한을 적용했다. 빌드와 전체 회귀를 순차 실행했다.

```bash
gradle -I "$S/unsigned.gradle" -I scripts/test-classpath.gradle --offline --no-daemon --max-workers 1 :core:clean :core:coopTestClasspath :desktop:testClasses :desktop:release :android:assembleDebug
gradle -I "$S/unsigned.gradle" --offline --no-daemon --max-workers 1 :core:test
```

- SYNC57의 마지막 추가 시험 13건을 기준 소스에서 재실행했다. SYNC58 첫 전체 실행은
  23분 53초, 121개 XML, **523/523 PASS**였다. 이전 119개 XML의 고유 시험명
  509개를 대조했다. 삭제·중복·실패·오류·건너뜀은 모두 0이다.
  추가 14개는 FuseTest 8, EnhancedBombTest 1, TippedDartUseTest 3, WeaponFamilyTest 2다.
- 기존 작성기 번들을 새 JVM에서 읽었다. 21–28은 16건, 29는 14건, 30은
  제안·거절·철회 양쪽 6건으로 총 36/36이다. 현재 작성기의 31은 별도 10/10이다.
- 독립 TCP에서 실제 HEAD 발행 후 응답 유실 및 기존 두 좌석 재인증, 동일 영수증,
  다음 WAIT를 확인했다. 신규 32건은 점화·대기·회수·연쇄·층 이탈·복귀 12건,
  다트 10건, 결투가 4건, 상위 변환 6건이다. 기존 팔찌 등 20건, 다트 12건,
  통로 8건, 변환 4건, 읽기 42건을 더해 **118/118**이다. 각 증거의 본문과
  영수증이 일치하고 후속 HEAD와 버전이 증가했다.
- 19층 복원 JUnit은 34.961초다. 별도 `trace-city-save.py`에서 21회 중 20회가
  중첩됐다. 실제 스냅샷 수신→송신 최대 166.151ms, 상대 클라이언트 경과 최대
  167.860ms, 행동 수신→송신 최대 181.711ms다. 21회 모두 HEAD 발행 이후
  성공이 전송됐다. 5초 제한은 유지했다.
- 배치형 일반 승리 시드 570–581은 12/12, PartyAscentTest도 통과했다.
  시드 580 추가 재생은 피해 추적 663행에서 과거 방장 사망이 재현되지 않았다.
  그 원인, Wandmaker 575, 요그 출구와 과거 지연 원인은 미확정이다.
  부속 금고 시험은 전멸했다. 배치형 결과를 정상 시작 성과에 합치지 않는다.

### 개발 과정의 실패

첫 격리 다트는 직접 충돌 호출 후 다음 Actor 제안을 진행하기 전에 저장해 실패했다.
시험에서 원래 스케줄을 진행하고 저장했다. 격리 다트를 일반 습득 경로로 주려던
추가 시험도 거부되어 실제 제작 함수로 준비했다. 유물 투영 비교는 내부 ID를 공개 ID로
오인해 실패했다. 수정 후 내부 소유권과 공개 화면의 고유 스프라이트·기능을 따로 검사했다.
부분 컴파일 TCP 두 번은 이전 인라인 상수로 VERSION이었고, 복귀를 준비한 층을
1층으로 기대한 시험이 한 번 실패했다. 원래 복귀 직전의 2층을 검사하고 전체 클래스
경로를 새로 만들어 최종 회귀했다. 최초 자료와 이후 결과를 구분해 보관했다.

## 안정성 표본

| 항목 | 혼합 21방 | 일반 단일 방 |
|---|---:|---:|
| 활성 시간 | 합계 95.010초 | 94.759초 |
| 확정 / 거부 | 2,542 / 87 | 3,271 / 29 |
| 재접속 / 재전송 | 63 / 42 | 34 / 50 |
| 중앙값 / p95 / p99, ms | 18.178 / 59.944 / 107.058 | 16.413 / 24.874 / 31.877 |
| GC 후 힙, 바이트 | 6,994,696 | 6,154,480 |
| 최대 보존 세대 페이로드, 바이트 | 621,923 | 62,392 |
| 종료 후 방 / Actor / LAN worker | 0 / 0 / 0 | 0 / 0 / 0 |

혼합에는 점화와 연쇄, 원래 층 복귀, 무기 변환, 특수 다트, 장미 소환, 조합,
전투와 광산이 들어갔다. 광산의 휴면층 12개 중 최대 72,507 UTF-8바이트였다.
단일 일반 방은 MOVE 2,925회, ATTACK 31회, EAT 2회 등을 포함했다.
거부도 원장에 남겼다. 두 표본의 행동 구성은 다르다. 장시간 안정성과
처리 속도 개선은 판단하지 않는다.

## 화면과 재현 자료

Desktop 시험 진입점은 `4ede59a8843c3f175a69fd8929f27af42aac8a10`에 정리했다.
첫 방장 실행은 새 기술명이 자동화 옵션에서 누락돼 일반 이동 시험으로 들어갔다.
두 번째 실행은 장면 배치 쪽의 기술명과 결투가 지정이 누락돼 잘못된 층을 참조했다.
두 경로를 바로잡고 실제 장착 스프라이트, 적 위치, 좌석과 스냅샷을 확인한 뒤
입력했다. 별도 일반 이동 비교에서 실제 보드 8개 중 비교 목록에 빠진 출구 벽을 추가했다.
길이·클래스와 모든 셀을 대조했고 이동, 저장, 재개와 다음 입력까지 통과했다.
게임과 APK의 클래스는 바꾸지 않았다.

Desktop에서 한국어와 영어 각각 방장·게스트 20건씩 **80/80**을 확인했다.
기존 52건과 신규 28건의 통과 화면 192장을 초기 실패 자료와 구분해 보존했다.

### Cloud 산출물

- 미서명 APK는 `4.0.2-INDEV-fuse`, 패키지 `org.spdcoop.dungeon.indev`,
  versionCode 922, 35,403,450바이트다. DEX 5개와 빌드 식별자 및 SYNC58을 확인했다.
  SHA-256은 `c6084e90db7c682a3fdf2dd2acb7dbb883d7fdb1627725279b60652f513bbc81`이다.
- `SYNC58-QA-private.zip`은 13,328,493바이트다. 다시 열어 687개 증거의
  체크섬을 검증했다. SHA-256은
  `5f4caa1887f14c8b1900c6ef26298252cdb979b15e9ec089073dce59088c4ca7`이다.
  기존 SYNC55–57의 467개, 761개, 578개도 검증했다.
- 기존 개발 서명과 별도 영속 저장은 BLOCKED다. 원시 증거는 이 Cloud 작업 공간에만 보관했다.

신규 Android 실기는 NOT RUN이며, 별도 승인이 있기 전까지 PC와 Android
원격 작업은 보류한다. SYNC42의 새 부팅 6/160과 이전 부팅의 93건을 합산하지 않는다.

## 이어서 확인할 항목

1. 이번 스키마 31의 활성·휴면·소화·연쇄·복귀 10개를 이전 작성기 원본으로 고정한다.
   새 읽기 JVM에서 원래 Actor, 물리 ID와 시간부터 대조한다.
2. SkeletonKey의 개인 표시, 착용, 키 삽입과 충전을 확인한다. 유물 변환은
   장미의 휴면 참조와 변환 실패 시 소모품 및 하위 장비 반환까지 검증한 뒤 검토한다.
3. 상위 투척물은 수리검의 즉시 사용과 부메랑의 귀환부터 확인한다.
   강화 폭탄은 격리 조합의 실제 권위 요청과 복구를 연결한다.
4. 공개 정보 전용 안내기는 escort-25의 공동 시야에서 두 좌석이 갈라진 원인을
   확인한다. 저장 내부의 비공개 출구 정보는 입력하지 않는다.
