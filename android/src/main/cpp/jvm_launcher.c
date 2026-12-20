#include <jni.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <android/log.h>

#define TAG "mcl_jvm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

typedef jint (*create_vm_fn)(JavaVM **vm, void **env, void *args);

/* Sends stdout and stderr (the game's console output) into a file the UI can read. */
JNIEXPORT jboolean JNICALL
Java_com_mclauncher_app_JvmBridge_redirectOutput(JNIEnv *env, jclass cls, jstring jpath) {
    const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
    int fd = open(path, O_WRONLY | O_CREAT | O_APPEND, 0644);
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    if (fd < 0) return JNI_FALSE;
    dup2(fd, STDOUT_FILENO);
    dup2(fd, STDERR_FILENO);
    close(fd);
    return JNI_TRUE;
}

/* Loads a shared library by absolute path so later libraries that need it by name can find it. */
JNIEXPORT jboolean JNICALL
Java_com_mclauncher_app_JvmBridge_preload(JNIEnv *env, jclass cls, jstring jpath) {
    const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
    void *h = dlopen(path, RTLD_NOW | RTLD_GLOBAL);
    if (h == NULL) LOGE("preload %s failed: %s", path, dlerror());
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return h != NULL ? JNI_TRUE : JNI_FALSE;
}

/*
 * ART installs its own signal handlers. The JVM needs a clean slate (it uses SIGSEGV for null checks
 * and installs its own handlers), otherwise the process dies as soon as the JVM starts.
 * SIGSEGV is ignored instead of default because Android warns about SIG_DFL on it.
 * Signals 32-34 belong to bionic (timers, debuggerd) and are left alone.
 */
static void reset_signal_handlers(void) {
    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    for (int s = 1; s < NSIG; s++) {
        if (s == SIGKILL || s == SIGSTOP || (s >= 32 && s <= 34)) continue;
        sa.sa_handler = (s == SIGSEGV) ? SIG_IGN : SIG_DFL;
        sigaction(s, &sa, NULL);
    }
}

static char **to_c_strings(JNIEnv *env, jobjectArray arr, int *count) {
    jsize n = arr == NULL ? 0 : (*env)->GetArrayLength(env, arr);
    char **out = calloc((size_t) n + 1, sizeof(char *));
    for (jsize i = 0; i < n; i++) {
        jstring s = (*env)->GetObjectArrayElement(env, arr, i);
        const char *utf = (*env)->GetStringUTFChars(env, s, NULL);
        out[i] = strdup(utf);
        (*env)->ReleaseStringUTFChars(env, s, utf);
        (*env)->DeleteLocalRef(env, s);
    }
    *count = (int) n;
    return out;
}

/*
 * Starts a JVM inside this process and runs mainClass.main(appArgs).
 * Returns 0 on success (main returned), 1 if main threw, negative if the JVM could not start:
 * -1 libjvm.so missing, -2 JNI_CreateJavaVM missing, -3 JVM creation failed, -4 main class or method missing.
 * A process can only create one JVM, so the caller runs this in a throwaway process.
 */
JNIEXPORT jint JNICALL
Java_com_mclauncher_app_JvmBridge_run(JNIEnv *env, jclass cls, jstring jlibjvm, jobjectArray jvmArgs,
                                      jstring jmain, jobjectArray appArgs) {
    const char *libjvm = (*env)->GetStringUTFChars(env, jlibjvm, NULL);
    void *handle = dlopen(libjvm, RTLD_NOW | RTLD_GLOBAL);
    if (handle == NULL) {
        const char *err = dlerror();
        LOGE("dlopen %s failed: %s", libjvm, err);
        fprintf(stderr, "dlopen %s failed: %s\n", libjvm, err);
        (*env)->ReleaseStringUTFChars(env, jlibjvm, libjvm);
        return -1;
    }
    (*env)->ReleaseStringUTFChars(env, jlibjvm, libjvm);

    create_vm_fn create = (create_vm_fn) dlsym(handle, "JNI_CreateJavaVM");
    if (create == NULL) {
        LOGE("JNI_CreateJavaVM not found");
        return -2;
    }

    int nopts = 0;
    char **opts = to_c_strings(env, jvmArgs, &nopts);
    JavaVMOption *options = calloc((size_t) nopts + 1, sizeof(JavaVMOption));
    for (int i = 0; i < nopts; i++) {
        options[i].optionString = opts[i];
        LOGI("jvm arg: %s", opts[i]);
    }
    JavaVMInitArgs args;
    memset(&args, 0, sizeof(args));
    args.version = JNI_VERSION_1_6;
    args.nOptions = nopts;
    args.options = options;
    args.ignoreUnrecognized = JNI_TRUE;

    JavaVM *vm = NULL;
    JNIEnv *venv = NULL;
    fprintf(stderr, "native: libjvm loaded, %d options, creating VM\n", nopts);
    fflush(stderr);
    reset_signal_handlers();
    jint rc = create(&vm, (void **) &venv, &args);
    if (rc != JNI_OK) {
        LOGE("JNI_CreateJavaVM failed: %d", rc);
        fprintf(stderr, "native: JNI_CreateJavaVM failed: %d\n", (int) rc);
        fflush(stderr);
        return -3;
    }
    fprintf(stderr, "native: VM created, calling main\n");
    fflush(stderr);

    const char *main_name = (*env)->GetStringUTFChars(env, jmain, NULL);
    char *slashed = strdup(main_name);
    (*env)->ReleaseStringUTFChars(env, jmain, main_name);
    for (char *p = slashed; *p; p++) if (*p == '.') *p = '/';

    jint result = 0;
    jclass mainClass = (*venv)->FindClass(venv, slashed);
    jmethodID mainMethod = mainClass == NULL ? NULL
            : (*venv)->GetStaticMethodID(venv, mainClass, "main", "([Ljava/lang/String;)V");
    if (mainMethod == NULL) {
        (*venv)->ExceptionDescribe(venv);
        result = -4;
    } else {
        int napps = 0;
        char **app = to_c_strings(env, appArgs, &napps);
        jclass stringClass = (*venv)->FindClass(venv, "java/lang/String");
        jobjectArray jarr = (*venv)->NewObjectArray(venv, napps, stringClass, NULL);
        for (int i = 0; i < napps; i++) {
            jstring s = (*venv)->NewStringUTF(venv, app[i]);
            (*venv)->SetObjectArrayElement(venv, jarr, i, s);
            (*venv)->DeleteLocalRef(venv, s);
        }
        (*venv)->CallStaticVoidMethod(venv, mainClass, mainMethod, jarr);
        if ((*venv)->ExceptionCheck(venv)) {
            (*venv)->ExceptionDescribe(venv);
            result = 1;
        }
    }
    free(slashed);
    (*vm)->DetachCurrentThread(vm);
    (*vm)->DestroyJavaVM(vm);
    return result;
}
