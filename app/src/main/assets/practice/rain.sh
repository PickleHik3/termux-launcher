# Letters falling down the pane, brightest at the front of each fall.
printf '\033]2;%s\007\033[?25l' "$0"
stty -echo 2>/dev/null
L='abcdefghijkTRMX0123456789$#*+=<>'
was=
q=0
# Asleep for $1 seconds, or until the pane has another size than the one drawn.
trap : WINCH
rest() { [ "$COLUMNS $LINES" = "$was" ] || return; sleep $1 & wait $!; kill $! 2>/dev/null; }
while :; do
  if [ "$COLUMNS $LINES" != "$was" ]; then was="$COLUMNS $LINES"; printf '\033[2J'; fi
  o= x=1
  while [ $x -le $COLUMNS ]; do
    h=$(((x * 7919 + q * (1 + x % 3)) % (LINES + 8)))
    for k in '0 1;37' '1 1;36' '2 0;36' '4 2;36'; do
      y=$((h - ${k%% *}))
      [ $y -ge 1 ] && [ $y -le $LINES ] && o="$o\033[$y;${x}H\033[${k#* }m${L:$((RANDOM % 32)):1}"
    done
    y=$((h - 6))
    while [ $y -ge $((h - 8)) ]; do
      [ $y -ge 1 ] && [ $y -le $LINES ] && o="$o\033[$y;${x}H "
      y=$((y - 1))
    done
    x=$((x + 2))
  done
  printf "$o"
  q=$((q + 1))
  # They fall for some two minutes and stand still after that.
  if [ $q -lt 1200 ]; then sleep .1; else rest 86400; fi
done
