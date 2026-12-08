package com.termux.app.statusbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

public class WeatherIconsTest {
    private static final int[] WMO_CODES = {
        0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77,
        80, 81, 82, 85, 86, 95, 96, 99};

    /** code, condition: the pack's manifest.json, each code its own picture. */
    private static final Object[][] TABLE = {
        {0, "clear"},
        {1, "mainly_clear"},
        {2, "partly_cloudy"},
        {3, "overcast"},
        {45, "fog"},
        {48, "rime_fog"},
        {51, "light_drizzle"},
        {53, "moderate_drizzle"},
        {55, "dense_drizzle"},
        {56, "light_freezing_drizzle"},
        {57, "dense_freezing_drizzle"},
        {61, "slight_rain"},
        {63, "moderate_rain"},
        {65, "heavy_rain"},
        {66, "light_freezing_rain"},
        {67, "heavy_freezing_rain"},
        {71, "slight_snow"},
        {73, "moderate_snow"},
        {75, "heavy_snow"},
        {77, "snow_grains"},
        {80, "slight_rain_showers"},
        {81, "moderate_rain_showers"},
        {82, "violent_rain_showers"},
        {85, "slight_snow_showers"},
        {86, "heavy_snow_showers"},
        {95, "thunderstorm"},
        {96, "thunderstorm_slight_hail"},
        {99, "thunderstorm_heavy_hail"},
    };

    private static Path drawable(String file) {
        Path path = Path.of("app/src/main/res/drawable", file);
        return Files.exists(path) ? path : Path.of("src/main/res/drawable", file);
    }

    @Test
    public void everyWmoCodeMapsToItsConditionByDayAndNight() {
        for (Object[] row : TABLE) {
            int code = (Integer) row[0];
            assertEquals("day " + code, row[1] + "_day", WeatherIcons.forCode(code, true).name);
            assertEquals("night " + code, row[1] + "_night", WeatherIcons.forCode(code, false).name);
        }
        for (int code : WMO_CODES) {
            boolean covered = false;
            for (Object[] row : TABLE) covered |= (Integer) row[0] == code;
            assertTrue("code " + code + " unpinned", covered);
        }
        assertEquals(WMO_CODES.length, TABLE.length);
    }

    @Test
    public void everyIconHasALayerAndEachNamedLayerShips() {
        String[] roles = {"neutral", "sun", "moon", "bolt", "rain", "snow", "ice"};
        for (int code : WMO_CODES) {
            for (boolean isDay : new boolean[] {true, false}) {
                WeatherIcons.Icon icon = WeatherIcons.forCode(code, isDay);
                boolean any = false;
                for (int role = 0; role < WeatherIcons.ROLE_COUNT; role++) {
                    if (icon.layer(role) == 0) continue;
                    any = true;
                    assertTrue(icon.name + " " + roles[role], Files.exists(
                        drawable("ic_wx_" + icon.name + "_" + roles[role] + ".xml")));
                }
                assertTrue("code " + code + " has no layer", any);
            }
        }
    }

    @Test
    public void anUnknownCodeIsUnavailableRatherThanCloudy() {
        assertSame(WeatherIcons.NOT_AVAILABLE, WeatherIcons.forCode(-1, true));
        assertSame(WeatherIcons.UNAVAILABLE_NIGHT, WeatherIcons.forCode(1234, false));
        assertEquals("unavailable_day", WeatherIcons.NOT_AVAILABLE.name);
        assertNotEquals(WeatherIcons.OVERCAST_DAY.name, WeatherIcons.NOT_AVAILABLE.name);
    }

    @Test
    public void aPictureCarriesOnlyTheRolesItDraws() {
        assertEquals(0, WeatherIcons.WIND.layer(WeatherIcons.SUN));
        // Overcast is two clouds and no sky; a sky that shows through has its sun behind the cloud.
        assertEquals(0, WeatherIcons.OVERCAST_DAY.layer(WeatherIcons.SUN));
        assertNotEquals(0, WeatherIcons.PARTLY_CLOUDY_DAY.layer(WeatherIcons.SUN));
        assertEquals(0, WeatherIcons.CLEAR_DAY.layer(WeatherIcons.NEUTRAL));
        assertNotEquals(0, WeatherIcons.CLEAR_DAY.layer(WeatherIcons.SUN));
        assertNotEquals(0, WeatherIcons.CLEAR_NIGHT.layer(WeatherIcons.MOON));
        assertNotEquals(0, WeatherIcons.THUNDERSTORM_DAY.layer(WeatherIcons.BOLT));
        assertNotEquals(0, WeatherIcons.SLIGHT_RAIN_DAY.layer(WeatherIcons.RAIN));
        assertNotEquals(0, WeatherIcons.SLIGHT_SNOW_DAY.layer(WeatherIcons.SNOW));
        assertNotEquals(0, WeatherIcons.WIND.layer(WeatherIcons.NEUTRAL));
    }

    @Test
    public void aKeyFindsItsIconAndNothingElseDoes() {
        assertSame(WeatherIcons.WIND, WeatherIcons.forKey(WeatherIcons.WIND.key));
        assertNotNull(WeatherIcons.forKey(WeatherIcons.forCode(61, false).key));
        assertNull(WeatherIcons.forKey(""));
        assertNull(WeatherIcons.forKey(WeatherIcons.KEY_PREFIX + "nope"));
    }

    @Test
    public void bothDrawingsOfAPictureHaveTheSameRoles() {
        for (Object[] row : TABLE) {
            int code = (Integer) row[0];
            for (boolean day : new boolean[]{true, false}) {
                WeatherIcons.Icon icon = WeatherIcons.forCode(code, day);
                boolean any = false;
                for (int role = 0; role < WeatherIcons.ROLE_COUNT; role++) {
                    int line = icon.layer(WeatherIcons.Set.LINE, role);
                    int filled = icon.layer(WeatherIcons.Set.FILLED, role);
                    assertEquals(icon.name + " role " + role, line == 0, filled == 0);
                    if (line != 0) {
                        any = true;
                        org.junit.Assert.assertNotEquals(icon.name + " role " + role, line, filled);
                    }
                }
                org.junit.Assert.assertTrue(icon.name + " draws something", any);
            }
        }
    }
}
