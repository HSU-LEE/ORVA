# ORVA 설계

**목적:** 갤럭시 탭 S8+에 APK 하나로 설치해 앱처럼 켜고 끄는, 윈도우처럼 생긴 로컬 개발 환경. **Claude Code가 실제로 실행되는 것**이 필수 완료 기준.

**목표:** 루팅 없음 / 전체 화면 데스크톱 / VS Code, 터미널, 브라우저, Git, Python, Node.js, Java, 한글 입력 / 종료 버튼 / 프로젝트와 설정 유지.
**제외:** Docker, Visual Studio, WinForms·WPF, 소리. 윈도우 exe 실행(Wine)은 2단계.

## 방식 비교
1. **PRoot + Debian(ARM64) + VNC 화면 (선택):** 변환 없이 CPU에서 직접 실행, 루팅 불필요. 파일 작업이 많은 명령은 PRoot 때문에 순정 리눅스보다 느림.
2. Wine/Box64: 개발 도구가 느리고 VS Code 동작이 불확실.
3. QEMU 가상 머신: CPU 전체 에뮬레이션이라 매우 느림.

## 구조
- `LinuxService`: PRoot 프로세스를 소유하는 포그라운드 서비스. 설치와 데스크톱 실행/종료 담당.
- `rfb/RfbClient`: 안드로이드에 의존하지 않는 VNC 클라이언트. 앱 전용 폴더의 유닉스 소켓만 사용(TCP 포트를 열지 않아 다른 앱이 접속할 수 없음).
- `DesktopView`: 화면 표시, 터치·S펜·마우스·키보드 입력.
- `assets/guest/setup.sh`: 단계별 설치. 끊기면 끝난 단계는 건너뛰고 이어서 진행.
- `assets/guest/session.sh`: 데스크톱 실행. 표준 입력이 닫히거나 `quit`을 받으면 정리 후 종료.

## 주요 결정
- `targetSdk 28`: 안드로이드 10+는 targetSdk 29 이상 앱이 자기 데이터 폴더의 실행 파일을 실행하지 못하게 막음(Termux와 같은 이유).
- 리눅스 쪽 환경 변수는 비우고 새로 설정. `ANDROID_ROOT`가 있으면 PRoot에서 Bun 1.5.0 기반 Claude Code가 비정상 종료함(oven-sh/bun#50912).
- Claude Code는 네이티브 설치 → npm 최신 안정판 → Node.js로 도는 마지막 버전(2.1.112) 순서로 시도하고, 실제로 실행되는 것만 채택.
- 터미널에서 여는 링크(로그인 등)는 안드로이드 기본 브라우저로 전달.
