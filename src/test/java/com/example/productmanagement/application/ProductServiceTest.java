package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import com.example.productmanagement.domain.event.ProductChangedEvent;
import com.example.productmanagement.domain.exception.DuplicateProductNameException;
import com.example.productmanagement.domain.exception.InvalidProductException;
import com.example.productmanagement.domain.exception.ProductNotFoundException;
import com.example.productmanagement.infrastructure.ConsistencyExecutor;
import com.example.productmanagement.infrastructure.ProductCatalogCache;
import com.example.productmanagement.infrastructure.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.TransientDataAccessResourceException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ProductCatalogCache catalogCache;
    private ProductService productService;

    @BeforeEach
    void setUp() {
        ConsistencyExecutor consistencyExecutor = new ConsistencyExecutor(2, 0);
        catalogCache = new ProductCatalogCache(30);
        productService = new ProductService(productRepository, consistencyExecutor, catalogCache, eventPublisher);
    }

    @Test
    void getAllProducts_returnsListOfDTOs() {
        Product p1 = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        Product p2 = new Product("2", "Mouse", new BigDecimal("25.50"), 50, "Accesorios");
        when(productRepository.findAll()).thenReturn(List.of(p1, p2));

        List<ProductDTO> result = productService.getAllProducts();

        assertEquals(2, result.size());
        assertEquals("Laptop", result.get(0).name());
        assertEquals("Mouse", result.get(1).name());
    }

    @Test
    void getAllProducts_whenDatabaseUnavailableAndCacheHasSnapshot_returnsFallbackCatalog() {
        Product p1 = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productRepository.findAll())
                .thenReturn(List.of(p1))
                .thenThrow(new DataAccessResourceFailureException("MongoDB caída"));

        assertEquals(1, productService.getAllProducts().size());

        List<ProductDTO> fallback = productService.getAllProducts();
        assertEquals(1, fallback.size());
        assertEquals("Laptop", fallback.get(0).name());
    }

    @Test
    void getProductById_whenExists_returnsDTO() {
        Product product = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        product.setVersion(1L);
        when(productRepository.findById("1")).thenReturn(Optional.of(product));

        ProductDTO result = productService.getProductById("1");

        assertEquals("1", result.id());
        assertEquals("Laptop", result.name());
        assertEquals(new BigDecimal("1200.00"), result.price());
        assertEquals(1L, result.version());
    }

    @Test
    void getProductById_whenDatabaseUnavailableAndProductCached_returnsCachedProduct() {
        Product product = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productRepository.findById("1"))
                .thenReturn(Optional.of(product))
                .thenThrow(new DataAccessResourceFailureException("MongoDB caída"));

        productService.getProductById("1");

        ProductDTO fallback = productService.getProductById("1");
        assertEquals("Laptop", fallback.name());
    }

    @Test
    void getProductById_whenNotFound_throwsProductNotFoundException() {
        when(productRepository.findById("999")).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.getProductById("999"));
    }

    @Test
    void getProductById_whenTransientNetworkFailureThenRecovers_retriesAndSucceeds() {
        Product product = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productRepository.findById("1"))
                .thenThrow(new TransientDataAccessResourceException("Elección de primario en curso"))
                .thenReturn(Optional.of(product));

        ProductDTO result = productService.getProductById("1");

        assertEquals("Laptop", result.name());
        verify(productRepository, times(2)).findById("1");
    }

    @Test
    void getProductById_whenPartitionPersistsAndCacheEmpty_failsAfterMaxRetries() {
        when(productRepository.findById("1"))
                .thenThrow(new TransientDataAccessResourceException("Partición persistente"));

        assertThrows(TransientDataAccessResourceException.class, () -> productService.getProductById("1"));
        verify(productRepository, times(3)).findById("1");
    }

    @Test
    void createProduct_whenValid_normalizesSavesAndPublishesEvent() {
        ProductDTO input = new ProductDTO("custom-id", "  Teclado Mecánico  ", new BigDecimal("89.99"), 15, "  Periféricos  ");
        when(productRepository.existsByNameIgnoreCase("Teclado Mecánico")).thenReturn(false);
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> {
            Product toSave = invocation.getArgument(0);
            toSave.setId("generated-id");
            toSave.setVersion(0L);
            return toSave;
        });

        ProductDTO result = productService.createProduct(input);

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        verify(eventPublisher).publishEvent(any(ProductChangedEvent.class));

        assertEquals("generated-id", result.id());
        assertEquals("Teclado Mecánico", result.name());
        assertEquals("Periféricos", result.category());
        assertEquals(0L, result.version());
        assertEquals("Teclado Mecánico", captor.getValue().getName());
    }

    @Test
    void createProduct_whenNegativePrice_throwsInvalidProductException() {
        ProductDTO input = new ProductDTO(null, "Monitor", new BigDecimal("-10.00"), 5, "Tecnología");

        assertThrows(InvalidProductException.class, () -> productService.createProduct(input));
        verify(productRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void createProduct_whenNegativeStock_throwsInvalidProductException() {
        ProductDTO input = new ProductDTO(null, "Monitor", new BigDecimal("250.00"), -1, "Tecnología");

        assertThrows(InvalidProductException.class, () -> productService.createProduct(input));
        verify(productRepository, never()).save(any());
    }

    @Test
    void createProduct_whenBlankName_throwsInvalidProductException() {
        ProductDTO input = new ProductDTO(null, "   ", new BigDecimal("250.00"), 5, "Tecnología");

        assertThrows(InvalidProductException.class, () -> productService.createProduct(input));
        verify(productRepository, never()).save(any());
    }

    @Test
    void createProduct_whenDuplicateName_throwsDuplicateProductNameException() {
        ProductDTO input = new ProductDTO(null, "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productRepository.existsByNameIgnoreCase("Laptop")).thenReturn(true);

        assertThrows(DuplicateProductNameException.class, () -> productService.createProduct(input));
        verify(productRepository, never()).save(any());
    }

    @Test
    void updateProduct_whenKeepingOwnName_succeedsAndPublishesEvent() {
        Product existing = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        existing.setVersion(2L);
        ProductDTO updateDTO = new ProductDTO(null, "laptop", new BigDecimal("1150.00"), 8, "Computación", 2L);

        when(productRepository.findById("1")).thenReturn(Optional.of(existing));
        when(productRepository.findByNameIgnoreCase("laptop")).thenReturn(Optional.of(existing));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProductDTO result = productService.updateProduct("1", updateDTO);

        assertEquals("1", result.id());
        assertEquals("laptop", result.name());
        assertEquals(new BigDecimal("1150.00"), result.price());
        assertEquals(8, result.stock());
        assertEquals("Computación", result.category());
        verify(eventPublisher).publishEvent(any(ProductChangedEvent.class));
    }

    @Test
    void updateProduct_whenStaleVersion_throwsOptimisticLockingFailureException() {
        Product existing = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        existing.setVersion(3L);
        ProductDTO staleUpdate = new ProductDTO(null, "Laptop", new BigDecimal("1100.00"), 9, "Tecnología", 1L);

        when(productRepository.findById("1")).thenReturn(Optional.of(existing));

        assertThrows(OptimisticLockingFailureException.class, () -> productService.updateProduct("1", staleUpdate));
        verify(productRepository, never()).save(any());
    }

    @Test
    void updateProduct_whenNameBelongsToAnotherProduct_throwsDuplicateProductNameException() {
        Product existing = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        Product another = new Product("2", "Mouse", new BigDecimal("25.00"), 30, "Accesorios");
        ProductDTO updateDTO = new ProductDTO(null, "Mouse", new BigDecimal("1200.00"), 10, "Tecnología");

        when(productRepository.findById("1")).thenReturn(Optional.of(existing));
        when(productRepository.findByNameIgnoreCase("Mouse")).thenReturn(Optional.of(another));

        assertThrows(DuplicateProductNameException.class, () -> productService.updateProduct("1", updateDTO));
        verify(productRepository, never()).save(any());
    }

    @Test
    void updateProduct_whenNegativePrice_throwsInvalidProductException() {
        ProductDTO updateDTO = new ProductDTO(null, "Laptop", new BigDecimal("-5.00"), 10, "Tecnología");

        assertThrows(InvalidProductException.class, () -> productService.updateProduct("1", updateDTO));
        verify(productRepository, never()).save(any());
    }

    @Test
    void updateProduct_whenNotFound_throwsProductNotFoundException() {
        ProductDTO updateDTO = new ProductDTO(null, "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productRepository.findById("999")).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.updateProduct("999", updateDTO));
    }

    @Test
    void deleteProduct_whenExists_deletesProductAndPublishesEvent() {
        when(productRepository.existsById("1")).thenReturn(true);

        productService.deleteProduct("1");

        verify(productRepository).deleteById("1");
        verify(eventPublisher).publishEvent(any(ProductChangedEvent.class));
    }

    @Test
    void deleteProduct_whenNotFound_throwsProductNotFoundException() {
        when(productRepository.existsById("999")).thenReturn(false);

        assertThrows(ProductNotFoundException.class, () -> productService.deleteProduct("999"));
        verify(productRepository, never()).deleteById(any());
    }
}
