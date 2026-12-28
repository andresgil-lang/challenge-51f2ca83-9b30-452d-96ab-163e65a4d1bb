package com.example.productmanagement.infrastructure;

import com.example.productmanagement.application.ProductDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class ProductCatalogCache {

    private final Duration ttl;
    private final Map<String, CachedEntry<ProductDTO>> productsById = new ConcurrentHashMap<>();
    private final AtomicReference<CachedEntry<List<ProductDTO>>> catalogSnapshot = new AtomicReference<>();

    @Autowired
    public ProductCatalogCache(@Value("${app.base.cache-ttl-seconds:30}") long ttlSeconds) {
        this.ttl = Duration.ofSeconds(Math.max(1, ttlSeconds));
    }

    public void putAll(List<ProductDTO> products) {
        Instant now = Instant.now();
        List<ProductDTO> immutableCopy = List.copyOf(products);
        catalogSnapshot.set(new CachedEntry<>(immutableCopy, now));

        productsById.clear();
        for (ProductDTO product : immutableCopy) {
            if (product.id() != null) {
                productsById.put(product.id(), new CachedEntry<>(product, now));
            }
        }
    }

    public void put(ProductDTO product) {
        if (product == null || product.id() == null) {
            return;
        }
        Instant now = Instant.now();
        productsById.put(product.id(), new CachedEntry<>(product, now));
        catalogSnapshot.set(null);
    }

    public void evict(String id) {
        if (id != null) {
            productsById.remove(id);
        }
        catalogSnapshot.set(null);
    }

    public Optional<List<ProductDTO>> getCatalogFallback() {
        CachedEntry<List<ProductDTO>> entry = catalogSnapshot.get();
        if (entry != null) {
            return Optional.of(entry.value());
        }
        if (!productsById.isEmpty()) {
            List<ProductDTO> fallbackList = productsById.values().stream()
                    .map(CachedEntry::value)
                    .toList();
            return Optional.of(fallbackList);
        }
        return Optional.empty();
    }

    public Optional<ProductDTO> getProductFallback(String id) {
        CachedEntry<ProductDTO> entry = productsById.get(id);
        return entry == null ? Optional.empty() : Optional.of(entry.value());
    }

    public boolean isCatalogFresh() {
        CachedEntry<List<ProductDTO>> entry = catalogSnapshot.get();
        return entry != null && !isExpired(entry.updatedAt());
    }

    public boolean isExpired(Instant updatedAt) {
        return updatedAt == null || Duration.between(updatedAt, Instant.now()).compareTo(ttl) > 0;
    }

    private record CachedEntry<T>(T value, Instant updatedAt) {
    }
}
