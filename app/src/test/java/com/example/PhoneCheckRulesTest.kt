package com.example

import com.example.model.PartOutcome
import com.example.model.PhoneTier
import com.example.model.ScoreBand
import com.example.model.ShareCardCopyPool
import com.example.model.UserType
import com.example.model.bandForScore
import com.example.model.batteryRatingWord
import com.example.model.recommendationFor
import com.example.model.spaceRatingWord
import com.example.model.speedRatingWord
import com.example.model.tierExplanationText
import com.example.model.updatesRatingWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneCheckRulesTest {

    @Test
    fun `score bands match exact ranges`() {
        assertEquals(ScoreBand.IN_GREAT_SHAPE, bandForScore(100))
        assertEquals(ScoreBand.IN_GREAT_SHAPE, bandForScore(85))
        assertEquals(ScoreBand.STILL_GOOD, bandForScore(84))
        assertEquals(ScoreBand.STILL_GOOD, bandForScore(70))
        assertEquals(ScoreBand.GETTING_TIRED, bandForScore(69))
        assertEquals(ScoreBand.GETTING_TIRED, bandForScore(50))
        assertEquals(ScoreBand.STRUGGLING, bandForScore(49))
        assertEquals(ScoreBand.STRUGGLING, bandForScore(30))
        assertEquals(ScoreBand.FINISHED, bandForScore(29))
        assertEquals(ScoreBand.FINISHED, bandForScore(0))
    }

    @Test
    fun `recommendations follow user type and score rules`() {
        val (lightTier, lightKeep, _) = recommendationFor(40, UserType.LIGHT)
        assertEquals(PhoneTier.BUDGET, lightTier)
        assertFalse(lightKeep)

        val (regularHighTier, regularHighKeep, regularKeepNote) = recommendationFor(75, UserType.REGULAR)
        assertEquals(PhoneTier.BUDGET, regularHighTier)
        assertTrue(regularHighKeep)
        assertNotNull(regularKeepNote)

        val (regularLowTier, regularLowKeep, regularLowNote) = recommendationFor(45, UserType.REGULAR)
        assertEquals(PhoneTier.MIDRANGE, regularLowTier)
        assertFalse(regularLowKeep)
        assertNull(regularLowNote)

        val (heavyTier, _, _) = recommendationFor(60, UserType.HEAVY)
        assertEquals(PhoneTier.MIDRANGE, heavyTier)

        val (powerTier, powerKeep, powerKeepNote) = recommendationFor(90, UserType.POWER)
        assertEquals(PhoneTier.FLAGSHIP, powerTier)
        assertTrue(powerKeep)
        assertNotNull(powerKeepNote)
    }

    @Test
    fun `why rating words and explanations map cleanly`() {
        assertEquals("Fast", speedRatingWord(PartOutcome(85, true, "")))
        assertEquals("Slow at times", speedRatingWord(PartOutcome(60, true, "")))
        assertEquals("Slow", speedRatingWord(PartOutcome(30, true, "")))

        assertEquals("Strong", batteryRatingWord(PartOutcome(85, true, "")))
        assertEquals("Holding up", batteryRatingWord(PartOutcome(60, true, "")))
        assertEquals("Weak", batteryRatingWord(PartOutcome(30, true, "")))
        assertEquals("Could not check", batteryRatingWord(PartOutcome(null, false, "Could not check")))

        assertEquals("Plenty left", spaceRatingWord(PartOutcome(80, true, "")))
        assertEquals("Getting full", spaceRatingWord(PartOutcome(50, true, "")))
        assertEquals("Almost full", spaceRatingWord(PartOutcome(20, true, "")))

        assertEquals("Up to date", updatesRatingWord(PartOutcome(85, true, "")))
        assertEquals("Ending soon", updatesRatingWord(PartOutcome(55, true, "")))
        assertEquals("No longer updated", updatesRatingWord(PartOutcome(25, true, "")))

        val heavyText = tierExplanationText(UserType.HEAVY, PhoneTier.MIDRANGE)
        assertTrue(heavyText.contains("heavy user", ignoreCase = true))
    }

    @Test
    fun `share card copy pool provides twenty unique options per band and excludes recent pairs`() {
        for (band in ScoreBand.entries) {
            val options = ShareCardCopyPool.optionsFor(band)
            assertEquals(20, options.size)
            for (copy in options) {
                assertTrue(copy.headline.isNotBlank())
                assertTrue(copy.supportingLine.isNotBlank())
            }
            val recent = options.take(12).map { it.storageKey }
            val picked = ShareCardCopyPool.pickRandomFor(band, recentKeys = recent)
            assertFalse(picked.storageKey in recent)
        }
    }
}
