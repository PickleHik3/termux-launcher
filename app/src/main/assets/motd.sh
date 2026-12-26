#!/system/bin/sh
# Trmx welcome. Edits survive launcher updates. Use ~/.hushlogin to silence it.
[ ! -f "$HOME/.hushlogin" ] && [ -z "$TERMUX_HUSHLOGIN" ] || exit 0

# The installer fills in the localized labels and two ready-to-print Kitty headers.
tools='Trmx tools'
editors='Find editors'
guide='Guide'
support='Trmx support'
termux_guides='Following a Termux guide?'
# @labels@

cols=$COLUMNS
case "$cols" in
  ''|*[!0-9]*)
    size=$(stty size 2>/dev/null)
    cols=${size##* }
    ;;
esac
case "$cols" in ''|*[!0-9]*|0*) cols=32 ;; esac

# Android's sh counts bytes in ${#x} until told the text is UTF-8; other shells have no -U.
(set -U) 2>/dev/null && set -U

# The two command rows share a 19-cell command column after a four-cell inset.
wide=false
if [ "$cols" -ge 36 ] && [ "$cols" -ge "$((23 + ${#tools}))" ] &&
   [ "$cols" -ge "$((23 + ${#editors}))" ]; then
  wide=true
fi

esc=$(printf '\033')
bold='' rule='' reset='' underline='' art=''
if [ -t 1 ] && [ -z "$NO_COLOR" ] && [ "$TERM" != dumb ]; then
  bold="$esc[1;36m" rule="$esc[90m" reset="$esc[0m" underline="$esc[4:4m"
  palette="$HOME/.termux/material-colors.sh"
  [ ! -r "$palette" ] || . "$palette"
  # Accept only the six-digit RGB values from the generated palette.
  rgb() {
    hex=${1#'#'}
    case "$hex" in *[!0-9a-fA-F]*|'') return 1 ;; esac
    [ "${#hex}" -eq 6 ] || return 1
    rest=${hex#??}
    red=$((0x${hex%????})) green=$((0x${rest%??})) blue=$((0x${hex#????}))
  }
  if rgb "$TERMUX_MATERIAL_PRIMARY"; then bold="$esc[1;38;2;${red};${green};${blue}m"; fi
  if rgb "$TERMUX_MATERIAL_OUTLINE"; then rule="$esc[38;2;${red};${green};${blue}m"; fi
  if [ "$cols" -ge 18 ] && [ "$TERM_PROGRAM" = termux-launcher ] && [ -z "$TMUX$STY" ] &&
     rgb "$TERMUX_MATERIAL_TERMINAL_BACKGROUND"; then
    if [ "$((299 * red + 587 * green + 114 * blue))" -ge 128000 ]; then
      art=light
    else
      art=dark
    fi
  fi
fi

row() {
  if $wide; then
    printf '  %s│%s %s%-19s%s%s\n' "$rule" "$reset" "$bold" "$1" "$reset" "$2"
  else
    printf '%s%s%s\n%s\n' "$bold" "$1" "$reset" "$2"
  fi
}
link() {
  if [ -n "$underline" ]; then
    printf '\033]8;;%s\033\\%s%s%s\033]8;;\033\\' "$1" "$underline" "$2" "$reset"
  else
    printf '%s' "$2"
  fi
}

printf '\n'
if [ -n "$art" ]; then
  # The image occupies 16 columns by three rows. C=1 leaves the cursor in place.
  $wide && printf '  '
  case "$art" in
    dark) : # @dark@
      ;;
    light) : # @light@
      ;;
  esac
  printf '\r\n\n\n\n'
else
  $wide && printf '  '
  printf '%sTrmx Launcher%s\n\n' "$bold" "$reset"
fi
row tlstore "$tools"
if command -v pkg >/dev/null 2>&1; then row 'pkg search editor' "$editors"; fi
printf '\n'
$wide && printf '  '
link 'https://picklehik3.github.io/termux-launcher-site/guide/' "$guide"
if [ "$cols" -ge "$((${#guide} + ${#support} + 7))" ]; then
  printf '  %s·%s  ' "$rule" "$reset"
else
  printf '\n'
fi
link 'https://github.com/PickleHik3/termux-launcher/issues' "$support"
printf '\n'
# Only in the edition that runs Termux's packages under a name of its own.
if command -v as-termux >/dev/null 2>&1; then
  $wide && printf '  '
  link 'https://github.com/PickleHik3/termux-launcher/blob/trmx-edition/docs/en/Termux_Guides.md' "$termux_guides"
  printf '\n'
fi
