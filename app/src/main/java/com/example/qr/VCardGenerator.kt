package com.example.qr

import com.example.model.PersonalCard
import com.example.utils.InputValidator

/**
 * Generates standard vCard 3.0 (RFC 2426) payload directly from user inputs
 * using UTF-8 characters and omitting blank optional fields.
 */
object VCardGenerator {

    private const val CRLF = "\r\n"

    fun generate(card: PersonalCard): String {
        val clean = InputValidator.sanitizeCardForStorage(card)
        val lines = mutableListOf<String>()

        lines += "BEGIN:VCARD"
        lines += "VERSION:3.0"

        // Structured N property (Family;Given;Additional;Prefix;Suffix) + FN
        val fullName = clean.fullName
        lines += "N:${formatStructuredName(fullName)}"
        lines += "FN:${escapeText(fullName)}"

        // Primary phone (preserving exact local/international format)
        if (clean.primaryPhone.isNotEmpty()) {
            lines += "TEL;TYPE=CELL:${clean.primaryPhone}"
        }

        // Secondary phone if provided
        if (clean.secondaryPhone.isNotEmpty()) {
            lines += "TEL;TYPE=VOICE:${clean.secondaryPhone}"
        }

        // Address only if city or streetAddress is non-empty
        if (clean.streetAddress.isNotEmpty() || clean.city.isNotEmpty()) {
            // ADR format: PO Box;Extended;Street;Locality(City);Region;PostalCode;Country
            val streetEscaped = escapeText(clean.streetAddress)
            val cityEscaped = escapeText(clean.city)
            lines += "ADR;TYPE=HOME:;;$streetEscaped;$cityEscaped;;;"
        }

        if (clean.email.isNotEmpty()) {
            lines += "EMAIL:${escapeText(clean.email)}"
        }

        if (clean.company.isNotEmpty()) {
            lines += "ORG:${escapeText(clean.company)}"
        }

        if (clean.jobTitle.isNotEmpty()) {
            lines += "TITLE:${escapeText(clean.jobTitle)}"
        }

        if (clean.website.isNotEmpty()) {
            lines += "URL:${escapeUrl(clean.website)}"
        }

        if (clean.whatsappUrl.isNotEmpty()) {
            lines += "URL;TYPE=WhatsApp:${escapeUrl(clean.whatsappUrl)}"
        }

        if (clean.officialAppUrl.isNotEmpty()) {
            lines += "URL;TYPE=App:${escapeUrl(clean.officialAppUrl)}"
        }

        lines += "END:VCARD"
        return lines.joinToString(separator = CRLF)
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
