package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import com.example.productmanagement.domain.event.ProductChangedEvent;
import com.example.productmanagement.infrastructure.ProductCatalogCache;
import com.example.productmanagement.infrastructure.ProductRepository;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

@Service
public class CatalogSummaryService {

    private final ProductRepository productRepository;
    private final ProductCatalogCache catalogCache;
    private final AtomicReference<CatalogSummaryDTO> currentSummary = new AtomicReference<>(
            new CatalogSummaryDTO(0, 0, Map.of(), null, "SOFT_STATE")
    );

    public CatalogSummaryService(ProductRepository productRepository, ProductCatalogCache catalogCache) {
        this.productRepository = productRepository;
        this.catalogCache = catalogCache;
    }

    public CatalogSummaryDTO getSummary() {
        CatalogSummaryDTO snapshot = currentSummary.get();
        if (snapshot.lastSyncedAt() == null) {
            reconcileWithDatabase();
            snapshot = currentSummary.get();
        }
        return snapshot;
    }

    @Async
    @EventListener
    public void onProductChanged(ProductChangedEvent event) {
        CatalogSummaryDTO previous = currentSummary.get();
        currentSummary.set(new CatalogSummaryDTO(
                previous.totalProducts(),
                previous.totalStock(),
                previous.productsByCategory(),
                previous.lastSyncedAt(),
                "SOFT_STATE"
        ));
        reconcileWithDatabase();
    }

    @Scheduled(fixedDelayString = "${app.base.reconciliation-interval-ms:60000}")
    public void scheduledReconciliation() {
        reconcileWithDatabase();
    }

    public void reconcileWithDatabase() {
        try {
            List<Product> products = productRepository.findAll();
            List<ProductDTO> dtos = products.stream().map(ProductDTO::new).toList();
            catalogCache.putAll(dtos);

            long totalProducts = products.size();
            long totalStock = products.stream().mapToLong(Product::getStock).sum();
            Map<String, Long> byCategory = products.stream()
                    .filter(p -> p.getCategory() != null)
                    .collect(Collectors.groupingBy(Product::getCategory, Collectors.counting()));

            currentSummary.set(new CatalogSummaryDTO(
                    totalProducts,
                    totalStock,
                    Map.copyOf(byCategory),
                    Instant.now(),
                    "CONVERGED"
            ));
        } catch (DataAccessException ex) {
            CatalogSummaryDTO previous = currentSummary.get();
            currentSummary.set(new CatalogSummaryDTO(
                    previous.totalProducts(),
                    previous.totalStock(),
                    previous.productsByCategory(),
                    previous.lastSyncedAt(),
                    "FALLBACK_SOFT_STATE"
            ));
        }
    }
}
