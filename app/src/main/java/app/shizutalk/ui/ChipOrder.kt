package app.shizutalk.ui

object ChipOrder {
    fun merge(stored: List<String>, current: List<String>): List<String> {
        val known = current.toSet()
        val kept = stored.filter { it in known }.distinct()
        val placed = kept.toSet()
        return kept + current.filter { it !in placed }
    }

    fun move(order: List<String>, key: String, by: Int): List<String> {
        val from = order.indexOf(key)
        val to = from + by
        if (from < 0 || to !in order.indices) return order
        return moveTo(order, key, to)
    }

    fun moveTo(order: List<String>, key: String, index: Int): List<String> {
        val from = order.indexOf(key)
        if (from < 0 || order.isEmpty()) return order
        val to = index.coerceIn(0, order.lastIndex)
        if (from == to) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}
