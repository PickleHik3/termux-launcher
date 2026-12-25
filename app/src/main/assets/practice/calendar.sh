# A month: its name ($1), the days' letters ($2), the weeks ($3, a line each, today in brackets).
printf '\033]2;%s\007\033[?25l' "$0"
stty -echo 2>/dev/null
today=$(printf '\033[1;30;46m')
off=$(printf '\033[0m')
put() { printf '\033[%d;%dH%s' $1 $2 "$3"; }
draw() {
  was="$COLUMNS $LINES"
  x=$(((COLUMNS - 21) / 2 + 1)); [ $x -lt 1 ] && x=1
  y=$(((LINES - 9) / 2 + 1)); [ $y -lt 1 ] && y=1
  n=$(((22 - ${#1}) / 2)); [ $n -lt 0 ] && n=0
  printf '\033[2J\033[1;33m'; put $y $((x + n)) "$1"
  printf '\033[0;36m'; put $((y + 1)) $x " $2"
  printf '\033[0m'
  y=$((y + 2))
  echo "$3" | while IFS= read -r week; do
    before=${week%%\[*}
    if [ "$before" != "$week" ]; then
      rest=${week#*\[}
      week="$before$today ${rest%%\]*} $off${rest#*\]}"
    fi
    put $y $x "$week"
    y=$((y + 1))
  done
}
# Asleep for $1 seconds, or until the pane has another size than the one drawn.
trap : WINCH
rest() { [ "$COLUMNS $LINES" = "$was" ] || return; sleep $1 & wait $!; kill $! 2>/dev/null; }
while :; do
  draw "$1" "$2" "$3"
  rest 86400
done
