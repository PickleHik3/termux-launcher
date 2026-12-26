package com.termux.app.statusbar;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class EssentialNotificationRulesTest {

    @Test
    public void aRuleWithNeitherPackageNorMatchIsRejected() {
        EssentialNotificationRule rule = new EssentialNotificationRule("x", "", "", false);
        assertFalse(rule.isUsable());
    }

    @Test
    public void serializeRoundTripsAndDropsUnusableEntries() {
        List<EssentialNotificationRule> rules = Arrays.asList(
            new EssentialNotificationRule("a", "com.whatsapp", "amma", false),
            new EssentialNotificationRule("b", "", "otp", true));
        List<EssentialNotificationRule> parsed =
            EssentialNotificationRules.parse(EssentialNotificationRules.serialize(rules));
        assertEquals(2, parsed.size());
        assertEquals("com.whatsapp", parsed.get(0).packageName);
        assertEquals("otp", parsed.get(1).match);
        assertTrue(parsed.get(1).clearOnDismiss);

        // Unusable and id-less entries never reach the matcher.
        assertTrue(EssentialNotificationRules.parse(
            "[{\"id\":\"x\",\"package\":\"\",\"match\":\"\"},{\"package\":\"com.a\"}]").isEmpty());
        assertTrue(EssentialNotificationRules.parse("not json").isEmpty());
    }

    @Test
    public void enabledRoundTripsAndDefaultsToOnForOlderRules() {
        List<EssentialNotificationRule> rules = Arrays.asList(
            new EssentialNotificationRule("a", "com.whatsapp", "", false, false),
            new EssentialNotificationRule("b", "", "otp", true));
        List<EssentialNotificationRule> parsed =
            EssentialNotificationRules.parse(EssentialNotificationRules.serialize(rules));
        assertFalse(parsed.get(0).enabled);
        assertTrue(parsed.get(1).enabled);

        // Stored before the key existed: on.
        List<EssentialNotificationRule> legacy = EssentialNotificationRules.parse(
            "[{\"id\":\"a\",\"package\":\"com.bank\",\"match\":\"otp\",\"clear\":true}]");
        assertTrue(legacy.get(0).enabled);
        assertTrue(legacy.get(0).clearOnDismiss);
    }

    @Test
    public void duplicateIdsCollapseToOne() {
        List<EssentialNotificationRule> parsed = EssentialNotificationRules.parse(
            "[{\"id\":\"a\",\"match\":\"otp\"},{\"id\":\"a\",\"match\":\"pin\"}]");
        assertEquals(1, parsed.size());
        assertEquals("otp", parsed.get(0).match);
    }

    @Test
    public void derivedIdIsStableAndCaseInsensitive() {
        assertEquals(EssentialNotificationRules.deriveId("com.Bank", "OTP"),
            EssentialNotificationRules.deriveId(" com.bank ", "otp "));
        assertFalse(EssentialNotificationRules.deriveId("com.bank", "otp")
            .equals(EssentialNotificationRules.deriveId("com.bank", "pin")));
    }

    @Test
    public void findByIdIsCaseInsensitiveAndNullSafe() {
        List<EssentialNotificationRule> rules = Collections.singletonList(
            new EssentialNotificationRule("Ab12", "com.a", "", false));
        assertNotNull(EssentialNotificationRules.findById(rules, "ab12"));
        assertNull(EssentialNotificationRules.findById(rules, "zz"));
        assertNull(EssentialNotificationRules.findById(rules, null));
    }

}
