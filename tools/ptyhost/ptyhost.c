/* ptyhost: 在 rootfs 内给交互 shell 分配真 pty。
 * 用法: ptyhost <cmd> [args...]
 * 成功: openpty + fork, 子进程 setsid/TIOCSCTTY 后 exec <cmd>;
 *       父进程中继 master->stdout, 另一个子进程中继 stdin->master。
 * 失败(openpty 不可用, 如 /dev/ptmx 被禁): 直接 exec <cmd> 退回管道模式。
 * 静态 aarch64 构建, 随 APK 资产分发, 由 Agentic 拷到 /root/workspace/bin/。
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <signal.h>
#include <pty.h>
#include <termios.h>
#include <sys/ioctl.h>
#include <sys/select.h>
#include <sys/time.h>
#include <sys/wait.h>

#define BUFSZ 8192

static int relay_in(int master) {
    char buf[BUFSZ];
    for (;;) {
        ssize_t n = read(0, buf, sizeof buf);
        if (n <= 0) break;
        off_t off = 0;
        while (off < n) {
            ssize_t w = write(master, buf + off, n - off);
            if (w <= 0) { if (errno == EINTR) continue; break; }
            off += w;
        }
    }
    return 0;
}

int main(int argc, char **argv) {
    if (argc < 2) {
        fprintf(stderr, "usage: ptyhost <cmd> [args...]\n");
        return 64;
    }
    /* 命令在 argv[1] 起; argv[0] 是 ptyhost 自身, 不能 exec 它。 */
    char **cargv = argv + 1;
    int master = -1, slave = -1;
    struct termios tio;
    struct winsize ws;
    memset(&tio, 0, sizeof tio);
    cfmakeraw(&tio);
    /* cooked + 回显 + ^C: 像真实终端一样回显输入、⌃C 发 SIGINT */
    tio.c_iflag |= ICRNL | BRKINT;
    tio.c_lflag |= ICANON | ECHO | ECHOE | ECHOCTL | ISIG | IEXTEN;
    tio.c_oflag |= OPOST | ONLCR;
    /* cfmakeraw 会清空 c_cc，逐个还原成 stty 默认值 */
    tio.c_cc[VINTR] = 3;   /* ^C: SIGINT(打断前台命令) */
    tio.c_cc[VQUIT] = 19;  /* ^_ */
    tio.c_cc[VERASE] = 127;/* DEL: 退格擦除 */
    tio.c_cc[VKILL] = 21;  /* ^U: 整行擦除 */
    tio.c_cc[VEOF] = 4;    /* ^D */
    tio.c_cc[VEOL] = 0;
    tio.c_cc[VEOL2] = 4;
    tio.c_cc[VSUSP] = 26;  /* ^Z */
    tio.c_cc[VSTART] = 18; /* ^Q */
    tio.c_cc[VSTOP] = 20;  /* ^S */
    tio.c_cc[VDISCARD] = 0;
    tio.c_cc[VLNEXT] = 22;
    tio.c_cc[VMIN] = 1;
    tio.c_cc[VTIME] = 0;
    memset(&ws, 0, sizeof ws);
    ws.ws_row = 24;
    ws.ws_col = 80;
    if (openpty(&master, &slave, NULL, &tio, &ws) != 0) {
        /* 设备不允许 pty → 退回普通管道模式(行为同旧版持久 shell) */
        fputs("PTY0\n", stderr);
        fflush(stderr);
        execvp(cargv[0], cargv);
        fprintf(stderr, "ptyhost: exec %s: %s\n", cargv[0], strerror(errno));
        return 127;
    }
    fputs("PTY1\n", stderr);
    fflush(stderr);
    /* 输入闸门: 壳的第一个输出(提示符)出现前扣住 stdin, 保证字节序
     * 提示符→回显→输出; 否则抢跑的输入会先被内核回显、提示符后到, 顺序错乱。 */
    int gatefd[2] = {-1, -1};
    if (pipe(gatefd) != 0) {
        gatefd[0] = gatefd[1] = -1;
    }
    pid_t pump = fork();
    if (pump == 0) {
        /* 输入中继: app 管道 stdin → pty master（先过闸门） */
        close(slave);
        if (gatefd[1] >= 0) close(gatefd[1]);
        if (gatefd[0] >= 0) {
            fd_set rfds;
            struct timeval tv;
            FD_ZERO(&rfds);
            FD_SET(gatefd[0], &rfds);
            tv.tv_sec = 30; // proot 冷启动下首个输出(提示符)可能来得很慢; 超时后放行不影响正确性
            tv.tv_usec = 0;
            int rc = select(gatefd[0] + 1, &rfds, NULL, NULL, &tv);
            if (rc > 0) {
                char g;
                (void) read(gatefd[0], &g, 1);
            }
            close(gatefd[0]);
        }
        relay_in(master);
        close(master);
        _exit(0);
    }
    if (pump < 0) {
        close(master);
        close(slave);
        return 1;
    }
    pid_t shell = fork();
    if (shell == 0) {
        /* 交互 shell 跑在 pty slave 上 */
        close(master);
        setsid();
        ioctl(slave, TIOCSCTTY, 0);
        dup2(slave, 0);
        dup2(slave, 1);
        dup2(slave, 2);
        if (slave > 2) close(slave);
        execvp(cargv[0], cargv);
        fprintf(stderr, "ptyhost: exec %s: %s\n", cargv[0], strerror(errno));
        _exit(127);
    }
    /* 父进程: pty master → app 管道 stdout。master EOF(= 所有 slave 关闭 = shell 退出)即停。 */
    close(slave);
    {
        char buf[BUFSZ];
        int stop = 0;
        int gated = (gatefd[1] >= 0);
        for (;;) {
            ssize_t n = read(master, buf, sizeof buf);
            if (n <= 0) break;
            if (gated) {
                /* 第一个输出(提示符)已出现 → 放行输入闸门, 保证 提示符→回显→输出 的字节序 */
                char g = 1;
                (void) write(gatefd[1], &g, 1);
                close(gatefd[1]);
                gated = 0;
            }
            off_t off = 0;
            while (off < n) {
                ssize_t w = write(1, buf + off, n - off);
                if (w <= 0) { if (errno == EINTR) continue; stop = 1; break; }
                off += w;
            }
            if (stop) break; /* stdout 被关闭(端点断开), 停止中继 */
        }
        close(master);
    }
    /* shell 已退出: 杀掉输入中继避免 waitpid 死锁, 再收尸后返回(触发 app onExit)。 */
    kill(pump, SIGKILL);
    int status;
    waitpid(pump, &status, 0);
    waitpid(shell, &status, 0);
    return 0;
}
