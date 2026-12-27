package bg.parking.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatesTest {
    @Test fun twentyEightProvinces() {
        assertEquals(28, Plates.REGIONS.values.toSet().size)
        assertEquals(30, Plates.REGIONS.size) // Sofia City has C, CA and CB
    }

    @Test fun regionCodesUseOnlyAllowedLetters() {
        Plates.REGIONS.keys.forEach { code -> assertTrue(code, code.all { it in Plates.LETTERS }) }
    }

    @Test fun validPlates() {
        assertTrue(Plates.isValid("CB1234AB"))
        assertTrue(Plates.isValid("C1234AB"))
        assertTrue(Plates.isValid("B2682XA"))
        assertTrue(Plates.isValid("PB0001TX"))
        assertEquals(PlateCheck.Valid("Sofia City"), Plates.check("CA1234MH"))
        assertEquals(PlateCheck.Valid("Plovdiv"), Plates.check("PB1234AB"))
    }

    @Test fun invalidPlates() {
        assertFalse(Plates.isValid("CB123AB"))    // 3 digits
        assertFalse(Plates.isValid("CB1234A"))    // 1 letter
        assertFalse(Plates.isValid("CB1234ABC"))  // 3 letters
        assertFalse(Plates.isValid("ZZ1234AB"))   // unknown region
        assertFalse(Plates.isValid("CB1234AD"))   // D is not allowed
        assertFalse(Plates.isValid("AB1234AB"))   // AB is not a region
        assertFalse(Plates.isValid("1234AB"))
    }

    @Test fun checkMessages() {
        assertEquals(PlateCheck.Empty, Plates.check(""))
        assertEquals(PlateCheck.Invalid("Letter D is not used on Bulgarian plates"), Plates.check("CD1234AB"))
        assertEquals(PlateCheck.Invalid("Unknown region code AB"), Plates.check("AB1234AB"))
        assertEquals(PlateCheck.Invalid("Start with the region code, e.g. CB"), Plates.check("1234AB"))
        assertTrue(Plates.check("CB12") is PlateCheck.Invalid)
    }

    @Test fun normalizeConvertsCyrillicAndDropsSymbols() {
        assertEquals("CB1234AB", Plates.normalize("\u0441\u0432 1234 \u0430\u0432")) // lower-case Cyrillic
        assertEquals("CB1234AB", Plates.normalize("cb-1234-ab"))
        assertEquals("PB1234TX", Plates.normalize("\u0420\u0412 1234 \u0422\u0425"))
        assertEquals("CB1234AB", Plates.normalize("CB1234AB99")) // max 8 characters
    }

    @Test fun otherCyrillicLettersAreRejected() {
        val plate = Plates.normalize("\u0421\u0411 1234 AB") // Cyrillic BE has no Latin look-alike
        assertTrue(Plates.check(plate) is PlateCheck.Invalid)
    }
}
