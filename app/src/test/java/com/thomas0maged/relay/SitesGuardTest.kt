package com.thomas0maged.relay

import com.thomas0maged.relay.ui.EXCLUDED_HOSTS
import com.thomas0maged.relay.ui.SITES
import com.thomas0maged.relay.ui.siteAllowed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SitesGuardTest {

    @Test
    fun theExcludedSiteIsNotInTheAppList() {
        for (site in SITES) {
            for (host in EXCLUDED_HOSTS) {
                assertFalse(
                    "excluded host came back: " + host + " in " + site.url,
                    site.url.contains(host, ignoreCase = true)
                )
            }
        }
    }

    @Test
    fun theGuardActuallyRejectsTheRemovedUrl() {
        assertFalse(siteAllowed("https://api.alquran.cloud/v1/ayah/2:255/ar"))
        assertTrue(siteAllowed("https://api.open-meteo.com/v1/forecast"))
    }

    @Test
    fun theListStillHasTheSitesThatShouldBeThere() {
        assertEquals(12, SITES.size)
    }
}
