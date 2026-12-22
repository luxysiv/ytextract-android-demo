#include <jni.h>
#include <dlfcn.h>
#include <stdio.h>
#include <string.h>

typedef char* (*yt_extract_fn)(char*);
typedef void (*yt_free_fn)(char*);

static yt_extract_fn g_extract = NULL;
static yt_free_fn g_free = NULL;
static int g_tried = 0;

static const char* resolve_funcs(void) {
    if (g_extract && g_free) return NULL;
    if (g_tried && (!g_extract || !g_free)) return "native symbols not resolved";
    g_tried = 1;

    /* libytextract.so should already be loaded by Java (System.loadLibrary("ytextract")).
       Use RTLD_NOLOAD first; fallback to dlopen by soname. */
    void* handle = dlopen("libytextract.so", RTLD_NOW | RTLD_NOLOAD);
    if (!handle) {
        handle = dlopen("libytextract.so", RTLD_NOW);
    }
    if (!handle) {
        return dlerror();
    }

    g_extract = (yt_extract_fn)dlsym(handle, "YtExtract");
    g_free = (yt_free_fn)dlsym(handle, "YtFree");
    if (!g_extract || !g_free) {
        const char* e = dlerror();
        return e ? e : "YtExtract/YtFree not found";
    }
    return NULL;
}

/* dlerror() có thể chứa dấu nháy kép/xuống dòng; thoát để JSON luôn hợp lệ. */
static jstring error_json(JNIEnv* env, const char* prefix, const char* detail) {
    char buf[1024];
    size_t n = (size_t)snprintf(buf, sizeof(buf), "{\"error\":\"%s", prefix);
    if (n >= sizeof(buf)) n = sizeof(buf) - 1;
    for (const char* p = detail ? detail : "unknown"; *p && n + 8 < sizeof(buf); ++p) {
        char c = *p;
        if (c == '"' || c == '\\') {
            buf[n++] = '\\';
            buf[n++] = c;
        } else if (c == '\n' || c == '\r' || c == '\t') {
            buf[n++] = ' ';
        } else if ((unsigned char)c < 0x20) {
            n += (size_t)snprintf(buf + n, sizeof(buf) - n, "\\u%04x", (unsigned char)c);
        } else {
            buf[n++] = c;
        }
    }
    snprintf(buf + n, sizeof(buf) - n, "\"}");
    return (*env)->NewStringUTF(env, buf);
}

JNIEXPORT jstring JNICALL
Java_com_example_ytextractdemo_YtNative_extract(JNIEnv *env, jclass clazz, jstring url) {
    (void)clazz;

    const char* err = resolve_funcs();
    if (err != NULL) {
        return error_json(env, "resolve: ", err);
    }

    if (url == NULL) {
        return (*env)->NewStringUTF(env, "{\"error\":\"url is null\"}");
    }
    const char *c_url = (*env)->GetStringUTFChars(env, url, 0);
    if (c_url == NULL) {
        return (*env)->NewStringUTF(env, "{\"error\":\"failed to read url\"}");
    }

    char *result = g_extract((char *) c_url);
    (*env)->ReleaseStringUTFChars(env, url, c_url);

    if (result == NULL) {
        return (*env)->NewStringUTF(env, "{\"error\":\"native returned null\"}");
    }

    jstring out = (*env)->NewStringUTF(env, result);
    g_free(result);
    return out;
}
