#!/bin/bash
# Tests for the desktop's shell scripts, with stand-ins for the X tools. Needs no desktop. Run: tests/guest.sh
cd "$(dirname "$0")/.." || exit 1; G=$PWD/app/src/main/assets/guest; W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
ulimit -u $(( $(ps -e --no-headers | wc -l) + 400 )) 2>/dev/null; bad=0
is() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1"; echo "     want: $2"; echo "     got:  $3"; bad=1; fi; }
for f in "$G"/*.sh "$G"/bashrc "$G"/bin/*; do case $(head -1 "$f") in *python*) python3 -c "import ast,sys; ast.parse(open(sys.argv[1]).read())" "$f";; *) bash -n "$f";; esac || { echo "FAIL syntax $f"; bad=1; }; done
# ---- windows.sh: two windows, the wallpaper and the panel
LOG=$W/log; ACTIVE=10
tool() { case "$1 $2" in
  "xdotool getactivewindow") echo $ACTIVE;; "xdotool getwindowname") echo "title $3";; "xdotool key"|"xdotool windowminimize") echo "$*" >> "$LOG";;
  "wmctrl -lx") printf '0x0000000a  0 code.Code host main.py\n0x00000014  0 xfce4-terminal.Xfce4-terminal host a | b\n0x0000001e -1 xfdesktop.Xfdesktop host Desktop\n0x00000028 -1 xfce4-panel.Xfce4-panel host panel\n'; [ -z "$STICKY" ] || echo '0x0000003c -1 mousepad.Mousepad host note';;
  "wmctrl -m") echo 'mode: OFF';; "wmctrl -n") echo "$*" >> "$LOG"; SPN=$3;; wmctrl*) echo "$*" >> "$LOG";;
  "xprop -root") case $3 in *STACKING) echo '# 0x1e, 0xa, 0x14';; *CURRENT*) printf '_NET_CURRENT_DESKTOP(CARDINAL) = %s\n_NET_NUMBER_OF_DESKTOPS(CARDINAL) = %s\n' "${SP:-0}" "${SPN:-1}";; *) printf '_NET_WORKAREA(CARDINAL) = 0, 32, 1000, 900'; [ "${SPN:-1}" = 1 ] || printf ', 0, 32, 1000, 900'; echo;; esac;;
  "xprop -id") if [ "$4" = WM_CLASS ]; then case $(( $3 )) in 10) echo 'WM_CLASS(STRING) = "code", "Code"';; 11) echo 'WM_CLASS(STRING) = "x", "com.microsoft.VSCode"';; 20) echo 'WM_CLASS(STRING) = "xfce4-terminal", "Xfce4-terminal"';; *) echo 'WM_CLASS(STRING) = "a", "Firefox"';; esac; else echo '_NET_FRAME_EXTENTS(CARDINAL) = 1, 1, 34, 1'; fi;;
  xdotool*) printf 'WINDOW=10\nX=101\nY=134\nWIDTH=500\nHEIGHT=300\nWINDOW=20\nX=1\nY=66\nWIDTH=400\nHEIGHT=200\n';; esac; }
# shellcheck disable=SC1091
. "$G/windows.sh"; for t in xdotool wmctrl xprop; do eval "$t() { tool $t \"\$@\"; }"; done
ran() { : > "$LOG"; timeout_guard "$@"; cat "$LOG"; }; timeout_guard() { ( win_act "$@" ) > "$W/out" 2>&1; }
is "list: top first, frame included, title kept" '@@SPC 0 1
@@WIN 20|-1|-2|402|235|0|Xfce4-terminal|a / b
@@WIN 10|99|66|502|335|0|Code|main.py
@@WINEND' "$(win_list)"
is "minimise acts on the active window" "xdotool windowminimize 10" "$(ran min)"
is "copy in VS Code is harmless" "xdotool key --clearmodifiers ctrl+Insert" "$(ran copy)"
is "undo in VS Code never reaches its terminal" "xdotool key --clearmodifiers ctrl+alt+shift+F12" "$(ran undo)"
ACTIVE=20; is "copy in the terminal" "xdotool key --clearmodifiers ctrl+shift+c" "$(ran copy)"
is "undo in the terminal sends nothing" "" "$(ran undo)"
ACTIVE=30; for a in min max left right quit copy paste undo; do is "$a leaves the wallpaper alone" "" "$(ran $a)"; done
ACTIVE=10; is "next" "wmctrl -ia 0x00000014" "$(ran next)"; ACTIVE=20; is "previous undoes next" "wmctrl -ia 0x0000000a" "$(ran prev)"
is "a window id must be a number" "" "$(ran focus '1;reboot')"
ACTIVE=10; is "hide puts the front program away" "xdotool windowminimize 10" "$(ran hide)"; is "hide others" "xdotool windowminimize 20" "$(ran others)"
is "the only window of a program stays in front" "wmctrl -ia 0x0000000a" "$(ran same)"
is "a new desktop" "wmctrl -n 2
wmctrl -s 1" "$(ran space new)"; is "one desktop: next stays" "" "$(ran space next)"
SPN=3; SP=2; is "next wraps around" "wmctrl -s 0" "$(ran space next)"; is "the last desktop goes, its windows stay" "wmctrl -s 1
wmctrl -n 2" "$(ran space remove)"
SP=0; is "take a window along" "wmctrl -ir 0x0000000a -t 1
wmctrl -s 1
wmctrl -ia 0x0000000a" "$(ran space send next)"; SPN=6; is "not more than six" "" "$(ran space new)"; SPN=1
is "kill wants a number" "" "$(ran kill 'x')"
want="wmctrl -ir 10 -b remove,maximized_vert,maximized_horz
wmctrl -ir 10 -e 0,500,32,498,865"
is "right half" "$want" "$(ran right)"; SPN=2; SP=0; is "right half with two desktops" "$want" "$(ran right)"; SPN=1
STICKY=1; ACTIVE=60; is "a window on all desktops counts" "xdotool windowminimize 60" "$(ran min)"; is "and is asked to close" "3" "$(win_all | wc -l)"; STICKY=; ACTIVE=10
# ---- orva-backup
export HOME=$W/home ORVA_TEST=1; mkdir -p "$HOME"/{device,projects/a/node_modules,.ssh}; echo one > "$HOME/projects/a/f"; echo big > "$HOME/projects/a/node_modules/x"; echo key > "$HOME/.ssh/id"
n=$("$G/bin/orva-backup" create); is "a backup is made" "yes" "$([ -f "$HOME/device/ORVA/$n" ] && echo yes)"
is "no keys and no node_modules in it" "" "$(tar -tzf "$HOME/device/ORVA/$n" | grep -E 'ssh|node_modules')"
rm "$HOME/projects/a/f"; "$G/bin/orva-backup" restore >/dev/null; is "a lost file comes back" one "$(cat "$HOME/projects/a/f")"
touch -d '1 hour ago' "$HOME/projects/a/f"; echo new > "$HOME/projects/a/f"; "$G/bin/orva-backup" restore >/dev/null; is "newer work is not overwritten" new "$(cat "$HOME/projects/a/f")"
mkdir -p "$HOME/.config/Code/User"; echo '{"mine":1}' > "$HOME/.config/Code/User/settings.json"; echo mine > "$HOME/.bashrc"; sleep 1; "$G/bin/orva-backup" create >/dev/null
sleep 1; echo fresh > "$HOME/.bashrc"; "$G/bin/orva-backup" restore >/dev/null; is "settings come back on a fresh system" "mine fresh" "$(cat "$HOME/.bashrc" "$HOME/.bashrc.before-restore" | tr '\n' ' ' | sed 's/ $//')"
# ---- merge-settings.py
C=$HOME/.config/Code/User; printf '{\n  // big\n  "editor.fontSize": 15, // inline\n  "x": "a,} // b",\n}\n' > "$C/settings.json"; echo '[]' > "$C/keybindings.json"; python3 "$G/merge-settings.py"
is "comments and commas are understood, strings kept" '15 a,} // b True' "$(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(d["editor.fontSize"], d["x"], "update.mode" in d)' "$C/settings.json")"
is "the original with its comments is kept" yes "$(grep -q '// big' "$C/settings.json.before-orva" && echo yes)"
echo '{ broken' > "$C/settings.json"; echo '[]' > "$C/keybindings.json"; python3 "$G/merge-settings.py"; is "an unreadable file stays, the keys are added all the same" "{ broken 4" "$(cat "$C/settings.json") $(grep -c '"key"' "$C/keybindings.json")"
# ---- setup.sh: steps
MARK=$W/mark; mkdir "$MARK"; N=0; TOTAL=1; say() { :; }; eval "$(sed -n '/^stage() {/,/^}/p;/^optional() {/,/^}/p' "$G/setup.sh")"
mid() { false; echo reached; }; fine() { false || true; }
r=$( (stage a a mid); echo "rc $?" ); is "a step that breaks half way fails" "@@FAIL a
rc 1" "$r"
r=$(optional b b mid); is "an optional step is skipped" "@@SKIP b" "$r"; stage c c fine; is "only finished steps are marked" "c" "$(ls "$MARK")"
eval "$(grep '^java_packages()' "$G/setup.sh")"; dpkg-query() { return 1; }
is "no Java yet is no reason to stop" "fine" "$(set -euo pipefail; had=$(java_packages); echo fine)"
is "apt reports on a channel of its own" "9" "$(grep -oE 'Status-Fd=[0-9]+' "$G/setup.sh" | cut -d= -f2 | sort -u)"
# ---- look.sh: settings are taken only if they are known values
RUN=$W; . "$G/look.sh"; printf 'theme=light\naccent=zz;rm\npaper=../../etc/passwd\ndock=left\n' > "$W/settings"
look_load; get() { local v; look_get v "$@"; echo "$v"; }
is "known value" light "$(get theme 'dark|light' dark)"; is "bad colour" 4cc3ff "$(get accent '[0-9a-f]{6}' 4cc3ff)"; is "bad picture" tide "$(get paper 'tide|mist' tide)"; is "missing" smart "$(get dockhide 'never|smart' smart)"
xfconf-query() { echo "$9"; }
CHOICE=([battery]=82 [charging]=1); is "battery beside the clock" '82%% ⚡    %b %-d (%a)  %H:%M' "$(clock_apply)"; is "battery from the app" '9%%    %b %-d (%a)  %H:%M' "$(clock_apply 9 0)"
set_x a b string x > /dev/null; is "nothing is sent twice" "" "$(set_x a b string x)"
printf 'theme=light\nbattery=5\n' > "$W/settings"; look_load; is "the battery is no reason to apply everything again" "theme=light;" "$CHOSEN"
exit $bad
