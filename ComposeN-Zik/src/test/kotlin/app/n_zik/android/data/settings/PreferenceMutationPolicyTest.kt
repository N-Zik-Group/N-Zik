package app.n_zik.android.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class PreferenceMutationPolicyTest {
    @Test
    fun distinctPoliciesSendOnlyStructuralChangesToTheirOwnWriter() {
        val plainWrites = mutableListOf<String?>()
        val encryptedWrites = mutableListOf<String?>()
        val plain = mutableStatePreferenceOf<String?>(null) { plainWrites.add(it) }
        val encrypted = mutableStateEncryptedPreferenceOf<String?>(null) { encryptedWrites.add(it) }

        plain.value = "ordinary"
        encrypted.value = "private"
        encrypted.value = "private"
        encrypted.value = null
        encrypted.value = null

        assertEquals(listOf("ordinary"), plainWrites)
        assertEquals(listOf("private", null), encryptedWrites)
    }
}
