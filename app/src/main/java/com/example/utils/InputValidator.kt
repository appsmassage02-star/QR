package com.example.utils

import android.content.Context
import com.example.R
import com.example.model.PersonalCard
import com.example.model.ValidationErrors

object InputValidator {

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val URL_REGEX = Regex("^https?://[^\\s/$.?#].[^\\s]*$", RegexOption.IGNORE_CASE)

    /**
     * Converts Arabic-Indic and Extended Arabic-Indic numerals to ASCII digits while
     * preserving the exact formatting (+, spaces, hyphens, parentheses, leading zeros).
     */
    fun normalizePhonePreservingFormat(raw: String): String {
        val trimmed = raw.trim()
        val sb = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Trims surrounding blank lines/spaces while keeping intentional multiline formatting.
     * Returns empty string when the note contains only whitespace or newlines.
     */
    fun normalizeNotes(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { it.trimEnd() }
            .dropWhile { it.isBlank() }
            .dropLastWhile { it.isBlank() }
            .joinToString("\n")
            .trim()
    }

    /**
     * Validates a phone number without altering its local/international prefix or digits.
     * Allows digits, optional leading '+', spaces, hyphens, and parentheses.
     * Total digit count must be between 7 and 15 digits.
     */
    fun isValidPhoneNumber(phone: String): Boolean {
        val normalized = normalizePhonePreservingFormat(phone)
        if (normalized.isEmpty()) return false

        for ((index, ch) in normalized.withIndex()) {
            val allowed = when {
                ch == '+' -> index == 0
                ch.isDigit() -> true
                ch == ' ' || ch == '-' || ch == '(' || ch == ')' -> true
                else -> false
            }
            if (!allowed) return false
        }

        val digitCount = normalized.count { it.isDigit() }
        return digitCount in 7..15
    }

    fun isValidEmail(email: String): Boolean {
        val trimmed = email.trim()
        return trimmed.isEmpty() || EMAIL_REGEX.matches(trimmed)
    }

    fun isValidUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.isEmpty() || URL_REGEX.matches(trimmed)
    }

    fun validate(card: PersonalCard, context: Context): ValidationErrors {
        val name = card.fullName.trim()
        val fullNameError = when {
            name.isEmpty() -> context.getString(R.string.error_name_required)
            name.length < 2 -> context.getString(R.string.error_name_too_short)
            else -> null
        }

        val primaryPhone = card.primaryPhone.trim()
        val primaryPhoneError = when {
            primaryPhone.isEmpty() -> context.getString(R.string.error_phone_required)
            !isValidPhoneNumber(primaryPhone) -> context.getString(R.string.error_phone_invalid)
            else -> null
        }

        val secondaryPhone = card.secondaryPhone.trim()
        val secondaryPhoneError = if (secondaryPhone.isNotEmpty() && !isValidPhoneNumber(secondaryPhone)) {
            context.getString(R.string.error_secondary_phone_invalid)
        } else {
            null
        }

        val emailError = if (!isValidEmail(card.email)) {
            context.getString(R.string.error_email_invalid)
        } else {
            null
        }

        val websiteError = if (!isValidUrl(card.website)) {
            context.getString(R.string.error_url_invalid)
        } else {
            null
        }

        val whatsappUrlError = if (!isValidUrl(card.whatsappUrl)) {
            context.getString(R.string.error_url_invalid)
        } else {
            null
        }

        val officialAppUrlError = if (!isValidUrl(card.officialAppUrl)) {
            context.getString(R.string.error_url_invalid)
        } else {
            null
        }

        return ValidationErrors(
            fullNameError = fullNameError,
            primaryPhoneError = primaryPhoneError,
            secondaryPhoneError = secondaryPhoneError,
            emailError = emailError,
            websiteError = websiteError,
            whatsappUrlError = whatsappUrlError,
            officialAppUrlError = officialAppUrlError
        )
    }

    fun sanitizeCardForStorage(card: PersonalCard): PersonalCard {
        return PersonalCard(
            fullName = card.fullName.trim(),
            primaryPhone = normalizePhonePreservingFormat(card.primaryPhone),
            city = card.city.trim(),
            streetAddress = card.streetAddress.trim(),
            secondaryPhone = normalizePhonePreservingFormat(card.secondaryPhone),
            email = card.email.trim(),
            jobTitle = card.jobTitle.trim(),
            company = card.company.trim(),
            website = card.website.trim(),
            whatsappUrl = card.whatsappUrl.trim(),
            officialAppUrl = card.officialAppUrl.trim(),
            notes = normalizeNotes(card.notes),
            notesPosition = card.notesPosition
        )
    }
}
