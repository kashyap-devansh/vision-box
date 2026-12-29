package io.github.kashyapdevansh.swapnaut.core

/* A list of words, the most used first: what a word begun could become, and which letter may come next. On the phone only. */
class Words(lines: List<String>) {
    private val order = lines.indices.sortedBy { lines[it] }
    private val sorted = order.map { lines[it] }
    private val rank = order.toIntArray()

    private fun from(p: String): Int { var a = 0; var b = sorted.size; while (a < b) { val m = (a + b) / 2; if (sorted[m] < p) a = m + 1 else b = m }; return a }

    /** At most n words that begin so, the most used first; the word itself isn't one of them. */
    fun begin(start: String, n: Int = 3): List<String> {
        if (start.isEmpty()) return emptyList()
        val best = IntArray(n) { -1 }; var i = from(start)
        while (i < sorted.size && sorted[i].startsWith(start)) {
            if (sorted[i].length > start.length) { var c = i; for (k in 0 until n) if (best[k] < 0 || rank[c] < rank[best[k]]) { val o = best[k]; best[k] = c; if (o < 0) break; c = o } }
            i++
        }
        return best.filter { it >= 0 }.map { sorted[it] }
    }

    /** How likely each next letter is, 0 to 1 (the likeliest). */
    fun next(start: String): Map<Char, Double> {
        val sum = HashMap<Char, Double>(); var i = from(start)
        while (i < sorted.size && sorted[i].startsWith(start)) { if (sorted[i].length > start.length) sum.merge(sorted[i][start.length], 1.0 / (rank[i] + 20)) { a, b -> a + b }; i++ }
        val most = sum.values.maxOrNull() ?: return emptyMap()
        return sum.mapValues { it.value / most }
    }
    companion object { val NONE = Words(emptyList()) }
}
