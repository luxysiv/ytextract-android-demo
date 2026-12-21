cmake_minimum_required(VERSION 3.22.1)
project(ytextractdemo)

add_library(ytextract_jni SHARED native-lib.c)

find_library(log-lib log)

# Không link trực tiếp tới libytextract.so bằng absolute path.
# Resolve symbol runtime bằng dlopen/dlsym để tránh DT_NEEDED path máy CI.
target_link_libraries(ytextract_jni ${log-lib} dl)
