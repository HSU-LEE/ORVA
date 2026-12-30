# Window actions for gestures; sourced by session.sh. Uses short-lived tools only, no extra daemon.
# Nothing here may keep the session waiting: a stuck program would block every later gesture.
for t in xdotool wmctrl xprop; do eval "$t() { timeout 2 /usr/bin/$t \"\$@\"; }"; done
win_active() { xdotool getactivewindow 2>/dev/null; }
win_class() { xprop -id "$1" WM_CLASS 2>/dev/null | sed 's/.*= //; s/"//g'; }
# Ids of normal windows, oldest first (WM_CLASS of the desktop and panel are left out).
win_ids() { wmctrl -lx 2>/dev/null | awk '$2 >= 0 && tolower($3) !~ /xfdesktop|xfce4-panel|wrapper-2|whiskermenu/ {print $1}'; }

# Prints one line per window, top of the stack first: id|x|y|w|h|minimized|class|title
win_list() {
  local ids stack id info; local -A cls title min geo
  while read -r id _ c _ t; do ids+=" $id"; cls[$((id))]=${c##*.}; title[$((id))]=$t; done < <(wmctrl -lx | awk '$2 >= 0 && tolower($3) !~ /xfdesktop|xfce4-panel|wrapper-2|whiskermenu/')
  if [ -n "$ids" ]; then
    local args=(); for id in $ids; do args+=(getwindowgeometry --shell "$id"); done
    local w x y ww
    while IFS== read -r k v; do case $k in WINDOW) w=$v;; X) x=$v;; Y) y=$v;; WIDTH) ww=$v;; HEIGHT) geo[$w]="$x $y $ww $v";; esac; done < <(xdotool "${args[@]}" 2>/dev/null)
    # xdotool counts the title bar twice; report the whole frame instead.
    local st l r t b h; for id in $ids; do
      l=0 r=0 t=0 b=0; st=$(xprop -id "$id" _NET_WM_STATE _NET_FRAME_EXTENTS 2>/dev/null)
      [[ $st == *HIDDEN* ]] && min[$((id))]=1
      [[ $st =~ EXTENTS\(CARDINAL\)\ =\ ([0-9]+),\ ([0-9]+),\ ([0-9]+),\ ([0-9]+) ]] && l=${BASH_REMATCH[1]} r=${BASH_REMATCH[2]} t=${BASH_REMATCH[3]} b=${BASH_REMATCH[4]}
      read -r x y ww h <<< "${geo[$((id))]}"
      geo[$((id))]="$((x - 2*l))|$((y - 2*t))|$((ww + l + r))|$((h + t + b))"
    done
    stack=$(xprop -root _NET_CLIENT_LIST_STACKING | sed 's/.*# //; s/,//g')
    local rev=; for id in $stack; do rev="$id $rev"; done
    for id in $rev; do id=$((id)); [ -n "${geo[$id]}" ] && printf '@@WIN %s|%s|%s|%s|%s\n' "$id" "${geo[$id]}" "${min[$id]:-0}" "${cls[$id]}" "${title[$id]//|//}"; done
  fi
  echo "@@WINEND"
}
win_cycle() { # 1 = next, -1 = previous, in a fixed order so that back always undoes forward
  local a ids=() i; a=$(win_active); mapfile -t ids < <(win_ids)
  local n=${#ids[@]}; [ "$n" -eq 0 ] && { echo "@@HUD !nowindow"; return; }
  local pos=0; for i in "${!ids[@]}"; do [ "$((ids[i]))" = "${a:-0}" ] && pos=$i; done
  local to=${ids[$(( (pos + $1 + n) % n ))]}
  wmctrl -ia "$to"; echo "@@HUD $(xdotool getwindowname $((to)) 2>/dev/null)"
}
win_place() { # left | right : half of the area above the taskbar
  local a wa x y w h l r t b; a=$(win_active); [ -z "$a" ] && return
  read -r x y w h < <(xprop -root _NET_WORKAREA | sed 's/.*= //; s/,//g')
  read -r l r t b < <(xprop -id "$a" _NET_FRAME_EXTENTS | sed -n 's/.*= //; s/,//gp'); : "${l:=0}" "${r:=0}" "${t:=0}" "${b:=0}"
  wmctrl -ir "$a" -b remove,maximized_vert,maximized_horz
  local half=$((w / 2)); [ "$1" = right ] && x=$((x + w - half))
  wmctrl -ir "$a" -e "0,$x,$y,$((half - l - r)),$((h - t - b))"
}
win_key() { # an editing command, sent the way the front program expects it
  local a c k; a=$(win_active); [ -z "$a" ] && return; c=$(win_class "$a")
  case "$c" in
    *[Tt]erminal*|*xterm*)
      # Ctrl+C and Ctrl+Z would stop whatever runs in the terminal.
      case $1 in copy) k=ctrl+shift+c;; paste) k=ctrl+shift+v;; find) k=ctrl+shift+f;; all) k=ctrl+shift+a;; tab) k=ctrl+shift+t;; new) k=ctrl+shift+n;;
        closetab) k=ctrl+shift+w;; undo|redo) echo "@@HUD !noundo";; esac;;
    *) # Ctrl+Insert copies everywhere, and unlike Ctrl+C is harmless in VS Code's terminal
      case $1 in copy) k=ctrl+Insert;; paste) k=ctrl+v;; cut) k=ctrl+x;; undo) k=ctrl+z;; redo) k=ctrl+shift+z;; all) k=ctrl+a;; save) k=ctrl+s;;
        find) k=ctrl+f;; tab) k=ctrl+t;; new) k=ctrl+n;; closetab) k=ctrl+w;; esac;;
  esac
  [ -n "$k" ] && xdotool key --clearmodifiers "$k"
}
win_act() {
  local a
  case $1 in
    list) win_list;;
    next) win_cycle 1;; prev) win_cycle -1;;
    desktop) if wmctrl -m | grep -q 'mode: ON'; then wmctrl -k off; else wmctrl -k on; fi;;
    left|right) win_place "$1";;
    max) a=$(win_active); [ -n "$a" ] && wmctrl -ir "$a" -b toggle,maximized_vert,maximized_horz;;
    min) a=$(win_active); [ -n "$a" ] && xdotool windowminimize "$a";;
    menu) timeout 3 xfce4-popup-whiskermenu >/dev/null 2>&1;;
    copy|paste|cut|undo|redo|all|save|find|tab|new|closetab) win_key "$1";;
    quit) a=$(win_active); [ -n "$a" ] && wmctrl -ic "$a";;
    focus) [[ $2 =~ ^[0-9]+$ ]] && wmctrl -ia "$(printf '0x%08x' "$2")";;
    close) [[ $2 =~ ^[0-9]+$ ]] && wmctrl -ic "$(printf '0x%08x' "$2")"; sleep 0.25; win_list;;
  esac
}
