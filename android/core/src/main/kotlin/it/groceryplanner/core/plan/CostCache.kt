package it.groceryplanner.core.plan

/** Mappa da chiavi non negative a costi, senza oggetti: la ricerca la consulta centinaia di migliaia di volte. */
internal class CostCache {
    private var keys = LongArray(1 shl 12) { EMPTY }
    private var values = LongArray(keys.size)
    private var size = 0

    inline fun getOrPut(key: Long, compute: () -> Long): Long {
        val found = find(key)
        if (found >= 0) return valueAt(found)
        return compute().also { put(key, it) }
    }

    fun valueAt(index: Int): Long = values[index]

    /** Posizione della chiave, negativa se manca. */
    fun find(key: Long): Int {
        val index = slot(key)
        return if (keys[index] == key) index else -1
    }

    fun put(key: Long, value: Long) {
        if (size * 2 >= keys.size) grow()
        val index = slot(key)
        if (keys[index] == EMPTY) size++
        keys[index] = key
        values[index] = value
    }

    private fun slot(key: Long): Int {
        val mask = keys.size - 1
        var index = ((key * SPREAD) ushr 32).toInt() and mask
        while (keys[index] != EMPTY && keys[index] != key) index = (index + 1) and mask
        return index
    }

    private fun grow() {
        val oldKeys = keys
        val oldValues = values
        keys = LongArray(oldKeys.size * 2) { EMPTY }
        values = LongArray(keys.size)
        size = 0
        for (i in oldKeys.indices) if (oldKeys[i] != EMPTY) put(oldKeys[i], oldValues[i])
    }

    private companion object {
        const val EMPTY = -1L
        const val SPREAD = -7046029254386353131L
    }
}
