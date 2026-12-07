/* SPDX-License-Identifier: MIT */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/prctl.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

enum { DIAG_FAIL = 100, DIAG_CRASH, DIAG_TIMEOUT, DIAG_ERROR, DIAG_UNSUPPORTED };

static long long millis(void)
{
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return -1;
    return (long long)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static void stop_child(pid_t child)
{
    kill(child, SIGKILL);
    while (waitpid(child, NULL, 0) < 0 && errno == EINTR) {}
}

int main(int argc, char **argv)
{
    if (argc < 3) return DIAG_ERROR;
    char *end;
    long timeout = strtol(argv[1], &end, 10);
    long long started = millis();
    if (*end || timeout <= 0 || timeout > 600000 || started < 0) return DIAG_ERROR;

    int setup[2];
    if (pipe2(setup, O_CLOEXEC) != 0) {
        perror("pipe2");
        return DIAG_ERROR;
    }

    const pid_t parent = getpid();
    pid_t child = fork();
    if (child < 0) {
        perror("fork");
        return DIAG_ERROR;
    }
    if (child == 0) {
        close(setup[0]);
        /* Keep the test tied to this invocation, including cancellation by Java. */
        if (prctl(PR_SET_PDEATHSIG, SIGKILL) == 0 && getppid() == parent) {
            execv(argv[2], &argv[2]);
            perror("execv do teste");
        } else {
            fputs("[runner] falha ao vincular o processo filho\n", stderr);
        }
        (void)write(setup[1], "!", 1);
        _exit(125);
    }
    close(setup[1]);
    const struct timespec interval = { .tv_nsec = 20000000 };
    int status;
    for (;;) {
        pid_t result = waitpid(child, &status, WNOHANG);
        if (result == child) break;
        if (result < 0 && errno != EINTR) {
            perror("waitpid");
            stop_child(child);
            return DIAG_ERROR;
        }
        long long now = millis();
        if (now < 0 || now - started >= timeout) {
            stop_child(child);
            fprintf(stderr, "\n[runner] %s\n", now < 0 ? "falha no relógio monotônico" : "tempo limite atingido");
            return now < 0 ? DIAG_ERROR : DIAG_TIMEOUT;
        }
        nanosleep(&interval, NULL);
    }
    if (WIFSIGNALED(status)) {
        fprintf(stderr, "\n[runner] sinal %d\n", WTERMSIG(status));
        return DIAG_CRASH;
    }
    if (!WIFEXITED(status)) return DIAG_ERROR;
    char failed;
    ssize_t count;
    do { count = read(setup[0], &failed, 1); } while (count < 0 && errno == EINTR);
    close(setup[0]);
    if (count != 0) return DIAG_ERROR;
    int code = WEXITSTATUS(status);
    fprintf(stderr, "\n[runner] código de saída %d\n", code);
    return code == 0 ? 0 : code == 77 ? DIAG_UNSUPPORTED : DIAG_FAIL;
}
