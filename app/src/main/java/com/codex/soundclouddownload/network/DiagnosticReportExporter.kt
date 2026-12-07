package com.gxbriel.soundo.network

import android.content.Context
import com.gxbriel.soundo.backend.SoundCloudStrategyRegistry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates an anonymized routing diagnostic report for troubleshooting and QA.
 * Strictly omits personal identifiers, IP addresses, SSIDs, tokens, and full media URLs.
 */
object DiagnosticReportExporter {

    fun generateReport(context: Context): String {
        val fingerprint = NetworkFingerprint.fromContext(context)
        val profileId = fingerprint.profileId
        val repo = SoundCloudProfileRepository.getInstance(context)
        val profile = repo.getProfile(profileId)
        val catalog = SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL
        val testedFp = repo.getTestedFingerprints(profileId)

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val dateStr = dateFormat.format(Date())

        return buildString {
            appendLine("=== SOUNDO ROUTING DIAGNOSTIC REPORT ===")
            appendLine("Timestamp: $dateStr")
            appendLine("Network Profile ID: $profileId")
            appendLine("Transport: ${fingerprint.transport} (VPN: ${fingerprint.isVpn})")
            appendLine("Total Strategy Catalog: ${catalog.size}")
            appendLine("Exploration Cycle Tested: ${testedFp.size} / ${catalog.size}")
            appendLine("Exploration Remaining: ${catalog.size - testedFp.size}")
            appendLine()
            appendLine("--- PERSISTENT RANKED POOL (${profile.records.size} records) ---")

            if (profile.records.isEmpty()) {
                appendLine("No validated strategies cached yet for this network profile.")
            } else {
                val sorted = profile.records.values.sortedWith(
                    compareByDescending<StrategyValidationRecord> { it.computeScore() }
                        .thenBy { rec ->
                            SoundCloudStrategyRegistry.getById(rec.strategyId)?.officialIndex ?: Int.MAX_VALUE
                        }
                        .thenBy { it.strategyId }
                )
                for ((idx, rec) in sorted.withIndex()) {
                    val strat = SoundCloudStrategyRegistry.getById(rec.strategyId)
                    val stratName = strat?.name ?: "Unknown"
                    val score = rec.computeScore().toInt()
                    val caps = rec.validatedCapabilities.joinToString(",") { it.name }
                    appendLine(
                        "#${idx + 1} [${rec.strategyId}] \"$stratName\" | score=$score | state=${rec.state.name} | success=${rec.successCount} | fail=${rec.networkFailureCount} | consecFail=${rec.consecutiveFailures} | avgLatency=${rec.avgRealOperationLatencyMs}ms | caps=[$caps]"
                    )
                }
            }
            appendLine()
            appendLine("=== END OF REPORT ===")
        }
    }
}
