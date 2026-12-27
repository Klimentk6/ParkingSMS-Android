package bg.parking.sms

import java.util.Locale

/** Result of checking a license plate. */
sealed interface PlateCheck {
    data object Empty : PlateCheck
    data class Valid(val region: String) : PlateCheck
    data class Invalid(val message: String) : PlateCheck
}

/**
 * Bulgarian license plates: region code (1-2 letters) + 4 digits + 2 letters, e.g. CB1234AB.
 *
 * Only the 12 letters that look the same in the Latin and Cyrillic alphabets are used.
 * Cyrillic input is converted to Latin, because the SMS must contain Latin letters.
 */
object Plates {
    const val LETTERS = "ABEKMHOPCTYX"

    /** Region code -> province. Sofia city has three codes. */
    val REGIONS: Map<String, String> = linkedMapOf(
        "E" to "Blagoevgrad",
        "A" to "Burgas",
        "B" to "Varna",
        "BT" to "Veliko Tarnovo",
        "BH" to "Vidin",
        "BP" to "Vratsa",
        "EB" to "Gabrovo",
        "TX" to "Dobrich",
        "K" to "Kardzhali",
        "KH" to "Kyustendil",
        "OB" to "Lovech",
        "M" to "Montana",
        "PA" to "Pazardzhik",
        "PK" to "Pernik",
        "EH" to "Pleven",
        "PB" to "Plovdiv",
        "PP" to "Razgrad",
        "P" to "Ruse",
        "CC" to "Silistra",
        "CH" to "Sliven",
        "CM" to "Smolyan",
        "C" to "Sofia City",
        "CA" to "Sofia City",
        "CB" to "Sofia City",
        "CO" to "Sofia Province",
        "CT" to "Stara Zagora",
        "T" to "Targovishte",
        "X" to "Haskovo",
        "H" to "Shumen",
        "Y" to "Yambol",
    )

    /** Cyrillic capitals that look like the allowed Latin letters (written as escapes). */
    private val CYRILLIC_TO_LATIN = mapOf(
        '\u0410' to 'A', '\u0412' to 'B', '\u0415' to 'E', '\u041A' to 'K',
        '\u041C' to 'M', '\u041D' to 'H', '\u041E' to 'O', '\u0420' to 'P',
        '\u0421' to 'C', '\u0422' to 'T', '\u0423' to 'Y', '\u0425' to 'X',
    )

    private const val MAX_LENGTH = 8

    private val PATTERN = Regex(
        "^(" + REGIONS.keys.sortedByDescending { it.length }.joinToString("|") + ")\\d{4}[$LETTERS]{2}$"
    )

    /** Upper-cases, converts Cyrillic look-alikes to Latin and drops spaces and symbols. */
    fun normalize(input: String): String =
        input.uppercase(Locale.ROOT)
            .map { CYRILLIC_TO_LATIN[it] ?: it }
            .filter { it in 'A'..'Z' || it in '0'..'9' || it in '\u0400'..'\u04FF' }
            .joinToString("")
            .take(MAX_LENGTH)

    fun isValid(plate: String) = PATTERN.matches(plate)

    fun check(plate: String): PlateCheck {
        if (plate.isEmpty()) return PlateCheck.Empty
        plate.firstOrNull { it.isLetter() && it !in LETTERS }?.let {
            return PlateCheck.Invalid(
                if (it in 'A'..'Z') "Letter $it is not used on Bulgarian plates"
                else "Use only letters that exist in both alphabets: ${LETTERS.toList().joinToString(" ")}"
            )
        }
        val region = plate.takeWhile { it.isLetter() }
        if (region.isEmpty()) return PlateCheck.Invalid("Start with the region code, e.g. CB")
        if (region !in REGIONS) return PlateCheck.Invalid("Unknown region code $region")
        if (!isValid(plate)) return PlateCheck.Invalid("Region code + 4 digits + 2 letters, e.g. ${region}1234AB")
        return PlateCheck.Valid(REGIONS.getValue(region))
    }
}
