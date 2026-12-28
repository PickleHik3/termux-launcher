package com.termux.app.assistant.mood;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoodTagTest {

    private static void assertPairs(MoodTag tag, Object... emotionAndStrength) {
        assertEquals(emotionAndStrength.length / 2, tag.count);
        for (int i = 0; i < tag.count; i++) {
            assertEquals((int) (Integer) emotionAndStrength[2 * i], tag.emotion(i));
            assertEquals((float) (Float) emotionAndStrength[2 * i + 1], tag.strength(i), 1e-6f);
        }
    }

    @Test
    public void twoPairsParse() {
        assertPairs(MoodTag.parse("[[mood: happiness 0.6, calm 0.3]]"),
            MoodTag.HAPPINESS, 0.6f, MoodTag.CALM, 0.3f);
    }

    /** What the model is shown as an example must be a mood the app reads. */
    @Test
    public void theExampleInTheInstructionsIsRead() {
        java.util.regex.Matcher example = java.util.regex.Pattern.compile("\\[\\[mood:.*?]]").matcher(com.termux.ai.AgentAnswers.MOODS);
        assertTrue(example.find());
        assertPairs(MoodTag.parse(example.group()), MoodTag.HAPPINESS, 0.6f, MoodTag.BONDING, 0.3f);
        for (String word : MoodTag.EMOTIONS) assertTrue(word, com.termux.ai.AgentAnswers.MOODS.contains(word));
    }

    @Test
    public void caseAndSpacingAreFree() {
        assertPairs(MoodTag.parse("[[MOOD:Happiness 0.6 ,CALM   0.3]]"),
            MoodTag.HAPPINESS, 0.6f, MoodTag.CALM, 0.3f);
        assertPairs(MoodTag.parse("  [[mood:   sadness 0.4]]\n"), MoodTag.SADNESS, 0.4f);
    }

    @Test
    public void strengthForms() {
        assertPairs(MoodTag.parse("[[mood: anger .6]]"), MoodTag.ANGER, 0.6f);
        assertPairs(MoodTag.parse("[[mood: anger 1.]]"), MoodTag.ANGER, 1f);
        assertPairs(MoodTag.parse("[[mood: bonding]]"), MoodTag.BONDING, 0.5f);
        assertPairs(MoodTag.parse("[[mood: calm: 0.4, bonding=0.2]]"), MoodTag.CALM, 0.4f, MoodTag.BONDING, 0.2f);
        assertPairs(MoodTag.parse("[[mood: euphoria 1.7]]"), MoodTag.EUPHORIA, 1f);
    }

    @Test
    public void zeroUnknownAndNonDecimalStrengthsSkipThePair() {
        assertPairs(MoodTag.parse("[[mood: happiness 0, calm 0.3]]"), MoodTag.CALM, 0.3f);
        assertPairs(MoodTag.parse("[[mood: joy 0.9, calm 0.3]]"), MoodTag.CALM, 0.3f);
        assertPairs(MoodTag.parse("[[mood: happiness 60%, calm 0.3]]"), MoodTag.CALM, 0.3f);
        assertPairs(MoodTag.parse("[[mood: happiness high, calm 0.3]]"), MoodTag.CALM, 0.3f);
        assertPairs(MoodTag.parse("[[mood: happiness -0.5, calm 0.3]]"), MoodTag.CALM, 0.3f);
    }

    @Test
    public void aThirdPairIsIgnored() {
        assertPairs(MoodTag.parse("[[mood: happiness 0.6, calm 0.3, anger 0.9]]"),
            MoodTag.HAPPINESS, 0.6f, MoodTag.CALM, 0.3f);
    }

    @Test
    public void noValidPairOrNoCloseIsNoMood() {
        assertTrue(MoodTag.parse("[[mood: ]]").isEmpty());
        assertTrue(MoodTag.parse("[[mood happiness]]").isEmpty());
        assertTrue(MoodTag.parse("[[mood: happiness 0.6").isEmpty());
        assertTrue(MoodTag.parse("[[mood: happiness 0.6]").isEmpty());
        assertTrue(MoodTag.parse("").isEmpty());
        assertTrue(MoodTag.parse(null).isEmpty());
    }
}
