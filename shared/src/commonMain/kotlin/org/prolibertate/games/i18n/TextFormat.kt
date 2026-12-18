package org.prolibertate.games.i18n

import kotlin.math.abs

/**
 * `String.format` for code that cannot reach `java.util.Formatter`.
 *
 * Covers what the string files and screens use, which is `%s`, `%d`, `%.1f`,
 * positional forms such as `%2$d` and `%%`, plus the rest of the common
 * subset (`%x`, `%c`, `%b`, `%n`, width and the `-0+ ,` flags) so a new string
 * does not trip over a gap. Output matches the JVM's for the same [language]:
 * French, Spanish and Portuguese write a decimal comma, and `%f` rounds half up
 * on the decimal digits as `Formatter` does.
 */
fun formatText(template: String, args: Array<out Any?>, language: String = "en"): String {
    val out = StringBuilder(template.length + 16)
    var ordinary = 0
    var i = 0
    while (i < template.length) {
        val c = template[i]
        if (c != '%') {
            out.append(c)
            i++
            continue
        }
        val match = SPEC.matchAt(template, i)
            ?: throw IllegalArgumentException("Bad format specifier at $i in \"$template\"")
        i = match.range.last + 1
        val (indexText, flags, widthText, precisionText, conversionText) = match.destructured
        val conversion = conversionText[0]
        val width = widthText.toIntOrNull()
        val precision = precisionText.toIntOrNull()
        when (conversion) {
            '%' -> {
                out.append(pad("%", width, flags))
                continue
            }
            'n' -> {
                out.append('\n')
                continue
            }
        }
        val argIndex = if (indexText.isNotEmpty()) indexText.toInt() - 1 else ordinary++
        if (argIndex !in args.indices) {
            throw IllegalArgumentException("Format specifier '${match.value}' has no argument in \"$template\"")
        }
        val arg = args[argIndex]
        val text = when (conversion.lowercaseChar()) {
            's' -> arg.toString().let { if (precision != null) it.take(precision) else it }
            'b' -> (if (arg is Boolean) arg else arg != null).toString()
            'c' -> when (arg) {
                is Char -> arg.toString()
                is Int -> Char(arg).toString()
                else -> throw IllegalArgumentException("%c needs a Char, not $arg")
            }
            'd' -> signed(integerText(arg), flags, language)
            'x' -> when (arg) {
                is Int -> arg.toUInt().toString(16)
                is Long -> arg.toULong().toString(16)
                is Short -> arg.toUShort().toString(16)
                is Byte -> arg.toUByte().toString(16)
                else -> throw IllegalArgumentException("%x needs an integer, not $arg")
            }
            'f' -> {
                val value = when (arg) {
                    is Double -> arg
                    is Float -> arg.toString().toDouble()
                    else -> throw IllegalArgumentException("%f needs a Double or Float, not $arg")
                }
                signed(fixed(value, precision ?: 6), flags, language, decimal = true)
            }
            else -> throw IllegalArgumentException("Unsupported conversion '$conversion' in \"$template\"")
        }
        val cased = if (conversion.isUpperCase()) text.uppercase() else text
        out.append(pad(cased, width, flags, zeroPadAllowed = conversion.lowercaseChar() in "dxf"))
    }
    return out.toString()
}

/** `%[index$][flags][width][.precision]conversion`. */
private val SPEC = Regex("%(?:(\\d+)\\$)?([-#+ 0,(]*)(\\d+)?(?:\\.(\\d+))?([a-zA-Z%])")

private fun integerText(arg: Any?): String = when (arg) {
    is Int, is Long, is Short, is Byte -> arg.toString()
    else -> throw IllegalArgumentException("%d needs an integer, not $arg")
}

/** Applies the sign flags, grouping and the language's decimal separator to plain digits. */
private fun signed(plain: String, flags: String, language: String, decimal: Boolean = false): String {
    val negative = plain.startsWith('-')
    val digits = plain.removePrefix("-")
    val intPart = digits.substringBefore('.')
    val fraction = if ('.' in digits) digits.substringAfter('.') else null
    val grouped = if (',' in flags) group(intPart, groupingSeparator(language)) else intPart
    val body = buildString {
        append(grouped)
        if (decimal && fraction != null) append(decimalSeparator(language)).append(fraction)
    }
    val sign = when {
        negative -> "-"
        '+' in flags -> "+"
        ' ' in flags -> " "
        else -> ""
    }
    return sign + body
}

private fun group(digits: String, separator: Char): String {
    if (digits.length <= 3) return digits
    val out = StringBuilder()
    val lead = digits.length % 3
    if (lead > 0) out.append(digits, 0, lead)
    var i = lead
    while (i < digits.length) {
        if (out.isNotEmpty()) out.append(separator)
        out.append(digits, i, i + 3)
        i += 3
    }
    return out.toString()
}

private fun primary(language: String) = language.substringBefore('-').substringBefore('_').lowercase()

private fun decimalSeparator(language: String): Char = when (primary(language)) {
    "fr", "es", "pt" -> ','
    else -> '.'
}

private fun groupingSeparator(language: String): Char = when (primary(language)) {
    "fr" -> ' '
    "es", "pt" -> '.'
    else -> ','
}

/** Pads to [width], on the right for `-`, after the sign with zeros for `0`. */
private fun pad(text: String, width: Int?, flags: String, zeroPadAllowed: Boolean = false): String {
    if (width == null || text.length >= width) return text
    val fill = width - text.length
    return when {
        '-' in flags -> text + " ".repeat(fill)
        '0' in flags && zeroPadAllowed -> {
            val signLength = if (text.isNotEmpty() && text[0] in "+- ") 1 else 0
            text.substring(0, signLength) + "0".repeat(fill) + text.substring(signLength)
        }
        else -> " ".repeat(fill) + text
    }
}

/**
 * [value] with [precision] decimal places, rounded half up on its shortest
 * decimal form ("0.15" to one place is "0.2"), as the JVM's `%f` does.
 */
internal fun fixed(value: Double, precision: Int): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "Infinity" else "-Infinity"
    val negative = value < 0.0 || (value == 0.0 && 1.0 / value < 0.0)
    val repr = abs(value).toString()
    val e = repr.indexOfFirst { it == 'E' || it == 'e' }
    val mantissa = if (e < 0) repr else repr.substring(0, e)
    val exponent = if (e < 0) 0 else repr.substring(e + 1).toInt()
    val dot = mantissa.indexOf('.')
    val intPart = if (dot < 0) mantissa else mantissa.substring(0, dot)
    val fracPart = if (dot < 0) "" else mantissa.substring(dot + 1)
    var digits = intPart + fracPart
    var point = intPart.length + exponent
    if (point <= 0) {
        digits = "0".repeat(1 - point) + digits
        point = 1
    }
    val keep = point + precision
    if (digits.length < keep + 1) digits = digits.padEnd(keep + 1, '0')
    val kept = digits.substring(0, keep).toCharArray()
    var carry = digits[keep] >= '5'
    var at = keep - 1
    while (carry && at >= 0) {
        if (kept[at] == '9') {
            kept[at] = '0'
            at--
        } else {
            kept[at] = kept[at] + 1
            carry = false
        }
    }
    var rounded = kept.concatToString()
    if (carry) {
        rounded = "1$rounded"
        point++
    }
    val whole = rounded.substring(0, point).trimStart('0').ifEmpty { "0" }
    val fraction = rounded.substring(point)
    val body = if (precision == 0) whole else "$whole.$fraction"
    return if (negative) "-$body" else body
}
