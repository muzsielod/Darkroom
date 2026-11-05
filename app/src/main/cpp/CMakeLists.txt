cmake_minimum_required(VERSION 3.22.1)
project(darkroom_raw)

set(CMAKE_CXX_STANDARD 11)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

include(FetchContent)
FetchContent_Declare(
    libraw
    URL https://github.com/LibRaw/LibRaw/archive/9646d776c7c61976080a8f2be67928df0750493e.tar.gz
    URL_HASH SHA256=5e1d810e0005be42f99361b6a08bafdc7fa0c89f60772d97a7bac0a1700143b8
)
FetchContent_GetProperties(libraw)
if(NOT libraw_POPULATED)
    FetchContent_Populate(libraw)
endif()

set(LIBRAW_DATASTREAM_HEADER "${libraw_SOURCE_DIR}/libraw/libraw_datastream.h")
file(READ "${LIBRAW_DATASTREAM_HEADER}" LIBRAW_DATASTREAM_CONTENTS)
string(FIND "${LIBRAW_DATASTREAM_CONTENTS}" "#include <fstream>" LIBRAW_FSTREAM_INCLUDE)
if(LIBRAW_FSTREAM_INCLUDE EQUAL -1)
    message(FATAL_ERROR "Pinned LibRaw datastream header no longer matches the Android compatibility patch")
endif()
string(REPLACE "#include <fstream>"
    "#include <string>\n#ifndef LIBRAW_NO_IOSTREAMS_DATASTREAM\n#include <fstream>\n#endif"
    LIBRAW_DATASTREAM_CONTENTS "${LIBRAW_DATASTREAM_CONTENTS}")
file(WRITE "${LIBRAW_DATASTREAM_HEADER}" "${LIBRAW_DATASTREAM_CONTENTS}")

file(GLOB_RECURSE LIBRAW_SOURCES "${libraw_SOURCE_DIR}/src/*.cpp")
add_library(libraw STATIC ${LIBRAW_SOURCES})
set_target_properties(libraw PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(libraw PUBLIC "${libraw_SOURCE_DIR}")
target_compile_definitions(libraw PUBLIC LIBRAW_NOTHREADS LIBRAW_NO_IOSTREAMS_DATASTREAM USE_ZLIB)
if(ANDROID AND CMAKE_SYSTEM_VERSION LESS 24)
    target_compile_definitions(libraw PRIVATE fseeko=fseek ftello=ftell)
endif()
target_compile_options(libraw PRIVATE -w -include "${CMAKE_CURRENT_SOURCE_DIR}/compat.h")

find_library(ZLIB_LIBRARY z REQUIRED)
target_link_libraries(libraw PUBLIC ${ZLIB_LIBRARY})

add_library(darkroom_raw SHARED raw_decoder.cpp)
target_compile_features(darkroom_raw PRIVATE cxx_std_11)
target_link_libraries(darkroom_raw PRIVATE libraw)
