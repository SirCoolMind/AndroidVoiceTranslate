package com.voicetranslate.app.benchmark

object AccuracyMetrics {
    private val PUNCT_AND_SPACE = Regex("[\\s\\p{Punct}.,!?~'\"“”‘’…]+")

    fun normalizeKorean(text: String): String =
        PUNCT_AND_SPACE.replace(text.trim(), "").lowercase()

    /**
     * Computes Character Accuracy % = (1 - CER) * 100 after stripping whitespace & punctuation.
     */
    fun characterAccuracyPercent(expected: String, actual: String): Float {
        val ref = normalizeKorean(expected)
        val hyp = normalizeKorean(actual)
        if (ref.isEmpty()) return if (hyp.isEmpty()) 100f else 0f
        if (hyp.isEmpty()) return 0f

        val dist = levenshtein(ref, hyp)
        val cer = dist.toFloat() / ref.length.toFloat()
        return ((1.0f - cer).coerceIn(0f, 1f)) * 100f
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)

        for (i in 1..m) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..n) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
