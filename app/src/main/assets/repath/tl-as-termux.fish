# Managed by Trmx Launcher: replaced on app updates.
# as-termux on its own runs the last command again, as Termux.
function as-termux --description 'Run something written for the Termux app'
    if test (count $argv) -gt 0
        command as-termux $argv
        return
    end
    set -l last (string match -v -r '^as-termux\s*$' -- $history[1..20])[1]
    if test -z "$last"
        command as-termux
        return
    end
    command as-termux fish -c "$last"
end
