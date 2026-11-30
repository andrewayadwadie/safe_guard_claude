package com.safeguard.parentalcontrol.screentimelimits

import com.safeguard.parentalcontrol.data.model.SocialMediaPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dashboard "Social Media" switch, on its app-lock side.
 *
 * The defect these tests exist for: the switch wrote blocked *domains* only. Domains are
 * enforced by the DNS filter, which an installed app bypasses entirely, so a parent could tick
 * YouTube, WhatsApp or Facebook and the child would open all three. A platform now also carries
 * the packages that *are* that platform on the handset, and the child's enforcement loop matches
 * the foreground package exactly - which is why the variants below are listed, and why these
 * tests assert on them by name.
 */
class SocialMediaLockTest {

    /** The merge the dashboard performs: platform packages are rebuilt, manual locks survive. */
    private fun desiredBlockedApps(
        existing: List<String>,
        selected: Set<SocialMediaPlatform>
    ): List<String> {
        val everyPlatformPackage = SocialMediaPlatform.getPackagesForPlatforms(
            SocialMediaPlatform.values().toList()
        ).toSet()
        val manual = existing.filterNot { everyPlatformPackage.contains(it) }
        return (manual + SocialMediaPlatform.getPackagesForPlatforms(selected)).distinct()
    }

    @Test
    fun `every platform names at least one app package`() {
        val missing = SocialMediaPlatform.values().filter { it.packages.isEmpty() }
        assertTrue("a platform with no package cannot be locked: $missing", missing.isEmpty())
    }

    @Test
    fun `the apps the parent actually tested are covered`() {
        val youtube = SocialMediaPlatform.YOUTUBE.packages
        val whatsapp = SocialMediaPlatform.WHATSAPP.packages
        val facebook = SocialMediaPlatform.FACEBOOK.packages

        assertTrue(youtube.contains("com.google.android.youtube"))
        assertTrue(whatsapp.contains("com.whatsapp"))
        assertTrue(facebook.contains("com.facebook.katana"))
    }

    @Test
    fun `a platform covers its variant packages`() {
        // Enforcement is an exact package match, so a variant left out is a variant left open.
        assertTrue(SocialMediaPlatform.FACEBOOK.packages.contains("com.facebook.lite"))
        assertTrue(SocialMediaPlatform.INSTAGRAM.packages.contains("com.instagram.lite"))
        assertTrue(SocialMediaPlatform.WHATSAPP.packages.contains("com.whatsapp.w4b"))
        assertTrue(SocialMediaPlatform.TIKTOK.packages.contains("com.ss.android.ugc.trill"))
    }

    @Test
    fun `no package belongs to two platforms`() {
        val seen = mutableMapOf<String, SocialMediaPlatform>()
        SocialMediaPlatform.values().forEach { platform ->
            platform.packages.forEach { pkg ->
                val other = seen.put(pkg, platform)
                assertEquals("$pkg claimed by $other and $platform", null, other)
            }
        }
    }

    @Test
    fun `ticking a platform locks all of its packages`() {
        val desired = desiredBlockedApps(emptyList(), setOf(SocialMediaPlatform.YOUTUBE))

        assertEquals(SocialMediaPlatform.YOUTUBE.packages.toSet(), desired.toSet())
    }

    @Test
    fun `unticking a platform unlocks every one of its variants`() {
        val locked = SocialMediaPlatform.getPackagesForPlatforms(
            listOf(SocialMediaPlatform.FACEBOOK, SocialMediaPlatform.WHATSAPP)
        )

        val desired = desiredBlockedApps(locked, setOf(SocialMediaPlatform.WHATSAPP))

        SocialMediaPlatform.FACEBOOK.packages.forEach {
            assertFalse("$it survived the untick", desired.contains(it))
        }
        assertEquals(SocialMediaPlatform.WHATSAPP.packages.toSet(), desired.toSet())
    }

    @Test
    fun `a lock the parent set by hand survives a platform change`() {
        val existing = listOf("com.android.chrome", "com.supercell.clashofclans")

        val desired = desiredBlockedApps(existing, setOf(SocialMediaPlatform.TIKTOK))

        assertTrue(desired.contains("com.android.chrome"))
        assertTrue(desired.contains("com.supercell.clashofclans"))
        assertTrue(desired.containsAll(SocialMediaPlatform.TIKTOK.packages))
    }

    @Test
    fun `clearing the last platform leaves an empty list, not the old one`() {
        val locked = SocialMediaPlatform.getPackagesForPlatforms(listOf(SocialMediaPlatform.SNAPCHAT))

        // Empty is a value the dashboard must transmit: an omitted key means "leave unchanged"
        // on this backend, which would make the final unlock unrepresentable.
        assertEquals(emptyList<String>(), desiredBlockedApps(locked, emptySet()))
    }

    @Test
    fun `re-ticking a platform closes variants that were missing before`() {
        // A row saved by an older build holds only the main package.
        val existing = listOf("com.facebook.katana")

        val desired = desiredBlockedApps(existing, setOf(SocialMediaPlatform.FACEBOOK))

        assertTrue(desired.containsAll(SocialMediaPlatform.FACEBOOK.packages))
    }

    @Test
    fun `the switch reads back as on from the blocked app list alone`() {
        val locked = SocialMediaPlatform.getPackagesForPlatforms(
            listOf(SocialMediaPlatform.YOUTUBE, SocialMediaPlatform.DISCORD)
        )

        assertEquals(
            setOf(SocialMediaPlatform.YOUTUBE, SocialMediaPlatform.DISCORD),
            SocialMediaPlatform.getLockedPlatforms(locked)
        )
        assertEquals(emptySet<SocialMediaPlatform>(), SocialMediaPlatform.getLockedPlatforms(null))
        assertEquals(
            emptySet<SocialMediaPlatform>(),
            SocialMediaPlatform.getLockedPlatforms(listOf("com.android.chrome"))
        )
    }

    @Test
    fun `one surviving package still reads as locked`() {
        // The parent unlocked a single variant from the screen-time screen. The platform is not
        // fully open, so the switch must not claim it is - re-ticking it restores the rest.
        assertEquals(
            setOf(SocialMediaPlatform.INSTAGRAM),
            SocialMediaPlatform.getLockedPlatforms(listOf("com.instagram.lite"))
        )
    }
}
