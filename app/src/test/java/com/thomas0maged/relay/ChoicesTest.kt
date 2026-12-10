package com.thomas0maged.relay

import com.thomas0maged.relay.voice.Choices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * The picker's list and the answer path's decision, on the values the phone actually hands in:
 * is there a cloud to ask, and is the model downloaded.
 */
class ChoicesTest {

    @Test
    fun everyVoiceThatWasHeardIsInThePicker() {
        val cloud = Choices.all.filter { it.kind == Choices.Kind.CLOUD }.map { it.id }
        assertEquals(listOf("el_sarah", "el_antoni", "el_adam"), cloud)
        assertTrue(Choices.all.any { it.kind == Choices.Kind.ON_DEVICE && it.id == "miro" })
        assertTrue(Choices.all.any { it.kind == Choices.Kind.DEVICE })
    }

    @Test
    fun aCloudVoiceCarriesTheRouteAndALocalOneDoesNot() {
        for (c in Choices.all) {
            if (c.kind == Choices.Kind.CLOUD) assertTrue(c.id + " has no route", c.route.isNotBlank())
            else assertEquals(c.id + " carries a route it cannot use", "", c.route)
        }
    }

    @Test
    fun kemeToneIsNotOffered() {
        assertFalse(Choices.all.any { it.id.contains("keme", true) || it.label.contains("keme", true) })
    }

    @Test
    fun theDefaultIsTheVoiceHeAskedFor() {
        assertEquals("el_sarah", Choices.DEFAULT_ID)
        // A pick that is no longer in the list (an old install) still speaks with the default.
        assertEquals("el_sarah", Choices.byId("el_kemetone").id)
        assertEquals("el_sarah", Choices.byId("").id)
    }

    @Test
    fun theCloudSpeaksWhenItCan() {
        assertEquals(Choices.Kind.CLOUD, Choices.route(Choices.Kind.CLOUD, cloudOk = true, modelReady = true))
        assertEquals(Choices.Kind.CLOUD, Choices.route(Choices.Kind.CLOUD, cloudOk = true, modelReady = false))
    }

    @Test
    fun aCloudVoiceWithNoCloudFallsBackToTheModelThenToThePhone() {
        assertEquals(Choices.Kind.ON_DEVICE, Choices.route(Choices.Kind.CLOUD, cloudOk = false, modelReady = true))
        assertEquals(Choices.Kind.DEVICE, Choices.route(Choices.Kind.CLOUD, cloudOk = false, modelReady = false))
    }

    @Test
    fun theModelVoiceWithNoModelFallsBackToThePhone() {
        assertEquals(Choices.Kind.ON_DEVICE, Choices.route(Choices.Kind.ON_DEVICE, cloudOk = true, modelReady = true))
        assertEquals(Choices.Kind.DEVICE, Choices.route(Choices.Kind.ON_DEVICE, cloudOk = true, modelReady = false))
    }

    @Test
    fun thePhoneIsAlwaysAllowedToSpeak() {
        assertEquals(Choices.Kind.DEVICE, Choices.route(Choices.Kind.DEVICE, cloudOk = false, modelReady = false))
    }

    @Test
    fun theCountNeverGoesBelowZero() {
        assertEquals(10_000, Choices.left(0))
        assertEquals(160, Choices.left(9_840))
        assertEquals(0, Choices.left(10_000))
        assertEquals(0, Choices.left(12_000))
    }

    @Test
    fun aNewMonthStartsTheCountAgain() {
        assertEquals(9_000, Choices.spentIn("2026-12", 9_000, "2026-12"))
        assertEquals(0, Choices.spentIn("2026-11", 9_000, "2026-12"))
        assertEquals(0, Choices.spentIn("", 9_000, "2026-12"))
        // A count that came back negative from a bad write is read as nothing spent.
        assertEquals(0, Choices.spentIn("2026-12", -5, "2026-12"))
    }

    @Test
    fun theMonthKeyIsTheMonthTheSpendHappened() {
        val cairo = TimeZone.getTimeZone("Africa/Cairo")
        // 9 Dec 2026 13:00 in Cairo, and 1 Jan 2027 00:30 in Cairo: one month ends, the next starts.
        assertEquals("2026-12", Choices.monthKey(1_796_814_000_000L, cairo))
        assertEquals("2027-01", Choices.monthKey(1_798_756_200_000L, cairo))
    }

    @Test
    fun theCostLineSaysWhatItCosts() {
        val cloud = Choices.costLine(Choices.Kind.CLOUD, 9_840, "ar")
        assertTrue(cloud, cloud.contains("10,000"))
        assertTrue(cloud, cloud.contains("9,840"))
        assertTrue(cloud, cloud.contains("تقديريًا"))
        val onDevice = Choices.costLine(Choices.Kind.ON_DEVICE, 9_840, "ar")
        assertTrue(onDevice, onDevice.contains("مجاني"))
        assertFalse(onDevice, onDevice.contains("حرف في الشهر"))
        assertTrue(Choices.costLine(Choices.Kind.DEVICE, 9_840, "ar").contains("مجاني"))
    }

    @Test
    fun aRefusedKeyIsNamedAndALongErrorIsCut() {
        assertTrue(Choices.whyLine(401, "HTTP 401", "ar").contains("401"))
        assertTrue(Choices.whyLine(0, "unauthorized", "ar").contains("401"))
        assertTrue(Choices.whyLine(429, "", "ar").contains("429"))
        assertTrue(Choices.whyLine(0, "quota exceeded", "ar").contains("حصة"))
        assertTrue(Choices.whyLine(502, "", "ar").contains("السيرفر"))
        assertEquals(80, Choices.whyLine(0, "x".repeat(200), "ar").length)
    }

    @Test
    fun thousandsAreGrouped() {
        assertEquals("0", Choices.group(0))
        assertEquals("999", Choices.group(999))
        assertEquals("10,000", Choices.group(10_000))
        assertEquals("1,234,567", Choices.group(1_234_567))
    }
}
