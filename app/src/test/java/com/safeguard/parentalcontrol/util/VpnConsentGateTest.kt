package com.safeguard.parentalcontrol.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure decision logic of [VpnConsentGate] (feature 018): the VPN may start only when monitoring
 * is allowed AND the dedicated VPN disclosure was accepted.
 */
class VpnConsentGateTest {

    @Test
    fun `no monitoring and no consent blocks`() {
        assertFalse(VpnConsentGate.decide(monitoring = false, accepted = false))
    }

    @Test
    fun `monitoring without vpn consent blocks`() {
        assertFalse(VpnConsentGate.decide(monitoring = true, accepted = false))
    }

    @Test
    fun `vpn consent without monitoring blocks`() {
        assertFalse(VpnConsentGate.decide(monitoring = false, accepted = true))
    }

    @Test
    fun `monitoring and vpn consent allows`() {
        assertTrue(VpnConsentGate.decide(monitoring = true, accepted = true))
    }

    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `never notified before notifies`() {
        assertTrue(VpnConsentGate.shouldNotify(now = now, lastNotifiedAt = 0L))
    }

    @Test
    fun `notified 23h59m ago is throttled`() {
        assertFalse(VpnConsentGate.shouldNotify(now = now, lastNotifiedAt = now - (day - 60_000L)))
    }

    @Test
    fun `notified exactly 24h ago notifies again`() {
        assertTrue(VpnConsentGate.shouldNotify(now = now, lastNotifiedAt = now - day))
    }
}
