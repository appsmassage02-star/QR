package com.example

import com.example.model.PersonalCard
import com.example.qr.VCardGenerator
import com.example.utils.InputValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VCardAndQrTest {

    @Test
    fun `create minimal card with name and phone only omits blank fields`() {
        val card = PersonalCard(
            fullName = "أحمد حسن",
            primaryPhone = "01012345678"
        )

        val vcard = VCardGenerator.generate(card)
        val lines = vcard.split("\r\n")

        assertEquals("BEGIN:VCARD", lines.first())
        assertEquals("VERSION:3.0", lines[1])
        assertEquals("END:VCARD", lines.last())
        assertTrue(lines.contains("N:حسن;أحمد;;;"))
        assertTrue(lines.contains("FN:أحمد حسن"))
        assertTrue(lines.contains("TEL;TYPE=CELL:01012345678"))
        assertFalse(vcard.contains("ADR;"))
        assertFalse(vcard.contains("EMAIL:"))
        assertFalse(vcard.contains("ORG:"))
        assertFalse(vcard.contains("TITLE:"))
        assertFalse(vcard.contains("URL"))
    }

    @Test
    fun `create full card with all optional fields includes every entered field`() {
        val card = PersonalCard(
            fullName = "محمد أحمد علي",
            primaryPhone = "+201012345678",
            city = "سوهاج",
            streetAddress = "شارع الجمهورية 15",
            secondaryPhone = "01122334455",
            email = "mohamed@example.com",
            jobTitle = "مهندس برمجيات",
            company = "شركة النيل للتقنية",
            website = "https://example.com",
            whatsappUrl = "https://wa.me/201012345678",
            officialAppUrl = "https://play.google.com/store/apps/details?id=com.example.app"
        )

        val vcard = VCardGenerator.generate(card)

        assertTrue(vcard.contains("N:علي;محمد;أحمد;;"))
        assertTrue(vcard.contains("FN:محمد أحمد علي"))
        assertTrue(vcard.contains("TEL;TYPE=CELL:+201012345678"))
        assertTrue(vcard.contains("TEL;TYPE=VOICE:01122334455"))
        assertTrue(vcard.contains("ADR;TYPE=HOME:;;شارع الجمهورية 15;سوهاج;;;"))
        assertTrue(vcard.contains("EMAIL:mohamed@example.com"))
        assertTrue(vcard.contains("ORG:شركة النيل للتقنية"))
        assertTrue(vcard.contains("TITLE:مهندس برمجيات"))
        assertTrue(vcard.contains("URL:https://example.com"))
        assertTrue(vcard.contains("URL;TYPE=WhatsApp:https://wa.me/201012345678"))
        assertTrue(vcard.contains("URL;TYPE=App:https://play.google.com/store/apps/details?id=com.example.app"))
    }

    @Test
    fun `preserves Egyptian local and international phone formats without corruption`() {
        assertTrue(InputValidator.isValidPhoneNumber("01012345678"))
        assertTrue(InputValidator.isValidPhoneNumber("+201012345678"))
        assertTrue(InputValidator.isValidPhoneNumber("+20 101 234 5678"))
        assertTrue(InputValidator.isValidPhoneNumber("٠١٠١٢٣٤٥٦٧٨"))

        assertEquals("01012345678", InputValidator.normalizePhonePreservingFormat(" 01012345678 "))
        assertEquals("+201012345678", InputValidator.normalizePhonePreservingFormat("+201012345678"))
        assertEquals("01012345678", InputValidator.normalizePhonePreservingFormat("٠١٠١٢٣٤٥٦٧٨"))

        assertFalse(InputValidator.isValidPhoneNumber("123"))
        assertFalse(InputValidator.isValidPhoneNumber("abc1234567"))
        assertFalse(InputValidator.isValidPhoneNumber("010+12345678"))
    }

    @Test
    fun `escapes semicolons commas backslashes and newlines according to vCard 3_0`() {
        val card = PersonalCard(
            fullName = "سارة, محمود; علي",
            primaryPhone = "01234567890",
            company = "شركة أ; ب, ج",
            streetAddress = "مبنى 5\nالدور الثاني"
        )

        val vcard = VCardGenerator.generate(card)

        assertTrue(vcard.contains("FN:سارة\\, محمود\\; علي"))
        assertTrue(vcard.contains("ORG:شركة أ\\; ب\\, ج"))
        assertTrue(vcard.contains("ADR;TYPE=HOME:;;مبنى 5\\nالدور الثاني;;;;"))
    }
}
