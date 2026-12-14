package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TaiTensorReadTest {

    @Test
    public void theSliceReadRunsOnlyOnTheVerifiedLitert() {
        assertTrue(TaiTensorRead.isVerifiedLitert("2.4.2"));
        assertFalse(TaiTensorRead.isVerifiedLitert("2.3.2"));
        assertFalse(TaiTensorRead.isVerifiedLitert("2.4.3"));
        assertFalse(TaiTensorRead.isVerifiedLitert("2.4.1"));
        assertFalse(TaiTensorRead.isVerifiedLitert("unknown"));
        assertFalse(TaiTensorRead.isVerifiedLitert(null));
    }

    /**
     * A LiteRT bump that leaves the verified version behind loses the slice read with only a log
     * line to show for it. Check tai_tensor_read.c against the new release, then raise
     * {@link TaiTensorRead#VERIFIED_LITERT}.
     */
    @Test
    public void theBuildCarriesTheVerifiedLitert() {
        assertEquals(TaiTensorRead.VERIFIED_LITERT, com.termux.BuildConfig.LITERT_VERSION);
    }
}
