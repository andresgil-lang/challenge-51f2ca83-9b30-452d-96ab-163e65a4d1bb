package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import com.example.productmanagement.domain.exception.DuplicateProductNameException;
import com.example.productmanagement.domain.exception.InvalidProductException;
import com.example.productmanagement.domain.exception.ProductNotFoundException;
import com.example.productmanagement.infrastructure.ConsistencyExecutor;
import com.example.productmanagement.infrastructure.ProductRepository;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ConsistencyExecutor consistencyExecutor;

    public ProductService(ProductRepository productRepository, ConsistencyExecutor consistencyExecutor) {
        this.productRepository = productRepository;
        this.consistencyExecutor = consistencyExecutor;
    }

    public List<ProductDTO> getAllProducts() {
        return consistencyExecutor.executeWithRetry(() ->
                productRepository.findAll()
                        .stream()
                        .map(ProductDTO::new)
                        .toList()
        );
    }

    public ProductDTO getProductById(String id) {
        return consistencyExecutor.executeWithRetry(() -> {
            Product product = productRepository.findById(id)
                    .orElseThrow(() -> new ProductNotFoundException(id));
            return new ProductDTO(product);
        });
    }

    public ProductDTO createProduct(ProductDTO productDTO) {
        validateProductData(productDTO);

        String normalizedName = productDTO.name().trim();
        String normalizedCategory = productDTO.category().trim();

        return consistencyExecutor.executeWithRetry(() -> {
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
        });
    }

    public ProductDTO updateProduct(String id, ProductDTO productDTO) {
        validateProductData(productDTO);

        String normalizedName = productDTO.name().trim();
        String normalizedCategory = productDTO.category().trim();

        return consistencyExecutor.executeWithRetry(() -> {
            Product existingProduct = productRepository.findById(id)
                    .orElseThrow(() -> new ProductNotFoundException(id));

            if (productDTO.version() != null && !productDTO.version().equals(existingProduct.getVersion())) {
                throw new OptimisticLockingFailureException(
                        "Conflicto de versión para el producto " + id
                );
            }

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
        });
    }

    public void deleteProduct(String id) {
        consistencyExecutor.executeWithRetry(() -> {
            if (!productRepository.existsById(id)) {
                throw new ProductNotFoundException(id);
            }
            productRepository.deleteById(id);
        });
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
