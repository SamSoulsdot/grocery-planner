package it.groceryplanner.core

import it.groceryplanner.core.plan.CostCache
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class CostCacheTest {
    @Test
    fun `si comporta come una mappa anche quando cresce`() {
        val random = Random(7)
        val cache = CostCache()
        val expected = HashMap<Long, Long>()
        repeat(50_000) {
            val key = random.nextLong(0, 20_000) shl 10
            val value = random.nextLong()
            assertEquals(expected.getOrPut(key) { value }, cache.getOrPut(key) { value })
        }
        expected.forEach { (key, value) -> assertEquals(value, cache.getOrPut(key) { error("mancante") }) }
    }
}
