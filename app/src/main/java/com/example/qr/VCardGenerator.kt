package com.example.qr

import com.example.model.PersonalCard
import com.example.utils.InputValidator

/**
 * Generates standard vCard 3.0 (RFC 2426) payload directly from user contact fields
 * using UTF-8 characters, omitting blank optional fields, and folding long lines at
 * UTF-8 code-point boundaries without ever including personal card display notes.
 */
object VCardGenerator {

    private const val CRLF = "\r\n"
    private const val MAX_LINE_OCTETS = 75

    fun generate(card: PersonalCard): String {
        val clean = InputValidator.sanitizeCardForStorage(card)
        val lines = mutableListOf<String>()

        lines += "BEGIN:VCARD"
        lines += "VERSION:3.0"

        // Structured N property (Family;Given;Additional;Prefix;Suffix) + FN
        val fullName = clean.fullName
        lines += foldLineUtf8("N:${formatStructuredName(fullName)}")
        lines += foldLineUtf8("FN:${escapeText(fullName)}")

        // Primary phone (preserving exact local/international format)
        if (clean.primaryPhone.isNotEmpty()) {
            lines += foldLineUtf8("TEL;TYPE=CELL:${clean.primaryPhone}")
        }

        // Secondary phone if provided
        if (clean.secondaryPhone.isNotEmpty()) {
            lines += foldLineUtf8("TEL;TYPE=VOICE:${clean.secondaryPhone}")
        }

        // Address only if city or streetAddress is non-empty
        if (clean.streetAddress.isNotEmpty() || clean.city.isNotEmpty()) {
            // ADR format: PO Box;Extended;Street;Locality(City);Region;PostalCode;Country
            val streetEscaped = escapeText(clean.streetAddress)
            val cityEscaped = escapeText(clean.city)
            lines += foldLineUtf8("ADR;TYPE=HOME:;;$streetEscaped;$cityEscaped;;;")
        }

        if (clean.email.isNotEmpty()) {
            lines += foldLineUtf8("EMAIL:${escapeText(clean.email)}")
        }

        if (clean.company.isNotEmpty()) {
            lines += foldLineUtf8("ORG:${escapeText(clean.company)}")
        }

        if (clean.jobTitle.isNotEmpty()) {
            lines += foldLineUtf8("TITLE:${escapeText(clean.jobTitle)}")
        }

        if (clean.website.isNotEmpty()) {
            lines += foldLineUtf8("URL:${escapeUrl(clean.website)}")
        }

        if (clean.whatsappUrl.isNotEmpty()) {
            lines += foldLineUtf8("URL;TYPE=WhatsApp:${escapeUrl(clean.whatsappUrl)}")
        }

        if (clean.officialAppUrl.isNotEmpty()) {
            lines += foldLineUtf8("URL;TYPE=App:${escapeUrl(clean.officialAppUrl)}")
        }

        // Note: card.notes and card.notesPosition are intentionally NEVER included in vCard.
        lines += "END:VCARD"
        return lines.joinToString(separator = CRLF)
    }

    /**
     * Folds a content line per RFC 2426 Section 2.6 (max 75 UTF-8 octets per line,
     * folded with CRLF + single SPACE) while never splitting multi-byte UTF-8 code points
     * or UTF-16 surrogate pairs.
     */
    internal fun foldLineUtf8(line: String, maxOctets: Int = MAX_LINE_OCTETS): String {
        val rawBytes = line.toByteArray(Charsets.UTF_8)
        if (rawBytes.size <= maxOctets) return line

        val result = StringBuilder(line.length + 16)
        var currentLineBytes = 0
        var index = 0

        while (index < line.length) {
            val codePoint = line.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            val chunk = line.substring(index, index + charCount)
            val chunkBytes = chunk.toByteArray(Charsets.UTF_8).size

            if (currentLineBytes > 0 && currentLineBytes + chunkBytes > maxOctets) {
                result.append(CRLF).append(' ')
                // The leading space counts as 1 octet on the continuation line
                currentLineBytes = 1
            }

            result.append(chunk)
            currentLineBytes += chunkBytes
            index += charCount
        }

        return result.toString()
    }

    /**
     * Formats the vCard N field:
     * - Single token name -> "Name;;;;"
     * - Two or more tokens -> "LastName;FirstName;MiddleNames;;"
     */
    internal fun formatStructuredName(fullName: String): String {
        val parts = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> ";;;;"
            parts.size == 1 -> "${escapeText(parts[0])};;;;"
            parts.size == 2 -> "${escapeText(parts[1])};${escapeText(parts[0])};;;"
            else -> {
                val given = escapeText(parts.first())
                val family = escapeText(parts.last())
                val middle = escapeText(parts.subList(1, parts.size - 1).joinToString(" "))
                "$family;$given;$middle;;"
            }
        }
    }

    /**
     * Escapes RFC 2426 text special characters: backslash, comma, semicolon, and newlines.
     */
    fun escapeText(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace("\r", "\\n")
            .replace(";", "\\;")
            .replace(",", "\\,")
    }

    /**
     * Strips line breaks and escapes semicolons/commas inside URL values without
     * escaping the protocol colon or slashes.
     */
    fun escapeUrl(url: String): String {
        return url.trim()
            .replace("\r", "")
            .replace("\n", "")
            .replace(";", "\\;")
            .replace(",", "\\,")
    }
}
