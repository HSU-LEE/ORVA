#!/bin/bash
# Desktop session, run as user dev. Args: width height dpi. Appearance comes from $RUN/settings.
# Ends when stdin says "quit" or closes (= the Android app went away), or when the start menu asks.
# Starts the desktop parts itself instead of using xfce4-session, to keep the process count low:
# Android 12+ kills an app's processes once there are more than 32.
W=${1:-1866}; H=${2:-1168}; DPI=${3:-120}; RUN=/run/tabdesk; G=/usr/local/share/tabdesk
export DISPLAY=:1 XDG_RUNTIME_DIR=/tmp/runtime-dev XDG_SESSION_TYPE=x11 XDG_CURRENT_DESKTOP=XFCE DESKTOP_SESSION=xfce
export GTK_IM_MODULE=fcitx QT_IM_MODULE=fcitx XMODIFIERS=@im=fcitx LIBGL_ALWAYS_SOFTWARE=1
export NO_AT_BRIDGE=1 GTK_A11Y=none GTK_USE_PORTAL=0 GSETTINGS_BACKEND=keyfile GIO_USE_VOLUME_MONITOR=unix GVFS_DISABLE_FUSE=1
export XDG_CONFIG_DIRS=/etc/xdg XDG_DATA_DIRS=/usr/local/share:/usr/share XAUTHORITY=$HOME/.Xauthority
cd "$HOME"
locale -a 2>/dev/null | grep -qi "^${LANG%%.*}.utf-\\?8$" || export LANG=C.UTF-8
# The look belongs to the app version. Replace it as a whole when that changes, before anything reads it.
LOOK=10
if [ "$(cat .config/orva-look 2>/dev/null)" != $LOOK ]; then
  rm -rf .config/xfce4/xfconf .config/xfce4/panel
  mkdir -p .config .local/share/themes .local/share/applications Desktop projects
  cp -r "$G"/home/.config/xfce4 .config/
  rm -rf .local/share/themes/ORVA*; cp -r "$G"/look/themes/. .local/share/themes/
  cp "$G"/home/.local/share/applications/*.desktop .local/share/applications/
  rm -f Desktop/[1-8]-*.desktop .local/share/applications/orva-slicer.desktop
  echo $LOOK > .config/orva-look
fi
# Dock: installed programs only. One that appears later is added once; what the person removes stays removed.
mkdir -p .config/xfce4/panel; touch .config/orva-dock
RC=.config/xfce4/panel/docklike-10.rc
[ -e "$RC" ] || { sed 's#^pinned=.*#pinned=#' "$G/home/dock.rc" > "$RC"; : > .config/orva-dock; }
for id in thunar com.anthropic.Claude code xfce4-terminal firefox-esr orva-settings; do
  grep -qx "$id" .config/orva-dock && continue
  for d in "$HOME/.local/share/applications" /usr/share/applications; do
    [ -e "$d/$id.desktop" ] || continue
    t=$(sed -n 's/^TryExec=//p' "$d/$id.desktop" | head -1)
    [ -z "$t" ] || [ -x "$t" ] || break
    sed -i "s#^pinned=.*#&$d/$id.desktop;#" "$RC"; echo "$id" >> .config/orva-dock; break
  done
done
rm -rf /tmp/.X1-lock /tmp/.X11-unix/X1 "$RUN/x.sock" "$RUN/quit" "$XDG_RUNTIME_DIR"
mkdir -p -m 700 "$XDG_RUNTIME_DIR"; mkdir -p -m 1777 /tmp/.X11-unix /tmp/.ICE-unix
mkdir "$XDG_RUNTIME_DIR/services"
for s in org.xfce.Xfconf org.gtk.vfs.Daemon org.gtk.vfs.Metadata org.freedesktop.secrets org.gnome.keyring \
  org.gnome.keyring.SystemPrompter org.gnome.keyring.PrivatePrompter org.xfce.FileManager org.xfce.Thunar org.xfce.Thunar.FileManager1; do
  [ -e "/usr/share/dbus-1/services/$s.service" ] && ln -s "/usr/share/dbus-1/services/$s.service" "$XDG_RUNTIME_DIR/services/"
done
xauth -q -f "$XAUTHORITY" add :1 . "$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')"
Xvnc :1 -geometry "${W}x${H}" -depth 24 -dpi "$DPI" -rfbport -1 -rfbunixpath "$RUN/x.sock" \
  -SecurityTypes None -AlwaysShared -AcceptSetDesktopSize -nolisten tcp -nolisten local \
  -auth "$XAUTHORITY" -desktop TabDesk -FrameRate 60 -CompareFB 2 2>/tmp/xvnc.log &
XPID=$!
for _ in $(seq 150); do [ -S "$RUN/x.sock" ] && [ -S /tmp/.X11-unix/X1 ] && break; kill -0 $XPID 2>/dev/null || { tail -5 /tmp/xvnc.log; echo "@@FAIL Xvnc"; exit 1; }; sleep 0.1; done

{ read -r DBUS_SESSION_BUS_ADDRESS; read -r BUS; } < <(dbus-daemon --config-file="$G/session-bus.conf" --fork --print-address --print-pid)
# There is no system bus on Android; pointing at ours turns long waits and errors into a quick "not available".
export DBUS_SESSION_BUS_ADDRESS DBUS_SYSTEM_BUS_ADDRESS=$DBUS_SESSION_BUS_ADDRESS

set_x() { xfconf-query -c "$1" -p "$2" -n -t "$3" -s "$4" 2>/dev/null; }
set_x xsettings /Xft/DPI int "$DPI"
M=/plugins/plugin-1
set_x xfce4-panel $M/command-logout string /usr/local/bin/tabdesk-quit
for c in lockscreen switchuser restart shutdown profile; do set_x xfce4-panel $M/show-command-$c bool false; done
set_x xfce4-panel $M/show-command-logout bool true
. "$G/look.sh"
look_apply
inputs_apply

declare -A PIDS TRIES
CMDS=(xfsettingsd xfwm4 xfce4-panel xfdesktop "fcitx5 --disable=wayland,waylandim,notifications,dbusmenu-gtk")
launch() { ${CMDS[$1]} </dev/null & PIDS[$1]=$!; }
for i in "${!CMDS[@]}"; do launch "$i"; [ "$i" = 1 ] && sleep 0.5; done
. "$G/windows.sh"
[ -n "$ORVA_NAME" ] && ! git config --global user.name >/dev/null 2>&1 && git config --global user.name "$ORVA_NAME"
echo "@@READY"

while kill -0 $XPID 2>/dev/null && [ ! -e "$RUN/quit" ]; do
  read -r -t 5 line; rc=$?
  if [ $rc -eq 0 ]; then
    [ "$line" = quit ] && break
    # shellcheck disable=SC2086
    # The panel reads its style only when it starts; the loop below brings it back at once.
    if [ "$line" = "act look" ]; then look_apply; TRIES[2]=0; kill "${PIDS[2]}"; wait "${PIDS[2]}" 2>/dev/null; launch 2; continue; fi
    case $line in "act "*) set -f; win_act ${line#act }; set +f;; esac
    continue
  elif [ $rc -le 128 ]; then break; fi
  for i in "${!CMDS[@]}"; do
    kill -0 "${PIDS[$i]}" 2>/dev/null && continue
    TRIES[$i]=$(( ${TRIES[$i]:-0} + 1 ))
    if [ "${TRIES[$i]}" -le 5 ]; then echo "restarting ${CMDS[$i]%% *}"; launch "$i"; fi
  done
done
# Let programs close properly before the screen goes away.
pkill -TERM -u "$(id -u)" -x 'claude-desktop|code|firefox-esr' 2>/dev/null && sleep 1.5
kill "${PIDS[@]}" 2>/dev/null; sleep 0.3
kill "$BUS" $XPID 2>/dev/null
echo "@@BYE"
