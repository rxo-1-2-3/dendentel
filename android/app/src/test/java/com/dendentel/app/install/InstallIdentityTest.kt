package com.dendentel.app.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** インストールの印（D-072）。短い記号の作り方を固定する。 */
class InstallIdentityTest {

    @Test
    fun theShortCodeIsEightCharactersWithADash() {
        val code = InstallIdentity.shortCodeOf("7f3a4b2c-1111-2222-3333-444455556666")
        assertEquals(9, code.length)
        assertEquals('-', code[4])
        assertTrue(code, code.all { it == '-' || it in "0123456789ABCDEFGHJKMNPQRSTVWXYZ" })
    }

    @Test
    fun theSameIdAlwaysGivesTheSameCode() {
        val id = UUID.randomUUID().toString()
        assertEquals(InstallIdentity.shortCodeOf(id), InstallIdentity.shortCodeOf(id))
    }

    @Test
    fun differentIdsUsuallyGiveDifferentCodes() {
        val codes = (1..500).map { InstallIdentity.shortCodeOf(UUID.randomUUID().toString()) }
        // 40 ビットなので理屈の上では重なりうるが、500 個で重なることはまず無い
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test
    fun theCodeIgnoresDashesSoTheFormatOfTheIdDoesNotMatter() {
        val withDashes = "7f3a4b2c-1111-2222-3333-444455556666"
        assertEquals(InstallIdentity.shortCodeOf(withDashes), InstallIdentity.shortCodeOf(withDashes.replace("-", "")))
    }

    @Test
    fun aBrokenIdDoesNotCrash() {
        assertEquals("????-????", InstallIdentity.shortCodeOf(""))
        assertEquals("????-????", InstallIdentity.shortCodeOf("abc"))
    }

    @Test
    fun confusableLettersAreNotUsed() {
        // 1 と I、0 と O を取り違えないよう I L O U は使わない
        val codes = (1..300).joinToString("") { InstallIdentity.shortCodeOf(UUID.randomUUID().toString()) }
        listOf('I', 'L', 'O', 'U').forEach { assertTrue("$it が入っている", it !in codes) }
    }

    @Test
    fun twoFreshIdsDiffer() {
        assertNotEquals(UUID.randomUUID().toString(), UUID.randomUUID().toString())
    }
}
