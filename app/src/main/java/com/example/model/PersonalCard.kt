package com.example.model

enum class NotesPosition {
    ABOVE_QR,
    BELOW_QR;

    companion object {
        fun fromStorage(raw: String?): NotesPosition {
            return entries.firstOrNull { it.name == raw } ?: BELOW_QR
        }
    }
}

data class PersonalCard(
    val fullName: String = "",
    val primaryPhone: String = "",
    val city: String = "",
    val streetAddress: String = "",
    val secondaryPhone: String = "",
    val email: String = "",
    val jobTitle: String = "",
    val company: String = "",
    val website: String = "",
    val whatsappUrl: String = "",
    val officialAppUrl: String = "",
    val notes: String = "",
    val notesPosition: NotesPosition = NotesPosition.BELOW_QR
) {
    fun hasRequiredFields(): Boolean =
        fullName.isNotBlank() && primaryPhone.isNotBlank()

    fun normalizedNotes(): String {
        if (notes.isBlank()) return ""
        return notes
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { it.trimEnd() }
            .dropWhile { it.isBlank() }
            .dropLastWhile { it.isBlank() }
            .joinToString("\n")
            .trim()
    }
}

data class ValidationErrors(
    val fullNameError: String? = null,
    val primaryPhoneError: String? = null,
    val secondaryPhoneError: String? = null,
    val emailError: String? = null,
    val websiteError: String? = null,
    val whatsappUrlError: String? = null,
    val officialAppUrlError: String? = null
) {
    val hasErrors: Boolean
        get() = fullNameError != null ||
            primaryPhoneError != null ||
            secondaryPhoneError != null ||
            emailError != null ||
            websiteError != null ||
            whatsappUrlError != null ||
            officialAppUrlError != null
}
