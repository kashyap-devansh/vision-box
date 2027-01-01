package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Calling somebody from the box. */
class PhoneTest {
    private val phone = Phone().apply { people = listOf(Person("Ravi Kumar", "+91 98765 43210"), Person("Asha Verma", "09812345678", star = true), Person("Meera", "9000022772"), Person("Kiran Asha", "9111111111")) }
    private fun type(s: String) { phone.clear(); s.forEach(phone::type) }

    @Test fun favouritesFirstThenByName() = assertEquals(listOf("Asha Verma", "Kiran Asha", "Meera", "Ravi Kumar"), phone.people.map { it.name })
    @Test fun thePadFindsNamesAndNumbers() {
        type("2742"); assertEquals("asha on the keys, the beginning first", listOf("Asha Verma", "Kiran Asha"), phone.hits.map { it.name })
        type("22772"); assertEquals(listOf("Meera"), phone.hits.map { it.name }); type("5555"); assertEquals(0, phone.hits.size); phone.clear(); assertEquals(4, phone.hits.size)
    }
    @Test fun nobodyIsCalledByAccident() {
        assertNull(phone.number); type("98"); assertNull("too short", phone.number); type("198"); assertEquals("198", phone.number)
        phone.pick(phone.people[0]); assertEquals("09812345678", phone.number); phone.type('7'); assertEquals("typing again means the typed one", "1987", phone.number)
        type("+91+x 5"); assertEquals("+915", phone.typed); phone.delete(); assertEquals("+91", phone.typed); type("1".repeat(40)); assertEquals(Phone.LONGEST, phone.typed.length)
    }
    @Test fun theSameNumberWrittenOtherwise() {
        assertEquals("Ravi Kumar", phone.find("09876543210")?.name); assertEquals("Asha Verma", phone.find("+919812345678")?.name); assertNull(phone.find("198")?.name); assertNull(phone.find("9999999999")?.name)
        phone.recents = listOf(Recent("9876543210", null, Recent.Kind.IN, 5), Recent("+919876543210", null, Recent.Kind.OUT, 9), Recent("198", null, Recent.Kind.OUT, 7)); assertEquals(listOf(9L, 7L), phone.recents.map { it.at })
    }

    /** The same last ten digits in two countries are two people (audit L06). Made-up numbers. */
    @Test fun twoCountriesAreTwoPeople() {
        val p = Phone(); p.people = listOf(Person("Asha", "+91 20000 00001"), Person("Ben", "+44 20000 00001"), Person("Chitra", "020000 00002"), Person("Dev", "+91 20000 00003"))
        assertEquals("Asha", p.find("+912000000001")?.name); assertEquals("Ben", p.find("00442000000001")?.name); assertEquals("nobody's name rather than the wrong one", null, p.find("2000000001")); assertEquals(null, p.find("+12000000001"))
        assertEquals("with the country or without", "Chitra", p.find("+912000000002")?.name); assertEquals("Dev", p.find("02000000003")?.name); assertEquals("Dev", p.find("912000000003")?.name)
        fun call(n: String, at: Long) = Recent(n, null, Recent.Kind.IN, at)
        p.recents = listOf(call("+912000000001", 5), call("+442000000001", 4), call("02000000003", 3), call("+912000000003", 2), call("2000000001", 1), call("2000000001", 0)); assertEquals("whose the last one is nobody knows: once, by itself", listOf(5L, 4L, 3L, 1L), p.recents.map { it.at })
    }
}
