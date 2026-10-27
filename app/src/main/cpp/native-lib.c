#include <string.h>
#include <getopt.h>

#include <jni.h>
#include <android/log.h>

#include "byedpi/error.h"
#include "byedpi/params.h"
#include "byedpi/proxy.h"
#include "main.h"

/*
 * Обёртка для запуска ciadpi внутри процесса приложения.
 *
 * Начиная с ByeDPI 0.17 параметры и группы desync живут в глобальном
 * `params`, поэтому перед каждым запуском состояние очищается вручную:
 * иначе группы от предыдущей стратегии накапливаются и подбор ломается.
 */

extern int optind;

volatile int volna_last_group = -1;

static void reset_state(void) {
    clear_params(0, 0);
    params.dp_n = 0;
    params.dp_full_mask = 0;
    params.timeout = 0;
    params.ptimeout = 0;
    params.mode = 0;
    params.ipv6 = 1;
    params.laddr.in.sin_family = AF_INET;
    params.laddr.in.sin_port = 0;
    params.laddr.in.sin_addr.s_addr = 0;
    // getopt_long хранит позицию в глобальном optind: без сброса второй
    // запуск не разобрал бы аргументы и работал бы без обхода вообще.
    optind = 1;
    volna_last_group = -1;
    // LOG_S: в logcat видно, какая группа стратегии сработала.
    params.debug = 1;
}

JNIEXPORT jint JNICALL
Java_com_volna_player_net_ByeDpiProxy_jniCreateSocketWithCommandLine(
        JNIEnv *env,
        __attribute__((unused)) jobject thiz,
        jobjectArray args) {
    int argc = (*env)->GetArrayLength(env, args);
    char *argv[argc + 1];
    for (int i = 0; i < argc; i++) {
        jstring arg = (jstring) (*env)->GetObjectArrayElement(env, args, i);
        const char *arg_str = (*env)->GetStringUTFChars(env, arg, 0);
        argv[i] = strdup(arg_str);
        (*env)->ReleaseStringUTFChars(env, arg, arg_str);
        (*env)->DeleteLocalRef(env, arg);
    }
    argv[argc] = 0;

    reset_state();

    if (parse_args(argc, argv) < 0) {
        uniperror("parse_args");
        return -1;
    }
    if (init() < 0) {
        uniperror("init");
        return -1;
    }

    int fd = listen_socket(&params.laddr);
    if (fd < 0) {
        uniperror("listen_socket");
        return -1;
    }
    LOG(LOG_S, "listen_socket, fd: %d", fd);
    return fd;
}

JNIEXPORT jint JNICALL
Java_com_volna_player_net_ByeDpiProxy_jniLastGroup(
        __attribute__((unused)) JNIEnv *env,
        __attribute__((unused)) jobject thiz) {
    return volna_last_group;
}

JNIEXPORT jint JNICALL
Java_com_volna_player_net_ByeDpiProxy_jniStartProxy(
        __attribute__((unused)) JNIEnv *env,
        __attribute__((unused)) jobject thiz,
        jint fd) {
    LOG(LOG_S, "start_proxy, fd: %d", fd);
    if (start_event_loop(fd) < 0) {
        uniperror("event_loop");
        return get_e();
    }
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_volna_player_net_ByeDpiProxy_jniStopProxy(
        __attribute__((unused)) JNIEnv *env,
        __attribute__((unused)) jobject thiz,
        jint fd) {
    LOG(LOG_S, "stop_proxy, fd: %d", fd);
    int res = shutdown(fd, SHUT_RDWR);
    if (res < 0) {
        uniperror("shutdown");
        return get_e();
    }
    return 0;
}
