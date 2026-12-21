#include <jni.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>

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
       Use RTLD_DEFAULT first; fallback to dlopen by soname. */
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

JNIEXPORT jstring JNICALL
Java_com_example_ytextractdemo_YtNative_extract(JNIEnv *env, jclass clazz, jstring url) {
    (void)clazz;

    const char* err = resolve_funcs();
    if (err != NULL) {
        char buf[1024];
        snprintf(buf, sizeof(buf), "{\"error\":\"resolve: %s\"}", err);
        return (*env)->NewStringUTF(env, buf);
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
