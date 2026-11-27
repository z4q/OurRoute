/* Verify a process identity using macOS process APIs without printing args. */
#include <errno.h>
#include <libproc.h>
#include <limits.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/proc_info.h>
#include <sys/sysctl.h>
#include <sys/types.h>

static int number(const char *text, unsigned long limit, unsigned long *out) {
    char *end = NULL;
    if (!text || !*text || *text == '-' || *text == '+') return 0;
    errno = 0;
    unsigned long value = strtoul(text, &end, 10);
    if (errno || !end || *end || value > limit) return 0;
    *out = value;
    return 1;
}

static const char *next_argument(const char **cursor, const char *end) {
    if (*cursor >= end) return NULL;
    const char *start = *cursor;
    const char *nul = memchr(start, '\0', (size_t)(end - start));
    if (!nul) return NULL;
    *cursor = nul + 1;
    return start;
}

static int matches_arguments(pid_t pid, const char *expected) {
    int maximum = 0;
    size_t size = sizeof(maximum);
    if (sysctlbyname("kern.argmax", &maximum, &size, NULL, 0) || maximum < 1024 || maximum > 8 * 1024 * 1024) return 0;
    char *buffer = malloc((size_t)maximum);
    if (!buffer) return 0;
    int mib[] = {CTL_KERN, KERN_PROCARGS2, pid};
    size_t length = (size_t)maximum;
    int matches = 0;
    if (sysctl(mib, 3, buffer, &length, NULL, 0) || length < sizeof(int)) goto done;
    int argc = 0;
    memcpy(&argc, buffer, sizeof(argc));
    if (argc != 3) goto done;
    const char *cursor = buffer + sizeof(argc), *end = buffer + length;
    if (!next_argument(&cursor, end)) goto done; /* kernel's executable path */
    while (cursor < end && *cursor == '\0') cursor++;
    const char *arg0 = next_argument(&cursor, end);
    const char *arg1 = next_argument(&cursor, end);
    const char *arg2 = next_argument(&cursor, end);
    if (arg0 && arg1 && arg2 && !strcmp(arg0, expected) && !strcmp(arg1, "-f") && !strcmp(arg2, "utun")) matches = 1;
done:
    free(buffer);
    return matches;
}

int main(int argc, char **argv) {
    unsigned long pidValue, uidValue;
    if (argc != 4 || !number(argv[1], INT_MAX, &pidValue) || pidValue < 2 ||
        argv[2][0] != '/' || !number(argv[3], UINT_MAX, &uidValue)) return 1;
    pid_t pid = (pid_t)pidValue;
    struct proc_bsdinfo info, after;
    if (proc_pidinfo(pid, PROC_PIDTBSDINFO, 0, &info, sizeof(info)) != sizeof(info) ||
        info.pbi_pid != (uint32_t)pid || info.pbi_uid != (uid_t)uidValue) return 1;
    char canonical[PATH_MAX];
    if (!realpath(argv[2], canonical)) return 1;
    char path[PROC_PIDPATHINFO_MAXSIZE];
    int length = proc_pidpath(pid, path, sizeof(path));
    if (length <= 0 || (size_t)length >= sizeof(path) || strcmp(path, canonical)) return 1;
    if (!matches_arguments(pid, argv[2])) return 1;
    if (proc_pidinfo(pid, PROC_PIDTBSDINFO, 0, &after, sizeof(after)) != sizeof(after) ||
        after.pbi_pid != info.pbi_pid || after.pbi_uid != info.pbi_uid ||
        after.pbi_start_tvsec != info.pbi_start_tvsec || after.pbi_start_tvusec != info.pbi_start_tvusec) return 1;
    return 0;
}
