/*
 * Loaded into every shell of an edition that runs Termux's packages under an id of its own. A script
 * or command written for the Termux app names /data/data/com.termux; this hands it to as-termux,
 * which runs it where that path exists. From there, proot and the package tools are handed out
 * again (as-termux-run.c says why). Everything else goes on to the next execve untouched.
 */
#define _GNU_SOURCE
#include <alloca.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#define OLD "/data/data/com.termux/"
#define OLD_USER "/data/user/0/com.termux/"
#define OURS "/data/data/" NEW "/"
#define AS_TERMUX OURS "files/usr/bin/as-termux"
#define RUNNER OURS "files/usr/libexec/tl-repath/tl-repath"
#define SCAN_MAX (512 * 1024)

_Static_assert(sizeof(OLD) == sizeof(OURS), "the ids must be equally long");

typedef int (*execve_fn)(const char *, char *const[], char *const[]);
typedef int (*execv_fn)(const char *, char *const[]);
/** termux-exec's, which is loaded after this. */
static execve_fn next_execve, next_execvpe;
static execv_fn next_execv, next_execvp;

__attribute__((constructor)) static void find_next(void) {
    next_execve = (execve_fn) dlsym(RTLD_NEXT, "execve");
    next_execvpe = (execve_fn) dlsym(RTLD_NEXT, "execvpe");
    next_execv = (execv_fn) dlsym(RTLD_NEXT, "execv");
    next_execvp = (execv_fn) dlsym(RTLD_NEXT, "execvp");
}

static int names_old(const void *b, size_t n) {
    return memmem(b, n, OLD, sizeof(OLD) - 1) || memmem(b, n, OLD_USER, sizeof(OLD_USER) - 1);
}

/** 0: not a script. 1: a script. 2: a script that names com.termux's folder. {@code any}: no #! needed. */
static int script(const char *path, int any) {
    int fd = open(path, O_RDONLY | O_CLOEXEC), found = 0;
    if (fd < 0) return 0;
    struct stat st;
    char head[4] = {0};
    if (!fstat(fd, &st) && S_ISREG(st.st_mode) && st.st_size > 2 && pread(fd, head, 4, 0) == 4
        && (any ? memcmp(head, "\177ELF", 4) != 0 : head[0] == '#' && head[1] == '!')) {
        size_t n = st.st_size < SCAN_MAX ? st.st_size : SCAN_MAX;
        void *b = mmap(0, n, PROT_READ, MAP_PRIVATE, fd, 0);
        found = 1;
        if (b != MAP_FAILED) { if (names_old(b, n)) found = 2; munmap(b, n); }
    }
    close(fd);
    return found;
}

enum { SHELL = 1, OTHER };
static int interpreter(const char *path) {
    static const char *const names[] = { "sh", "bash", "dash", "zsh", "ksh", "mksh", "fish", "python", "perl", "ruby", "node", 0 };
    const char *base = strrchr(path, '/');
    base = base ? base + 1 : path;
    for (int i = 0; names[i]; i++) {
        size_t n = strlen(names[i]);
        // python3.14 too, but not python3-config.
        if (!strncmp(base, names[i], n) && base[n + strspn(base + n, "0123456789.")] == 0) return i < 7 ? SHELL : OTHER;
    }
    return 0;
}

static int made_for_termux(const char *path, char *const argv[]) {
    int kind = script(path, 0);
    if (kind) return kind == 2;
    int which = argv && argv[0] ? interpreter(path) : 0;
    if (!which) return 0;
    for (int i = 1; argv[i]; i++) {
        if (argv[i][0] != '-') return script(argv[i], 1) == 2;
        // bash -c "$(curl ...)": the program is the argument after the option.
        // A shell's -e only stops it at an error, and its -o takes a word: bash -eo pipefail install.sh.
        if (argv[i][1] == '-' || !argv[i + 1]) continue;
        if (strpbrk(argv[i], which == SHELL ? "c" : "ce")) return names_old(argv[i + 1], strlen(argv[i + 1]));
        if (which == SHELL && argv[i][strlen(argv[i]) - 1] == 'o') i++;
    }
    return 0;
}

static int as_termux_already(char *const envp[]) {
    for (; envp && *envp; envp++) if (!strncmp(*envp, "TL_AS_TERMUX=", 13)) return 1;
    return 0;
}

/** The program {@code file} names, looked up in PATH as execvp would; null when there is none. */
static const char *lookup(const char *file, char *buf, size_t size) {
    if (strchr(file, '/')) return file;
    size_t file_n = strlen(file);
    for (const char *p = getenv("PATH"); p && *p;) {
        size_t n = strcspn(p, ":");
        if (n && n + file_n + 2 <= size) {
            memcpy(buf, p, n);
            buf[n] = '/';
            memcpy(buf + n + 1, file, file_n + 1);
            if (!access(buf, X_OK)) return buf;
        }
        p += n + (p[n] == ':');
    }
    return 0;
}

/** What as-termux-run.c starts outside: this app's own, by whichever of its two paths. */
static int belongs_outside(const char *path) {
    static const char *const names[] = { "proot", "proot-distro", "apt", "apt-get", "pkg", "dpkg", 0 };
    static const char bin[] = "files/usr/bin/";
    size_t n = sizeof(OLD) - 1;
    if ((strncmp(path, OLD, n) && strncmp(path, OURS, n)) || strncmp(path + n, bin, sizeof(bin) - 1)) return 0;
    for (int i = 0; names[i]; i++) if (!strcmp(path + n + sizeof(bin) - 1, names[i])) return !access(path, X_OK);
    return 0;
}

/** Execs {@code program option path argv[1]...}; returns when that fails. */
static void exec_through(const char *program, const char *option, const char *path, char *const argv[], char *const envp[]) {
    int n = 0;
    while (argv[n]) n++;
    char **run = alloca((n + 4) * sizeof(char *));
    run[0] = (char *) program;
    run[1] = (char *) option;
    run[2] = (char *) path;
    run[3] = 0;
    for (int i = 1; i <= n; i++) run[i + 2] = argv[i];
    next_execve(program, run, envp);
}

/** Returns when {@code path} is to be run as it is. */
static void divert(const char *path, char *const argv[], char *const envp[]) {
    if (!path || !argv || !next_execve) return;
    if (as_termux_already(envp)) {
        if (belongs_outside(path)) exec_through(RUNNER, "--outside", path, argv, envp);
    } else if (strcmp(path, AS_TERMUX) && made_for_termux(path, argv) && !access(AS_TERMUX, X_OK)) {
        exec_through(AS_TERMUX, "--auto", path, argv, envp);
    }
}

/** A program named by its full path from a script not seen whole (curl ... | bash): its place here. */
#define HERE(path) do { \
    if (path && !strncmp(path, OLD, sizeof(OLD) - 1) && !as_termux_already(environ)) { \
        size_t n_ = strlen(path) + 1; \
        char *here_ = alloca(n_); \
        memcpy(here_, path, n_); \
        memcpy(here_, OURS, sizeof(OURS) - 1); \
        path = here_; \
    } \
} while (0)

int execve(const char *path, char *const argv[], char *const envp[]) {
    if (!next_execve) find_next();
    if (!next_execve) { errno = ENOSYS; return -1; }
    HERE(path);
    divert(path, argv, envp);
    return next_execve(path, argv, envp);
}

int execv(const char *path, char *const argv[]) {
    if (!next_execv) find_next();
    if (!next_execv) { errno = ENOSYS; return -1; }
    HERE(path);
    divert(path, argv, environ);
    return next_execv(path, argv);
}

int execvp(const char *file, char *const argv[]) {
    if (!next_execvp) find_next();
    if (!next_execvp) { errno = ENOSYS; return -1; }
    char buf[4096];
    HERE(file);
    if (file) divert(lookup(file, buf, sizeof(buf)), argv, environ);
    return next_execvp(file, argv);
}

int execvpe(const char *file, char *const argv[], char *const envp[]) {
    if (!next_execvpe) find_next();
    if (!next_execvpe) { errno = ENOSYS; return -1; }
    char buf[4096];
    HERE(file);
    if (file) divert(lookup(file, buf, sizeof(buf)), argv, envp);
    return next_execvpe(file, argv, envp);
}
