package transitglance.text

import kotlin.test.Test
import kotlin.test.assertEquals

class MessagesTest {
    private val placeholder = Regex("\\{\\w+}")

    @Test
    fun `every language has the same messages with the same placeholders`() {
        val shapes = Messages.languages.mapValues { (_, messages) ->
            messages.mapValues { (_, text) -> placeholder.findAll(text).map { it.value }.toSet() }
        }

        shapes.forEach { (language, shape) -> assertEquals(shapes.getValue("en"), shape, language) }
    }
}
