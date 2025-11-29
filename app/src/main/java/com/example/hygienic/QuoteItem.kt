package com.example.hygienic

import java.io.Serializable

data class QuoteItem(
    val id: Int,
    val quoteId: Int,
    val sku: String,
    val quantity: Int
) : Serializable