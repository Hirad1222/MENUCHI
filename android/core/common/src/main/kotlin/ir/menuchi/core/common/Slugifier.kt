package ir.menuchi.core.common

import java.text.Normalizer

object Slugifier {

    fun slugify(name: String): String {
        val decomposed = Normalizer.normalize(name, Normalizer.Form.NFD)
        val builder = StringBuilder(decomposed.length)
        var pendingDash = false
        for (char in decomposed) {
            when {
                char in 'a'..'z' -> {
                    builder.append(char)
                    pendingDash = false
                }
                char in 'A'..'Z' -> {
                    builder.append(char.lowercaseChar())
                    pendingDash = false
                }
                char in '0'..'9' -> {
                    builder.append(char)
                    pendingDash = false
                }
                char.isWhitespace() || char == '-' || char == '_' -> {
                    if (builder.isNotEmpty() && !pendingDash) {
                        builder.append('-')
                        pendingDash = true
                    }
                }
                else -> {
                    // Diacritics, punctuation and non-ASCII letters are stripped so the
                    // slug stays a lowercase ASCII [a-z0-9-] string.
                }
            }
        }
        val slug = builder.toString().trimEnd('-')
        return if (slug.isEmpty()) "menu-" + System.currentTimeMillis() else slug
    }
}
