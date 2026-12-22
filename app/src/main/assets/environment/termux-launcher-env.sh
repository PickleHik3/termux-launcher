# written by termux-launcher for the environment every shell gets; it rewrites this file.
#
# The launcher's variables are in @PREFIX@/etc/termux-launcher/environment, one NAME=value
# per line, each with what it is for. Your own go in ~/.config/environment.d/*.conf in the same
# form: they are read after the launcher's, in file name order, and win. An empty value of yours
# (NAME=) removes the variable. A value may use $VAR and ${VAR:-default}; one in single quotes is
# taken as it is. Commands in a value ($(...), backquotes) are never run: such a line is skipped.
#
# bash, zsh and sh read it through @PREFIX@/etc/profile.d/termux-launcher-env.sh, fish through
# @PREFIX@/etc/fish/conf.d/termux-launcher-env.fish (it runs this with --fish). Any other shell
# can run `sh @PREFIX@/libexec/termux-launcher/environment --env`: it prints NAME=value for each
# variable to set and -NAME for each to remove.

_tl_env_names=

# _tl_env_apply FILE defaults|yours
_tl_env_apply() {
    while IFS= read -r _tl_env_line || [ -n "$_tl_env_line" ]; do
        case $_tl_env_line in
            ''|'#'*) continue ;;
            *=*) ;;
            *) continue ;;
        esac
        _tl_env_name=${_tl_env_line%%=*}
        case $_tl_env_name in
            ''|[0-9]*|*[!A-Za-z0-9_]*) continue ;;
        esac
        _tl_env_value=${_tl_env_line#*=}
        # The launcher's lines fill a variable only when the shell has none.
        if [ "$2" = defaults ]; then
            eval "_tl_env_have=\${$_tl_env_name:-}"
            [ -n "$_tl_env_have" ] && continue
        fi
        case $_tl_env_value in
            \'*\')
                _tl_env_value=${_tl_env_value#\'}
                _tl_env_value=${_tl_env_value%\'}
                ;;
            *)
                case $_tl_env_value in
                    \"*\")
                        _tl_env_value=${_tl_env_value#\"}
                        _tl_env_value=${_tl_env_value%\"}
                        ;;
                esac
                # Only variables expand: a command in a value is never run, and a line that
                # cannot be read is skipped rather than ending the read.
                case $_tl_env_value in
                    *'$('*) continue ;;
                esac
                case $_tl_env_value in
                    *[\\\"\`]*) _tl_env_value=$(printf '%s\n' "$_tl_env_value" | sed 's/[\\"`]/\\&/g') ;;
                esac
                case $_tl_env_value in
                    *'$'*) (eval "_tl_env_have=\"$_tl_env_value\"") 2>/dev/null || continue ;;
                esac
                eval "_tl_env_value=\"$_tl_env_value\""
                ;;
        esac
        if [ -z "$_tl_env_value" ] && [ "$2" = yours ]; then
            unset "$_tl_env_name"
        else
            eval "$_tl_env_name=\$_tl_env_value"
            export "$_tl_env_name"
        fi
        case " $_tl_env_names " in
            *" $_tl_env_name "*) ;;
            *) _tl_env_names="$_tl_env_names $_tl_env_name" ;;
        esac
    done < "$1"
}

if [ -r "@PREFIX@/etc/termux-launcher/environment" ]; then
    _tl_env_apply "@PREFIX@/etc/termux-launcher/environment" defaults
fi
for _tl_env_file in "${XDG_CONFIG_HOME:-$HOME/.config}"/environment.d/*.conf; do
    [ -r "$_tl_env_file" ] && _tl_env_apply "$_tl_env_file" yours
done

case ${1:-} in
    --fish)
        for _tl_env_name in $_tl_env_names; do
            if eval "[ -n \"\${$_tl_env_name+set}\" ]"; then
                eval "_tl_env_value=\$$_tl_env_name"
                # fish's single quotes take \' and \\ as escapes. Only a value with one of them
                # pays for the processes: this runs before a new window's first prompt.
                case $_tl_env_value in
                    *[\\\']*) _tl_env_value=$(printf '%s' "$_tl_env_value" | sed "s/[\\\\']/\\\\&/g") ;;
                esac
                printf "set -gx %s '%s'\n" "$_tl_env_name" "$_tl_env_value"
            else
                printf 'set -e %s\n' "$_tl_env_name"
            fi
        done
        ;;
    --env)
        for _tl_env_name in $_tl_env_names; do
            if eval "[ -n \"\${$_tl_env_name+set}\" ]"; then
                eval "_tl_env_value=\$$_tl_env_name"
                printf '%s=%s\n' "$_tl_env_name" "$_tl_env_value"
            else
                printf -- '-%s\n' "$_tl_env_name"
            fi
        done
        ;;
esac

unset -f _tl_env_apply
unset _tl_env_names _tl_env_name _tl_env_value _tl_env_line _tl_env_have _tl_env_file
