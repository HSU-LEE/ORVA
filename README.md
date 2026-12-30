# ORVA

**Beyond the mobile**

안드로이드 태블릿과 휴대폰에서 앱처럼 켜고 끄는 Debian 개발 데스크톱. 루팅이 필요 없습니다.

## 빌드
1. JDK 17+, Android SDK(platform 35), `debootstrap`, `qemu-user-static`, `patchelf`
2. `debootstrap --variant=minbase --arch=arm64 --include=ca-certificates,sudo,xz-utils,gpg,curl trixie <폴더>`
3. `rootfs/fetch-proot.sh`, `rootfs/build.sh arm64 <폴더> app/src/tab/assets/rootfs.tar.xz`
4. `gradle :app:assembleTabRelease`

`tabdesk.jks`와 `keystore.properties`는 서명 키입니다. 이 키가 있어야 기존 앱 위에 업데이트를 설치할 수 있으니 안전하게 보관하고 공개 저장소에 올리지 마세요.

## 보안 메모
- 화면 연결은 앱 전용 폴더의 유닉스 소켓만 사용합니다.
- 안드로이드 앱에서는 리눅스 샌드박스를 만들 수 없어 VS Code, Claude, Firefox의 내부 샌드박스가 꺼져 있습니다. 은행 등 민감한 사이트는 태블릿 브라우저를 쓰세요.
- 저장된 로그인 정보는 별도 암호 없이 앱 전용 폴더에 보관됩니다.

## 포함·설치되는 소프트웨어
PRoot(GPL-2.0, github.com/termux/proot), talloc(LGPL-3.0), libandroid-shmem(BSD-3-Clause), XZ for Java(0BSD), Debian 패키지(각 라이선스는 `/usr/share/doc/*/copyright`).
VS Code, Claude, Claude Code, Node.js는 포함하지 않으며 설치 중 공식 배포처에서 받습니다.
