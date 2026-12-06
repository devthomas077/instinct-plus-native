package com.thomas0maged.relay

import com.thomas0maged.relay.ui.sameRelayHost
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shell keeps the relay's own pages inside and sends everything else to the phone browser. */
class WebShellTest {
    private val base = "https://relay.thomas0maged.workers.dev/r/REDACTED_RELAY_TOKEN/"

    @Test
    fun relayPagesStayInside() {
        assertTrue(sameRelayHost("https://relay.thomas0maged.workers.dev/r/REDACTED_RELAY_TOKEN/api/chat", base))
        assertTrue(sameRelayHost("https://relay.thomas0maged.workers.dev/", base))
    }

    @Test
    fun otherHostsLeaveTheShell() {
        assertFalse(sameRelayHost("https://example.com/x", base))
        assertFalse(sameRelayHost("https://relay.thomas0maged.workers.dev.evil.test/x", base))
        assertFalse(sameRelayHost("https://github.com/", base))
    }

    @Test
    fun brokenUrlsAreNotTreatedAsRelay() {
        assertFalse(sameRelayHost("", base))
        assertFalse(sameRelayHost("not a url", base))
        assertFalse(sameRelayHost("https://relay.thomas0maged.workers.dev/", ""))
    }
}
