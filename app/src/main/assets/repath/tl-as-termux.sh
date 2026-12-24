# Managed by Trmx Launcher: replaced on app updates.
# as-termux on its own runs the last command again, as Termux.
if [ -n "${BASH_VERSION-}" ]; then
	eval 'as-termux() {
		if [ $# -gt 0 ]; then command as-termux "$@"; return; fi
		local last
		last=$(HISTTIMEFORMAT= builtin history 20 | sed "s/^ *[0-9]*[* ] *//" | grep -vE "^as-termux *$" | tail -n 1)
		[ -n "$last" ] || { command as-termux; return; }
		command as-termux bash -c "$last"
	}'
	# The terminal hears of a command that failed through the shell integration.
	case $- in *i*) [ ! -r ~/.termux/shell-integration/termux-launcher.bash ] || . ~/.termux/shell-integration/termux-launcher.bash ;; esac
elif [ -n "${ZSH_VERSION-}" ]; then
	eval 'as-termux() {
		emulate -L zsh
		if (( $# )); then command as-termux "$@"; return; fi
		local last
		last=$(builtin fc -ln -20 | grep -vE "^as-termux *$" | tail -n 1)
		[[ -n $last ]] || { command as-termux; return; }
		command as-termux zsh -c "$last"
	}'
fi
