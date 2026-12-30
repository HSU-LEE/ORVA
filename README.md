# ORVA

**Beyond the mobile**

안드로이드 태블릿과 휴대폰에서 앱처럼 켜고 끄는 데스크톱입니다. 루팅이 필요 없습니다. Android 10 이상, 64비트 ARM 기기에서 동작합니다.

## 할 수 있는 것
- 창이 여러 개인 데스크톱: 상단 바, 독, 창 모아보기, 반쪽 배치, 데스크톱 6개, 화면 모서리 동작
- 통합 검색(프로그램, 파일, 기능, 안드로이드 앱, 계산, 웹), 제어 센터, 알림 모아보기, 방해 금지
- 화면·영역·창 캡처(바로 붙여넣기 가능), 클립보드 기록, 이모지, 야간 색상, 백업
- 키보드: 보조 키 바꾸기, 단축키 직접 지정, 반복 속도, 문구 자동 바꾸기, 화면 키보드 위의 키 줄
- 손가락 1~4개 제스처, S펜 같은 펜, 마우스, 터치패드, 각 나라 키보드
- Claude, VS Code, Firefox, Java를 골라 설치. Git, Python, Node.js는 기본
- 소리, 안드로이드 알림, 클립보드와 파일 연결, 배터리 표시
- 밝게·어둡게, 강조색, 배경화면, 독과 창 버튼 위치, 제스처별 기능
- 8개 언어, 한국어·일본어·중국어·베트남어 입력
- 원하면 기기의 홈 화면으로 사용

## 기본 단축키
⌘는 키보드의 Windows 또는 Cmd 키입니다. 설정 › 키보드에서 모두 바꿀 수 있습니다. 목록에 없는 ⌘ 조합은 프로그램에 Ctrl 조합으로 전달됩니다.

| 키 | 동작 | 키 | 동작 |
|---|---|---|---|
| ⌘ Space | 검색 | ⌘ Tab | 창 모아보기 |
| ⌘ ⇧ Space | 메뉴 | ⌘ ` | 같은 앱의 다음 창 |
| ⌘ ⇧ C | 제어 센터 | ⌘ H / ⌘ Alt H | 앱 가리기 / 다른 앱 가리기 |
| ⌘ ⇧ 3 / 4 / 5 | 화면 / 영역 / 창 캡처 | ⌘ ← → ↑ | 왼쪽·오른쪽 절반, 최대화 |
| ⌘ ⇧ V | 클립보드 기록 | ⌘ Alt ← → | 이전·다음 데스크톱 |
| ⌘ Ctrl Space | 이모지 | ⌘ Alt ⇧ ← → | 창을 옆 데스크톱으로 |
| ⌘ ⇧ / | 단축키 보기 | ⌘ Alt Esc | 강제 종료 |

안드로이드는 ⌘ 조합을 앱에 넘기지 않습니다. 설정 › 키보드에서 Caps Lock이나 Alt를 명령 키로 지정하세요. 권한이 필요 없습니다.
`full` 변형(`gradle :app:assembleFullRelease`)에는 진짜 ⌘ 키를 받는 접근성 서비스 `KeyService`가 들어 있습니다. 기기에 따라 설치가 거부될 수 있어 기본 변형에서는 뺐습니다.

## 구조
| 위치 | 역할 |
|---|---|
| `app/src/main/java/dev/tabdesk/linux` | Debian을 PRoot로 실행하는 서비스, 설치 진행, 소리, 계정 이름 |
| `…/rfb`, `DesktopView` | 유닉스 소켓으로 받는 화면과 입력 |
| `…/gesture` | 제스처 인식. 안드로이드에 의존하지 않음 |
| `…/ui` | 초기 설정, 설정, 창 모아보기, 앱 서랍, 제스처 연습 |
| `app/src/main/assets/guest` | 데스크톱 안에서 도는 스크립트와 모양 |
| `design` | 로고, 아이콘, 배경, 창 테두리를 그리는 프로그램 |
| `tools/translations` | 번역. N번째 줄이 `values/strings.xml`의 N번째 문구 |

## 빌드
1. JDK 17+, Android SDK(platform 35), `debootstrap`, `qemu-user-static`, `patchelf`
2. `debootstrap --variant=minbase --arch=arm64 --include=ca-certificates,sudo,xz-utils,gpg,curl trixie <폴더>`
3. `rootfs/fetch-proot.sh`, `rootfs/build.sh arm64 <폴더> app/src/tab/assets/rootfs.tar.xz`
4. `gradle :app:assembleTabRelease`

`emu` 변형은 x86_64 에뮬레이터 시험용입니다. 서명 키(`tabdesk.jks`, `keystore.properties`)는 저장소에 넣지 않습니다. 같은 키가 있어야 기존 앱 위에 업데이트할 수 있습니다.

## 시험
- `gradle :app:testTabReleaseUnitTest` 앱. 화면 그림은 `app/build/screens`에 생깁니다. `Xvnc`, `xclip`, `xdotool`이 있으면 실제 화면 서버로도 시험합니다.
- `tests/guest.sh` 데스크톱 스크립트

## 알아둘 점
- 화면과 소리는 앱 전용 폴더의 유닉스 소켓만 사용해 다른 앱이 접근할 수 없습니다.
- 안드로이드 앱에서는 리눅스 샌드박스를 만들 수 없어 VS Code, Claude, Firefox의 내부 샌드박스가 꺼져 있습니다. 은행 등 민감한 사이트는 기기의 브라우저를 쓰세요.
- 저장된 로그인 정보는 별도 암호 없이 앱 전용 폴더에 보관됩니다.
- Android 12 이상은 앱의 프로세스가 32개를 넘으면 강제로 끝냅니다. 그래서 상주 프로세스를 늘리지 않는 것이 이 프로젝트의 규칙입니다.
- `targetSdk 28`이라 Google Play에는 올릴 수 없습니다. 더 높이면 앱 폴더의 프로그램을 실행할 수 없습니다.
- VS Code에 내장된 Copilot 기능은 프로세스 수를 줄이려고 기본값에서 꺼 두었습니다(`chat.disableAIFeatures`). VS Code 설정에서 켤 수 있습니다.
- 백업은 다른 앱도 읽을 수 있는 공용 저장소에 저장되며 로그인 정보는 넣지 않습니다.
- Docker처럼 커널 기능이 필요한 프로그램은 동작하지 않습니다.

## 포함·설치되는 소프트웨어
PRoot(GPL-2.0, github.com/termux/proot), talloc(LGPL-3.0), libandroid-shmem(BSD-3-Clause), XZ for Java(0BSD), Debian 패키지(각 라이선스는 `/usr/share/doc/*/copyright`).
VS Code, Claude, Claude Code, Node.js는 포함하지 않으며 설치 중 공식 배포처에서 받습니다. ORVA는 이 회사들과 관련이 없습니다.
