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
}
