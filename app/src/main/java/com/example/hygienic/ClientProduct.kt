package com.example.hygienic

data class ClientProduct(
    val id: Int,
    val clientId: Int,
    val sku: String,
    val quantity: Int,
    val isFavorite: Boolean // חדש
)
