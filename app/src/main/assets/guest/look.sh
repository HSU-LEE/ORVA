# Applies the person's choices to the desktop; sourced by session.sh, and rerun live by "act look".
# The app writes $RUN/settings as KEY=value lines. Only known values are accepted.
# Every program started costs time under PRoot, so this file asks bash itself wherever it can.
declare -A CHOICE SENT
look_load() { # reads the settings; CHOSEN is all of them in one line, without the battery
  local k v; CHOICE=() CHOSEN=
  while IFS='=' read -r k v; do
    [[ -z $k || -n ${CHOICE[$k]+x} ]] && continue
    CHOICE[$k]=$v; case $k in battery|charging) ;; *) CHOSEN+="$k=$v;";; esac
  done < <(cat "$RUN/settings" 2>/dev/null; echo)
}
look_get() { [[ ${CHOICE[$2]} =~ ^($3)$ ]] && printf -v "$1" %s "${CHOICE[$2]}" || printf -v "$1" %s "$4"; } # variable name pattern default
set_x() { # channel property type value; not sent again while it stays the same
  [ "${SENT[$1$2]}" = "=$4" ] && return
  xfconf-query -c "$1" -p "$2" -n -t "$3" -s "$4" 2>/dev/null && SENT[$1$2]="=$4"
}
look_apply() {
  local theme accent paper dock hide side fx r
  look_get theme theme 'dark|light' dark; look_get accent accent '[0-9a-f]{6}' 4cc3ff; look_get paper paper 'tide|ember|moss|mist|custom' tide
  look_get dock dock 'bottom|left|right' bottom; look_get hide dockhide 'never|smart|always' smart; look_get side buttons 'left|right' left
  look_get fx effects '0|1' 1
  r="$((16#${accent:0:2})),$((16#${accent:2:2})),$((16#${accent:4:2}))"
  local bar gtk wm icons colors glass
  if [ "$theme" = light ]; then
    bar='0.97 0.975 0.985 0.78' gtk=Arc wm=ORVA-Light icons=ORVA-Light glass='#f7f8fa'
    colors='bg #f3f4f7|bar #eef0f4|side #eaecf1|view #ffffff|raised #ffffff|field #ffffff|ink #1b1e24|soft #5f6673|line rgba(0,0,0,0.10)|hover rgba(0,0,0,0.055)|pick rgba(0,0,0,0.10)|term #fbfbfd|panel_ink #1b1e24'
  else
    bar='0.055 0.065 0.085 0.66' gtk=Arc-Dark wm=ORVA icons=ORVA glass='#262b34'
    colors='bg #1b1f27|bar #20252e|side #171b22|view #13161c|raised #262b35|field #2a303b|ink #eef0f4|soft #a0a7b4|line rgba(255,255,255,0.09)|hover rgba(255,255,255,0.07)|pick rgba(255,255,255,0.13)|term #12151b|panel_ink #f5f6f8'
  fi
  # Without a compositor nothing can be transparent.
  [ "$fx" = 0 ] && bar="${bar% *} 1"
  mkdir -p "$HOME/.config/gtk-3.0"
  {
    echo "/* Written by ORVA from its settings. Your own rules can go into user.css next to this file. */"
    echo "@define-color o_accent #$accent; @define-color o_on_accent #14161b; @define-color theme_selected_bg_color #$accent; @define-color theme_selected_fg_color #14161b;"
    tr '|' '\n' <<< "$colors" | sed -E 's/^([a-z_]+) (.*)$/@define-color o_\1 \2;/'
    cat "$G/look/gtk.css"
    if [ "$fx" = 1 ]; then echo ".xfce4-panel #docklike-plugin { background: alpha($glass, 0.80); border-radius: 20px; padding: 3px 5px; margin: 6px; }"
    else echo ".xfce4-panel #docklike-plugin { background: $glass; padding: 3px 5px; }"; fi
    cat "$HOME/.config/gtk-3.0/user.css" 2>/dev/null || true
  } > "$HOME/.config/gtk-3.0/gtk.css.new" && mv "$HOME/.config/gtk-3.0/gtk.css.new" "$HOME/.config/gtk-3.0/gtk.css"
  terminal_look "$theme" "$accent"
  set_x xsettings /Net/ThemeName string "$gtk"
  set_x xsettings /Net/IconThemeName string "$icons"
  set_x xfwm4 /general/theme string "$wm"
  set_x xfwm4 /general/button_layout string "$([ "$side" = left ] && echo 'CHM|' || echo '|HMC')"
  set_x xfwm4 /general/use_compositing bool "$([ "$fx" = 1 ] && echo true || echo false)"
  local file="$G/look/$paper.jpg"; [ "$paper" = custom ] && [ -s "$RUN/wallpaper" ] && file=$RUN/wallpaper
  set_x xfce4-desktop /backdrop/screen0/monitorVNC-0/workspace0/last-image string "$file"
  set_x xfce4-panel /panels/dark-mode bool "$([ "$theme" = light ] && echo false || echo true)"
  # shellcheck disable=SC2086
  set -- $bar
  xfconf-query -c xfce4-panel -p /panels/panel-1/background-rgba -n -a -t double -s "$1" -t double -s "$2" -t double -s "$3" -t double -s "$4" 2>/dev/null
  local pos=10 mode=0; case $dock in left) pos=7 mode=1;; right) pos=3 mode=1;; esac
  set_x xfce4-panel /panels/panel-2/mode uint $mode
  set_x xfce4-panel /panels/panel-2/position string "p=$pos;x=0;y=0"
  set_x xfce4-panel /panels/panel-2/autohide-behavior uint "$(case $hide in never) echo 0;; smart) echo 1;; *) echo 2;; esac)"
  set_x xfce4-panel /plugins/plugin-1/button-icon string "$G/look/menu-$theme.png"
  sed -i "s/^indicatorColor=.*/indicatorColor=rgb($r)/" "$HOME/.config/xfce4/panel/docklike-10.rc" 2>/dev/null
}
inputs_apply() { # input methods the person chose, switched with the Hangul key or Shift+Space
  local want i n=0 im out last=$HOME/.config/orva-inputs; look_get want inputs '[a-z,]*' ''
  # Rewritten only for a new choice, so that layouts added in the input settings stay.
  [ -e "$HOME/.config/fcitx5/profile" ] && [ "$(cat "$last" 2>/dev/null)" = "=$want" ] && return; mkdir -p "$HOME/.config"; echo "=$want" > "$last"
  out=$'[Groups/0]\nName=Default\nDefault Layout=us\nDefaultIM=keyboard-us\n\n[Groups/0/Items/0]\nName=keyboard-us\nLayout=\n'
  for i in ${want//,/ }; do
    case $i in ko) im=hangul;; ja) im=mozc;; zh) im=pinyin;; vi) im=unikey;; *) continue;; esac
    n=$((n + 1)); out+=$'\n'"[Groups/0/Items/$n]"$'\n'"Name=$im"$'\nLayout=\n'
    [ $n = 1 ] && out=${out/DefaultIM=keyboard-us/DefaultIM=$im}
  done
  mkdir -p "$HOME/.config/fcitx5"; printf '%s\n[GroupOrder]\n0=Default\n' "$out" > "$HOME/.config/fcitx5/profile"
}

terminal_look() { # keeps everything else the person set in the terminal
  local p bg fg t=xfce4-terminal
  if [ "$1" = light ]; then bg='#fbfbfd' fg='#22262e'; p='#3b4252;#c8423b;#2f8f4e;#a86a00;#2563d9;#8a3fd1;#0f8596;#5f6673;#6b7280;#dc4c45;#36a05a;#bd7a05;#3b78ec;#9b54e0;#1597aa;#22262e'
  else bg='#12151b' fg='#dfe3ea'; p='#2b313c;#ff7a72;#6bdc9a;#f3c96b;#6fb1ff;#c39bff;#5fdcec;#c9cfda;#626b7b;#ff978f;#8ae9b1;#ffdb8a;#93c5ff;#d6b8ff;#8aeaf5;#f5f6f8'; fi
  set_x $t /color-background string "$bg"; set_x $t /color-foreground string "$fg"; set_x $t /color-palette string "$p"
  set_x $t /color-cursor-use-default bool false; set_x $t /color-cursor string "#$2"; set_x $t /color-cursor-foreground string "$bg"
  set_x $t /color-selection-use-default bool false; set_x $t /color-selection string '#14161b'; set_x $t /color-selection-background string "#$2"
  set_x $t /misc-menubar-default bool false; set_x $t /misc-toolbar-default bool false; set_x $t /misc-show-unsafe-paste-dialog bool false
}
launchers_apply() { # menu entries: tidy the list, and start Chromium based programs through our wrappers
  local A=$HOME/.local/share/applications id f; mkdir -p "$A"
  while read -r id; do [ -n "$id" ] && printf '[Desktop Entry]\nType=Application\nName=%s\nExec=true\nNoDisplay=true\nX-ORVA=hidden\n' "$id" > "$A/$id.desktop"; done < "$G/look/hidden.txt"
  # Taken from the packages each time: their ids and window names change between versions.
  rm -f "$A/code.desktop"
  while read -r f; do
    sed -E 's#^Exec=/usr/share/code/[^ ]+#Exec=/usr/local/bin/code#; s#^Name=Visual Studio Code$#Name=VS Code#; s#^Exec=claude-desktop#Exec=/usr/local/bin/claude-desktop#' "$f" > "$A/${f##*/}"
  done < <(grep -lE '^Exec=(/usr/share/code/|claude-desktop)' /usr/share/applications/*.desktop 2>/dev/null)
}

places_apply() { # the file manager's side list, in the person's language; only written once
  local b=$HOME/.config/gtk-3.0/bookmarks p d m; [ -e "$b" ] && return
  case $LANG in ko*) p=프로젝트 d=다운로드 m='내 기기';; ja*) p=プロジェクト d=ダウンロード m=この端末;; zh*) p=项目 d=下载 m=我的设备;; es*) p=Proyectos d=Descargas m='Mi dispositivo';;
    fr*) p=Projets d=Téléchargements m='Mon appareil';; de*) p=Projekte d=Downloads m='Mein Gerät';; pt*) p=Projetos d=Downloads m='Meu dispositivo';; *) p=Projects d=Downloads m='My device';; esac
  mkdir -p "${b%/*}"; printf 'file://%s/projects %s\nfile://%s/Downloads %s\nfile://%s/device %s\n' "$HOME" "$p" "$HOME" "$d" "$HOME" "$m" > "$b"
}
browser_apply() { # without a browser of its own the desktop hands links to Android's
  local H=$HOME/.local/share/xfce4/helpers A=$HOME/.local/share/applications m=$HOME/.config/mimeapps.list h=$HOME/.config/xfce4/helpers.rc to web
  if command -v firefox-esr >/dev/null; then to=firefox-esr web=firefox; rm -f "$A/orva-browser.desktop"
  else
    to=orva-browser web=custom-WebBrowser; mkdir -p "$H"
    printf '[Desktop Entry]\nType=Application\nName=Android\nExec=/usr/local/bin/open-android %%u\nNoDisplay=true\nMimeType=x-scheme-handler/http;x-scheme-handler/https;\n' > "$A/orva-browser.desktop"
    printf '[Desktop Entry]\nVersion=1.0\nType=X-XFCE-Helper\nName=Android\nNoDisplay=true\nX-XFCE-Category=WebBrowser\nX-XFCE-Commands=/usr/local/bin/open-android\nX-XFCE-CommandsWithParameter=/usr/local/bin/open-android "%%s"\n' > "$H/custom-WebBrowser.desktop"
  fi
  touch "$m" "$h"; grep -q '^\[Default Applications\]' "$m" || echo '[Default Applications]' >> "$m"
  local k; for k in x-scheme-handler/http x-scheme-handler/https; do
    # Only our own two values are switched; a browser the person chose stays.
    if ! grep -q "^$k=" "$m"; then sed -i "/^\[Default Applications\]/a $k=$to.desktop" "$m"; else sed -E -i "s#^$k=(firefox-esr|orva-browser)\.desktop.*#$k=$to.desktop#" "$m"; fi
  done
  grep -q '^inode/directory=' "$m" || sed -i '/^\[Default Applications\]/a inode/directory=thunar.desktop' "$m"
  if ! grep -q '^WebBrowser=' "$h"; then echo "WebBrowser=$web" >> "$h"; else sed -E -i "s#^WebBrowser=(firefox|custom-WebBrowser)\$#WebBrowser=$web#" "$h"; fi
}
clock_apply() { # battery (percent, charging) beside the clock: full screen hides Android's own
  local f b= h bat on; look_get h clock '12|24' 24; look_get bat battery '[0-9]{1,3}' ''; look_get on charging '0|1' 0
  [[ $1 =~ ^[0-9]{1,3}$ ]] && bat=$1 on=${2:-0} CHOICE[battery]=$1 CHOICE[charging]=${2:-0}
  [ "$h" = 24 ] && f='%b %-d (%a)  %H:%M' || case $LANG in ko*|ja*|zh*) f='%b %-d (%a)  %p %-I:%M';; *) f='%b %-d (%a)  %-I:%M %p';; esac
  if [ -n "$bat" ]; then b="$bat%%"; [ "$on" = 1 ] && b+=' ⚡'; b+='    '; fi
  set_x xfce4-panel /plugins/plugin-5/digital-time-format string "$b$f"
}
# Dock: installed programs only. One that appears later is added once; what the person removes stays removed.
dock_apply() {
  local RC code p id d t
  mkdir -p "$HOME"/.config/xfce4/panel; touch "$HOME"/.config/orva-dock
  RC=$HOME/.config/xfce4/panel/docklike-10.rc
  [ -e "$RC" ] || { sed 's#^pinned=.*#pinned=#' "$G/home/dock.rc" > "$RC"; : > "$HOME"/.config/orva-dock; }
  code=$(grep -l '^Exec=/usr/local/bin/code' "$HOME"/.local/share/applications/*.desktop 2>/dev/null | grep -iv url | head -1); code=${code##*/}; code=${code%.desktop}
  # Forget entries that no longer lead anywhere, such as an id a program has since dropped.
  for p in $(sed -n 's/^pinned=//p' "$RC" | tr ';' '\n'); do
    id=${p##*/}; id=${id%.desktop}
    [ -e "$HOME/.local/share/applications/$id.desktop" ] || [ -e "/usr/share/applications/$id.desktop" ] || { sed -i "/^pinned=/s#$p;##" "$RC"; sed -i "/^$id\$/d" "$HOME"/.config/orva-dock; }
  done
  for id in thunar com.anthropic.Claude $code xfce4-terminal firefox-esr orva-settings; do
    grep -qx "$id" "$HOME"/.config/orva-dock && continue
    for d in "$HOME/.local/share/applications" /usr/share/applications; do
      [ -e "$d/$id.desktop" ] || continue
      t=$(sed -n 's/^TryExec=//p' "$d/$id.desktop" | head -1)
      [ -z "$t" ] || [ -x "$t" ] || break
      sed -i "s#^pinned=.*#&$d/$id.desktop;#" "$RC"; echo "$id" >> "$HOME"/.config/orva-dock; break
    done
  done
}
