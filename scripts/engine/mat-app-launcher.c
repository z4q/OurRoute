/* Execute an application under its per-app routing group. */
#include <errno.h>
#include <grp.h>
#include <pwd.h>
#include <spawn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <unistd.h>

extern char **environ;
extern int responsibility_spawnattrs_setdisclaim(posix_spawnattr_t *, int)
    __attribute__((weak_import));

static int valid_group_name(const char *name) {
    if (strlen(name) != 16 || strncmp(name, "vpn_", 4) != 0) return 0;
    for (size_t i = 4; i < 16; i++) {
        char c = name[i];
        if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return 0;
    }
    return 1;
}

static int set_account_environment(const struct passwd *account) {
    const char *shell = account->pw_shell && *account->pw_shell ? account->pw_shell : "/bin/zsh";
    if (!account->pw_dir || !*account->pw_dir ||
        setenv("HOME", account->pw_dir, 1) || setenv("USER", account->pw_name, 1) ||
        setenv("LOGNAME", account->pw_name, 1) || setenv("SHELL", shell, 1) ||
        setenv("PATH", "/usr/bin:/bin:/usr/sbin:/sbin", 1)) return -1;
    const char *variables[] = {"SUDO_COMMAND", "SUDO_USER", "SUDO_UID", "SUDO_GID", NULL};
    for (size_t i = 0; variables[i]; i++) if (unsetenv(variables[i])) return -1;
    return 0;
}

static int set_user_temp_directory(void) {
#ifdef _CS_DARWIN_USER_TEMP_DIR
    size_t length = confstr(_CS_DARWIN_USER_TEMP_DIR, NULL, 0);
    if (length > 1) {
        char *directory = malloc(length);
        if (!directory) return -1;
        int ok = confstr(_CS_DARWIN_USER_TEMP_DIR, directory, length) && !setenv("TMPDIR", directory, 1);
        free(directory);
        return ok ? 0 : -1;
    }
#endif
    return unsetenv("TMPDIR");
}

int main(int argc, char **argv) {
    if (argc < 4 || argv[3][0] != '/' || !valid_group_name(argv[2])) {
        fputs("usage: mat-app-launcher <user> <app-group> <absolute-executable> [arguments...]\n", stderr);
        return 1;
    }
    if (geteuid() != 0) {
        fputs("administrator privileges required\n", stderr);
        return 1;
    }
    struct passwd *account = getpwnam(argv[1]);
    if (!account || account->pw_uid == 0) {
        fputs("invalid account\n", stderr);
        return 1;
    }
    uid_t uid = account->pw_uid;
    if (set_account_environment(account)) {
        perror("account environment");
        return 1;
    }
    struct group *group = getgrnam(argv[2]);
    if (!group || group->gr_gid < 7100 || group->gr_gid >= 7900) {
        fputs("invalid app group\n", stderr);
        return 1;
    }
    gid_t gid = group->gr_gid;
    if (setgroups(1, &gid) || setgid(gid) || setuid(uid) || geteuid() != uid || getegid() != gid) {
        perror("dropping privileges");
        return 1;
    }
    if (set_user_temp_directory()) {
        perror("temporary directory");
        return 1;
    }
    posix_spawnattr_t attributes;
    int result = posix_spawnattr_init(&attributes);
    if (result != 0) { fprintf(stderr, "spawn attributes: %s\n", strerror(result)); return 1; }
    result = posix_spawnattr_setflags(&attributes, POSIX_SPAWN_SETEXEC);
    if (result != 0) { fprintf(stderr, "spawn flags: %s\n", strerror(result)); posix_spawnattr_destroy(&attributes); return 1; }
    if (responsibility_spawnattrs_setdisclaim) (void)responsibility_spawnattrs_setdisclaim(&attributes, 1);
    result = posix_spawn(NULL, argv[3], NULL, &attributes, argv + 3, environ);
    posix_spawnattr_destroy(&attributes);
    fprintf(stderr, "launch failed: %s\n", strerror(result));
    return 1;
}
