# Sourced by etc/termux-login.sh. Managed by Trmx Launcher: replaced on app updates.
# Lets the shell hand what was written for the Termux app to as-termux. Without LD_PRELOAD this
# device cannot take the hook, and login has already found that out.
if [ -n "$LD_PRELOAD" ] && [ -f "/data/data/@APP_ID@/files/usr/lib/libtl-as-termux.so" ]; then
	export LD_PRELOAD="/data/data/@APP_ID@/files/usr/lib/libtl-as-termux.so:$LD_PRELOAD"
	$SHELL -c "coreutils --coreutils-prog=true" >/dev/null 2>&1 || export LD_PRELOAD="${LD_PRELOAD#*:}"
fi
