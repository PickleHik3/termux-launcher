package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The knobs as the shader sees them, the same for the live layer and the phone's still. */
public class ShaderInputsKnobsTest {

    private static final String GLOW = "uniform float uGlow; // @param \"Glow\" 0.5 2 1\n"
        + "void mainImage(out vec4 c, in vec2 f) { c = vec4(uGlow); }\n";

    @Test
    public void anUnsetKnobIsItsDefaultAndASavedOneIsHeldToItsRange() {
        ShaderInputs in = new ShaderInputs();
        in.applyKnobs(ShaderKnobs.DEFAULT, ShaderParams.parse(GLOW));
        assertEquals("not 0, which is outside the range", 1f, in.params[0], 0f);
        in.applyKnobs(ShaderKnobs.DEFAULT.withParam("uGlow", 9f), ShaderParams.parse(GLOW));
        assertEquals(2f, in.params[0], 0f);
    }

    @Test
    public void pickedColoursReplaceTheLooksAndIntensityIsPassedOn() {
        ShaderInputs in = new ShaderInputs();
        new ShaderLook(true, 0xff112233, 0xff445566, 0xff778899).applyTo(in);
        in.applyKnobs(ShaderKnobs.DEFAULT.withIntensity(0.9f).withColors(new int[] {0xff0000, 0x00ff00, 0x0000ff}),
            ShaderParams.parse(GLOW));
        assertEquals(1f, in.colors[0], 0f);
        assertEquals(1f, in.colors[4], 0f);
        assertEquals(1f, in.colors[8], 0f);
        assertEquals(0.9f, in.intensity, 0f);
        in.applyKnobs(ShaderKnobs.DEFAULT, ShaderParams.parse(GLOW));
        assertEquals("following the Look leaves the colours already set", 1f, in.colors[0], 0f);
    }
}
