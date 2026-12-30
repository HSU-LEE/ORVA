#!/bin/bash
# Desktop session, run as user dev. Args: width height dpi. Appearance comes from $RUN/settings.
# Ends when stdin says "quit" or closes (= the Android app went away), or when the start menu asks.
# Starts the desktop parts itself instead of using xfce4-session, to keep the process count low:
# Android 12+ kills an app's processes once there are more than 32.
W=${1:-1866}; H=${2:-1168}; DPI=${3:-120}; RUN=/run/tabdesk; G=/usr/local/share/tabdesk
export DISPLAY=:1 XDG_RUNTIME_DIR=/tmp/runtime-dev XDG_SESSION_TYPE=x11 XDG_CURRENT_DESKTOP=XFCE DESKTOP_SESSION=xfce
export GTK_IM_MODULE=fcitx QT_IM_MODULE=fcitx XMODIFIERS=@im=fcitx LIBGL_ALWAYS_SOFTWARE=1
export MOZ_CRASHREPORTER_DISABLE=1 NO_AT_BRIDGE=1 GTK_A11Y=none GTK_USE_PORTAL=0 GSETTINGS_BACKEND=keyfile GIO_USE_VOLUME_MONITOR=unix GVFS_DISABLE_FUSE=1
export XDG_CONFIG_DIRS=/etc/xdg XDG_DATA_DIRS=/usr/local/share:/usr/share XAUTHORITY=$HOME/.Xauthority
cd "$HOME"
locale -a 2>/dev/null | grep -qi "^${LANG%%.*}.utf-\\?8$" || { locale -a 2>/dev/null | grep -qi "^en_US.utf-\\?8$" && export LANG=en_US.UTF-8 || export LANG=C.UTF-8; }
# The screen first: it gets ready while the rest is being prepared.
rm -rf /tmp/.X1-lock /tmp/.X11-unix/X1 "$RUN/x.sock" "$RUN/a.sock" "$RUN/quit" "$XDG_RUNTIME_DIR"
mkdir -p -m 700 "$XDG_RUNTIME_DIR"; mkdir -p -m 1777 /tmp/.X11-unix /tmp/.ICE-unix
mkdir "$XDG_RUNTIME_DIR/services"; SERVICES=()
for s in org.xfce.Xfconf org.gtk.vfs.Daemon org.gtk.vfs.Metadata org.freedesktop.secrets org.gnome.keyring \
  org.gnome.keyring.SystemPrompter org.gnome.keyring.PrivatePrompter org.xfce.FileManager org.xfce.Thunar org.xfce.Thunar.FileManager1; do
  [ -e "/usr/share/dbus-1/services/$s.service" ] && SERVICES+=("/usr/share/dbus-1/services/$s.service")
done
cp -s "${SERVICES[@]}" "$XDG_RUNTIME_DIR/services/"; cp "$G"/dbus/*.service "$XDG_RUNTIME_DIR/services/"
xauth -q -f "$XAUTHORITY" add :1 . "$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')"
Xvnc :1 -geometry "${W}x${H}" -depth 24 -dpi "$DPI" -rfbport -1 -rfbunixpath "$RUN/x.sock" \
  -SecurityTypes None -AlwaysShared -AcceptSetDesktopSize -SendPrimary=0 -SetPrimary=0 -nolisten tcp -nolisten local \
  -auth "$XAUTHORITY" -desktop TabDesk -FrameRate 60 -CompareFB 2 2>/tmp/xvnc.log &
XPID=$!
# The look belongs to the app version. Replace it as a whole when that changes, before anything reads it.
LOOK=15
if [ "$(cat .config/orva-look 2>/dev/null)" != $LOOK ]; then
  mkdir -p .config .local/share/themes .local/share/applications projects
  # Only what makes up the look is replaced. Shortcuts, terminal, files and dock belong to the person.
  X=.config/xfce4/xfconf/xfce-perchannel-xml; mkdir -p $X
  for f in xfce4-panel xfwm4 xsettings xfce4-desktop; do cp "$G/home/$X/$f.xml" $X/; done
  for f in thunar xfce4-terminal; do [ -e $X/$f.xml ] || cp "$G/home/$X/$f.xml" $X/; done
  mkdir -p .local/share/icons Downloads device
  rm -rf .local/share/themes/ORVA* .local/share/icons/ORVA*; cp -r "$G"/look/themes/. .local/share/themes/; cp -r "$G"/look/icon-themes/. .local/share/icons/
  printf 'XDG_DESKTOP_DIR="$HOME/"\nXDG_DOWNLOAD_DIR="$HOME/Downloads"\n' > .config/user-dirs.dirs
  rmdir tablet Desktop 2>/dev/null # empty leftovers of earlier versions
  python3 "$G/merge-settings.py" 2>/dev/null
  cp "$G"/home/.local/share/applications/*.desktop .local/share/applications/
  rm -f Desktop/[1-8]-*.desktop .local/share/applications/orva-slicer.desktop
  echo $LOOK > .config/orva-look
fi
. "$G/look.sh"
for _ in $(seq 150); do [ -S "$RUN/x.sock" ] && [ -S /tmp/.X11-unix/X1 ] && break; kill -0 $XPID 2>/dev/null || { tail -5 /tmp/xvnc.log; echo "@@FAIL Xvnc"; exit 1; }; sleep 0.1; done

{ read -r DBUS_SESSION_BUS_ADDRESS; read -r BUS; } < <(dbus-daemon --config-file="$G/session-bus.conf" --fork --print-address --print-pid)
# There is no system bus on Android; pointing at ours turns long waits and errors into a quick "not available".
export DBUS_SESSION_BUS_ADDRESS DBUS_SYSTEM_BUS_ADDRESS=$DBUS_SESSION_BUS_ADDRESS

# All of this only if something changed since the last start: a choice, the programs, the wallpaper, the person's css or the app.
look_load
installed() { stat -c %Y "$G" /usr/share/applications /usr/share/xfce4/panel/plugins 2>/dev/null | tr '\n' ' '; }
SYS=$(installed) # as it is at the start: what is installed later gets its menu entries at the next one
now() { echo "$LOOK $DPI $LANG $CHOSEN $SYS$(stat -c %Y "$RUN/wallpaper" "$HOME/.config/gtk-3.0/user.css" 2>/dev/null | tr '\n' ' ')"; }
# Written only after xfconfd has saved (it waits five seconds): otherwise being killed early would leave half a look for good.
stamp_soon() { rm -f "$HOME/.config/orva-applied"; [ ${#SENT[@]} -gt 5 ] && STAMP=$(now) STAMP_AT=$((SECONDS + 10)); }
STAMP=
if [ "$(cat .config/orva-applied 2>/dev/null)" != "$(now)" ]; then
# The panel's parts inside the panel instead of one process each; again after a package update.
inside=$(grep -li '^X-XFCE-Internal=false' /usr/share/xfce4/panel/plugins/{whiskermenu,systray,docklike}.desktop 2>/dev/null)
[ -n "$inside" ] && sed -i 's/^X-XFCE-Internal=.*/X-XFCE-Internal=true/I' $inside; SYS=$(installed)
launchers_apply
browser_apply
dock_apply
set_x xsettings /Xft/DPI int "$DPI"
M=/plugins/plugin-1
set_x xfce4-panel $M/command-logout string /usr/local/bin/tabdesk-quit
for c in lockscreen switchuser restart shutdown profile; do set_x xfce4-panel $M/show-command-$c bool false; done
set_x xfce4-panel $M/show-command-logout bool true
look_apply
places_apply
inputs_apply
stamp_soon
fi
clock_apply

# Sound goes to an imaginary speaker; the app plays what arrives there. Shared memory is not available to it.
sound() { rm -f "$RUN/a.sock"; exec pulseaudio -n --daemonize=no --exit-idle-time=-1 --disable-shm=yes --realtime=no --high-priority=no --log-target=null -L module-native-protocol-unix \
  -L "module-null-sink sink_name=orva rate=48000 channels=2" \
  -L "module-simple-protocol-unix source=orva.monitor record=true playback=false rate=48000 channels=2 socket=$RUN/a.sock" >/dev/null 2>&1; }
declare -A PIDS TRIES SINCE
CMDS=(xfsettingsd xfwm4 xfce4-panel xfdesktop "fcitx5 --disable=wayland,waylandim,notifications,dbusmenu-gtk")
command -v pulseaudio >/dev/null && CMDS+=(sound)
launch() { ${CMDS[$1]} </dev/null & PIDS[$1]=$! SINCE[$1]=$SECONDS; }
for i in "${!CMDS[@]}"; do launch "$i"; [ "$i" = 1 ] && sleep 0.5; done
. "$G/windows.sh"
[ -n "$ORVA_NAME" ] && ! git config --global user.name >/dev/null 2>&1 && git config --global user.name "$ORVA_NAME"
echo "@@READY"

stop_part() { # with a limit: a part that does not react must not hold up everything else
  local p=${PIDS[$1]}; kill "$p" 2>/dev/null
  for _ in $(seq 20); do kill -0 "$p" 2>/dev/null || break; sleep 0.1; done
  kill -9 "$p" 2>/dev/null; wait "$p" 2>/dev/null; TRIES[$1]=0
}
look_again() {
  look_load; look_apply; clock_apply; stop_part 2; launch 2; stamp_soon
  local want; look_get want inputs '[a-z,]*' ''
  # The input method writes its list when it ends, so it has to end first.
  [ "$(cat "$HOME/.config/orva-inputs" 2>/dev/null)" = "=$want" ] || { stop_part 4; inputs_apply; launch 4; }
}
while kill -0 $XPID 2>/dev/null && [ ! -e "$RUN/quit" ]; do
  [ -n "$STAMP" ] && [ $SECONDS -ge $STAMP_AT ] && { echo "$STAMP" > "$HOME/.config/orva-applied"; STAMP=; }
  read -r -t 5 line; rc=$?
  if [ $rc -eq 0 ]; then
    [ "$line" = quit ] && break
    # shellcheck disable=SC2086
    # The panel reads its style only when it starts; the loop below brings it back at once.
    if [ "$line" = "act look" ]; then look_again; continue; fi
    case $line in "act status "*) clock_apply ${line#act status }; continue;; esac
    case $line in "act open "*|"act image "*) line=${line#act }; path_act "${line%% *}" "${line#* }"; continue;; "act backup "*) backup_act "${line#act backup }"; continue;; esac
    case $line in "act "*) set -f; win_act ${line#act }; set +f;; esac
    continue
  elif [ $rc -le 128 ]; then break; fi
  for i in "${!CMDS[@]}"; do
    kill -0 "${PIDS[$i]}" 2>/dev/null && continue
    [ $((SECONDS - ${SINCE[$i]})) -gt 60 ] && TRIES[$i]=0 # it ran well for a while; only quick repeated crashes count
    TRIES[$i]=$(( ${TRIES[$i]:-0} + 1 ))
    if [ "${TRIES[$i]}" -le 5 ]; then echo "restarting ${CMDS[$i]%% *}"; launch "$i"; fi
  done
done
# Ask every window to close, as its button would, so that programs can save. Then wait a little.
for i in $(win_all | cut -d" " -f1); do wmctrl -ic "$i"; done
end=$((SECONDS + 4)); while [ $SECONDS -lt $end ] && [ -n "$(win_all)" ]; do sleep 0.25; done
# Not by user: /proc shows Android's number, not ours. PRoot only lets us reach our own programs anyway.
pkill -TERM -x 'claude-desktop|code|firefox-esr' 2>/dev/null && sleep 0.7
kill "${PIDS[@]}" 2>/dev/null; sleep 0.3
kill "$BUS" $XPID 2>/dev/null
echo "@@BYE"
