package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LruMapTest {

    @Test
    fun dropsTheLeastRecentlyUsedEntry() {
        val map = LruMap<String, Int>(2)
        map.put("a", 1)
        map.put("b", 2)
        assertEquals(1, map.get("a"))
        map.put("c", 3)
        assertNull(map.get("b"))
        assertEquals(1, map.get("a"))
        assertEquals(3, map.get("c"))
        assertEquals(2, map.size)
    }

    @Test
    fun aReplacedKeyCountsAsUsed() {
        val map = LruMap<String, Int>(2)
        map.put("a", 1)
        map.put("b", 2)
        map.put("a", 10)
        map.put("c", 3)
        assertNull(map.get("b"))
        assertEquals(10, map.get("a"))
    }

    @Test
    fun removeAndClear() {
        val map = LruMap<String, Int>(4)
        map.put("a", 1)
        map.put("b", 2)
        assertEquals(1, map.remove("a"))
        assertNull(map.get("a"))
        map.clear()
        assertEquals(0, map.size)
    }
}
