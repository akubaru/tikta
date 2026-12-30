// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.settings.groupSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsGroupTest {
    @Test fun keepsAllSettingsInOrder() {
        val settings = listOf("a", null, "b", 1, "c", 2, null, 3, "d", null)
        val groups = groupSettings(settings)
        assertEquals(listOf(null, 1, 3), groups.map { it.first })
        assertEquals(settings.filterIsInstance<String>(), groups.flatMap { it.second }.filterNotNull())
    }

    @Test fun noEmptyGroupAtStart() {
        assertEquals(listOf<Pair<Int?, List<Any?>>>(1 to listOf("a")), groupSettings(listOf(1, "a")))
    }
}
