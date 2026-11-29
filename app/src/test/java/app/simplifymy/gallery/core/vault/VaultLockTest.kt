package app.simplifymy.gallery.core.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultLockTest {

    private val salt = ByteArray(16) { it.toByte() }

    @Test
    fun sameSecretAndSaltGiveSameHash() {
        assertArrayEquals(hashSecret("2468", salt), hashSecret("2468", salt))
    }

    @Test
    fun differentSecretOrSaltGiveDifferentHash() {
        assertFalse(hashSecret("2468", salt).contentEquals(hashSecret("2469", salt)))
        assertFalse(hashSecret("2468", salt).contentEquals(hashSecret("2468", ByteArray(16))))
    }

    @Test
    fun pinNeedsFourDigits() {
        assertTrue(LockType.Pin.accepts("0000"))
        assertFalse(LockType.Pin.accepts("123"))
        assertFalse(LockType.Pin.accepts("12a4"))
    }

    @Test
    fun passwordAndPatternNeedFourCharacters() {
        assertTrue(LockType.Password.accepts("ab c"))
        assertFalse(LockType.Password.accepts("abc"))
        assertTrue(LockType.Pattern.accepts("0124"))
        assertFalse(LockType.Pattern.accepts("012"))
    }
}
