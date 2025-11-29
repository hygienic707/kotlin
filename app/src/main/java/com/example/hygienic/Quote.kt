package com.example.hygienic

import java.io.Serializable

data class Quote(
    val id: Int,
    val clientId: Int,
    val creationDate: String,
    val sentDate: String?,
    val status: String
) : Serializable