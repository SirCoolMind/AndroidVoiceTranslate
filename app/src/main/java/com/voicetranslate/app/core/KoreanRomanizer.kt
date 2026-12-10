package com.voicetranslate.app.core

object KoreanRomanizer {

    private const val HANGUL_BASE = 0xAC00
    private const val HANGUL_END = 0xD7A3
    private const val MEDIAL_COUNT = 21
    private const val FINAL_COUNT = 28

    // 19 initial consonants (초성)
    private val INITIALS = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp",
        "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"
    )

    // 21 medial vowels (중성)
    private val MEDIALS = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye",
        "o", "wa", "wae", "oe", "yo", "u", "wo", "we",
        "wi", "yu", "eu", "ui", "i"
    )

    // 28 final consonants (종성)
    private val FINALS = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t",
        "l", "k", "m", "p", "l", "l", "p", "l",
        "m", "p", "p", "t", "t", "ng", "t", "t",
        "k", "t", "p", ""
    )

    // Map single final consonant index -> initial consonant index for spoken liaison before ㅇ(11)
    private val LIAISON_MAP = mapOf(
        1 to 0,   // ㄱ
        2 to 1,   // ㄲ
        4 to 2,   // ㄴ
        7 to 3,   // ㄷ
        8 to 5,   // ㄹ
        16 to 6,  // ㅁ
        17 to 7,  // ㅂ
        19 to 9,  // ㅅ
        20 to 10, // ㅆ
        22 to 12, // ㅈ
        23 to 14, // ㅊ
        24 to 15, // ㅋ
        25 to 16, // ㅌ
        26 to 17  // ㅍ
    )

    fun containsHangul(text: String): Boolean =
        text.any { it.code in HANGUL_BASE..HANGUL_END }

    fun romanize(text: String): String {
        if (text.isEmpty()) return ""

        data class Syllable(var initial: Int, val medial: Int, var finalC: Int)

        val out = StringBuilder(text.length * 2)
        val run = mutableListOf<Syllable>()

        fun flushRun() {
            if (run.isEmpty()) return
            // Apply spoken liaison (연음): C_final + ㅇ_initial -> move C to next onset
            for (i in 0 until run.size - 1) {
                val curr = run[i]
                val next = run[i + 1]
                if (next.initial == 11) { // silent ㅇ
                    val movedInitial = LIAISON_MAP[curr.finalC]
                    if (movedInitial != null) {
                        curr.finalC = 0
                        next.initial = movedInitial
                    } else if (curr.finalC == 27) { // silent ㅎ before vowel
                        curr.finalC = 0
                    }
                }
            }

            for (i in run.indices) {
                val syl = run[i]
                val prevFinal = if (i > 0) run[i - 1].finalC else 0
                val onset = if (syl.initial == 5 && prevFinal == 8) {
                    "l" // ㄹ + ㄹ -> ll
                } else {
                    INITIALS[syl.initial]
                }
                out.append(onset)
                out.append(MEDIALS[syl.medial])
                out.append(FINALS[syl.finalC])
            }
            run.clear()
        }

        for (ch in text) {
            val code = ch.code
            if (code in HANGUL_BASE..HANGUL_END) {
                val idx = code - HANGUL_BASE
                val initial = idx / (MEDIAL_COUNT * FINAL_COUNT)
                val medial = (idx % (MEDIAL_COUNT * FINAL_COUNT)) / FINAL_COUNT
                val finalC = idx % FINAL_COUNT
                run.add(Syllable(initial, medial, finalC))
            } else {
                flushRun()
                out.append(ch)
            }
        }
        flushRun()

        return out.toString().replace(Regex(" {2,}"), " ").trim()
    }
}
