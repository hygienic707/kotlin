package com.example.hygienic

import java.io.Serializable

data class Client(
    val id: Int = 0,
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    val serialNumber: String? = null
) : Serializable
