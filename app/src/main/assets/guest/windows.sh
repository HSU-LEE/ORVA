# Window actions for gestures; sourced by session.sh. Uses short-lived tools only, no extra daemon.
# Nothing here may keep the session waiting: a stuck program would block every later gesture.
for t in xdotool wmctrl xprop; do eval "$t() { timeout 2 /usr/bin/$t \"\$@\"; }"; done
win_active() { xdotool getactivewindow 2>/dev/null; }
win_class() { xprop -id "$1" WM_CLASS 2>/dev/null | sed 's/.*= //; s/"//g'; }
# Desktops: win_space sets CUR (from 0) and COUNT.
win_space() { local v; v=$(xprop -root _NET_CURRENT_DESKTOP _NET_NUMBER_OF_DESKTOPS 2>/dev/null)
  [[ $v =~ CURRENT_DESKTOP[^=]*=\ ([0-9]+) ]] && CUR=${BASH_REMATCH[1]} || CUR=0; [[ $v =~ NUMBER_OF[^=]*=\ ([0-9]+) ]] && COUNT=${BASH_REMATCH[1]} || COUNT=1; }
# Normal windows as "id desktop class", oldest first (the wallpaper and the panel are left out). Desktop -1 = on all of them.
win_all() { wmctrl -lx 2>/dev/null | awk 'tolower($3) !~ /xfdesktop|xfce4-panel|wrapper-2|whiskermenu/ {print $1, $2, $3}'; }
# Ids of the windows on the desktop in view.
win_ids() { win_space; win_all | awk -v c="$CUR" '$2 == c || $2 == -1 {print $1}'; }

# The window a gesture is meant for. After "show desktop" the active one is the wallpaper, which must be left alone.
win_target() { local a i; a=$(win_active); [ -n "$a" ] && for i in $(win_ids); do [ "$((i))" = "$a" ] && { echo "$a"; return; }; done; }

# Prints one line per window, top of the stack first: id|x|y|w|h|minimized|class|title
win_list() { # "all": every desktop, not only the one in view
  local ids stack id info; local -A cls title min geo; win_space; echo "@@SPC $CUR $COUNT"
  while read -r id _ c _ t; do ids+=" $id"; cls[$((id))]=${c##*.}; title[$((id))]=$t; done < <(wmctrl -lx | awk -v c="$CUR" -v all="$1" '(all || $2 == c || $2 == -1) && tolower($3) !~ /xfdesktop|xfce4-panel|wrapper-2|whiskermenu/')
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
  local a wa x y w h l r t b; a=$(win_target); [ -z "$a" ] && return
  # Four numbers for every desktop; the first four will do, they are all the same.
  read -r x y w h _ < <(xprop -root _NET_WORKAREA | sed 's/.*= //; s/,//g')
  read -r l r t b < <(xprop -id "$a" _NET_FRAME_EXTENTS | sed -n 's/.*= //; s/,//gp'); : "${l:=0}" "${r:=0}" "${t:=0}" "${b:=0}"
  [[ "$x$y$w$h$l$r$t$b" =~ ^[0-9]+$ && -n $h ]] || return
  wmctrl -ir "$a" -b remove,maximized_vert,maximized_horz
  local half=$((w / 2)); [ "$1" = right ] && x=$((x + w - half))
  wmctrl -ir "$a" -e "0,$x,$y,$((half - l - r)),$((h - t - b))"
}
win_key() { # an editing command, sent the way the front program expects it
  local a c k; a=$(win_target); [ -z "$a" ] && return; c=$(win_class "$a")
  case "$c" in
    *[Tt]erminal*|*xterm*)
      # Ctrl+C and Ctrl+Z would stop whatever runs in the terminal.
      case $1 in copy) k=ctrl+shift+c;; paste) k=ctrl+shift+v;; find) k=ctrl+shift+f;; all) k=ctrl+shift+a;; tab) k=ctrl+shift+t;; new) k=ctrl+shift+n;;
        closetab) k=ctrl+shift+w;; undo|redo) echo "@@HUD !noundo";; esac;;
    *[Vv][Ss][Cc]ode*|*Code)
      # The built-in terminal shares the window. These chords are bound in keybindings.json to do the right thing in both.
      case $1 in copy) k=ctrl+Insert;; paste) k=ctrl+alt+shift+F11;; undo) k=ctrl+alt+shift+F12;; cut) k=ctrl+x;; redo) k=ctrl+shift+z;; all) k=ctrl+a;; save) k=ctrl+s;;
        find) k=ctrl+f;; tab|new) k=ctrl+n;; closetab) k=ctrl+F4;; esac;;
    *) # Ctrl+Insert copies everywhere, and unlike Ctrl+C is harmless in VS Code's terminal
      case $1 in copy) k=ctrl+Insert;; paste) k=ctrl+v;; cut) k=ctrl+x;; undo) k=ctrl+z;; redo) k=ctrl+shift+z;; all) k=ctrl+a;; save) k=ctrl+s;;
        find) k=ctrl+f;; tab) k=ctrl+t;; new) k=ctrl+n;; closetab) k=ctrl+w;; esac;;
  esac
  [ -n "$k" ] && xdotool key --clearmodifiers "$k"
}
# Windows of the front program: "same" goes to its next one, "hide" puts all of them away, "others" everything else.
win_app() {
  local a c id d k mine=() rest=(); a=$(win_target); [ -z "$a" ] && return; win_space
  c=$(wmctrl -lx | while read -r id _ k _; do [ "$((id))" = "$a" ] && echo "$k"; done)
  while read -r id d k; do [ "$d" = "$CUR" ] || [ "$d" = -1 ] || continue; if [ "$k" = "$c" ]; then mine+=("$id"); else rest+=("$id"); fi; done < <(win_all)
  case $1 in
    same) local i; for i in "${!mine[@]}"; do [ "$((mine[i]))" = "$a" ] && wmctrl -ia "${mine[$(( (i + 1) % ${#mine[@]} ))]}"; done;;
    hide) for id in "${mine[@]}"; do xdotool windowminimize "$((id))"; done;;
    others) for id in "${rest[@]}"; do xdotool windowminimize "$((id))"; done;;
  esac
}
space_count() { # sets how many there are, and waits until the window manager has done it
  local i want=$1; wmctrl -n "$want"; for i in 1 2 3 4 5 6 7 8 9 10; do win_space; [ "$COUNT" = "$want" ] && return; sleep 0.05; done; COUNT=$want; }
SPACES=6 # more than anyone keeps track of
win_goto() { # next | prev | new | remove | number, "send next" and "send prev" take the front window along
  local to a id d; win_space; to=$CUR
  case $1 in
    next) to=$((CUR + 1)); [ $to -ge $COUNT ] && to=0;; prev) to=$((CUR - 1)); [ $to -lt 0 ] && to=$((COUNT - 1));;
    new) [ $COUNT -ge $SPACES ] && { echo "@@HUD !spaces"; return; }; to=$COUNT; space_count $((COUNT + 1));;
    remove) [ $COUNT -le 1 ] && return
      # Windows move one to the left, so that none is lost and the order stays.
      while read -r id d _; do [ "$d" -ge "$CUR" ] && [ "$d" -gt 0 ] && wmctrl -ir "$id" -t $((d - 1)); done < <(win_all)
      to=$((CUR > 0 ? CUR - 1 : 0)); wmctrl -s $to; space_count $((COUNT - 1)); CUR=$to;;
    send) a=$(win_target); [ -z "$a" ] && return
      [ "$2" = prev ] && to=$((CUR - 1)) || to=$((CUR + 1)); [ $to -lt 0 ] && return
      if [ $to -ge $COUNT ]; then [ $COUNT -ge $SPACES ] && return; space_count $((COUNT + 1)); fi
      wmctrl -ir "$(printf '0x%08x' "$a")" -t $to;;
    [0-5]) [ "$1" -lt $COUNT ] && to=$1;;
  esac
  [ $to != $CUR ] || [ "$1" = new ] && wmctrl -s $to
  [ "$1" = send ] && [ -n "$a" ] && wmctrl -ia "$(printf '0x%08x' "$a")"
  echo "@@HUD !space $((to + 1)) $COUNT"
}
win_kill() { # for a program that no longer answers
  [[ $1 =~ ^[0-9]+$ ]] || return; local p; p=$(xdotool getwindowpid "$1" 2>/dev/null)
  if [[ $p =~ ^[0-9]+$ && $p -gt 1 ]]; then kill -9 "$p"; else timeout 2 xkill -id "$1" >/dev/null 2>&1; fi
}
win_act() {
  local a
  case $1 in
    list) win_list "$2";;
    insert) win_key paste; echo "@@HUD !inserted";;
    next) win_cycle 1;; prev) win_cycle -1;;
    desktop) if wmctrl -m | grep -q 'mode: ON'; then wmctrl -k off; else wmctrl -k on; fi;;
    left|right) win_place "$1";;
    max) a=$(win_target); [ -n "$a" ] && wmctrl -ir "$a" -b toggle,maximized_vert,maximized_horz;;
    min) a=$(win_target); [ -n "$a" ] && xdotool windowminimize "$a";;
    same|hide|others) win_app "$1";;
    space) win_goto "$2" "$3";;
    kill) win_kill "$2";;
    im) echo "@@IM $(timeout 1 fcitx5-remote -n 2>/dev/null)";;
    menu) timeout 3 xfce4-popup-whiskermenu >/dev/null 2>&1;;
    copy|paste|cut|undo|redo|all|save|find|tab|new|closetab) win_key "$1";;
    quit) a=$(win_target); [ -n "$a" ] && wmctrl -ic "$a";;
    focus) [[ $2 =~ ^[0-9]+$ ]] && wmctrl -ia "$(printf '0x%08x' "$2")";;
    close) [[ $2 =~ ^[0-9]+$ ]] && wmctrl -ic "$(printf '0x%08x' "$2")"; sleep 0.25; win_list;;
  esac
}
# Commands that carry a path; it may contain spaces, so it comes as one argument.
path_act() { # open|image path
  case $1 in
    open) [[ -e $2 || $2 == https://* ]] && (exo-open "$2" </dev/null >/dev/null 2>&1 &);;
    image) [ -f "$2" ] && (xclip -selection clipboard -t image/png -i "$2" </dev/null >/dev/null 2>&1 &);;
  esac
}
backup_act() { # create | restore; runs beside the desktop and reports when it is done
  (r=$(/usr/local/bin/orva-backup "$1" 2>/dev/null) && echo "@@HUD !$1 $r" || echo "@@HUD !backupfail") </dev/null &
}
