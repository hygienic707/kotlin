package com.example.hygienic

data class Product(
    val sku: String,
    val supplier: String,
    val category: String,
    val name: String,
    val description: String,
    val additionalDescription: String,
    val unitType: String,
    val ourPrice: Double,
    val clientApprovedPrice: Double
)