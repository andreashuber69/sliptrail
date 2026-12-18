package app.sliptrail.core.backup

import app.sliptrail.core.backup.PasswordStrength.FAIR
import app.sliptrail.core.backup.PasswordStrength.STRONG
import app.sliptrail.core.backup.PasswordStrength.WEAK
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PasswordStrengthTest {
    private fun assertRated(expected: PasswordStrength, vararg passwords: String) {
        for (password in passwords) assertEquals(expected, passwordStrength(password), "$password: ${guessBits(password)} bits")
    }

    @Test
    fun emptyAndShortPasswordsAreWeak() {
        assertRated(WEAK, "", "a", "x7", "Ab3$", "k9Qz2m")
    }

    @Test
    fun theCommonFavouritesAreWeakWhateverIsAppended() {
        assertRated(WEAK, "password", "Password", "PASSWORD1", "Password123!", "qwerty", "Qwertz2024", "letmein!!", "Passwort1", "iloveyou")
    }

    @Test
    fun repeatsRunsAndRepeatedBlocksAddNothing() {
        assertRated(WEAK, "aaaaaaaaaaaaaaaaaaaa", "abcdefghijklmnop", "1234567890123456", "9876543210", "abcabcabcabcabcabc", "Xy7!Xy7!Xy7!Xy7!")
    }

    @Test
    fun aPasswordOfAFewWordsOrDigitsIsFairAtBest() {
        assertRated(FAIR, "Zx9#kQ2mV", "Summer2024!x")
        assertRated(WEAK, "Zx9#kQ2m", "Summer2024", "12345678", "839475610293")
    }

    @Test
    fun aLongPhraseOrManyRandomCharactersAreStrong() {
        assertRated(STRONG, "correct horse battery staple", "k8Qz!w3Lm@p5", "ocean lantern velvet", "mpzkfwqhtbvxjdnr")
    }

    @Test
    fun theSameLetterInOtherForms() {
        // Compatibility forms count as what they stand for, as the key derivation reads them.
        assertEquals(guessBits("Ab3xYz9Q"), guessBits("Ａb３xYz9Q"))
    }

    @Test
    fun everyKindOfCharacterRaisesTheBits() {
        val lower = guessBits("kqzmwhtb")
        val withUpper = guessBits("kqzmwhTB")
        val withDigits = guessBits("kqzmwh72")
        val withOther = guessBits("kqzmwh#!")
        assertTrue(withUpper > lower && withOther > withDigits && withDigits > lower, "$lower $withUpper $withDigits $withOther")
    }

    @Test
    fun anyLanguageCounts() {
        assertRated(STRONG, "Зимний вечер над рекой", "日本語の長いパスワードです。覚えやすい")
        assertRated(WEAK, "пароль")
    }
}
