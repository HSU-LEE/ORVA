# Applies the person's choices to the desktop; sourced by session.sh, and rerun live by "act look".
# The app writes $RUN/settings as KEY=value lines. Only known values are accepted.
look_get() { local v; v=$(sed -n "s/^$1=//p" "$RUN/settings" 2>/dev/null | head -1); [[ $v =~ ^($2)$ ]] && echo "$v" || echo "$3"; }
look_apply() {
  local theme accent paper dock hide side fx clock r
  theme=$(look_get theme 'dark|light' dark); accent=$(look_get accent '[0-9a-f]{6}' 4cc3ff); paper=$(look_get paper 'tide|ember|moss|mist|custom' tide)
  dock=$(look_get dock 'bottom|left|right' bottom); hide=$(look_get dockhide 'never|smart|always' smart); side=$(look_get buttons 'left|right' left)
  fx=$(look_get effects '0|1' 1); clock=$(look_get clock '12|24' 24)
  r="$((16#${accent:0:2})),$((16#${accent:2:2})),$((16#${accent:4:2}))"
  local bar ink glass gtk wm
  if [ "$theme" = light ]; then bar='0.96 0.97 0.98 0.72'; ink='#22262e'; glass='alpha(#f6f7f9,0.80)'; gtk=Arc; wm=ORVA-Light; else bar='0.06 0.07 0.09 0.62'; ink='#f5f6f8'; glass='alpha(#262b34,0.78)'; gtk=Arc-Dark; wm=ORVA; fi
  # Without a compositor nothing can be transparent.
  if [ "$fx" = 0 ]; then bar="${bar% *} 1"; glass=${glass#alpha(}; glass=${glass%,*}; fi
  mkdir -p "$HOME/.config/gtk-3.0"
  cat > "$HOME/.config/gtk-3.0/gtk.css" <<C
/* Written by ORVA from its settings. Your own rules can go into user.css next to this file. */
@define-color theme_selected_bg_color #$accent;
.xfce4-panel { color: $ink; font-weight: 500; }
.xfce4-panel button { border: none; border-radius: 8px; box-shadow: none; padding: 0 8px; background: transparent; color: $ink; }
.xfce4-panel button:hover { background: alpha($ink, 0.12); }
.xfce4-panel button:checked { background: alpha($ink, 0.18); }
.xfce4-panel #docklike-plugin { background: $glass; border-radius: $([ "$fx" = 1 ] && echo 18 || echo 0)px; padding: 2px 4px; margin: $([ "$fx" = 1 ] && echo 6 || echo 0)px; }
#docklike-plugin button, #docklike-plugin .flat { border-radius: 14px; padding: 4px 6px; margin: 2px; }
selection, *:selected { background-color: #$accent; color: #14161b; }
switch:checked, scale highlight, progressbar progress { background-color: #$accent; border-color: #$accent; }
$(cat "$HOME/.config/gtk-3.0/user.css" 2>/dev/null)
C
  set_x xsettings /Net/ThemeName string "$gtk"
  set_x xsettings /Net/IconThemeName string "$([ "$theme" = light ] && echo elementary-xfce || echo elementary-xfce-dark)"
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
  set_x xfce4-panel /plugins/plugin-5/digital-time-format string "$([ "$clock" = 24 ] && echo '%b %-d (%a)  %H:%M' || echo '%b %-d (%a)  %p %I:%M')"
  sed -i "s/^indicatorColor=.*/indicatorColor=rgb($r)/" "$HOME/.config/xfce4/panel/docklike-10.rc" 2>/dev/null
}
inputs_apply() { # input methods the person chose, switched with the Hangul key or Shift+Space
  local want i n=0 im out; want=$(look_get inputs '[a-z,]*' '')
  out=$'[Groups/0]\nName=Default\nDefault Layout=us\nDefaultIM=keyboard-us\n\n[Groups/0/Items/0]\nName=keyboard-us\nLayout=\n'
  for i in ${want//,/ }; do
    case $i in ko) im=hangul;; ja) im=mozc;; zh) im=pinyin;; vi) im=unikey;; *) continue;; esac
    n=$((n + 1)); out+=$'\n'"[Groups/0/Items/$n]"$'\n'"Name=$im"$'\nLayout=\n'
    [ $n = 1 ] && out=${out/DefaultIM=keyboard-us/DefaultIM=$im}
  done
  mkdir -p "$HOME/.config/fcitx5"; printf '%s\n[GroupOrder]\n0=Default\n' "$out" > "$HOME/.config/fcitx5/profile"
}
