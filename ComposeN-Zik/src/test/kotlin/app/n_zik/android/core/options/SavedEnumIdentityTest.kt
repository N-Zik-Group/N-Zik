package app.n_zik.android.core.options

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.enums.SortOrder

class SavedEnumIdentityTest {
    @Test
    fun `saved home and rewind values restore by their original binary names`() {
        val saved = mapOf(
            "app.n_zik.android.enums.PlayEventsType" to PlayEventsType.LastPlayed,
            "app.n_zik.android.enums.Countries" to Countries.FR,
            "app.n_zik.android.enums.SortOrder" to SortOrder.Descending,
        )
        for ((binaryName, value) in saved) {
            val original = Class.forName(binaryName).enumConstants.single { (it as Enum<*>).name == value.name }
            val bytes = ByteArrayOutputStream()
            ObjectOutputStream(bytes).use { it.writeObject(original) }
            val restored = ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())).use { it.readObject() }
            assertSame(value, restored)
        }
    }
}
