package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import java.math.BigDecimal;

public record ProductDTO(String id, String name, BigDecimal price, int stock, String category, Long version) {

    public ProductDTO(String id, String name, BigDecimal price, int stock, String category) {
        this(id, name, price, stock, category, null);
    }

    public ProductDTO(Product product) {
        this(
                product.getId(),
                product.getName(),
                product.getPrice(),
                product.getStock(),
                product.getCategory(),
                product.getVersion()
        );
    }
}
