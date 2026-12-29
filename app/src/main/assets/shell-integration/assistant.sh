# The first thing a shell the Assistant opened is told: load the prompt marks, stop reading "!" as a
# word from the history, and wipe the welcome and the line that called this. Every shell reads it,
# fish too, so it keeps to what they all understand.
#
# This file is managed by Trmx Launcher and may be replaced on app updates.
[ -n "$BASH_VERSION" ] && set +H && . ~/.termux/shell-integration/termux-launcher.bash
[ -n "$ZSH_VERSION" ] && setopt no_bang_hist && . ~/.termux/shell-integration/termux-launcher.zsh
printf '\033[H\033[2J\033[3J'
