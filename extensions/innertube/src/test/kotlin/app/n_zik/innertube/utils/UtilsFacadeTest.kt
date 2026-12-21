package app.n_zik.innertube.utils

import java.lang.reflect.Modifier

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UtilsFacadeTest {
    @Test
    fun `existing callers can still access all utility methods on UtilsKt`() {
        val methods = Class.forName("app.n_zik.innertube.utils.UtilsKt").methods
            .filter { Modifier.isStatic(it.modifiers) }
            .map { it.name }
        listOf(
            "hasCompleteMembership",
            "collectPlaylistSongs",
            "getPlaylistCompleted",
            "getArtistItemsPageCompleted",
            "getArtistItemsPageCompleted\$default",
            "plus",
            "parseCookieString",
            "toHex",
            "sha1",
        ).forEach { name -> assertTrue(name in methods, "Missing UtilsKt.$name") }
    }
}
