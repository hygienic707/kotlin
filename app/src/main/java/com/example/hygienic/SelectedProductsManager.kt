package com.example.hygienic

object SelectedProductsManager {
    val selectedProducts = mutableListOf<Product>()

    fun addProduct(product: Product) {
        if (selectedProducts.none { it.sku == product.sku }) {
            selectedProducts.add(product)
        }
    }

    fun removeProduct(product: Product) {
        selectedProducts.removeAll { it.sku == product.sku }
    }

    fun clear() {
        selectedProducts.clear()
    }

    fun getAll(): List<Product> = selectedProducts
}
