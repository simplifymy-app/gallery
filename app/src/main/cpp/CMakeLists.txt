cmake_minimum_required(VERSION 3.22.1)
project(galleryffmpeg C)

set(FFMPEG_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../ffmpeg/android/${ANDROID_ABI}")
if (NOT EXISTS "${FFMPEG_DIR}/lib/libavcodec.a")
    message(FATAL_ERROR "FFmpeg for ${ANDROID_ABI} is missing, run `make ffmpeg` first")
endif ()

add_library(galleryffmpeg SHARED ffmpeg_video.c)
target_include_directories(galleryffmpeg PRIVATE "${FFMPEG_DIR}/include")
target_compile_options(galleryffmpeg PRIVATE -Os -ffunction-sections -fdata-sections "-ffile-prefix-map=${CMAKE_SOURCE_DIR}=cpp")
target_link_options(galleryffmpeg PRIVATE -Wl,--build-id=none -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-Bsymbolic)
target_link_libraries(galleryffmpeg
    "${FFMPEG_DIR}/lib/libavcodec.a"
    "${FFMPEG_DIR}/lib/libavutil.a"
    android jnigraphics m)
