package com.gxbriel.soundo.network

/**
 * Centralised provider for handling `{sni}` placeholder substitution in ByeDPI command arguments.
 *
 * Upstream ByeByeDPI strategy definitions from `proxytest_strategies.list` contain `{sni}`
 * placeholders where a custom fake Server Name Indication (SNI) string must be provided for
 * DPI evasion via fake TLS ClientHello packets.
 *
 * Fake packet semantics:
 * A fake packet is transmitted with a lower Time-To-Live (TTL) or modified TCP flags prior to
 * sending the authentic ClientHello. The intention is for intermediate DPI middleboxes along the route
 * to inspect the fake SNI and permit the subsequent stream, while ideally having the fake packet
 * discarded before reaching the destination server. However, middlebox topologies, routing hops,
 * and server TCP implementations vary substantially; therefore, it is not mathematically guaranteed
 * that fake packets will never reach the destination.
 */
object SniSubstitutionProvider {

    /**
     * Default fake SNI substituted for the `{sni}` placeholder.
     * Uses ciadpi's native wildcard expansion: each '?' character is dynamically replaced
     * with a randomized lowercase Latin letter on each new TLS connection attempt.
     * e.g., "vbxq.google.com", "jkrp.google.com".
     */
    const val DEFAULT_FAKE_SNI = "????.google.com"

    /**
     * Replaces any occurrence of `{sni}` in the argument list with [fakeSni].
     */
    fun substitute(args: List<String>, fakeSni: String = DEFAULT_FAKE_SNI): List<String> =
        args.map { token ->
            if (token == "{sni}") fakeSni else token.replace("{sni}", fakeSni)
        }

    /**
     * Returns true if any token in the argument list contains the literal `{sni}` placeholder.
     */
    fun hasSniPlaceholder(args: List<String>): Boolean =
        args.any { it.contains("{sni}") }
}
