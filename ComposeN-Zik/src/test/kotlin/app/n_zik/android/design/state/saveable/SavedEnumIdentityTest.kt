package app.n_zik.android.design.state.saveable

import java.io.ByteArrayInputStream
import java.io.ObjectInputStream
import java.util.Base64

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.enums.SortOrder

class SavedEnumIdentityTest {
    @Test
    fun `home and rewind restore v8_7_3 and skipped v8_7_1 identities`() {
        // Fixed Java serialization payloads for the enum names shared by both tags.
        verify(SortOrder.Ascending, SortOrder.Descending,
            "rO0ABX5yACFhcHAubl96aWsuYW5kcm9pZC5lbnVtcy5Tb3J0T3JkZXIAAAAAAAAAABIAAHhyAA5qYXZhLmxhbmcuRW51bQAAAAAAAAAAEgAAeHB0AApEZXNjZW5kaW5n")
        verify(Countries.ZZ, Countries.FR,
            "rO0ABX5yACFhcHAubl96aWsuYW5kcm9pZC5lbnVtcy5Db3VudHJpZXMAAAAAAAAAABIAAHhyAA5qYXZhLmxhbmcuRW51bQAAAAAAAAAAEgAAeHB0AAJGUg==")
        verify(PlayEventsType.MostPlayed, PlayEventsType.LastPlayed,
            "rO0ABX5yACZhcHAubl96aWsuYW5kcm9pZC5lbnVtcy5QbGF5RXZlbnRzVHlwZQAAAAAAAAAAEgAAeHIADmphdmEubGFuZy5FbnVtAAAAAAAAAAASAAB4cHQACkxhc3RQbGF5ZWQ=")
    }

    private fun <E : Enum<E>> verify(default: E, selected: E, encoded: String) {
        val legacy = ObjectInputStream(ByteArrayInputStream(Base64.getDecoder().decode(encoded))).use { it.readObject() }
        val saver = TolerantEnumStateSaver(default)
        assertSame(selected, saver.restore(legacy).value)
        val state = saver.restore(mutableStateOf(legacy))
        assertSame(selected, state.value)
        assertEquals(selected.name, with(saver) { SaverScope { true }.save(state) })
        assertSame(selected, saver.restore(selected.name).value)
        assertSame(default, saver.restore("removed").value)
        assertSame(default, saver.restore(mutableStateOf(true)).value)
        assertSame(default, saver.restore(listOf(selected)).value)
    }
}
