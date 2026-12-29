# The start-up file of the bash the Assistant works in, a chat's own terminal: what a login shell gets
# from the system, the launcher and packages, and none of the user's own files.
#
# This file is managed by Trmx Launcher and may be replaced on app updates.
for __file in "$PREFIX"/etc/profile.d/*.sh; do
    [ -r "$__file" ] && . "$__file" >/dev/null 2>&1
done
unset __file
# Not exported: only this shell does without the user's keys, which could answer what is typed at it.
INPUTRC=/dev/null
. ~/.termux/shell-integration/assistant.sh
