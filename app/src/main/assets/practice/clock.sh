# The time in large digits with the date ($1) under it, drawn again when the pane changes size.
printf '\033]2;%s\007\033[?25l' "$0"
stty -echo 2>/dev/null
# Five rows a digit, three dots a row, as octal: 7 is all three.
D=75557111117174771717557117471774757711117575775717
draw() {
  was="$COLUMNS $LINES"
  s=$(date +%H%M)
  c=$COLUMNS r=$LINES w=1 p=
  [ $c -ge 42 ] && w=2
  while [ ${#p} -lt $(((c - 17 * w) / 2)) ]; do p="$p "; done
  t=$(((r - 7) / 2)); [ $t -lt 0 ] && t=0
  printf '\033[2J'
  l=0
  while [ $l -lt 5 ]; do
    o= i=0
    while [ $i -lt 4 ]; do
      b=${D:$((${s:$i:1} * 5 + l)):1}
      for k in 4 2 1; do
        x=' '; [ $((b & k)) -ne 0 ] && x='█'
        o="$o$x"; [ $w = 2 ] && o="$o$x"
      done
      o="$o "; [ $w = 2 ] && o="$o "
      if [ $i = 1 ]; then
        x=' '; [ $((l & 1)) = 1 ] && x='▪'
        o="$o$x "; [ $w = 2 ] && o="$o "
      fi
      i=$((i + 1))
    done
    printf '\033[%d;1H\033[1;33m%s%s' $((t + l + 1)) "$p" "$o"
    l=$((l + 1))
  done
  n=$(((c - ${#1}) / 2)); [ $n -lt 0 ] && n=0
  printf '\033[%d;%dH\033[0;36m%s' $((t + 7)) $((n + 1)) "$1"
}
# Asleep for $1 seconds, or until the pane has another size than the one drawn.
trap : WINCH
rest() { [ "$COLUMNS $LINES" = "$was" ] || return; sleep $1 & wait $!; kill $! 2>/dev/null; }
while :; do
  draw "$1"
  s=$(date +%S)
  rest $((60 - ${s#0}))
done
