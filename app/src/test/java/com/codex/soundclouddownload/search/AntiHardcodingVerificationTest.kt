package com.gxbriel.soundo.search

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AntiHardcodingVerificationTest {

    private val FORBIDDEN_TEST_ARTIST_LITERALS = listOf(
        "Егор Крид",
        "егор крид",
        "Crystal Castles",
        "crystal castles",
        "Bladee",
        "bladee",
        "Alan Walker",
        "alan walker",
        "Morgenshtern",
        "моргенштерн",
        "Oxxxymiron",
        "оксимирон",
    )

    @Test
    fun verifyProductionCodeContainsZeroArtistHardcode() {
        val searchDir = File("src/main/java/com/codex/soundclouddownload/search")
        val backendDir = File("src/main/java/com/codex/soundclouddownload/backend")

        val filesToCheck = mutableListOf<File>()
        if (searchDir.exists()) filesToCheck.addAll(searchDir.walkTopDown().filter { it.extension == "kt" })
        if (backendDir.exists()) filesToCheck.addAll(backendDir.walkTopDown().filter { it.extension == "kt" })

        assertTrue("Should inspect at least some production files", filesToCheck.isNotEmpty())

        val violations = mutableListOf<String>()

        for (file in filesToCheck) {
            val content = file.readText()
            for (forbidden in FORBIDDEN_TEST_ARTIST_LITERALS) {
                if (content.contains("\"$forbidden\"", ignoreCase = true)) {
                    violations += "Hardcoded artist literal \"$forbidden\" found in ${file.name}"
                }
            }
        }

        assertTrue(
            "Production code must not contain any hardcoded artist names or test cases: \n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }
}
