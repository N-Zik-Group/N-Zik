package app.n_zik.innertube.models

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.innertube.models.charts.DefaultServiceEndpoint
import app.n_zik.innertube.models.charts.Style
import app.n_zik.innertube.models.common.Menu

@OptIn(ExperimentalSerializationApi::class)
class MenuModalSerializationTest {
    @Test
    fun `menu decodes and encodes the modal title and sign in button`() {
        val json = Json { explicitNulls = false }
        val payload = """
            {
              "menuRenderer": {"items": [{
                "toggleMenuServiceItemRenderer": {
                  "defaultIcon": {"iconType": "LIKE"},
                  "defaultServiceEndpoint": {
                    "clickTrackingParams": "menu",
                    "modalEndpoint": {"modal": {"modalWithTitleAndButtonRenderer": {
                      "title": {"runs": [{"text": "Sign in"}]},
                      "content": {"runs": [{"text": "Continue to like this song"}]},
                      "button": {"buttonRenderer": {
                        "style": "STYLE_BLUE_TEXT", "isDisabled": false,
                        "text": {"runs": [{"text": "Continue"}]},
                        "navigationEndpoint": {
                          "clickTrackingParams": "button",
                          "signInEndpoint": {}
                        }
                      }}
                    }}}
                  }
                }
              }]}
            }
        """.trimIndent()
        val decoded = json.decodeFromString<Menu>(payload)
        val endpoint = requireNotNull(
            decoded.menuRenderer.items?.single()?.toggleMenuServiceItemRenderer?.defaultServiceEndpoint
        )
        val modal = requireNotNull(endpoint.modalEndpoint?.modal?.modalWithTitleAndButtonRenderer)
        val button = requireNotNull(modal.button?.buttonRenderer)

        assertEquals("menu", endpoint.clickTrackingParams)
        assertEquals("Sign in", modal.title?.runs?.single()?.text)
        assertEquals("Continue to like this song", modal.content?.runs?.single()?.text)
        assertEquals(Style.StyleBlueText, button.style)
        assertEquals(false, button.isDisabled)
        assertEquals("Continue", button.text?.runs?.single()?.text)
        assertEquals("button", button.navigationEndpoint?.clickTrackingParams)
        requireNotNull(button.navigationEndpoint?.signInEndpoint)
        assertEquals(json.parseToJsonElement(payload), json.parseToJsonElement(json.encodeToString(decoded)))
    }

    @Test
    fun `live modal serializers retain their names and keys`() {
        val descriptors = mutableMapOf<String, List<String>>()
        fun visit(descriptor: SerialDescriptor) {
            val name = descriptor.serialName.removeSuffix("?")
            val prefix = "app.n_zik.innertube.models.charts."
            if (!name.startsWith(prefix) || name.removePrefix(prefix) in descriptors) return
            descriptors[name.removePrefix(prefix)] = List(descriptor.elementsCount, descriptor::getElementName)
            if (descriptor.kind == SerialKind.ENUM) return
            repeat(descriptor.elementsCount) { index ->
                val child = descriptor.getElementDescriptor(index)
                if (child.serialName.startsWith("kotlin.collections.")) {
                    visit(child.getElementDescriptor(0))
                } else {
                    visit(child)
                }
            }
        }

        visit(DefaultServiceEndpoint.serializer().descriptor)
        assertEquals(
            mapOf(
                "DefaultServiceEndpoint" to listOf("clickTrackingParams", "modalEndpoint"),
                "ModalEndpoint" to listOf("modal"),
                "Modal" to listOf("modalWithTitleAndButtonRenderer"),
                "ModalWithTitleAndButtonRenderer" to listOf("title", "content", "button"),
                "TextClass" to listOf("runs"),
                "DefaultTextRun" to listOf("text"),
                "Button" to listOf("buttonRenderer"),
                "ButtonButtonRenderer" to
                    listOf("style", "isDisabled", "text", "navigationEndpoint", "trackingParams"),
                "Style" to listOf("STYLE_BLUE_TEXT"),
                "FluffyNavigationEndpoint" to listOf("clickTrackingParams", "signInEndpoint"),
                "MusicMenuItemDividerRenderer" to listOf("hack"),
            ),
            descriptors,
        )
    }
}
