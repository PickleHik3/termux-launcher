#!/system/bin/sh
# Shown when a session opens. Edit freely; the launcher leaves an edited file alone.

# One row per line: "command|what it does", or "#Heading" to start a section. Rows stay ASCII so
# the padding can count them.
rows='#Apps
tlstore|browse and install terminal apps
tlstore display|set up graphics for Linux apps
tlstore upgrade|keep your apps current'

# The Nix edition has no pkg; its packages come from nix-on-droid.
if command -v pkg >/dev/null 2>&1; then
  rows="$rows
#Packages
pkg update && pkg upgrade|update every package
pkg search <query>|find a package
pkg install <name>|install one
pkg uninstall <name>|remove one"
fi

setup=''
if command -v termux-setup-storage >/dev/null 2>&1; then
  setup="$setup
termux-setup-storage|reach your phone's storage"
fi
# Only the Termux edition: the mirrors it picks from serve com.termux packages, which every other
# edition's prefix cannot run.
case "$PREFIX" in
  */com.termux/*)
    if command -v termux-change-repo >/dev/null 2>&1; then
      setup="$setup
termux-change-repo|switch mirror if downloads fail"
    fi
    ;;
esac
[ -n "$setup" ] && rows="$rows
#Setup$setup"

guide='https://picklehik3.github.io/termux-launcher-site/docs/'

e=$(printf '\033')
# The launcher writes the wallpaper's Material palette here; without it, fall back to ANSI colours
# so the theme's own palette still applies.
[ -r "$HOME/.termux/material-colors.sh" ] && . "$HOME/.termux/material-colors.sh"
rgb() { h=${1#\#}; t=${h#??}; printf '%s' "$2;2;$((0x${h%????}));$((0x${t%??}));$((0x${h#????}))"; }
if [ -n "$NO_COLOR" ]; then
  P='' S='' O='' D='' T='' I='' PB='' R=''
elif [ -n "$TERMUX_MATERIAL_PRIMARY" ]; then
  P="$e[1;$(rgb "$TERMUX_MATERIAL_PRIMARY" 38)m"
  S="$e[1;$(rgb "$TERMUX_MATERIAL_TERTIARY" 38)m"
  O="$e[$(rgb "$TERMUX_MATERIAL_OUTLINE" 38)m"
  D="$e[$(rgb "$TERMUX_MATERIAL_ON_SURFACE_VARIANT" 38)m"
  T="$e[$(rgb "$TERMUX_MATERIAL_ON_SURFACE" 38)m"
  PB="$e[1;$(rgb "$TERMUX_MATERIAL_PRIMARY" 48);$(rgb "$TERMUX_MATERIAL_ON_PRIMARY" 38)m"
  I="$e[3m" R="$e[0m"
else
  P="$e[1;36m" S="$e[1;35m" O="$e[90m" D="$e[2m" T="$e[0m" I="$e[3m" PB="$e[1;46;30m" R="$e[0m"
fi
# The pill's round caps take the pill's colour as their foreground.
PC=$(printf '%s' "$P" | sed 's/\[1;/[/')

cols=${COLUMNS:-}
[ -n "$cols" ] || cols=$(stty size 2>/dev/null | cut -d' ' -f2)
[ -n "$cols" ] || cols=80

cw=0 dw=0
while IFS='|' read -r cmd desc; do
  case "$cmd" in '#'*) continue ;; esac
  [ ${#cmd} -gt $cw ] && cw=${#cmd}
  [ ${#desc} -gt $dw ] && dw=${#desc}
done <<EOF
$rows
EOF

# Side by side when it fits, stacked when it does not, and no frame on a sliver of a pane.
# This prints once, at the width the pane has now, and every later resize reflows it: a narrower
# pane wraps each line longer than itself onto the next row. So the frame is a left edge with
# short corner stubs only, with no right edge and no rule drawn to this width; its glyphs stay in
# the first two columns whatever the pane becomes, and a wider pane has no edge to fall short of.
wide=$((2 + cw + 3 + dw + 2))
tall=$((2 + dw + 4))
if [ $((wide + 2)) -le "$cols" ]; then layout=wide
elif [ $((tall + 2)) -le "$cols" ]; then layout=tall
else layout=bare
fi

spaces() { [ "$1" -gt 0 ] && printf "%$1s" ''; }

# A command in colour: tool names bold, arguments quiet, && dimmed.
styled() {
  set -f; out='' tool=1
  for w in $1; do
    case "$w" in
      '&&') out="$out$D$w$R "; tool=1 ;;
      '<'*) out="$out$D$I$w$R " ;;
      *) if [ $tool -eq 1 ]; then out="$out$P$w$R "; tool=0; else out="$out$T$w$R "; fi ;;
    esac
  done
  set +f; printf '%s' "${out% }"
}

hour=$(date +%H); hour=${hour#0}
if [ "$hour" -lt 12 ]; then greet='Good morning'
elif [ "$hour" -lt 18 ]; then greet='Good afternoon'
else greet='Good evening'
fi

title='Termux Launcher'
# The greeting sits a fixed gap after the title, not against a right edge a resize would move,
# and only where it fits beside it.
printf '%s%s%s %s %s%s%s' "$PC" '' "$PB" "$title" "$R$PC" '' "$R"
[ $((${#title} + 4 + 2 + ${#greet})) -le "$cols" ] && printf '  %s%s%s' "$D" "$greet" "$R"
printf '\n'

if [ $layout = bare ]; then
  while IFS='|' read -r cmd desc; do
    case "$cmd" in
      '#'*) printf '\n%s%s%s\n' "$S" "${cmd#\#}" "$R" ;;
      *) printf '  %s\n    %s%s%s\n' "$(styled "$cmd")" "$D" "$desc" "$R" ;;
    esac
  done <<EOF
$rows
EOF
else
  first=1
  while IFS='|' read -r cmd desc; do
    case "$cmd" in
      '#'*)
        if [ $first -eq 1 ]; then corner='╭' first=0; else corner='├'; fi
        printf '%s%s─%s %s%s%s\n' "$O" "$corner" "$R" "$S" "${cmd#\#}" "$R"
        ;;
      *)
        printf '%s│%s  %s' "$O" "$R" "$(styled "$cmd")"
        if [ $layout = wide ]; then
          spaces $((cw - ${#cmd} + 3))
          printf '%s%s%s\n' "$D" "$desc" "$R"
        else
          printf '\n%s│%s    %s%s%s\n' "$O" "$R" "$D" "$desc" "$R"
        fi
        ;;
    esac
  done <<EOF
$rows
EOF
  printf '%s╰─%s\n' "$O" "$R"
fi

# The guide as a link the terminal opens on a tap: in a card framed like the one above, or with no
# card on a sliver.
shown='Tap to read the docs'
U=''
[ -n "$R" ] && U="$e[4m"
link() { printf '%s]8;;%s%s\\%s%s%s%s%s]8;;%s\\' "$e" "$guide" "$e" "$D" "$U" "$shown" "$R" "$e" "$e"; }
if [ $layout = bare ]; then
  printf '\n%sGuide%s  %s\n' "$S" "$R" "$(link)"
else
  printf '%s╭─%s %sGuide%s\n' "$O" "$R" "$S" "$R"
  printf '%s│%s  %s\n' "$O" "$R" "$(link)"
  printf '%s╰─%s\n' "$O" "$R"
fi
