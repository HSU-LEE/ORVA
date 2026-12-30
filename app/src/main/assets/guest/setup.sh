#!/bin/bash
# Provisions the Debian guest. Runs as (fake) root inside PRoot.
# Every stage leaves a marker, so a rerun after a failure resumes where it stopped.
set -uo pipefail
export DEBIAN_FRONTEND=noninteractive LC_ALL=C.UTF-8
MARK=/var/lib/tabdesk; mkdir -p "$MARK"
G=/usr/local/share/tabdesk
ARCH=$(dpkg --print-architecture)
N=0
APT="apt-get -y -o Dpkg::Use-Pty=0 -o Acquire::Retries=5 -o Dpkg::Options::=--force-confold"
say() { echo "@@STEP $N $TOTAL $*"; }
inst() { $APT install --no-install-recommends "$@"; }
stage() { # name, label, function
  N=$((N+1)); say "$2"
  [ -e "$MARK/$1" ] && return 0
  # Not inside "if": bash ignores "set -e" there, and a step that broke half way would count as done.
  ( set -e; "$3" ); local rc=$?
  if [ $rc -eq 0 ]; then touch "$MARK/$1"; else echo "@@FAIL $2"; exit 1; fi
}
optional() { # like stage, but a failure is reported and setup carries on
  N=$((N+1)); say "$2"
  [ -e "$MARK/$1" ] && return 0
  ( set -e; "$3" ); local rc=$?
  if [ $rc -eq 0 ]; then touch "$MARK/$1"; else echo "@@SKIP $2"; fi
}
as_dev() { runuser -u "$(id -un 1000)" -- env -i HOME=/home/dev USER="$(id -un 1000)" LOGNAME="$(id -un 1000)" SHELL=/bin/bash LANG=C.UTF-8 TMPDIR=/tmp \
  PATH=/home/dev/.local/bin:/usr/local/bin:/usr/bin:/bin \
  ${https_proxy:+https_proxy="$https_proxy" HTTPS_PROXY="$https_proxy"} "$@"; }

scripts() { # our own commands; refreshed on every setup run
  install -m 755 "$G/session.sh" /usr/local/bin/tabdesk-session
  install -m 755 "$G"/bin/* /usr/local/bin/
}
language() { # the device's language, plus English as a fallback
  local l=${ORVA_LOCALE:-en_US}
  sed -i "s/^# *\(en_US.UTF-8\|$l.UTF-8\)/\1/" /etc/locale.gen; locale-gen
}
input_method() { # one or more of ko ja zh vi; the first run follows the device's language
  local i
  for i in ${ORVA_INPUTS//,/ }; do
    case $i in ko) inst fcitx5-hangul;; ja) inst fcitx5-mozc;; zh) inst fcitx5-chinese-addons;; vi) inst fcitx5-unikey;; esac
  done
}
sudoers() { # by number, because the person can rename the user
  rm -f /etc/sudoers.d/dev; echo '#1000 ALL=(ALL) NOPASSWD: ALL' > /etc/sudoers.d/orva; chmod 440 /etc/sudoers.d/orva
}
shell_rc() { grep -q 'share/tabdesk/bashrc' /home/dev/.bashrc || echo '. /usr/local/share/tabdesk/bashrc' >> /home/dev/.bashrc; }
base() {
  printf '#!/bin/sh\nexit 101\n' > /usr/sbin/policy-rc.d; chmod 755 /usr/sbin/policy-rc.d
  # Leave out manuals: thousands of small files that PRoot unpacks slowly.
  printf 'path-exclude=/usr/share/man/*\npath-exclude=/usr/share/doc/*\npath-include=/usr/share/doc/*/copyright\n' > /etc/dpkg/dpkg.cfg.d/tabdesk
  echo 'APT::Sandbox::User "root";' > /etc/apt/apt.conf.d/99tabdesk
  cat > /etc/apt/sources.list <<S
deb https://deb.debian.org/debian trixie main contrib
deb https://deb.debian.org/debian trixie-updates main contrib
deb https://security.debian.org/debian-security trixie-security main contrib
S
  dpkg --configure -a
  $APT update
  inst locales git ripgrep python3 python3-pip python3-venv build-essential openssh-client \
    curl wget nano vim-tiny less procps psmisc unzip zip file jq bash-completion tzdata xdg-utils
  language
  id 1000 >/dev/null 2>&1 || useradd -m -u 1000 -s /bin/bash dev
  sudoers
  scripts
  shell_rc
  chown -R 1000:1000 /home/dev
}
node_js() {
  curl -fsSL --retry 5 https://deb.nodesource.com/gpgkey/nodesource.gpg.key | gpg --dearmor --yes -o /usr/share/keyrings/nodesource.gpg
  echo "deb [arch=$ARCH signed-by=/usr/share/keyrings/nodesource.gpg] https://deb.nodesource.com/node_24.x nodistro main" > /etc/apt/sources.list.d/nodesource.list
  $APT update; inst nodejs; node --version
}
claude_works() { as_dev timeout 120 claude --version; }
claude_code() {
  as_dev bash -c 'set -o pipefail; curl -fsSL --retry 5 https://claude.ai/install.sh | bash' || true
  claude_works && return 0
  echo "native build did not run; trying npm"
  rm -f /home/dev/.local/bin/claude
  npm install -g @anthropic-ai/claude-code@stable || true
  claude_works && return 0
  echo "falling back to the last Node.js-based release"
  npm install -g @anthropic-ai/claude-code@2.1.112
  as_dev bash -c 'mkdir -p ~/.claude; [ -e ~/.claude/settings.json ] || echo "{\"env\":{\"DISABLE_AUTOUPDATER\":\"1\"}}" > ~/.claude/settings.json'
  claude_works
}
desktop() {
  inst tigervnc-standalone-server xauth x11-xserver-utils xclip dbus dbus-x11 at-spi2-core \
    xfwm4 xfce4-panel xfdesktop4 xfce4-settings xfconf thunar xfce4-terminal mousepad \
    xfce4-whiskermenu-plugin gvfs libglib2.0-bin arc-theme elementary-xfce-icon-theme fonts-noto-cjk fonts-noto-core fonts-noto-color-emoji xfce4-docklike-plugin \
    fcitx5 fcitx5-frontend-gtk3 fcitx5-frontend-gtk4 fcitx5-config-qt
}
gestures() { $APT update; inst xdotool wmctrl x11-utils xfce4-docklike-plugin fonts-noto-cjk fonts-noto-core; }
browser() {
  $APT update
  inst firefox-esr
  local l=${ORVA_LOCALE:-en_US}; inst "firefox-esr-l10n-${l%%_*}" || inst "firefox-esr-l10n-${l,,}" || true
  # User namespaces are unavailable to Android apps, so the content sandbox cannot start.
  mkdir -p /etc/firefox-esr
  echo 'pref("security.sandbox.content.level", 0); pref("intl.locale.requested", "");' > /etc/firefox-esr/tabdesk.js
}
vscode() {
  curl -fsSL --retry 5 https://packages.microsoft.com/keys/microsoft.asc | gpg --dearmor --yes -o /usr/share/keyrings/microsoft.gpg
  echo "deb [arch=$ARCH signed-by=/usr/share/keyrings/microsoft.gpg] https://packages.microsoft.com/repos/code stable main" > /etc/apt/sources.list.d/tabdesk-code.list
  echo 'code code/add-microsoft-repo boolean false' | debconf-set-selections || true
  $APT update; inst code
  [ -x /usr/share/code/bin/code ]
}
java_ok() { local j; for j in /usr/lib/jvm/java-*/bin/java; do timeout 60 "$j" "$@" -version && return 0; done; return 1; }
java_jdk() {
  local log=/home/dev/java-install.log o good=
  $APT update # the lists are gone after an earlier completed setup
  inst default-jdk-headless && java_ok && return 0
  unset JAVA_TOOL_OPTIONS # the options below must be judged on their own
  # Some ARMv9 chips report CPU features that the JVM then cannot use. Look for options that run,
  # and let the unfinished package scripts, which start Java themselves, use them too.
  { uname -a; grep -m1 Features /proc/cpuinfo; java_ok; } > $log 2>&1 || true
  for o in "-XX:UseSVE=0" "-XX:UseSVE=0 -XX:-UseContainerSupport" "-XX:TieredStopAtLevel=1 -XX:-UseContainerSupport" "-Xint -XX:-UseContainerSupport"; do
    echo "== $o" >> $log
    if java_ok $o >> $log 2>&1; then good=$o; break; fi
  done
  if [ -n "$good" ]; then
    export JAVA_TOOL_OPTIONS="$good"
    if dpkg --configure -a >> $log 2>&1 && inst default-jdk-headless >> $log 2>&1; then
      printf 'export JAVA_TOOL_OPTIONS="%s"\n' "$good" > /etc/profile.d/tabdesk-java.sh
      grep -q tabdesk-java /home/dev/.bashrc || echo '. /etc/profile.d/tabdesk-java.sh' >> /home/dev/.bashrc
      return 0
    fi
  fi
  # Leave no half-installed packages behind: they would break every later apt command.
  local bad; bad=$(dpkg-query -W -f '${Package}\n' '*-jdk-headless' '*-jre-headless' ca-certificates-java java-common 2>/dev/null) || true
  tail -c 3000 $log
  dpkg --purge --force-all $bad >> $log 2>&1 || true
  dpkg --configure -a >> $log 2>&1 || true
  return 1
}
claude_app() {
  local K=/usr/share/keyrings/claude-desktop-archive-keyring.asc
  curl -fsSL --retry 5 -o $K https://downloads.claude.ai/claude-desktop/key.asc
  gpg --show-keys --with-colons $K 2>/dev/null | grep -q '^fpr:*31DDDE24DDFAB679F42D7BD2BAA929FF1A7ECACE:'
  echo "deb [arch=amd64,arm64 signed-by=$K] https://downloads.claude.ai/claude-desktop/apt/stable stable main" > /etc/apt/sources.list.d/claude-desktop.list
  # Without the recommended QEMU packages: Cowork needs hardware virtualization, which apps cannot use here.
  $APT update; inst claude-desktop gnome-keyring libayatana-appindicator3-1 libasound2t64 socat exo-utils
  mkdir -p /home/dev/.local/share/applications
  sed 's#^Exec=claude-desktop#Exec=/usr/local/bin/claude-desktop#' /usr/share/applications/com.anthropic.Claude.desktop > /home/dev/.local/share/applications/com.anthropic.Claude.desktop
}
finish() {
  scripts; sudoers; shell_rc
  language
  $APT update; input_method
  mkdir -p /home/dev/projects /home/dev/Desktop /home/dev/tablet
  # Keep anything the user already changed. The look itself is refreshed by session.sh.
  cp -rnT "$G/home" /home/dev || true
  rm -f /home/dev/dock.rc
  chown -R 1000:1000 /home/dev
  apt-get clean; rm -rf /var/lib/apt/lists/*
}

has() { [[ ",${ORVA_PARTS-claude,browser,vscode,java}," == *",$1,"* ]]; }
# Order matters: what is needed for a first look comes first, optional programs after it.
LIST=(base node desktop gestures)
has claude && LIST+=(claude claudeapp)
has browser && LIST+=(browser)
has vscode && LIST+=(vscode)
has java && LIST+=(java)
LIST+=(finish)
TOTAL=${#LIST[@]}
declare -A RUN=([node]=node_js [claude]=claude_code [claudeapp]=claude_app [java]=java_jdk)
for s in "${LIST[@]}"; do
  case $s in
    java) optional java java java_jdk;;
    finish) rm -f "$MARK"/finish*; stage finish finish finish;;
    *) stage "$s" "$s" "${RUN[$s]:-$s}";;
  esac
done
echo "@@DONE"
