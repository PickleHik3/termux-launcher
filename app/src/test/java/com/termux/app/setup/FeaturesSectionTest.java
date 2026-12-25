package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

import com.termux.app.AppEdition;

import org.junit.Test;

import java.util.Arrays;

/** What the first launch says the app can do: only what this phone and edition can. */
public class FeaturesSectionTest {

    private static FirstTimeSetupPlan.Facts facts(AppEdition edition, boolean models) {
        FirstTimeSetupPlan.Facts facts = new FirstTimeSetupPlan.Facts();
        facts.edition = edition;
        facts.modelsSupported = models;
        return facts;
    }

    @Test
    public void onlyWhatThePhoneCanDoIsNamed() {
        assertEquals(Arrays.asList(FlowScene.TILING, FlowScene.FLOATING, FlowScene.SCREENS, FlowScene.PICTURES,
            FlowScene.LINUX_APPS, FlowScene.ON_DEVICE), FeaturesSection.features(facts(AppEdition.TERMUX, true)));
        assertEquals("a phone that cannot run the models", Arrays.asList(FlowScene.TILING, FlowScene.FLOATING,
            FlowScene.SCREENS, FlowScene.PICTURES, FlowScene.LINUX_APPS),
            FeaturesSection.features(facts(AppEdition.TERMUX, false)));
        assertEquals("Nix has no Linux apps to add", Arrays.asList(FlowScene.TILING, FlowScene.FLOATING,
            FlowScene.SCREENS, FlowScene.PICTURES), FeaturesSection.features(facts(AppEdition.NIX, false)));
    }
}
