package com.example

import com.example.model.NotesPosition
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
    fun `create full card with all optional fields includes every entered field and excludes notes`() {
        val secretNote = "يمكنك الاتصال بي في أوقات العمل الرسمية."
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
            officialAppUrl = "https://play.google.com/store/apps/details?id=com.example.app",
            notes = secretNote,
            notesPosition = NotesPosition.ABOVE_QR
        )

        val vcard = VCardGenerator.generate(card)
        // Unfold RFC 2426 lines for content assertions
        val unfolded = vcard.replace("\r\n ", "")

        assertTrue(unfolded.contains("N:علي;محمد;أحمد;;"))
        assertTrue(unfolded.contains("FN:محمد أحمد علي"))
        assertTrue(unfolded.contains("TEL;TYPE=CELL:+201012345678"))
        assertTrue(unfolded.contains("TEL;TYPE=VOICE:01122334455"))
        assertTrue(unfolded.contains("ADR;TYPE=HOME:;;شارع الجمهورية 15;سوهاج;;;"))
        assertTrue(unfolded.contains("EMAIL:mohamed@example.com"))
        assertTrue(unfolded.contains("ORG:شركة النيل للتقنية"))
        assertTrue(unfolded.contains("TITLE:مهندس برمجيات"))
        assertTrue(unfolded.contains("URL:https://example.com"))
        assertTrue(unfolded.contains("URL;TYPE=WhatsApp:https://wa.me/201012345678"))
        assertTrue(unfolded.contains("URL;TYPE=App:https://play.google.com/store/apps/details?id=com.example.app"))
        assertFalse("Notes must NEVER appear in vCard", unfolded.contains(secretNote))
        assertFalse("NOTE property must NEVER appear in vCard", unfolded.contains("NOTE:"))
        assertFalse(unfolded.contains("ABOVE_QR"))
    }

    @Test
    fun `long Arabic names and URLs fold safely at UTF-8 boundaries within 75 octets`() {
        val longArabicName = "عبد الرحمن بن محمد بن عبد الله بن أحمد المنصوري السوهاجي المصري"
        val card = PersonalCard(
            fullName = longArabicName,
            primaryPhone = "01012345678",
            website = "https://example.com/very/long/path/to/personal/profile/page/with/many/segments"
        )

        val vcard = VCardGenerator.generate(card)
        val rawLines = vcard.split("\r\n")

        // Every folded line must be <= 75 UTF-8 octets
        for (line in rawLines) {
            assertTrue(
                "Line exceeded 75 UTF-8 octets (${line.toByteArray(Charsets.UTF_8).size}): $line",
                line.toByteArray(Charsets.UTF_8).size <= 75
            )
        }

        // Unfolding reconstructs exact Arabic string with zero replacement characters (U+FFFD)
        val unfolded = vcard.replace("\r\n ", "")
        assertFalse(unfolded.contains('\uFFFD'))
        assertTrue(unfolded.contains("FN:$longArabicName"))
        assertTrue(unfolded.contains("URL:https://example.com/very/long/path/to/personal/profile/page/with/many/segments"))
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
        val unfolded = vcard.replace("\r\n ", "")

        assertTrue(unfolded.contains("FN:سارة\\, محمود\\; علي"))
        assertTrue(unfolded.contains("ORG:شركة أ\\; ب\\, ج"))
        assertTrue(unfolded.contains("ADR;TYPE=HOME:;;مبنى 5\\nالدور الثاني;;;;"))
    }

    @Test
    fun `normalizeNotes handles whitespace blank lines and preserves multiline Arabic notes`() {
        assertEquals("", InputValidator.normalizeNotes("   \n  \n\t "))
        assertEquals(
            "السطر الأول\nالسطر الثاني",
            InputValidator.normalizeNotes("\n  السطر الأول  \nالسطر الثاني\n\n")
        )
    }
}
