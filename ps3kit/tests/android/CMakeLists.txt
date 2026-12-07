# Standalone native executables for Android device/ADB validation.
foreach(name IN ITEMS spu_int_neon spu_float_neon spu_shufb spu_dma_fast spu_coherency)
    add_executable(test_${name} "../../runtime/spu/tests/test_${name}.c")
    target_include_directories(test_${name} PRIVATE ../../include ../../runtime/spu)
    target_compile_options(test_${name} PRIVATE -UNDEBUG -ffp-contract=off -frounding-math)
    target_link_libraries(test_${name} PRIVATE m)
endforeach()

add_executable(test_win32_compat
    ../../runtime/platform/tests/test_win32_compat.c
    ../../runtime/platform/win32_compat.c)
target_link_libraries(test_win32_compat PRIVATE ${CMAKE_DL_LIBS})
