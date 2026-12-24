cmake_minimum_required(VERSION 3.22.1)
project("audio_recorder_native")

# RNNoise v0.1.1（xiph/rnnoise・BSD）。ソースは rnnoise/ に取り込み済み。
# 重みは rnn_data.c に入っているので、ビルド時の取得は不要。
add_library(rnnoise_jni SHARED
    rnnoise_jni.cpp
    rnnoise/src/denoise.c
    rnnoise/src/rnn.c
    rnnoise/src/rnn_data.c
    rnnoise/src/rnn_reader.c
    rnnoise/src/pitch.c
    rnnoise/src/kiss_fft.c
    rnnoise/src/celt_lpc.c
)
target_include_directories(rnnoise_jni PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/rnnoise/include"
    "${CMAKE_CURRENT_SOURCE_DIR}/rnnoise/src"
)
# RNNoise は可変長配列を使うので、C は C99 で通す
set_target_properties(rnnoise_jni PROPERTIES C_STANDARD 99)
# RNNoise（libopus 由来）は -ffast-math を拒む（NaN などで落ちる恐れがあるため）。
# 速度より安全を採り、-O3 だけにする。
target_compile_options(rnnoise_jni PRIVATE -O3 -Wno-unused-function)
target_link_libraries(rnnoise_jni log)
