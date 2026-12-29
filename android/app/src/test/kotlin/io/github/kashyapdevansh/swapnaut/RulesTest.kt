package io.github.kashyapdevansh.swapnaut

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules about the project itself. Gradle runs these in `android/app`. */
class RulesTest {
    private val main = File("src/main")

    /** core/ is tested on the computer, so nothing of Android may get in. */
    @Test fun coreIsFreeOfAndroid() {
        val bad = File(main, "kotlin").walk().filter { it.extension == "kt" && "/core/" in it.invariantSeparatorsPath }
            .filter { f -> Regex("""\bandroidx?\.""").containsMatchIn(f.readText()) }.map { it.name }.toList()
        assertEquals("these use Android", emptyList<String>(), bad)
    }

    private fun strings(folder: String): Map<String, String> {
        val list = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(main, "res/$folder/strings.xml")).getElementsByTagName("string")
        return (0 until list.length).map { list.item(it) }
            .filter { it.attributes.getNamedItem("translatable")?.nodeValue != "false" }
            .associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
    }

    /** Hindi has every text, with the same places to fill in. */
    @Test fun hindiIsComplete() {
        val en = strings("values"); val hi = strings("values-hi")
        assertTrue(en.isNotEmpty())
        assertEquals(en.keys, hi.keys)
        val gaps = Regex("""%\d\$[.\d]*[sdf]""")
        for ((k, v) in en) assertEquals(k, gaps.findAll(v).map { it.value }.toSet(), gaps.findAll(hi.getValue(k)).map { it.value }.toSet())
    }
}
