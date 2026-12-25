package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DeviceTierTest {

    private static final long GIB = DeviceTier.GIB;

    @Test
    public void smallRamIsLow() {
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(4 * GIB, "SM8450", "", "Adreno 730"));
    }

    @Test
    public void sixGigIsMid_eightIsHigh() {
        assertEquals(DeviceTier.Tier.MID, DeviceTier.decide(6 * GIB, "SM8450", "", "Adreno 730"));
        assertEquals(DeviceTier.Tier.HIGH, DeviceTier.decide(8 * GIB, "SM8450", "", "Adreno 730"));
    }

    @Test
    public void freezeGpuAndPlatformAreLowWhateverTheRam() {
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(8 * GIB, "", "", "Mali-G52 MC2"));
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(8 * GIB, "", "mt6768", null));
    }

    @Test
    public void aBudgetGpuIsNeverHighHoweverMuchRam() {
        for (String modest : new String[] {"Adreno (TM) 619", "Adreno (TM) 702", "Mali-G57 MC2",
            "Mali-T880", "PowerVR B-Series BXM-8-256"})
            assertEquals(modest, DeviceTier.Tier.MID, DeviceTier.decide(8 * GIB, "", "", modest));
        for (String strong : new String[] {"Adreno (TM) 642L", "Adreno (TM) 740", "Mali-G68 MC4", "Mali-G510",
            "Mali-G715", "Immortalis-G720", "Xclipse 940", "PowerVR DXT-48-1536"})
            assertEquals(strong, DeviceTier.Tier.HIGH, DeviceTier.decide(8 * GIB, "", "", strong));
    }

    @Test
    public void lowSocList() {
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(6 * GIB, "MT6765", "", null));
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(6 * GIB, "SM4350", "", null));
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(6 * GIB, "Exynos 850", "", null));
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(6 * GIB, "exynos1280", "", null));
        assertEquals(DeviceTier.Tier.LOW, DeviceTier.decide(8 * GIB, "S5E8825", "s5e8825", "Mali-G68"));
        assertEquals(DeviceTier.Tier.MID, DeviceTier.decide(6 * GIB, "S5E8835", "s5e8835", "Mali-G68"));
        assertEquals(DeviceTier.Tier.MID, DeviceTier.decide(6 * GIB, "SM4450", "", null));
        assertEquals(DeviceTier.Tier.MID, DeviceTier.decide(6 * GIB, "Exynos 990", "", null));
        assertEquals(DeviceTier.Tier.MID, DeviceTier.decide(6 * GIB, "Exynos 2200", "", null));
    }

    @Test
    public void unknownRamAndNamesIsMid() {
        assertEquals(DeviceTier.Tier.MID, DeviceTier.decide(0, null, null, null));
    }
}
