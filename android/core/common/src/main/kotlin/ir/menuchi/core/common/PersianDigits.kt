package ir.menuchi.core.common

object PersianDigits {

    private const val ASCII_ZERO = '0'
    private const val PERSIAN_ZERO = '۰'

    fun convert(text: String, persian: Boolean): String {
        if (text.isEmpty()) return text
        val sourceStart = if (persian) ASCII_ZERO else PERSIAN_ZERO
        val targetStart = if (persian) PERSIAN_ZERO else ASCII_ZERO
        val result = StringBuilder(text.length)
        for (char in text) {
            val offset = char - sourceStart
            if (offset in 0..9) {
                result.append(targetStart + offset)
            } else {
                result.append(char)
            }
        }
        return result.toString()
    }
}
