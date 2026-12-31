package com.gxbriel.soundo

import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class RussianEncodingRegressionTest {

    @Test
    fun noMojibakeInMainSourcesOrResources() {
        val projectRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "app/src/main").isDirectory }
            ?: error("Could not locate app/src/main")

        val mainDir = File(projectRoot, "app/src/main")
        // Common UTF-8-as-cp1251/Latin-1 mojibake sequences for Russian & typographic punctuation
        val mojibakeRegex = Regex(
            "Р[\\u00A0-\\u00FF\\u0400-\\u042F]|" +
                "С[\\u0402-\\u040F\\u0452-\\u045F]|" +
                "вЂ[\\u2018-\\u2026\\u00A0-\\u00FF]|" +
                "\\uFFFD"
        )

        val violations = mutableListOf<String>()
        mainDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val relPath = file.relativeTo(projectRoot).path.replace('\\', '/')
                file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                    if (mojibakeRegex.containsMatchIn(line)) {
                        violations += "$relPath:${idx + 1}: ${line.trim().take(120)}"
                    }
                }
            }

        if (violations.isNotEmpty()) {
            fail("Detected mojibake / broken UTF-8 encoding in ${violations.size} line(s):\n" +
                violations.take(30).joinToString("\n"))
        }
    }
}
