package com.antoniegil.astronia.player

internal object KodiUrlParser {
    private const val HTTP_OPTION_UA = "user-agent"

    fun parseKodiUrlOptions(url: String): Map<String, String?> {
        val index = url.indexOf('|')
        if (index == -1) return emptyMap()
        val options = url.drop(index + 1).split('&', '\n')
        return options
            .filter { it.isNotBlank() }
            .associate { entry ->
                // Support both Kodi (Key=Value) and generic HTTP (Key: Value), picking whichever delimiter appears first.
                val eqIndex = entry.indexOf('=')
                val colonIndex = entry.indexOf(": ")
                val pair = when {
                    eqIndex != -1 && (colonIndex == -1 || eqIndex < colonIndex) -> entry.split("=", limit = 2)
                    colonIndex != -1 -> entry.split(": ", limit = 2)
                    else -> listOf(entry, "")
                }
                val key = pair.getOrNull(0).orEmpty().trim()
                val value = pair.getOrNull(1)?.trim()
                key to value
            }
    }

    fun extractUserAgent(url: String): String? {
        return parseKodiUrlOptions(url)
            .entries
            .firstOrNull { it.key.equals(HTTP_OPTION_UA, ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
    }

    fun extractHeaders(url: String): Map<String, String> {
        return parseKodiUrlOptions(url)
            .mapNotNull { (key, value) ->
                val cleanKey = key.trim()
                val cleanValue = value?.trim()
                if (cleanKey.isNotEmpty() && !cleanValue.isNullOrEmpty()) {
                    cleanKey to cleanValue
                } else {
                    null
                }
            }
            .toMap()
    }

    fun cleanUrl(url: String): String {
        val index = url.indexOf('|')
        return if (index == -1) url else url.take(index)
    }
}
