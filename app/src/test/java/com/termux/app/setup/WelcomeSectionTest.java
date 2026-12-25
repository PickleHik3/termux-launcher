package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

import com.termux.app.AppEdition;
import com.termux.app.setup.film.Film;

import org.junit.Test;

import java.util.Arrays;

/** The first launch's films promise only what this phone and edition can do. */
public class WelcomeSectionTest {

    private static FirstTimeSetupPlan.Facts facts(AppEdition edition, boolean models) {
        FirstTimeSetupPlan.Facts facts = new FirstTimeSetupPlan.Facts();
        facts.edition = edition;
        facts.modelsSupported = models;
        return facts;
    }

    @Test
    public void onlyWhatThePhoneCanDoIsShown() {
        assertEquals(Arrays.asList(Film.OPENING, Film.TILING, Film.FLOATING, Film.SCREENS, Film.PICTURES,
            Film.LINUX_APPS, Film.VOICE, Film.SORTING), WelcomeSection.films(facts(AppEdition.TERMUX, true)));
        assertEquals("a phone that cannot run the models", Arrays.asList(Film.OPENING, Film.TILING,
            Film.FLOATING, Film.SCREENS, Film.PICTURES, Film.LINUX_APPS),
            WelcomeSection.films(facts(AppEdition.TERMUX, false)));
        assertEquals("Nix has no Linux apps to add", Arrays.asList(Film.OPENING, Film.TILING, Film.FLOATING,
            Film.SCREENS, Film.PICTURES), WelcomeSection.films(facts(AppEdition.NIX, false)));
    }
}
