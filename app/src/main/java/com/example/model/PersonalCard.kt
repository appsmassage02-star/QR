package com.example.model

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
    val officialAppUrl: String = ""
) {
    fun hasRequiredFields(): Boolean =
        fullName.isNotBlank() && primaryPhone.isNotBlank()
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
