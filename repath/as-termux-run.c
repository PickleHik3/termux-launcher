/*
 * How as-termux runs a program: under proot, which shows it this app's files at com.termux's paths.
 *
 *   tl-repath --run PROOT ... tl-repath --child PROGRAM ...
 *
 * Three processes share the work. {@code --run} returns with PROGRAM's status as soon as it has
 * ended. A keeper stays behind for as long as proot does, which is until everything started under it
 * has ended: a server a script leaves running keeps its proot, but not the prompt. {@code --child}
 * is what proot runs; it takes the terminal from the keeper, so that a proot left behind holds none
 * of the caller's pipes open, and reports back.
 *
 *   tl-repath --outside PROOT|PROOT-DISTRO|APT ...
 *
 * proot inside proot hangs or crawls, proot-distro refuses to try, and installing a Linux
 * distribution is what many guides are about. as-termux-hook.c turns these into this, which has the
 * keeper start them outside and stands in for them: same terminal, same process group, signals
 * passed on. The package tools go the same way: they are at home here, and faster without proot.
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <poll.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#define OLD "/data/data/com.termux"
#define OLD_USER "/data/user/0/com.termux"
#define OURS "/data/data/" NEW
#define NAME "TL_AS_TERMUX"
#define REQUEST_MAX (4u << 20)

enum { CHILD = 1, OUTSIDE = 2 };  // what a call to the keeper is about
struct hello { uint32_t kind, size, args, vars; int32_t group; };
struct result { int32_t code, started; };

static const int KEEPER_IGNORES[] = { SIGINT, SIGQUIT, SIGHUP, SIGTSTP, SIGTTIN, SIGTTOU, SIGPIPE, 0 };
static struct sigaction before[sizeof(KEEPER_IGNORES) / sizeof(int)];

static void ignore_signals(void) {
    struct sigaction ignore = { .sa_handler = SIG_IGN };
    for (int i = 0; KEEPER_IGNORES[i]; i++) sigaction(KEEPER_IGNORES[i], &ignore, &before[i]);
}
static void restore_signals(void) {
    for (int i = 0; KEEPER_IGNORES[i]; i++) sigaction(KEEPER_IGNORES[i], &before[i], 0);
    sigset_t none;
    sigemptyset(&none);
    sigprocmask(SIG_SETMASK, &none, 0);
}

static int all(int fd, void *data, size_t n, int writing) {
    for (char *p = data; n;) {
        ssize_t r = writing ? send(fd, p, n, MSG_NOSIGNAL) : read(fd, p, n);
        if (r < 0 && errno == EINTR) continue;
        if (r <= 0) return 0;
        p += r;
        n -= r;
    }
    return 1;
}

static int status_code(int status) { return WIFSIGNALED(status) ? 128 + WTERMSIG(status) : WEXITSTATUS(status); }
static int wait_for(pid_t pid) {
    int status;
    while (waitpid(pid, &status, 0) < 0) if (errno != EINTR) return 126;
    return status_code(status);
}

static void exec_or_exit(char **argv) {
    execvp(argv[0], argv);
    int code = errno == ENOENT ? 127 : 126;
    fprintf(stderr, "as-termux: %s: %s\n", argv[0], strerror(errno));
    _exit(code);
}

/* ---- the keeper's socket: abstract, so any app could knock; only this one's uid is let in ---- */

static socklen_t address(struct sockaddr_un *a, const char *name) {
    memset(a, 0, sizeof(*a));
    a->sun_family = AF_UNIX;
    size_t n = strnlen(name, sizeof(a->sun_path) - 2);
    memcpy(a->sun_path + 1, name, n);
    return offsetof(struct sockaddr_un, sun_path) + 1 + n;
}
static int same_user(int fd) {
    struct ucred peer;
    socklen_t n = sizeof(peer);
    return !getsockopt(fd, SOL_SOCKET, SO_PEERCRED, &peer, &n) && peer.uid == getuid();
}
static int call_keeper(void) {
    const char *name = getenv(NAME);
    if (!name || strncmp(name, "tl-", 3)) return -1;
    struct sockaddr_un a;
    socklen_t n = address(&a, name);
    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd >= 0 && (connect(fd, (struct sockaddr *) &a, n) || !same_user(fd))) { close(fd); fd = -1; }
    return fd;
}

/** One message with stdin, stdout and stderr beside it. */
static int send_with_fds(int socket, void *data, size_t n, const int fds[3]) {
    union { struct cmsghdr h; char room[CMSG_SPACE(3 * sizeof(int))]; } c = {0};
    struct iovec v = { data, n };
    struct msghdr m = { .msg_iov = &v, .msg_iovlen = 1, .msg_control = &c, .msg_controllen = sizeof(c) };
    struct cmsghdr *h = CMSG_FIRSTHDR(&m);
    h->cmsg_level = SOL_SOCKET;
    h->cmsg_type = SCM_RIGHTS;
    h->cmsg_len = CMSG_LEN(3 * sizeof(int));
    memcpy(CMSG_DATA(h), fds, 3 * sizeof(int));
    return sendmsg(socket, &m, MSG_NOSIGNAL) == (ssize_t) n;
}
static int receive_with_fds(int socket, void *data, size_t n, int fds[3]) {
    union { struct cmsghdr h; char room[CMSG_SPACE(3 * sizeof(int))]; } c = {0};
    struct iovec v = { data, n };
    struct msghdr m = { .msg_iov = &v, .msg_iovlen = 1, .msg_control = &c, .msg_controllen = sizeof(c) };
    ssize_t got;
    while ((got = recvmsg(socket, &m, MSG_CMSG_CLOEXEC | MSG_WAITALL)) < 0 && errno == EINTR) {}
    struct cmsghdr *h = CMSG_FIRSTHDR(&m);
    if (h && h->cmsg_type == SCM_RIGHTS && h->cmsg_len == CMSG_LEN(3 * sizeof(int))) memcpy(fds, CMSG_DATA(h), 3 * sizeof(int));
    return got == (ssize_t) n && fds[0] >= 0;
}

/** A closed stdin, stdout or stderr is sent as /dev/null. */
static void own_stdio(int fds[3]) {
    for (int i = 0; i < 3; i++) if ((fds[i] = fcntl(i, F_DUPFD_CLOEXEC, 10)) < 0) fds[i] = open("/dev/null", O_RDWR | O_CLOEXEC);
}
static void use_stdio(const int fds[3]) { for (int i = 0; i < 3; i++) dup2(fds[i], i); }
static void close_all(int fds[3]) { for (int i = 0; i < 3; i++) if (fds[i] >= 0) { close(fds[i]); fds[i] = -1; } }

/* ---- what the program starts through the keeper ---- */

static int is_proot(const char *program) {
    const char *base = strrchr(program, '/');
    return !strcmp(base ? base + 1 : program, "proot");
}

/** Every com.termux folder named in {@code n} bytes becomes this app's: as-termux undone. */
static void ours_again(char *text, size_t n) {
    static const char *const before[] = { "/data/data/", "/data/user/0/" };
    const size_t id = strlen("com.termux");
    for (char *p = text; (p = memmem(p, text + n - p, "/com.termux", id + 1)); p += id) {
        char next = p + id + 1 < text + n ? p[id + 1] : 0;
        if (next == '.' || next == '_' || (next >= '0' && next <= '9') || (next >= 'a' && next <= 'z') || (next >= 'A' && next <= 'Z')) continue;
        for (int i = 0; i < 2; i++) {
            size_t k = strlen(before[i]);
            if ((size_t) (p + 1 - text) >= k && !memcmp(p + 1 - k, before[i], k)) memcpy(p + 1, NEW, id);
        }
    }
}

static void start_ours(char *cwd, char **argv, char **vars, int count) {
    if (chdir(cwd)) { fprintf(stderr, "as-termux: %s: %s\n", cwd, strerror(errno)); _exit(126); }
    clearenv();
    for (int i = 0; i < count; i++) if (strncmp(vars[i], NAME "=", sizeof(NAME))) putenv(vars[i]);
    setenv("TERMUX_APP__PACKAGE_NAME", NEW, 1);
    exec_or_exit(argv);
}

/** {@code path} as it is outside; {@code path} itself when it is not com.termux's. */
static char *outside_path(char *path) {
    const char *old[] = { OLD, OLD_USER };
    for (int i = 0; i < 2; i++) {
        size_t n = strlen(old[i]);
        if (strncmp(path, old[i], n) || (path[n] && path[n] != '/' && path[n] != ':')) continue;
        char *to;
        if (asprintf(&to, OURS "%s", path + n) < 0) _exit(126);
        return to;
    }
    return path;
}

static char *joined(const char *a, const char *b) {
    char *to;
    if (asprintf(&to, "%s%s", a, b) < 0) _exit(126);
    return to;
}

/**
 * proot's arguments with the paths it opens itself translated. Without a root of its own the
 * programs in it go on seeing com.termux's paths, so those are bound for them here too.
 */
static char **proot_arguments(char **argv, int n, char *cwd) {
    char **to = calloc(n + 7, sizeof(char *)), **options = calloc(n + 1, sizeof(char *));
    int count = 0, root = 0, pwd = 0, i = 1;
    for (; i < n && argv[i][0] == '-' && argv[i][1]; i++) {
        char *a = argv[i], *value = strchr(a, '=');
        if (a[1] == '-') {
            int binds = !strncmp(a, "--bind=", 7) || !strncmp(a, "--mount=", 8), roots = !strncmp(a, "--rootfs=", 9);
            root |= roots;
            pwd |= !strncmp(a, "--pwd=", 6) || !strncmp(a, "--cwd=", 6);
            if (binds || roots) {
                char *path = outside_path(value + 1);
                // A folder bound to its own place stays at the place the program asked for.
                if (path != value + 1 && binds && !strchr(path, ':')) path = joined(joined(path, ":"), value + 1);
                a = joined(strndup(a, value + 1 - a), path);
            }
            options[count++] = a;
            continue;
        }
        options[count++] = a;
        if (a[2] || !strchr("rRSbmqwvki", a[1]) || i + 1 >= n) continue;
        char *path = argv[++i];
        root |= strchr("rRS", a[1]) != 0;
        pwd |= a[1] == 'w';
        if (strchr("rRSbm", a[1])) {
            path = outside_path(path);
            if (path != argv[i] && strchr("bm", a[1]) && !strchr(path, ':')) path = joined(joined(path, ":"), argv[i]);
        }
        options[count++] = path;
    }
    int k = 0;
    to[k++] = argv[0];
    if (!root) {
        to[k++] = "-b"; to[k++] = OURS ":" OLD;
        to[k++] = "-b"; to[k++] = OURS ":" OLD_USER;
        if (!pwd) { to[k++] = "-w"; to[k++] = cwd; }
    }
    memcpy(to + k, options, count * sizeof(char *));
    k += count;
    for (; i < n; i++) to[k++] = argv[i];
    return to;
}

static void start_proot(char *cwd, char **argv, int args, char **vars, int count) {
    if (chdir(outside_path(cwd))) { fprintf(stderr, "as-termux: %s: %s\n", cwd, strerror(errno)); _exit(126); }
    clearenv();
    const char *tmp = OURS "/files/usr/tmp";
    for (int i = 0; i < count; i++) {
        char *value = strchr(vars[i], '=');
        if (!value) continue;
        *value++ = 0;
        // Its own variables are paths it opens itself.
        if (!strcmp(vars[i], "TMPDIR")) tmp = outside_path(value);
        setenv(vars[i], strncmp(vars[i], "PROOT_", 6) ? value : outside_path(value), 1);
    }
    setenv("PROOT_TMP_DIR", tmp, 0);
    char *program = outside_path(argv[0]);
    execv(program, proot_arguments(argv, args, cwd));
    fprintf(stderr, "as-termux: %s: %s\n", program, strerror(errno));
    _exit(126);
}

static void on_child(int signal) { (void) signal; }

/** Runs in a process of its own; ends with the proot it started. */
static void serve_outside(int client, struct hello hello, int fds[3]) {
    char *text = hello.size <= REQUEST_MAX ? malloc(hello.size + 1) : 0;
    char **list = hello.args + hello.vars < hello.size ? calloc(hello.args + hello.vars + 2, sizeof(char *)) : 0;
    if (!text || !list || !hello.args || !all(client, text, hello.size, 0)) return;
    char **vars = list + hello.args + 1;  // each list ends with a null
    text[hello.size] = 0;
    char *p = text + strlen(text) + 1;
    for (uint32_t i = 0; i < hello.args + hello.vars; i++, p += strlen(p) + 1) {
        if (p >= text + hello.size) return;
        *(i < hello.args ? list + i : vars + i - hello.args) = p;
    }
    sigset_t blocked, open;
    sigemptyset(&open);
    sigemptyset(&blocked);
    sigaddset(&blocked, SIGCHLD);
    sigprocmask(SIG_BLOCK, &blocked, 0);
    struct sigaction wake = { .sa_handler = on_child };
    sigaction(SIGCHLD, &wake, 0);
    pid_t pid = fork();
    if (pid < 0) return;
    if (!pid) {
        // Into the caller's process group: Ctrl+C, Ctrl+Z and reading the terminal go by it.
        setpgid(0, hello.group);
        signal(SIGCHLD, SIG_DFL);
        restore_signals();
        use_stdio(fds);
        if (is_proot(list[0])) start_proot(text, list, hello.args, vars, hello.vars);
        ours_again(text, hello.size);
        start_ours(text, list, vars, hello.vars);
    }
    close_all(fds);
    for (int gone = 0;;) {
        int status;
        if (waitpid(pid, &status, WNOHANG) == pid) {
            struct result result = { status_code(status), 1 };
            all(client, &result, sizeof(result), 1);
            return;
        }
        struct pollfd wait = { .fd = gone ? -1 : client, .events = POLLIN };
        unsigned char signal_number;
        if (ppoll(&wait, 1, 0, &open) <= 0) continue;
        if (read(client, &signal_number, 1) == 1) kill(pid, signal_number);
        else { gone = 1; kill(pid, SIGKILL); }
    }
}

static int outside_socket = -1;
static void pass_on(int signal) {
    unsigned char number = signal;
    int was = errno;
    send(outside_socket, &number, 1, MSG_NOSIGNAL);
    errno = was;
}

static int outside(int argc, char **argv) {
    char cwd[PATH_MAX];
    outside_socket = call_keeper();
    if (outside_socket < 0 || !getcwd(cwd, sizeof(cwd))) { execv(argv[0], argv); perror(argv[0]); return 126; }
    struct hello hello = { .kind = OUTSIDE, .args = argc, .group = getpgrp() };
    char *text = 0;
    size_t size = 0;
    FILE *out = open_memstream(&text, &size);
    if (!out) return 126;
    fwrite(cwd, 1, strlen(cwd) + 1, out);
    for (int i = 0; i < argc; i++) fwrite(argv[i], 1, strlen(argv[i]) + 1, out);
    for (char **e = environ; *e; e++, hello.vars++) fwrite(*e, 1, strlen(*e) + 1, out);
    fclose(out);
    hello.size = size;
    int fds[3];
    own_stdio(fds);
    // The terminal's own signals reach proot by its process group.
    signal(SIGINT, SIG_IGN);
    signal(SIGQUIT, SIG_IGN);
    static const int passed[] = { SIGTERM, SIGHUP, SIGUSR1, SIGUSR2, 0 };
    struct result result;
    if (!send_with_fds(outside_socket, &hello, sizeof(hello), fds) || !all(outside_socket, text, size, 1)) return 126;
    struct sigaction pass = { .sa_handler = pass_on, .sa_flags = SA_RESTART };
    for (int i = 0; passed[i]; i++) sigaction(passed[i], &pass, 0);
    close_all(fds);
    return all(outside_socket, &result, sizeof(result), 0) ? result.code : 126;
}

/* ---- the program itself, under proot ---- */

static int child(char **argv) {
    int keeper = call_keeper(), fds[3] = { -1, -1, -1 };
    struct hello hello = { .kind = CHILD };
    char ready;
    if (keeper < 0 || !send_with_fds(keeper, &hello, sizeof(hello), (int[]) { 0, 1, 2 }) || !receive_with_fds(keeper, &ready, 1, fds)) return 126;
    use_stdio(fds);
    close_all(fds);
    // This program is static, so as-termux-hook.c is not here to do it.
    if (is_proot(argv[0])) {
        int count = 0;
        while (argv[count]) count++;
        if (!strchr(argv[0], '/')) argv[0] = OLD "/files/usr/bin/proot";
        struct result result = { outside(count, argv), 1 };
        all(keeper, &result, sizeof(result), 1);
        return result.code;
    }
    void (*interrupt)(int) = signal(SIGINT, SIG_IGN), (*quit)(int) = signal(SIGQUIT, SIG_IGN);
    pid_t pid = fork();
    if (pid < 0) return 126;
    if (!pid) {
        signal(SIGINT, interrupt);
        signal(SIGQUIT, quit);
        // Through env, which loads termux-exec: a script's "#!/bin/bash" or "#!/usr/bin/env node" is
        // found under the prefix by it, and this program is static.
        int count = 0;
        while (argv[count]) count++;
        char *env = OLD "/files/usr/bin/env", **run = calloc(count + 2, sizeof(char *));
        // env would take a path with = in it for a variable, and run nothing.
        if (run && !(strchr(argv[0], '/') && strchr(argv[0], '='))) {
            run[0] = env;
            memcpy(run + 1, argv, count * sizeof(char *));
            execv(env, run);
        }
        exec_or_exit(argv);
    }
    struct result result = { wait_for(pid), 1 };
    all(keeper, &result, sizeof(result), 1);
    return result.code;
}

/* ---- the keeper ---- */

static void keep(int listener, int report, char **argv) {
    int stdio[3];
    own_stdio(stdio);
    ignore_signals();
    sigset_t blocked, open_;
    sigemptyset(&open_);
    sigemptyset(&blocked);
    sigaddset(&blocked, SIGCHLD);
    sigprocmask(SIG_BLOCK, &blocked, 0);
    struct sigaction wake = { .sa_handler = on_child };
    sigaction(SIGCHLD, &wake, 0);
    int none = open("/dev/null", O_RDWR | O_CLOEXEC);
    use_stdio((int[]) { none, none, none });
    pid_t proot = fork();
    if (!proot) {
        signal(SIGCHLD, SIG_DFL);
        restore_signals();
        exec_or_exit(argv);
    }
    struct result result = { 126, 0 };
    for (int program = -1; proot > 0;) {
        int status, over = 0;
        for (pid_t pid; (pid = waitpid(-1, &status, WNOHANG)) > 0;) if (pid == proot) { result.code = status_code(status); over = 1; }
        struct pollfd wait[] = { { .fd = listener, .events = POLLIN }, { .fd = program, .events = POLLIN } };
        if (ppoll(wait, 2, over ? &(struct timespec) {0} : 0, &open_) > 0) {
            if (wait[1].revents) {
                struct result said;
                if (all(program, &said, sizeof(said), 0)) {
                    result = said;
                    if (write(report, &result, sizeof(result)) > 0) { close(report); report = -1; }
                }
                close(program);
                program = -1;
            }
            int client = wait[0].revents ? accept4(listener, 0, 0, SOCK_CLOEXEC) : -1, fds[3] = { -1, -1, -1 };
            struct hello hello;
            if (client >= 0 && same_user(client) && receive_with_fds(client, &hello, sizeof(hello), fds)) {
                if (hello.kind == CHILD && program < 0 && !result.started) {
                    result.started = 1;
                    if (send_with_fds(client, "", 1, stdio)) { program = client; client = -1; }
                    close_all(stdio);
                } else if (hello.kind == OUTSIDE && !fork()) {
                    if (report >= 0) close(report);
                    serve_outside(client, hello, fds);
                    _exit(0);
                }
            }
            close_all(fds);
            if (client >= 0) close(client);
        }
        if (over) break;
    }
    if (report >= 0 && write(report, &result, sizeof(result)) < 0) _exit(1);
    _exit(0);
}

static int run(char **argv) {
    char name[64];
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    snprintf(name, sizeof(name), "tl-as-termux-%d-%lx", getpid(), now.tv_nsec);
    struct sockaddr_un a;
    socklen_t n = address(&a, name);
    int listener = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0), ends[2];
    if (listener < 0 || bind(listener, (struct sockaddr *) &a, n) || listen(listener, 16) || pipe2(ends, O_CLOEXEC)) {
        perror("as-termux");
        return 126;
    }
    setenv(NAME, name, 1);
    pid_t keeper = fork();
    if (keeper < 0) { perror("as-termux"); return 126; }
    if (!keeper) { close(ends[0]); keep(listener, ends[1], argv); }
    close(ends[1]);
    close(listener);
    signal(SIGINT, SIG_IGN);
    signal(SIGQUIT, SIG_IGN);
    struct result result;
    if (!all(ends[0], &result, sizeof(result), 0)) return 126;
    if (!result.started) fprintf(stderr, "as-termux: proot could not start here (%d)\n", result.code);
    return result.code;
}

int as_termux(int argc, char **argv) {
    if (!strcmp(argv[1], "--run")) return run(argv + 2);
    if (!strcmp(argv[1], "--child")) return child(argv + 2);
    return outside(argc - 2, argv + 2);
}
