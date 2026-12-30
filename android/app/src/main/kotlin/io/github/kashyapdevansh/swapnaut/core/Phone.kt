package io.github.kashyapdevansh.swapnaut.core

/** Somebody to call. photo: where the picture is kept, if there is one. */
data class Person(val name: String, val number: String, val star: Boolean = false, val photo: String? = null)
/** A call there was. */
data class Recent(val number: String, val name: String?, val kind: Kind, val at: Long) { enum class Kind { IN, OUT, MISSED } }

/* Calling somebody: who there is, what's typed on the number pad, and who fits it. Nobody is called by one pinch: first
   somebody is picked (or a number typed), then the green button. */
class Phone {
    var people = emptyList<Person>(); set(v) { field = v.sortedWith(compareBy({ !it.star }, { it.name.lowercase() })); keyed = field.map { keys(it.name) to digits(it.number) }; byEnd = field.asReversed().associateBy { tail(it.number) } }
    private var keyed = emptyList<Pair<String, String>>(); private var byEnd = emptyMap<String, Person>()
    /** The newest first; one number only once. */
    var recents = emptyList<Recent>(); set(v) { field = v.sortedByDescending { it.at }.distinctBy { tail(it.number) } }
    var typed = ""; private set
    var picked: Person? = null; private set

    fun type(c: Char) { if (c in KEYS && typed.length < LONGEST) { if (c != '+' || typed.isEmpty()) typed += c; picked = null } }
    fun delete() { typed = typed.dropLast(1); picked = null }
    fun clear() { typed = ""; picked = null }
    fun pick(p: Person) { picked = p }
    fun unpick() { picked = null }

    /** Who fits what's typed: by the number, or by the name as the letters lie on the keys (2 abc, 3 def ...). Names that begin so come first. */
    val hits: List<Person> get() {
        val d = typed.filter { it.isDigit() }; if (d.isEmpty()) return people
        return people.mapIndexedNotNull { i, p -> val (n, all) = keyed[i]; val k = when { n.startsWith(d) -> 0; n.contains(" $d") -> 1; all.contains(d) -> 2; else -> return@mapIndexedNotNull null }; k to p }.sortedBy { it.first }.map { it.second }
    }
    /** Whose name or number has this in it. Names with a word that begins so come first. */
    fun search(q: String): List<Person> {
        val s = q.trim().lowercase(); if (s.isEmpty()) return people; val d = if (s.any { it.isLetter() }) "" else digits(s)
        return people.mapIndexedNotNull { i, p -> val n = p.name.lowercase(); val k = when { n.startsWith(s) -> 0; n.contains(" $s") -> 1; n.contains(s) -> 2; d.isNotEmpty() && keyed[i].second.contains(d) -> 3; else -> return@mapIndexedNotNull null }; k to p }.sortedBy { it.first }.map { it.second }
    }
    /** What the green button would call. Null: nothing yet. */
    val number: String? get() = picked?.number ?: typed.takeIf { t -> t.count { it.isDigit() } >= 3 }
    /** Whose number it is, if that's known. */
    fun find(number: String) = tail(number).let { t -> if (t.length < 5) null else byEnd[t] }

    companion object {
        const val KEYS = "0123456789*#+"; const val LONGEST = 20
        private val LETTERS = listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz")
        fun digits(s: String) = s.filter { it.isDigit() }
        /** The same person with and without +91 or a 0 before it. */
        fun tail(s: String) = digits(s).takeLast(10)
        fun keys(name: String) = name.lowercase().map { c -> LETTERS.indexOfFirst { c in it }.let { if (it >= 0) '2' + it else if (c.isDigit()) c else ' ' } }.joinToString("")
    }
}
