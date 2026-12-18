# LAN 프로토콜 v1 및 로비

## SYNC66 진행 중인 화면 전송

프레임은 LAN v1, 동기화 방 식별자는 `SYNC66`이다. 좌석별로 진행 중인 전체 또는 차이 화면을 하나만 보관한다. 첫 `PART`가 정한 바이트열, 조각 수와 해시는 중간에 상대 행동이 확정돼도 유지된다. `PAGE`는 요청한 좌석의 해당 전송만 조회한다. 이전 화면을 완성한 뒤 최신 버전으로 다시 동기화한다. 이전 화면의 버전으로 제출된 새 행동은 거절된다.

새 전송이 시작되면 이전 전송을 교체한다. 첫 조각부터 5초 후 만료하며 조각을 다시 요청해도 갱신되지 않는다. 연결 경계, 세션 정지와 종료 시 보관 데이터를 해제한다. 유효하지 않은 전송은 `ERROR TRANSFER`, 범위 밖 인덱스는 `ERROR PART`다. 5초 읽기, 10초 유휴와 HEAD 발행 후 성공 응답을 유지한다. [수정 전후 대조](sync66-results.md)

## SYNC63 연금술 변환과 소환 시험

LAN v1 프레임과 기존 좌석 재인증을 유지한다. 게임 호환 식별자는 SYNC63이다. 5초 읽기와 10초 유휴 제한을 바꾸지 않았다.

* `BREW_ALCHEMIZE <cell> <firstID>_<secondID>`는 자기 씨앗과 룬석을 한 개씩 받는다. 순서가 달라도 된다. 휴대 도구의 위치 값은 -1이다. 호스트가 원본 레시피를 다시 검사한다.
* 자기 물품의 `convert<ID>` 행은 해당 스냅샷에서의 선택 번호, 판매가, 에너지 값을 보낸다. `CASH_ONE`, `CASH_ALL`, `ENERGY_ONE`, `ENERGY_ALL`의 cell은 선택 번호, item은 주문의 물리적 ID다. 호스트가 버전, 소유자, 가방, 감정 상태와 수량을 다시 확인한다. 미리보기와 취소는 로컬 처리한다. 판매해도 상인의 재고와 되사기 목록은 그대로다.
* 시험방에서만 `BREW_ELEMENTAL`과 `CALL_ELEMENTAL 0 <spellID>`가 유효하다. 일반 로비와 클라이언트에 시험방을 여는 동작은 없다. `friendly<cell>`은 공개된 아군 칸만 나타낸다. 소환자의 비공개 물품이나 위치를 보내지 않는다. 중립 Lotus는 아군 진영 표식 없이도 공격 후보에서 제외한다.
* 모든 확정 요청에는 기존 Action ID와 영수증, HEAD 발행 후 응답 순서를 사용한다. [실행 근거](rally-results.md)를 참조한다.

## SYNC62 저주 융합

프레임은 LAN v1이며 게임 호환 식별자는 `SYNC62`다. 두 좌석 모두 같은 빌드가 필요하다. 잠긴 좌석의 재인증, 5초 읽기 제한, 10초 유휴 제한과 HEAD 발행 후 응답 순서를 유지한다.

* `BREW_CURSE <cell> <shardID>_<pageID>`는 솥 위치 또는 휴대 도구를 뜻하는 -1과 자기 금속 조각·감정된 저주 해제 주문서 ID를 보낸다. 호스트가 가방, 소유권, 조합 가능 여부와 결제 능력을 확인한다. 휴대 조합은 자기 도구를 먼저 사용한다.
* `CURSE_INFUSE <index> <spellID>`에서 index는 해당 버전의 개인 장비 선택 번호다. 소유 좌석의 `cursegear<itemID>` 행에서 얻는다. 호스트가 1부터 세는 실제 소지품 순서로 해석하고 주문과 대상 소유권 및 적격성을 다시 검사한다. 착용 중인 무기·갑옷은 제외한다.
* 미리보기와 취소는 로컬에서 끝난다. 확정은 기존 Action ID와 상태 버전으로 중복을 검사한다. 룬 검과 새 문양은 기존 무기·갑옷 행동을 사용한다. 이번 버전에서 전체 스케줄러나 저장 형식 변경은 없다.

## SYNC61 공유 열쇠와 위상 변화

프레임은 LAN v1, 게임 호환 식별자는 `SYNC61`이다. 양쪽이 같은 게임 빌드를 사용한다.
잠긴 좌석, 5초 읽기 제한, 이전 상태 버전 거부와 Action ID 영수증을 그대로 사용한다.

* 주 분기에서 현재 층의 금·수정 열쇠를 `PICK_UP`으로 습득한다. 잠긴 상자와 수정 상자에는
  `OPEN`, 수정 문에는 `UNLOCK`을 쓴다. 주 분기의 공개 행 `goldenkeys`, `crystalkeys`는
  공유 Notes의 해당 층 수량이 양수일 때만 존재한다. 델타에서 사라진 행을 누적 잔량으로 취급하지 않는다.
  개인 유물의 `INSERT`와 구별한다.
* `BREW_PHASE`의 cell은 원래 솥 위치 또는 자기 도구를 나타내는 -1이다.
  item은 자기 감정된 공간이동 주문서 핸들이다. 개인 미리보기 `phasecost<handle>`은
  원본 Recipe의 비용이다. `PHASE_SHIFT`는 자기 주문 핸들과 조준 칸을 보낸다.
  적격 적, 사선과 원본 착지 후보 집합은 호스트가 다시 확인한다.
* `BODY_FORM`의 개인 기억에 Obfuscation(-131), AntiMagic(-132)이 추가됐다.
  Greataxe는 `WEAPON_ABILITY`의 목표 칸을 쓴다. 공개 주민 식별자 `Bandit`은 실제 보이는 강도다.
  강도가 훔친 물품은 원래 소유자로 추적한다.

## SYNC58 호환 범위

게임 식별자는 `SYNC58`이다. 기존 LAN v1, 5초 읽기 제한, 잠긴 좌석 재인증,
Action ID 중복 방지와 HEAD 발행 후 응답을 유지한다. 버전 상수가 인라인되는
클라이언트와 호스트를 같은 소스로 모두 다시 컴파일한다.
[다트 계열과 격리 방 표시](state-sync.md) 및 [시계 저장](save-format.md)을 참조한다.

## SYNC57 적 절도와 다트 제작

LAN v1의 프레임, 발신 좌석 인증, Action ID와 5초 요청 제한을 유지한다.
게임 버전은 `SYNC57`이다. 이전 프로토콜의 클라이언트가 추가 동사를 보낼 수 있다고 가정하지 않는다.
`STEAL`은 cell에 적의 현재 칸, item에 장착한 팔찌의 자기 공개 핸들을 보낸다.
`TIP_DART`와 `TIP_ALL`은 cell에 같은 버전에서 받은 씨앗의 1부터 시작하는 순번,
item에 일반 다트 핸들을 보낸다. 호스트는 이 순번을 자기 소지품에서만 해석한다.
순번은 맵 칸이나 물리적 ID로 해석할 수 없다. 버전이 지난 요청은 대상 재선택 없이 거절한다.

강타와 찌르기는 기존 `WEAPON_ABILITY`, 실제 투척은 `THROW`를 쓴다.
상점 절도와 폭탄 점화 동사를 추가하지 않았다. [공개 필드](state-sync.md)

## SYNC56 귀환 시험의 입력

일반 LAN 프레이밍은 v1을 유지한다. 당시 게임 동기화 식별자는 SYNC56이었다.
새 명령에도 기존 방·인증된 좌석·행동 ID·턴·상태 버전·중복 영수증 검사를 적용한다.
기존 `BOOK_CHOOSE`의 셀 값 1은 이국 선택이다. 통로를 선택하면 즉시 이동하지 않고 제안을 만든다.
제안 뒤 아래 세 가지 PASSAGE 동작은 셀 필드에 화면으로 받은 목적지 층을 넣고 물품은 지정하지 않는다.

| 동작 | 요청 가능한 좌석 | 결과 |
|---|---|---|
| `PASSAGE_ACCEPT` | 상대만 | 양쪽 생존과 출발·도착 조건을 다시 확인하고 책 추가 비용과 귀환을 확정 |
| `PASSAGE_DECLINE` | 상대만 | 최초 비용과 원래 후보를 유지하고 제안 종료 |
| `PASSAGE_WITHDRAW` | 독자만 | 같은 제안의 철회 |
| `BOOK_FINISH` | 독자만 | 셀은 0. 제안 없이 어떤 선택도 합법적이지 않을 때의 시험용 종료 |

계단의 `CONSENT`와 `TRAVEL`은 이 동의와 교환할 수 없다. 수락·거절의 예외 권한은
대기 중인 제안과 정확한 목적지에만 적용된다. 독자의 행동권을 상대에게 이전하지 않는다.

## SYNC55 읽기 동작

LAN v1을 유지하고 게임 호환성은 SYNC55로 구분한다. 이전 게임 동기화 버전과 섞지 않는다. `READ_SCROLL`, `SCROLL_TARGET`, `SCROLL_AIM`, `SCROLL_CANCEL`과 시험 전용 `BOOK_READ`, `BOOK_CHOOSE`의 필드와 소유자별 공개 범위는 [게임 동기화](state-sync.md)에 기록했다.

## SYNC53 좌석별 장미 장비창

LAN 전송은 v1이다. 게임 협상값은 SYNC53이다. roseoutfit 행이 제공되는 자기 장미에서만 장비창을 연다. 장비 변경은 기존 좌석 인증·행동 번호·상태 버전으로 서버에서 확정한다. [공개 필드](state-sync.md)

## SYNC51

LAN v1을 유지하며 게임 상태 동기화는 SYNC51을 사용한다. 같은 프로토콜의 재접속과 영수증 조회를 유지한다. [행동 인자와 좌석별 공개 범위](state-sync.md)

## SYNC50

기존 LAN v1의 인증·버전·영수증 흐름으로 PRICK, SNACK, 소검의 WEAPON_ABILITY 및 대지 기억을 실행한다. 공개 힌트와 물리적 핸들의 의미는 [게임 동기화 명세](state-sync.md)에 기록했다.

## SYNC41 세 재료와 좌석별 공개 상태

LAN v1의 HELLO 후 `MODE SYNC41`로 협상한다. 세 재료의 물품 필드와 기존 단일 핸들, 감정 전 투영 및 유료 조합의 영수증 형식은 게임 동기화 규약에 기록했다. [SYNC41 행동 및 공개 필드](state-sync.md)

## 배포 SYNC36 및 개발 SYNC37

배포한 09c9417은 LAN v1의 MODE SYNC36을 사용한다. 후속 호스트와 클라이언트는 MODE SYNC37을 사용하며 기존 버전 불일치 응답을 유지한다. 마법 부여의 미결 선택은 자기 스냅샷으로 돌아온다. [신규 입력과 공개 행](state-sync.md)

## 현재 게임 모드 SYNC35

두 좌석은 LAN v1에서 MODE SYNC35로 협상한다. 이전 SYNC32와 SYNC34 연결은 ERROR VERSION을 받는다. 신규 확정 행동도 기존 Action ID 및 State Version 검증과 내구성 있는 저장을 거친다. [실측과 범위](tier-growth-results.md)

## 현재 게임 모드 SYNC33

후속 Cloud 빌드의 두 좌석은 LAN v1에서 MODE SYNC33을 협상한다. 수정 APK 후보의 MODE SYNC32 요청에는 후속 호스트가 ERROR VERSION을 반환한다. Cloud의 실제 루프백 TCP에서 이 응답 뒤 PING이 정상 동작했고, 새 클라이언트는 SYNC33 협상 후 PONG을 받았다. 발견 이력에서 선택하는 형상 코드와 도적의 예지 힌트는 해당 좌석의 공개 상태에만 포함된다. [현재 공개 행과 입력](state-sync.md)

## 수정 후보 게임 모드 SYNC32

LAN v1의 검색과 TCP 프레임은 그대로 사용한다. MODE SYNC32에서 인장·새 갑옷·수도사·성서 입력과 자기 가방의 후보 행을 협상한다. 서로 다른 게임 동기화 버전은 로비에서 구분한다. [공개 상태와 행동](state-sync.md)

## 플레이 모드 SYNC27

MODE SYNC27이 논리 게임 세션의 새 공개 행 종류 및 성장 입력을 협상한다. LAN v1 검색과 로비 호환 규칙은 계속 적용한다. [공개 상태](state-sync.md)

## 이전 플레이 모드 SYNC18

이전 MODE 요청은 ERROR VERSION으로 거부한다. 감정된 비저주 휴대 마력탄은 소유 좌석의 가방 행에서 WAND 종류와 현재/최대 충전량을 표시한다. ZAP에 최신 소유자 핸들·시야·충전·행동권 검사를 적용한다. 보상 확정과 시전은 서로 다른 행동 영수증을 가진다.

## 이전 플레이 모드 SYNC16

MODE SYNC16을 사용하며 이전 SYNC15·14 요청은 ERROR VERSION으로 거부한다. SYNC15의 구매·판매·환매 요청과 가격 공개 범위를 이어받는다. THROW의 KNIFE는 소유자에게 보이는 기본 단검 연출에 해당한다. 현재 지원 깊이 상한은 7이다. 실제 층 변경 시 새 층의 전체 상태를 검증한 뒤 표시 모델을 교체한다.

## 이전 플레이 모드 SYNC14

호스트와 게스트는 HELLO 뒤에 MODE SYNC14를 요청한다. SYNC13 클라이언트는 감옥 지형과 새 입력을 해석할 수 없으므로 호스트가 좌석 배정 전에 VERSION으로 거부한다. UI 전용 퀵슬롯 편집은 네트워크 게임 행동을 만들지 않는다. THROW는 지도 셀, UPGRADE와 IDENTIFY는 현재 좌석에 제공된 장비 선택 순번을 받는다. 이전 게임 저장본은 새 클라이언트로 복원한다. [공개 행과 입력](state-sync.md) · [저장 스키마](save-format.md)

## 이전 모드 SYNC11

두 클라이언트는 HELLO 다음 MODE SYNC11을 요청한다. 이전 모드는 ERROR VERSION으로 거부한다. UNLOCK은 현재 차례의 인접 잠긴 문·현재 층 철 열쇠를 다시 확인한다. GREET는 인접한 원본 Sheep 상호작용이다. 공개 속성은 state-sync.md를 따른다. 같은 epoch·좌석·Action ID 요청의 영수증은 HEAD 발행 후 조회할 수 있다.

## 실행과 접속

libGDX 파일 서비스와 게임 버전이 초기화된 새 엔진의 소유 스레드에서 `LanRoom(seed)`를 만들고, 정기적으로 `pump()`를 호출한다. 방장이 종료하면 같은 스레드에서 `close()`한다. 기본 수신은 wildcard TCP 47821, UDP 47820이다. 주소와 포트를 지정하는 생성자에서 0을 사용하면 OS가 빈 포트를 고른다.

로컬 방장도 클라이언트 작업 스레드에서 loopback TCP를 열고 `room.hostJoinCommand()`로 참가한다. 방장 전용 임의 UUID는 프로세스 내부에서 전달한다. 검색·로비·로그에 싣지 않는다. 게스트는 `LanClient.discover(timeoutMs)` 결과의 주소 또는 직접 입력한 IP와 포트로 `new LanClient(address)`를 호출하고 `request("JOIN")`을 전송한다. 한 연결의 request는 직렬화된다. 메시지가 없는 동안에도 10초보다 짧은 간격으로 PING 또는 STATE를 요청해야 한다.

UDP 검색은 `SPD1 DISCOVER` 한 데이터그램을 전송한다. 열려 있는 방은 `SPD1_ROOM <roomUUID> <tcpPort>`로 응답한다. 원격 주소는 수신 데이터그램에서 구한다. 기본 검색 주소는 255.255.255.255이며 인터페이스별 브로드캐스트·유니캐스트 주소를 지정할 수 있다. 최대 30초·64개 방까지 UUID로 중복 제거한다. 방 잠금 후에는 응답을 끈다. UDP를 열 수 없으면 방장은 UDP_UNAVAILABLE을 조회할 수 있고 같은 TCP 포트가 계속 동작한다.

## TCP 프레임

4바이트 big-endian 길이 뒤에 1~2048바이트 ASCII 본문이 온다. 요청은 `1 requestID sessionID verb [args...]`, 응답은 `1 requestID result [args...]`이다. 첫 HELLO만 세션 위치에 하이픈을 사용한다. 요청 ID는 연결마다 1 이상의 증가하는 signed long이다. 같은 요청 ID 또는 작은 번호는 REPLAY다. 거부에도 번호가 소비된다. 같은 TCP 스트림 안의 분할·연속 프레임은 길이에 맞춰 읽는다. 요청은 ASCII 영숫자·하이픈·밑줄·공백과 최대 12개 토큰으로 제한한다.

|요청|성공 응답과 의미|
|---|---|
|HELLO|HELLO roomUUID. 클라이언트 생성자가 교환한다.|
|JOIN 또는 HOST localCapability|JOINED seat player. 호스트 0, 게스트 1. 서버가 연결 객체에 좌석을 묶는다.|
|SELECT WARRIOR 또는 SELECT HUNTRESS|OK. 직업을 바꾸면 해당 좌석의 준비가 풀린다.|
|READY 0 또는 READY 1|OK. 직업 선택 후 사용한다.|
|STATE|게임 전·중단 시 LOBBY state seat0 seat1. 빈 좌석은 하이픈, 참가 좌석은 player:class:ready다. 선택 전 class는 null이다.|
|START|방장만 두 좌석이 준비됐을 때 GAME_STARTED를 받는다. 시작·잠금·엔진 초기화는 한 실행 흐름에서 처리한다.|
|STATE (게임 중)|행동권자는 TURN turn actor ownCell ownHP와 선택 항목을 받는다. 나머지는 WAITING turn actor ownCell ownHP를 받는다. TURN의 F:kind:id는 발밑 더미, I:kind:id는 자신의 가방이다. kind는 FOOD 또는 WEAPON이다. ENEMY:cell과 FLOOR:cell은 현재 기본 시야 안 인접 셀만 나타낸다. 원본 엔진이 이동·공격 가능 여부를 최종 판정한다.|
|ACT player seat actor turn action cell itemHandle|실제 CoopSession.act 성공 후 APPLIED appliedTurn nextTurn ownCell. WAIT·MOVE·ATTACK은 handle 0, PICK_UP은 발밑 cell/더미 handle, EAT·EQUIP은 자신의 가방 handle을 쓴다. 목적지가 없는 행동에는 cell 0을 보낸다.|
|PING, DISCONNECT|각각 PONG, BYE. DISCONNECT는 응답을 소켓에 쓴 뒤 연결을 닫는다. TCP 종료만으로도 단절을 감지한다.|

클라이언트는 STATE로 새 로비·턴을 읽는다. v1은 요청 하나에 응답 하나이며 자발적인 월드 업데이트 스트림은 없다. 아이템 핸들은 활성 좌석에 제공한 해당 차례에서만 해석한다. 다른 사람이 차지한 인벤토리를 열람할 수 없다. 요청 큐 수신은 성공 응답을 생성하지 않는다.

## 상태와 실패

- LOBBY_OPEN에서 게스트가 들어오면 PLAYER_JOINED가 된다. 두 좌석 모두 준비하면 READY, 준비 해제·재선택 시 PLAYER_JOINED로 돌아간다. 게스트가 게임 시작 전 나가면 빈 좌석을 다시 연다.
- 방장의 START는 STARTING → ROSTER_LOCKED → IN_GAME 순서로 처리한다. 중간 두 상태는 같은 pump 호출 안에서 지나간다. 새 참가와 직업 변경을 막은 다음 실제 CoopSession.open/join을 호출한다.
- 엔진 예외·치명상 또는 진행 중 게스트 단절은 PAUSED로 이어진다. 잠금과 좌석을 유지하고 이후 ACT를 거부한다. 방장 단절·명시적 방 종료·I/O 워커 실패는 CLOSED다. 서버 내부 엔진 실패 사유는 소유 스레드에서 failure()로 조회한다.
- ERROR VERSION, SESSION, JOIN_FIRST, DUPLICATE, FULL, LOCKED, AUTH, CLASS, READY, NOT_READY, FORMAT, COMMAND, NUMBER, STATE, TURN, REPLAY, ACTION, ITEM, INVALID, ENGINE_STOPPED를 정의한다. 세션·좌석·행동권 검증 후에도 엔진이 잘못된 행동을 거부할 수 있다. 클라이언트 전송 예외 코드는 CONNECT_TIMEOUT, CONNECT_FAILED, WRITE_TIMEOUT, READ_TIMEOUT, CONNECTION_LOST, PROTOCOL이다.
- 프레이밍 손상·과대 길이·큐 포화·요청 빈도 초과는 해당 연결을 종료한다. 입력 큐 64개, 동시에 열린 TCP 연결 8개, 연결별 출력 16프레임, 초당 128요청을 제한한다. 한 pump에서 최대 32요청을 처리한다. 수신 워커는 nonblocking SocketChannel만 사용한다. 불완전 입력/유휴 연결은 마지막 완전한 프레임 후 10초, 출력 정체는 5초가 한도다. 단절 인지 전에 이미 적용한 행동은 롤백하지 않는다.

## 플랫폼 및 후속 작업

Android Manifest의 INTERNET과 ACCESS_NETWORK_STATE, minSdk 21, targetSdk 36을 유지한다. 방 검색은 UDP 데이터그램을 사용하며 주변 Wi-Fi AP 목록이나 SSID를 조회하지 않는다. AP 격리나 핫스팟 정책에 따라 브로드캐스트 또는 기기 간 TCP 자체가 차단될 수 있다. Android 16 로컬 네트워크 보호 opt-in 및 이후 target SDK의 권한 요구를 실기기 단계에서 확인한다. iPadOS 채택 시 로컬 네트워크 권한 설명과 브로드캐스트 사용 조건은 플랫폼 실행부에서 처리한다. [Android 로컬 네트워크 권한](https://developer.android.com/privacy-and-security/local-network-permission)

Phase 5는 v1 호환 또는 명시적 버전 거부를 유지하면서 호스트가 확정한 state version, 연결과 분리된 action ID, 결과 캐시를 추가한다. 행동 적용 후 응답을 잃은 경우와 엔진 중단 전 일부 효과가 발생한 경우를 별도 결과로 표현한다. 각 좌석의 관측 범위로 만든 초기 스냅샷과 증분 변경을 독립 JVM에서 대조한다. 저장과 재접속 식별 정보는 Phase 7 범위다.

## Phase 5 호환 모드

기존 v1 방과 ACT는 Phase 4 회귀 경로로 유지한다. 호스트가 생성 시 선택하는 SYNC1 방은 동일 TCP 프레이밍과 로비를 사용하며, 참가 전 MODE 협상과 별도의 DO·SYNC·PAGE를 요구한다. 두 모드의 행동 명령은 섞어 쓸 수 없다. [SYNC1 명세](state-sync.md)

## Phase 6

SYNC1의 DROP·UNEQUIP·REVIVE, 좌석별 기억 지형과 파티 전멸은 [상태 동기화 명세](state-sync.md)에 정의한다. v1 방은 신규 동사에 ERROR MODE를 반환한다. 두 방 모드 모두 일반 피해로 쓰러진 좌석을 행동 순서에서 제외하고 호스트의 아이템 귀속 검사를 적용한다.

## 영구 저장 SYNC1 방

호스트가 persistentGame을 선택하면 최초 좌석 등록에 ENROLL이 추가된다. 게임 명령에는 epoch가 붙고 단절 후 CHALLENGE, PROVE, SYNC, LOOKUP, CONFIRM을 사용한다. 기존 프레이밍·요청 빈도·페이지 크기 제한을 유지한다. [메시지 및 상태 전이 명세](reconnect.md)

## Phase 8 UI

앱 UI의 로컬 호스트 좌석과 게스트 좌석은 모두 기존 MODE SYNC1 및 ENROLL을 사용한다. 로비 STATE와 게임 SYNC는 UI 작업자에서 주기적으로 조회한다. LAN 기본 포트는 UDP 47820과 TCP 47821이다.

### SYNC2 starter staff

The TCP envelope is still v1. MODE SYNC2 negotiates mage support before joining. A SYNC1 seat can play in a warrior/huntress room. A mage roster requires both seats to negotiate SYNC2, including resumed connections. The logical action is ZAP with the selected enemy cell and the seat's current equipped staff handle. Aiming and cancelling are local. The host checks the original Ballistica path, direct observation, caster, charge, and target before consuming time. Owned STAFF rows append current charges and capacity. A successful caster-only receipt row contains action ID, ZAP, target cell, APPLIED. LOOKUP returns the ordinary durable outcome. Refresh and replay do not spend another charge.

### SYNC3 sewer travel

Negotiate MODE SYNC3 before joining. Both seats must support this mode for SEARCH, CONSENT, CANCEL_TRAVEL or TRAVEL. A multi-floor save requires SYNC3 for reconnect. The same DO epoch, authenticated seat, actor, Action ID, version, turn and durable receipt checks apply. SEARCH uses the actor's current cell and original intentional search cost. Approval and withdrawal are available only to the waiting seat. They commit public state without advancing actor time. The active seat can commit TRAVEL for the same staircase on the same turn. All ordinary actions and reconnect boundaries invalidate prior consent.

The floor row encodes branch,depth. A stair row is published only when both players can see and use that regular staircase. It encodes cell,agreement. The host resets public handles, pending transfers and delta bases on floor changes. The replica rejects a delta that changes floor and installs a complete validated snapshot. A generated destination with unsupported actors is declined as REJECT_FLOOR. The host rebuilds the original boundary, issues fresh handles and publishes the refusal with its receipt. Ordinary engine or disk faults continue to pause the session.

### SYNC4 하수도 방

표시 모델의 몬스터 종류에 Piranha와 Sentry를 추가했다. 이전 표시 모델은 새 종류를 해석할 수 없어 동기화 방은 MODE SYNC4를 요구하고 이전 MODE에 ERROR VERSION을 응답한다. 원본 v1 비동기화 시험용 방과 저장 형식 2는 유지한다. 직접 관측하는 감시탑이 충전 중이면 charge<cell>=1을 해당 좌석에만 보낸다. 표적 좌석과 준비 타이머는 전송하지 않는다.

### SYNC5 2층 유령

양쪽 좌석은 MODE SYNC5를 협상한다. SYNC4 이하는 동기화 방에서 ERROR VERSION을 받는다. 새 공개 몬스터 값은 Ghost와 FetidRat이다. 보이고 인접한 유령 칸에만 quest<cell> 행으로 OFFER, HUNT 또는 REWARD를 제공한다. stench<cell>은 직접 시야 안에 있는 악취 가스다. ACCEPT_GHOST, GHOST_WEAPON, GHOST_ARMOR에는 유령 칸과 아이템 핸들 0을 지정한다. 호스트가 시야·행동권·좌석·월드 플래그·안전한 수령을 재검증한다. 이미 발행한 보상은 같은 Action ID로 조회할 수 있다.

### SYNC6 꿀단지

이 빌드의 동기화 방은 MODE SYNC6를 요구한다. 공개 종류 Bee, HONEYPOT, SHELL을 추가했다. 자기 좌석이 소유한 꿀단지에 SHATTER와 현재 위치, 공개 아이템 핸들을 보낸다. 원본 비투척 깨뜨리기와 같이 독립적인 한 턴을 더 소비하지 않는다. 원본 벌 소환·조각 귀속과 행동 영수증을 같은 세대에서 확정한다. 가방의 조각을 내려놓거나 전리품을 줍는 행동은 기존 DROP 및 PICK_UP 검증을 거친다. 비공개 벌-조각 식별자는 참관자에게 전송하지 않는다.

## SYNC7 상자

두 좌석은 MODE SYNC7을 협상한다. 직접 보이는 상자는 h<cell>=CHEST 또는 CRYSTAL_CHEST로 전송한다. 위장한 미믹은 같은 행을 사용한다. OPEN은 인접 셀과 핸들 0을 사용하며, 마력탄은 상자에 조준할 수 있다. 위장이 해제된 다음 확정 경계에서만 몬스터 행을 공개한다.

SYNC8은 수정 미믹을 추가한다. 위장 중에는 CRYSTAL_CHEST만, 노출 후 직접 시야에 있는 동안에만 CrystalMimic 몬스터 행을 보낸다. 보관품·소유자 및 보이지 않는 도주 경로는 전송하지 않는다.

## SYNC9 하수도 거주자

SYNC9 호스트와 클라이언트는 같은 공개 몬스터 목록을 사용한다. 열린 상태에서만 Mimic·CrystalMimic을 m행으로 보낸다. 새 공개 종류는 Statue, GnollExile 및 PhantomPiranha다. 상자를 건드리는 OPEN은 인접 셀과 행동자의 직접 시야를 검사한다. 일반 상자의 내용물은 열기 전에 공개하지 않는다. 열쇠가 필요한 원본 수정 상자의 내용물 획득은 미지원이다. 시작 층 검증 실패 응답은 ERROR UNSUPPORTED_FLOOR이며 방장은 다른 방을 만들 수 있다. 진행 중 층 이동 실패는 기존 REJECT_FLOOR 및 원복 경로를 따른다.

SYNC30의 IMBUE는 소유한 스태프 핸들과 현재 좌석 가방의 후보 순번을 사용한다. WEAPON_ABILITY는 현재 무기 핸들, GUIDING_LIGHT·HOLY_WEAPON·HOLY_WARD는 자신의 성서 핸들을 사용한다. ASSASSINATE와 FREERUN은 소지품 핸들 없이 현재 전직 버프를 검증한다.
