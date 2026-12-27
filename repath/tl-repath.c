// Moves stock Termux packages to another application id of the same length.
//
//   tl-repath --tree DIR     rewrite every regular file under DIR in place
//   tl-repath --since STAMP PREFIX HOME
//                            the same for what changed after STAMP, as as-termux leaves it
//   tl-repath --run|--child|--outside PROGRAM...
//                            as-termux's runner, in as-termux-run.c
//   tl-repath --tar          rewrite a tar stream, stdin to stdout
//   dpkg-deb ...             (this binary under that name) the stock dpkg-deb, with what it hands
//                            dpkg rewritten; every apt, pkg and dpkg -i install goes through it
//
// The names must be equally long: a string inside a compiled file cannot grow.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <fts.h>
#include <ftw.h>
#include <limits.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>
#include <zlib.h>

#define OLD "com.termux"
#ifndef NEW
#error "build with -DNEW=\"<application id>\""
#endif
_Static_assert(sizeof(OLD) == sizeof(NEW), "the application id must be as long as com.termux");
#define N (sizeof(OLD) - 1)
#define REAL "/data/data/" NEW "/files/usr/bin/dpkg-deb.distrib"
#define OVERLAP 64
#define CHUNK (1 << 20)
#define WHOLE_MAX (64u << 20)
#define UNZIPPED_MAX (512u << 20)
#define SINCE_MAX (256u << 20)

static void die(const char *what) { fprintf(stderr, "tl-repath: %s: %s\n", what, strerror(errno)); exit(2); }
static void *xmalloc(size_t n) { void *p = malloc(n ? n : 1); if (!p) die("memory"); return p; }

static int word(int c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_'; }

// The names the app builds from its application id; every other com.termux.x is a class name.
static const char *const DERIVED[] = { ".service_", ".permission.", ".execute.", ".RUN_COMMAND", ".app.reload_",
    ".app.failsafe_session", ".app.request_storage_permissions", ".app.notify_app_crash", ".app.restart", ".app.OPENED",
    ".files", ".documents", ".api", ".styling", ".boot", 0 };

static int starts(const unsigned char *p, size_t left, const char *s) {
    size_t n = strlen(s);
    return left >= n && !memcmp(p, s, n);
}

// The API add-on's receiver and socket as the termux-api command has them compiled in. A class name
// goes on with a dot, or has slashes for dots, so neither can be one.
static int calls_add_on(const unsigned char *p, size_t left) {
    return starts(p, left, ".api/.") || starts(p, left, ".api://");
}

static int rewrite(unsigned char *b, size_t n, int text) {
    static const char dir[] = "data/data/", user[] = "data/user/0/", apps[] = "/files/apps/";
    int hits = 0;
    for (size_t i = 0; i + N <= n; i++) {
        unsigned char *p = memmem(b + i, n - i, OLD, N);
        if (!p) break;
        i = p - b;
        size_t after = n - i - N;
        int next = after ? p[N] : 0, prev = i ? p[-1] : 0, hit = 0;
        if (i >= sizeof(dir) - 1 && !memcmp(p - (sizeof(dir) - 1), dir, sizeof(dir) - 1)) hit = !word(next);
        else if (i >= sizeof(user) - 1 && !memcmp(p - (sizeof(user) - 1), user, sizeof(user) - 1)) hit = !word(next);
        else if (i >= sizeof(apps) - 1 && !memcmp(p - (sizeof(apps) - 1), apps, sizeof(apps) - 1)) hit = 1;
        else if (!word(prev) && prev != '.' && prev != '/' && calls_add_on(p + N, after)) hit = 1;
        else if (text && !word(prev) && prev != '.' && prev != '/') {
            if (next == '/') hit = 1;
            else if (next != '.') hit = !word(next) && next != '-';
            else for (int k = 0; DERIVED[k] && !hit; k++) hit = starts(p + N, after, DERIVED[k]);
        }
        if (hit) { memcpy(p, NEW, N); hits++; }
        i += N - 1;
    }
    return hits;
}

static int is_text(const unsigned char *b, size_t n) { return !memchr(b, 0, n < 4096 ? n : 4096); }
static int is_gz(const unsigned char *b, size_t n) { return n > 18 && b[0] == 0x1f && b[1] == 0x8b && b[2] == 8; }

// Rewrites inside a gzip file; returns the new bytes, or null when nothing in it changes or it is
// too large to look into.
static unsigned char *regzip(const unsigned char *in, size_t n, size_t *out_n) {
    size_t cap = n * 6 + 65536, len = 0;
    if (cap > UNZIPPED_MAX) cap = UNZIPPED_MAX;
    unsigned char *raw = xmalloc(cap), *out = 0;
    z_stream z = {0};
    if (inflateInit2(&z, 31) != Z_OK) { free(raw); return 0; }
    z.next_in = (unsigned char *) in; z.avail_in = n;
    int r;
    do {
        if (len == cap) {
            if (cap >= UNZIPPED_MAX) { r = Z_BUF_ERROR; break; }
            cap = cap * 2 > UNZIPPED_MAX ? UNZIPPED_MAX : cap * 2;
            if (!(raw = realloc(raw, cap))) die("memory");
        }
        z.next_out = raw + len; z.avail_out = cap - len;
        r = inflate(&z, Z_NO_FLUSH);
        len = cap - z.avail_out;
    } while (r == Z_OK);
    size_t rest = z.avail_in;
    inflateEnd(&z);
    if (r == Z_STREAM_END && !rest && rewrite(raw, len, is_text(raw, len))) {
        z_stream d = {0};
        if (deflateInit2(&d, 6, Z_DEFLATED, 31, 8, Z_DEFAULT_STRATEGY) != Z_OK) die("deflate");
        size_t max = deflateBound(&d, len);
        out = xmalloc(max);
        d.next_in = raw; d.avail_in = len; d.next_out = out; d.avail_out = max;
        if (deflate(&d, Z_FINISH) != Z_STREAM_END) die("deflate");
        *out_n = d.total_out;
        deflateEnd(&d);
    }
    free(raw);
    return out;
}

static int read_full(int fd, unsigned char *b, size_t n) {
    size_t got = 0;
    while (got < n) {
        ssize_t r = read(fd, b + got, n - got);
        if (r < 0 && errno == EINTR) continue;
        if (r < 0) die("read");
        if (!r) break;
        got += r;
    }
    return got == n ? 1 : got ? -1 : 0;
}
static void need(int fd, unsigned char *b, size_t n) { if (n && read_full(fd, b, n) != 1) { errno = EPIPE; die("tar ended early"); } }
static void put(int fd, const unsigned char *b, size_t n) {
    while (n) {
        ssize_t w = write(fd, b, n);
        if (w < 0 && errno == EINTR) continue;
        if (w < 0) die("write");
        b += w; n -= w;
    }
}

/** Set for --since: one file that cannot be done must not leave the rest of an install unfinished. */
static int keep_going;

/** This edition's own files, which mean com.termux when they say it; one of them is running. */
static int means_it(const char *path) {
    const char *name = strrchr(path, '/');
    name = name ? name + 1 : path;
    return strstr(name, "as-termux") || !strcmp(name, "tl-repath");
}

static int tree_file(const char *path, const struct stat *st, int type, struct FTW *f) {
    if (means_it(path)) return 0;
    (void) f;
    if (type != FTW_F || !S_ISREG(st->st_mode) || !st->st_size) return 0;
    size_t n = st->st_size, out_n = n;
    // Data of that size (a downloaded model) names no path, and would fill a phone's memory.
    if (keep_going && n > SINCE_MAX) return 0;
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) { if (keep_going) return 0; die(path); }
    unsigned char *b = xmalloc(n), *out = 0;
    int whole = read_full(fd, b, n) == 1;
    close(fd);
    // A log whose program goes on writing it can be cut shorter meanwhile.
    if (!whole) { free(b); if (keep_going) return 0; errno = EPIPE; die(path); }
    if (is_gz(b, n)) out = regzip(b, n, &out_n);
    else if (rewrite(b, n, is_text(b, n))) out = b;
    if (out) {
        if (!(st->st_mode & S_IWUSR)) chmod(path, st->st_mode | S_IWUSR);
        // Not truncated first: a shell still reading this script finds the same lines in place.
        fd = open(path, O_WRONLY | O_CLOEXEC);
        char beside[PATH_MAX] = "";
        // A program that is running cannot be written to: its next start gets the new file.
        if (fd < 0 && errno == ETXTBSY && snprintf(beside, sizeof(beside), "%s.tl-new", path) < (int) sizeof(beside)
            && (fd = open(beside, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600)) >= 0)
            fchmod(fd, st->st_mode & 07777);
        if (fd < 0) {
            if (!keep_going) die(path);
            fprintf(stderr, "tl-repath: %s: %s\n", path, strerror(errno));
        } else {
            put(fd, out, out_n);
            if ((out_n != n && ftruncate(fd, out_n)) || close(fd) || (*beside && rename(beside, path))) die(path);
        }
        if (!(st->st_mode & S_IWUSR)) chmod(path, st->st_mode);
    }
    if (out != b) free(out);
    free(b);
    return 0;
}
static int tree(const char *dir) { if (nftw(dir, tree_file, 32, FTW_PHYS)) die(dir); return 0; }

/** Folders whose files are data, caches or another program's records, never something installed. */
static int skipped_dir(const FTSENT *e) {
    static const char *const names[] = { ".cache", ".npm", "_cacache", "registry", ".gradle", "tmp", "var", 0 };
    char git[PATH_MAX];
    if (e->fts_level > 0) for (int i = 0; names[i]; i++) if (!strcmp(e->fts_name, names[i])) return 1;
    // A checkout updates itself with git, which refuses once its files differ.
    snprintf(git, sizeof(git), "%s/.git", e->fts_accpath);
    return !access(git, F_OK);
}

/**
 * Rewrites what a run in com.termux's place left under the prefix and, in the home folder, in dot
 * files, dot folders and bin: the files changed after STAMP. The user's own documents stay as written.
 */
/** A start script an installer wrote into home; any other visible file there is the user's own. */
static int is_script(const FTSENT *e) {
    char head[2] = {0};
    int fd = e->fts_info == FTS_F ? open(e->fts_accpath, O_RDONLY | O_CLOEXEC) : -1;
    if (fd < 0) return 0;
    int yes = read(fd, head, 2) == 2 && head[0] == '#' && head[1] == '!';
    close(fd);
    return yes;
}

static int since(const char *stamp, char *prefix, char *home) {
    struct stat st;
    if (stat(stamp, &st)) die(stamp);
    keep_going = 1;
    char *roots[] = { prefix, home, 0 };
    FTS *fts = fts_open(roots, FTS_PHYSICAL | FTS_NOCHDIR, 0);
    if (!fts) die(prefix);
    size_t home_n = strlen(home);
    for (FTSENT *e; (e = fts_read(fts));) {
        int in_home = !strncmp(e->fts_path, home, home_n);
        if (e->fts_info == FTS_D) {
            if (skipped_dir(e) || (in_home && e->fts_level == 1 && e->fts_name[0] != '.' && strcmp(e->fts_name, "bin")))
                fts_set(fts, e, FTS_SKIP);
            continue;
        }
        if ((e->fts_info != FTS_F && e->fts_info != FTS_SL && e->fts_info != FTS_SLNONE)
            || (in_home && e->fts_level == 1 && e->fts_name[0] != '.' && !is_script(e))) continue;
        // The change time: unpacking an archive sets the modified time to the archive's.
        const struct timespec *c = &e->fts_statp->st_ctim, *t = &st.st_ctim;
        if (c->tv_sec < t->tv_sec || (c->tv_sec == t->tv_sec && c->tv_nsec <= t->tv_nsec)) continue;
        if (e->fts_info == FTS_F) { tree_file(e->fts_accpath, e->fts_statp, FTW_F, 0); continue; }
        if (means_it(e->fts_path)) continue;
        char to[PATH_MAX];
        ssize_t n = readlink(e->fts_accpath, to, sizeof(to) - 1);
        if (n <= 0) continue;
        to[n] = 0;
        if (rewrite((unsigned char *) to, n, 1) && (unlink(e->fts_accpath) || symlink(to, e->fts_accpath)))
            fprintf(stderr, "tl-repath: %s: %s\n", e->fts_path, strerror(errno));
    }
    fts_close(fts);
    return 0;
}

static uint64_t tar_num(const unsigned char *p, int n) {
    uint64_t v = 0;
    if (p[0] & 0x80) { v = p[0] & 0x7f; for (int i = 1; i < n; i++) v = v << 8 | p[i]; return v; }
    for (int i = 0; i < n && p[i]; i++) if (p[i] >= '0' && p[i] <= '7') v = v * 8 + (p[i] - '0');
    return v;
}
static void seal(unsigned char *h) {
    unsigned sum = 0;
    memset(h + 148, ' ', 8);
    for (int i = 0; i < 512; i++) sum += h[i];
    snprintf((char *) h + 148, 8, "%06o", sum);
    h[155] = ' ';
}
static void pad(int out, uint64_t size) { static const unsigned char z[512]; if (size % 512) put(out, z, 512 - size % 512); }

static int tar(int in, int out) {
    unsigned char h[512], skip[512];
    int r;
    while ((r = read_full(in, h, 512)) == 1) {
        if (!h[0] && !h[156] && !h[124]) { put(out, h, 512); continue; }
        uint64_t size = tar_num(h + 124, 12), fill = (512 - size % 512) % 512;
        int type = h[156], plain = type == '0' || !type || type == '7', meta = type == 'L' || type == 'K' || type == 'x' || type == 'g';
        if (type == '1' || type == '2' || type == '5') size = fill = 0;
        int changed = rewrite(h, 100, 1) + rewrite(h + 157, 100, 1) + (memcmp(h + 257, "ustar\0", 6) ? 0 : rewrite(h + 345, 155, 1));
        if (size <= WHOLE_MAX) {
            unsigned char *b = xmalloc(size), *o = b;
            size_t on = size;
            need(in, b, size);
            need(in, skip, fill);
            if (plain && is_gz(b, size)) {
                unsigned char *g = regzip(b, size, &on);
                if (g) { o = g; snprintf((char *) h + 124, 12, "%011llo", (unsigned long long) on); changed = 1; } else on = size;
            } else if (plain || meta) rewrite(b, size, meta || is_text(b, size));
            if (changed) seal(h);
            put(out, h, 512); put(out, o, on); pad(out, on);
            if (o != b) free(o);
            free(b);
        } else {
            // Too large to hold: a window that keeps back enough for a path across its end.
            if (changed) seal(h);
            put(out, h, 512);
            unsigned char *b = xmalloc(CHUNK + OVERLAP);
            size_t held = 0;
            for (uint64_t left = size; left;) {
                size_t take = left < CHUNK ? left : CHUNK;
                need(in, b + held, take);
                left -= take; held += take;
                rewrite(b, held, 0);
                size_t emit = left ? held - OVERLAP : held;
                put(out, b, emit);
                memmove(b, b + emit, held -= emit);
            }
            free(b);
            need(in, skip, fill);
            pad(out, size);
        }
    }
    if (r < 0) { errno = EPIPE; die("tar ended early"); }
    return 0;
}

static int finish(pid_t pid) {
    int st;
    while (waitpid(pid, &st, 0) < 0) if (errno != EINTR) die("wait");
    return WIFEXITED(st) ? WEXITSTATUS(st) : 128 + WTERMSIG(st);
}

static int dpkg_deb(int argc, char **argv) {
    argv[0] = "dpkg-deb";
    if (argc == 4 && (!strcmp(argv[1], "--control") || !strcmp(argv[1], "-e"))) {
        pid_t pid = fork();
        if (pid < 0) die("fork");
        if (!pid) { execv(REAL, argv); die(REAL); }
        int code = finish(pid);
        if (code) return code;
        tree(argv[3]);
        // They describe the files as shipped. dpkg writes its own list when a package has none.
        char sums[4096];
        snprintf(sums, sizeof(sums), "%s/md5sums", argv[3]);
        if (unlink(sums) && errno != ENOENT) die(sums);
        return 0;
    }
    if (argc == 3 && !strcmp(argv[1], "--fsys-tarfile")) {
        int p[2];
        if (pipe(p)) die("pipe");
        pid_t pid = fork();
        if (pid < 0) die("fork");
        if (!pid) { dup2(p[1], 1); close(p[0]); close(p[1]); execv(REAL, argv); die(REAL); }
        close(p[1]);
        tar(p[0], 1);
        close(p[0]);
        return finish(pid);
    }
    execv(REAL, argv);
    die(REAL);
    return 2;
}

int as_termux(int argc, char **argv);  // as-termux-run.c

int main(int argc, char **argv) {
    const char *name = strrchr(argv[0], '/');
    name = name ? name + 1 : argv[0];
    if (!strcmp(name, "dpkg-deb")) return dpkg_deb(argc, argv);
    if (argc == 3 && !strcmp(argv[1], "--tree")) return tree(argv[2]);
    if (argc == 5 && !strcmp(argv[1], "--since")) return since(argv[2], argv[3], argv[4]);
    if (argc > 2 && (!strcmp(argv[1], "--run") || !strcmp(argv[1], "--child") || !strcmp(argv[1], "--outside"))) return as_termux(argc, argv);
    if (argc == 2 && !strcmp(argv[1], "--tar")) return tar(0, 1);
    fprintf(stderr, "usage: tl-repath --tree DIR | --since STAMP PREFIX HOME | --tar\n");
    return 2;
}
