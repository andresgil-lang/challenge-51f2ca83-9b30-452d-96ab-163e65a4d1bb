package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import com.example.productmanagement.domain.event.ProductChangedEvent;
import com.example.productmanagement.domain.exception.DuplicateProductNameException;
import com.example.productmanagement.domain.exception.InvalidProductException;
import com.example.productmanagement.domain.exception.ProductNotFoundException;
import com.example.productmanagement.infrastructure.ConsistencyExecutor;
import com.example.productmanagement.infrastructure.ProductCatalogCache;
import com.example.productmanagement.infrastructure.ProductRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ConsistencyExecutor consistencyExecutor;
    private final ProductCatalogCache catalogCache;
    private final ApplicationEventPublisher eventPublisher;

    public ProductService(
            ProductRepository productRepository,
            ConsistencyExecutor consistencyExecutor,
            ProductCatalogCache catalogCache,
            ApplicationEventPublisher eventPublisher) {
        this.productRepository = productRepository;
        this.consistencyExecutor = consistencyExecutor;
        this.catalogCache = catalogCache;
        this.eventPublisher = eventPublisher;
    }

    public List<ProductDTO> getAllProducts() {
        try {
            List<ProductDTO> products = consistencyExecutor.executeWithRetry(() ->
                    productRepository.findAll()
                            .stream()
                            .map(ProductDTO::new)
                            .toList()
            );
            catalogCache.putAll(products);
            return products;
        } catch (DataAccessResourceFailureException | TransientDataAccessResourceException ex) {
            return catalogCache.getCatalogFallback().orElseThrow(() -> ex);
        }
    }

    public ProductDTO getProductById(String id) {
        try {
            ProductDTO product = consistencyExecutor.executeWithRetry(() -> {
                Product found = productRepository.findById(id)
                        .orElseThrow(() -> new ProductNotFoundException(id));
                return new ProductDTO(found);
            });
            catalogCache.put(product);
            return product;
        } catch (DataAccessResourceFailureException | TransientDataAccessResourceException ex) {
            return catalogCache.getProductFallback(id).orElseThrow(() -> ex);
        }
    }

    public ProductDTO createProduct(ProductDTO productDTO) {
        validateProductData(productDTO);

        String normalizedName = productDTO.name().trim();
        String normalizedCategory = productDTO.category().trim();

        ProductDTO created = consistencyExecutor.executeWithRetry(() -> {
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

        catalogCache.put(created);
        eventPublisher.publishEvent(new ProductChangedEvent(
                created.id(),
                ProductChangedEvent.EventType.CREATED,
                Instant.now()
        ));
        return created;
    }

    public ProductDTO updateProduct(String id, ProductDTO productDTO) {
        validateProductData(productDTO);

        String normalizedName = productDTO.name().trim();
        String normalizedCategory = productDTO.category().trim();

        ProductDTO updated = consistencyExecutor.executeWithRetry(() -> {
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

        catalogCache.put(updated);
        eventPublisher.publishEvent(new ProductChangedEvent(
                updated.id(),
                ProductChangedEvent.EventType.UPDATED,
                Instant.now()
        ));
        return updated;
    }

    public void deleteProduct(String id) {
        consistencyExecutor.executeWithRetry(() -> {
            if (!productRepository.existsById(id)) {
                throw new ProductNotFoundException(id);
            }
            productRepository.deleteById(id);
        });

        catalogCache.evict(id);
        eventPublisher.publishEvent(new ProductChangedEvent(
                id,
                ProductChangedEvent.EventType.DELETED,
                Instant.now()
        ));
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
