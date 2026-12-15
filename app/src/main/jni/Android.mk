LOCAL_PATH:= $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE:= libtai_xnnpack
LOCAL_SRC_FILES:= tai_xnnpack.c tai_gpu_probe.c tai_tensor_read.c
LOCAL_LDLIBS := -ldl -llog
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE:= libtl_surface
LOCAL_SRC_FILES:= tl_surface.c
LOCAL_LDLIBS := -landroid
include $(BUILD_SHARED_LIBRARY)
