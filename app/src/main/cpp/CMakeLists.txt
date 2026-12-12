cmake_minimum_required(VERSION 3.22.1)

project("soundclouddownload_native" C)

add_compile_definitions(__ANDROID__ _GNU_SOURCE _DEFAULT_SOURCE)
add_compile_options(-std=gnu99 -O2 -Wall -Wno-unused-parameter -Wno-unused-function)

find_library(log-lib log)
find_package(ZLIB REQUIRED)

# 1. Main JNI proxy transport library
add_library(
    yutudo_net_transport
    SHARED
    yutudo_net_transport.c
)

target_link_libraries(
    yutudo_net_transport
    ${log-lib}
)
target_link_options(yutudo_net_transport PRIVATE "-Wl,-z,max-page-size=16384")

# 2. libbyedpi.so native shared library
file(GLOB BYE_DPI_SRC third_party/byedpi/*.c)

add_library(
    byedpi
    SHARED
    ${BYE_DPI_SRC}
    SoundCloudByeDpiJni.c
)

target_include_directories(byedpi PRIVATE third_party/byedpi)
target_compile_options(byedpi PRIVATE -std=gnu99 -O2 -D_XOPEN_SOURCE=500 -D__ANDROID__)
target_compile_definitions(byedpi PRIVATE ANDROID_APP)
target_link_libraries(
    byedpi
    ${log-lib}
)
target_link_options(byedpi PRIVATE "-Wl,-z,max-page-size=16384")

# 3. ByeDPI (ciadpi) native executable
add_executable(
    ciadpi
    third_party/byedpi/main.c
    third_party/byedpi/conev.c
    third_party/byedpi/desync.c
    third_party/byedpi/extend.c
    third_party/byedpi/mpool.c
    third_party/byedpi/packets.c
    third_party/byedpi/proxy.c
)

target_include_directories(ciadpi PRIVATE third_party/byedpi)
target_link_libraries(
    ciadpi
    ${log-lib}
)

# 3. tpws (zapret) native shared library
add_library(
    tpws
    SHARED
    SoundCloudTpwsJni.c
    tpws/gzip.c
    tpws/helpers.c
    tpws/hostlist.c
    tpws/ipset.c
    tpws/params.c
    tpws/pools.c
    tpws/protocol.c
    tpws/redirect.c
    tpws/resolver.c
    tpws/sec.c
    tpws/tamper.c
    tpws/tpws.c
    tpws/tpws_conn.c
    tpws/andr/getifaddrs.c
    tpws/andr/netlink.c
)

target_include_directories(tpws PRIVATE tpws tpws/andr)
target_link_libraries(
    tpws
    ${log-lib}
    ZLIB::ZLIB
)
target_link_options(tpws PRIVATE "-Wl,-z,max-page-size=16384")

# 4. Native fast waveform decoder (dr_mp3, MIT-0 / Public Domain)
add_library(
    soundo_waveform
    SHARED
    soundo_waveform_jni.c
)

target_compile_options(soundo_waveform PRIVATE -std=gnu99 -O3)
target_link_libraries(
    soundo_waveform
    ${log-lib}
    m
)
target_link_options(soundo_waveform PRIVATE "-Wl,-z,max-page-size=16384")
