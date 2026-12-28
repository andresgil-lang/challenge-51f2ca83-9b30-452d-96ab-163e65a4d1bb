package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import com.example.productmanagement.domain.event.ProductChangedEvent;
import com.example.productmanagement.infrastructure.ProductCatalogCache;
import com.example.productmanagement.infrastructure.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogSummaryServiceTest {

    @Mock
    private ProductRepository productRepository;

    private ProductCatalogCache catalogCache;
    private CatalogSummaryService catalogSummaryService;

    @BeforeEach
    void setUp() {
        catalogCache = new ProductCatalogCache(30);
        catalogSummaryService = new CatalogSummaryService(productRepository, catalogCache);
    }

    @Test
    void getSummary_reconcilesWithDatabaseAndConverges() {
        List<Product> products = List.of(
                new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología"),
                new Product("2", "Monitor", new BigDecimal("300.00"), 5, "Tecnología"),
                new Product("3", "Silla", new BigDecimal("150.00"), 20, "Oficina")
        );
        when(productRepository.findAll()).thenReturn(products);

        CatalogSummaryDTO summary = catalogSummaryService.getSummary();

        assertEquals(3, summary.totalProducts());
        assertEquals(35, summary.totalStock());
        assertEquals(2L, summary.productsByCategory().get("Tecnología"));
        assertEquals(1L, summary.productsByCategory().get("Oficina"));
        assertEquals("CONVERGED", summary.consistencyState());
        assertNotNull(summary.lastSyncedAt());
        assertTrue(catalogCache.isCatalogFresh());
    }

    @Test
    void onProductChanged_whenDatabaseFails_preservesLastKnownSoftState() {
        Product initial = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productRepository.findAll())
                .thenReturn(List.of(initial))
                .thenThrow(new DataAccessResourceFailureException("MongoDB no disponible"));

        CatalogSummaryDTO initialSummary = catalogSummaryService.getSummary();
        assertEquals(1, initialSummary.totalProducts());
        assertEquals("CONVERGED", initialSummary.consistencyState());

        catalogSummaryService.onProductChanged(
                new ProductChangedEvent("2", ProductChangedEvent.EventType.CREATED, Instant.now())
        );

        CatalogSummaryDTO fallbackSummary = catalogSummaryService.getSummary();
        assertEquals(1, fallbackSummary.totalProducts());
        assertEquals(10, fallbackSummary.totalStock());
        assertEquals("FALLBACK_SOFT_STATE", fallbackSummary.consistencyState());
    }
}
