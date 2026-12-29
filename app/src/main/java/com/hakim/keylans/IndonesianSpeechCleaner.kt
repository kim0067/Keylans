package com.hakim.keylans

/**
 * Post-processor ringan lokal untuk merapikan hasil Voice-to-Text Bahasa Indonesia:
 * - Menghapus kata pengisi / ragu umum (mis. "eee", "mmm", "anu", "eh", "emm", "hmm")
 * - Menghapus kata ganda beruntun (case-insensitive, mis. "saya saya" -> "saya")
 * - Merapikan spasi berlebih & spasi sebelum tanda baca
 * - Kapitalisasi awal kalimat
 */
object IndonesianSpeechCleaner {

    private val fillerWordRegex = Regex(
        pattern = "^(?:e{2,}|eh+|euh+|m{2,}|em+|hm+|anu|uh+|um+|err+)[.,!?]*$",
        option = RegexOption.IGNORE_CASE
    )

    private val trailingPunctRegex = Regex("([.,!?;:]+)$")
    private val multiSpaceRegex = Regex("\\s+")
    private val spaceBeforePunctRegex = Regex("\\s+([.,!?;:])")

    fun clean(rawText: String): String {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ""

        val tokens = trimmed.split(multiSpaceRegex)
        val result = ArrayList<String>(tokens.size)
        var lastNormalizedWord = ""

        for (token in tokens) {
            if (token.isBlank()) continue
            if (fillerWordRegex.matches(token)) continue

            val trailingPunct = trailingPunctRegex.find(token)?.value.orEmpty()
            val wordOnly = if (trailingPunct.isNotEmpty()) {
                token.dropLast(trailingPunct.length)
            } else {
                token
            }
            val normalized = wordOnly.lowercase()

            if (normalized.isNotEmpty() && normalized == lastNormalizedWord) {
                // Pertahankan tanda baca jika token duplikat membawa tanda baca akhir
                if (trailingPunct.isNotEmpty() && result.isNotEmpty() && !result.last().endsWith(trailingPunct)) {
                    result[result.lastIndex] = result.last() + trailingPunct
                }
                continue
            }

            result.add(token)
            if (normalized.isNotEmpty()) {
                lastNormalizedWord = normalized
            }
            if (trailingPunct.contains('.') || trailingPunct.contains('!') || trailingPunct.contains('?')) {
                lastNormalizedWord = ""
            }
        }

        if (result.isEmpty()) return ""

        val joined = result.joinToString(" ")
            .replace(spaceBeforePunctRegex, "$1")
            .replace(multiSpaceRegex, " ")
            .trim()

        return capitalizeSentences(joined)
    }

    private fun capitalizeSentences(text: String): String {
        if (text.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var capitalizeNext = true
        for (ch in text) {
            if (capitalizeNext && ch.isLetter()) {
                sb.append(ch.uppercaseChar())
                capitalizeNext = false
            } else {
                sb.append(ch)
                if (ch == '.' || ch == '!' || ch == '?') {
                    capitalizeNext = true
                }
            }
        }
        return sb.toString()
    }
}
