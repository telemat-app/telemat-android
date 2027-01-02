/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import java.text.Normalizer

/*
 * How alike two names are, to find the chats with the same person: messengers have them in another order, without the
 * surname, or in another alphabet. The same as the web's personMatch.ts.
 */

// Names written in Cyrillic, as they're mostly written in Latin letters.
private val CYRILLIC = mapOf(
    'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'ґ' to "g", 'д' to "d", 'е' to "e", 'є' to "ie", 'ё' to "e", 'ж' to "zh", 'з' to "z",
    'и' to "i", 'і' to "i", 'ї' to "i", 'й' to "i", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
    'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "i",
    'ь' to "", 'э' to "e", 'ю' to "iu", 'я' to "ia",
)
private val MARKS = Regex("\\p{M}|['’]")
private val REPEATED = Regex("(\\p{L})\\1+")
private val WORD = Regex("[\\p{L}\\p{N}]+")

/** A name's words in plain Latin letters, where spellings like Sofiya, Sofiia and Софія are the same. */
internal fun nameWords(name: String): List<String> {
    // Before the accents go, as й and ї are и and і with one.
    val latin = name.lowercase().map { CYRILLIC[it] ?: it.toString() }.joinToString("")
    val plain = Normalizer.normalize(latin, Normalizer.Form.NFD)
        .replace(MARKS, "")
        .replace("kh", "h")
        .replace('y', 'i')
        .replace('j', 'i')
        .replace('w', 'v')
        .replace(REPEATED, "$1")
    return WORD.findAll(plain).map { it.value }.toList()
}

/** 3 for the same name, 2 when one has all of the other's, 1 when they share a name, 0 for different people. */
fun likeness(a: String, b: String): Int {
    val (short, long) = listOf(a, b).map { name -> nameWords(name).filter { it.isName() } }.sortedBy { it.size }
    if (short.isEmpty()) return 0
    val shared = short.filter { word -> long.any { isSameWord(word, it) } }
    return when {
        shared.size == short.size -> if (short.size == long.size) 3 else 2
        shared.any { it.length > 2 } -> 1
        else -> 0
    }
}

/** Whether the name has what's searched for, in any alphabet. */
fun isNameFound(name: String, query: String): Boolean {
    val plainQuery = nameWords(query).joinToString(" ")
    return name.contains(query.trim(), ignoreCase = true) || plainQuery.isNotEmpty() && plainQuery in nameWords(name).joinToString(" ")
}

// Phone numbers and initials say nothing about who it is.
private fun String.isName() = length > 1 && any { it.isLetter() }

private fun isSameWord(a: String, b: String): Boolean {
    if (a == b) return true
    val (short, long) = listOf(a, b).sortedBy { it.length }
    return short.length >= 4 && (long.startsWith(short) || short.length > 4 && isOneLetterOff(short, long))
}

private fun isOneLetterOff(short: String, long: String): Boolean {
    if (long.length - short.length > 1) return false
    val at = short.commonPrefixWith(long).length
    return short.drop(at + if (short.length == long.length) 1 else 0) == long.drop(at + 1)
}
