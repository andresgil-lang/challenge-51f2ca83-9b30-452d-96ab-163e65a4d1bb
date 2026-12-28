package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import com.example.productmanagement.domain.exception.DuplicateProductNameException;
import com.example.productmanagement.domain.exception.InvalidProductException;
import com.example.productmanagement.domain.exception.ProductNotFoundException;
import com.example.productmanagement.infrastructure.ProductRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public List<ProductDTO> getAllProducts() {
        return productRepository.findAll()
                .stream()
                .map(ProductDTO::new)
                .toList();
    }

    public ProductDTO getProductById(String id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        return new ProductDTO(product);
    }

    public ProductDTO createProduct(ProductDTO productDTO) {
        validateProductData(productDTO);

        String normalizedName = productDTO.name().trim();
        String normalizedCategory = productDTO.category().trim();

        if (productRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new DuplicateProductNameException(normalizedName);
        }

        Product product = new Product(
                null,
                normalizedName,
                productDTO.price(),
                productDTO.stock(),
                normalizedCategory
        );

        Product savedProduct = productRepository.save(product);
        return new ProductDTO(savedProduct);
    }

    public ProductDTO updateProduct(String id, ProductDTO productDTO) {
        validateProductData(productDTO);

        Product existingProduct = productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));

        String normalizedName = productDTO.name().trim();
        String normalizedCategory = productDTO.category().trim();

        productRepository.findByNameIgnoreCase(normalizedName)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new DuplicateProductNameException(normalizedName);
                });

        existingProduct.setName(normalizedName);
        existingProduct.setPrice(productDTO.price());
        existingProduct.setStock(productDTO.stock());
        existingProduct.setCategory(normalizedCategory);

        Product updatedProduct = productRepository.save(existingProduct);
        return new ProductDTO(updatedProduct);
    }

    public void deleteProduct(String id) {
        if (!productRepository.existsById(id)) {
            throw new ProductNotFoundException(id);
        }
        productRepository.deleteById(id);
    }

    private void validateProductData(ProductDTO productDTO) {
        if (productDTO == null) {
            throw new InvalidProductException("Los datos del producto son obligatorios");
        }
        if (productDTO.name() == null || productDTO.name().isBlank()) {
            throw new InvalidProductException("El nombre del producto es obligatorio");
        }
        if (productDTO.price() == null) {
            throw new InvalidProductException("El precio del producto es obligatorio");
        }
        if (productDTO.price().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidProductException("El precio del producto no puede ser negativo");
        }
        if (productDTO.stock() < 0) {
            throw new InvalidProductException("El stock del producto no puede ser negativo");
        }
        if (productDTO.category() == null || productDTO.category().isBlank()) {
            throw new InvalidProductException("La categoría del producto es obligatoria");
        }
    }
}
