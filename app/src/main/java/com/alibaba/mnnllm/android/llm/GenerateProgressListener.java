package com.alibaba.mnnllm.android.llm;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

public interface GenerateProgressListener {
    @Keep // MNN calls it by name from native code
    boolean onProgress(@Nullable String progress);
}
