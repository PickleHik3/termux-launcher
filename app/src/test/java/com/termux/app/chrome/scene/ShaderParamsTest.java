package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

/** A shader's own knobs, as its text declares them (ADR 0066, spec §4). */
public class ShaderParamsTest {

    @Test
    public void aDeclaredKnobGivesItsLabelRangeAndDefault() {
        List<ShaderParams.Param> p = ShaderParams.parse(
            "uniform float uStorm; // @param \"Lightning\" 0 1.5 0.75\nvoid mainImage(out vec4 c, in vec2 f) {}");
        assertEquals(1, p.size());
        assertEquals("uStorm", p.get(0).name);
        assertEquals("Lightning", p.get(0).label);
        assertEquals(0f, p.get(0).min, 0f);
        assertEquals(1.5f, p.get(0).max, 0f);
        assertEquals(0.75f, p.get(0).def, 0f);
    }

    @Test
    public void declarationsInABlockCommentAreNotKnobs() {
        List<ShaderParams.Param> p = ShaderParams.parse(String.join("\n",
            "/* old knobs:",
            "uniform float uOldA; // @param \"Old A\" 0 1 0.5",
            "uniform float uOldB; // @param \"Old B\" 0 1 0.5",
            "*/",
            "uniform float uGlow; // @param \"Glow\" 0 2 1"));
        assertEquals(1, p.size());
        assertEquals("uGlow", p.get(0).name);
    }

    @Test
    public void onlyTwoAreHonouredAndBrokenOnesAreSkipped() {
        List<ShaderParams.Param> p = ShaderParams.parse(String.join("\n",
            "uniform float uBack; // @param \"Backwards\" 1 0 0.5",
            "uniform float tlDark; // @param \"Theirs\" 0 1 0",
            "uniform float uA; // @param \"A\" 0 1 3",
            "uniform float uB; // @param \"B\" -1 1 0",
            "uniform float uC; // @param \"C\" 0 1 0.5"));
        assertEquals(2, p.size());
        assertEquals("uA", p.get(0).name);
        assertEquals("a default outside the range is held to it", 1f, p.get(0).def, 0f);
        assertEquals("uB", p.get(1).name);
    }
}
