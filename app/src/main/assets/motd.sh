#!/system/bin/sh
# Trmx welcome. Edits survive launcher updates. Use ~/.hushlogin to silence it.
[ ! -f "$HOME/.hushlogin" ] && [ -z "$TERMUX_HUSHLOGIN" ] || exit 0

# The installer fills in the words in the app's language, where the animation's files are, and two
# ready-to-print Kitty headers. What stands between < and > is a command or a link.
tools='Type <tlstore> to add tools.'
links='Read the <guide> or <report a problem>.'
motion=''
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

esc=$(printf '\033')
bold='' reset='' underline='' art=''
if [ -t 1 ] && [ -z "$NO_COLOR" ] && [ "$TERM" != dumb ]; then
  # No colour: this is printed once, and would keep the light theme's colour after a switch to dark.
  bold="$esc[1m" reset="$esc[0m" underline="$esc[4:4m"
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
  if [ "$cols" -ge 18 ] && [ "$TERM_PROGRAM" = termux-launcher ] && [ -z "$TMUX$STY" ] &&
     rgb "$TERMUX_MATERIAL_TERMINAL_BACKGROUND"; then
    if [ "$((299 * red + 587 * green + 114 * blue))" -ge 128000 ]; then
      art=light
    else
      art=dark
    fi
  fi
fi

# Print $1 broken at its spaces to fit the terminal. $2 is the command it names, or the first of the
# two addresses its links open.
say() {
  used=0 next=$2 last=$3
  set -f
  for word in $1; do
    plain=${word#'<'}
    case "$plain" in *'>'*) plain=${plain%%'>'*}${plain#*'>'} ;; esac
    if [ "$used" -gt 0 ]; then
      if [ "$((used + 1 + ${#plain}))" -gt "$cols" ]; then
        printf '\n'
        used=0
      else
        printf ' '
        used=$((used + 1))
      fi
    fi
    used=$((used + ${#plain}))
    case "$word" in '<'*) open "$next"; next=$last; word=${word#'<'} ;; esac
    case "$word" in
      *'>'*) printf '%s' "${word%%'>'*}"; shut; printf '%s' "${word#*'>'}" ;;
      *) printf '%s' "$word" ;;
    esac
  done
  set +f
  printf '\n'
}
open() {
  link=false
  case "$1" in
    https:*) [ -z "$underline" ] || { link=true; printf '\033]8;;%s\033\\%s' "$1" "$underline"; } ;;
    *) printf '%s' "$bold" ;;
  esac
}
shut() {
  printf '%s' "$reset"
  ! $link || printf '\033]8;;\033\\'
}

printf '\n'
if [ -n "$art" ]; then
  # The image occupies 16 columns by three rows. C=1 leaves the cursor in place.
  if [ -n "$TERMUX_LAUNCHER_WELCOME" ] && [ -r "$motion/play-$art" ]; then
    # It plays once and stands on the last frame, the logo; the launcher then lets go of the others.
    cat "$motion/play-$art"
  else
    case "$art" in
      dark) : # @dark@
        ;;
      light) : # @light@
        ;;
    esac
  fi
  printf '\r\n\n\n\n'
else
  printf '%sTrmx Launcher%s\n\n' "$bold" "$reset"
fi
say "$tools" tlstore
say "$links" 'https://picklehik3.github.io/termux-launcher-site/guide/' \
  'https://github.com/PickleHik3/termux-launcher/issues'
# Only in the edition that runs Termux's packages under a name of its own.
if command -v as-termux >/dev/null 2>&1; then
  say "<$termux_guides>" 'https://github.com/PickleHik3/termux-launcher/blob/trmx-edition/docs/en/Termux_Guides.md'
fi
printf '\n'
