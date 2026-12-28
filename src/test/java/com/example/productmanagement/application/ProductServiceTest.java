package com.example.productmanagement.application;

import com.example.productmanagement.domain.Product;
import com.example.productmanagement.domain.exception.DuplicateProductNameException;
import com.example.productmanagement.domain.exception.InvalidProductException;
import com.example.productmanagement.domain.exception.ProductNotFoundException;
import com.example.productmanagement.infrastructure.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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

    @InjectMocks
    private ProductService productService;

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
    void getProductById_whenExists_returnsDTO() {
        Product product = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productRepository.findById("1")).thenReturn(Optional.of(product));

        ProductDTO result = productService.getProductById("1");

        assertEquals("1", result.id());
        assertEquals("Laptop", result.name());
        assertEquals(new BigDecimal("1200.00"), result.price());
    }

    @Test
    void getProductById_whenNotFound_throwsProductNotFoundException() {
        when(productRepository.findById("999")).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () -> productService.getProductById("999"));
    }

    @Test
    void createProduct_whenValid_normalizesAndSaves() {
        ProductDTO input = new ProductDTO("custom-id", "  Teclado Mecánico  ", new BigDecimal("89.99"), 15, "  Periféricos  ");
        when(productRepository.existsByNameIgnoreCase("Teclado Mecánico")).thenReturn(false);
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> {
            Product toSave = invocation.getArgument(0);
            toSave.setId("generated-id");
            return toSave;
        });

        ProductDTO result = productService.createProduct(input);

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());

        assertEquals("generated-id", result.id());
        assertEquals("Teclado Mecánico", result.name());
        assertEquals("Periféricos", result.category());
        assertEquals("Teclado Mecánico", captor.getValue().getName());
    }

    @Test
    void createProduct_whenNegativePrice_throwsInvalidProductException() {
        ProductDTO input = new ProductDTO(null, "Monitor", new BigDecimal("-10.00"), 5, "Tecnología");

        assertThrows(InvalidProductException.class, () -> productService.createProduct(input));
        verify(productRepository, never()).save(any());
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
    void updateProduct_whenKeepingOwnName_succeeds() {
        Product existing = new Product("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        ProductDTO updateDTO = new ProductDTO(null, "laptop", new BigDecimal("1150.00"), 8, "Computación");

        when(productRepository.findById("1")).thenReturn(Optional.of(existing));
        when(productRepository.findByNameIgnoreCase("laptop")).thenReturn(Optional.of(existing));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProductDTO result = productService.updateProduct("1", updateDTO);

        assertEquals("1", result.id());
        assertEquals("laptop", result.name());
        assertEquals(new BigDecimal("1150.00"), result.price());
        assertEquals(8, result.stock());
        assertEquals("Computación", result.category());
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
    void deleteProduct_whenExists_deletesProduct() {
        when(productRepository.existsById("1")).thenReturn(true);

        productService.deleteProduct("1");

        verify(productRepository).deleteById("1");
    }

    @Test
    void deleteProduct_whenNotFound_throwsProductNotFoundException() {
        when(productRepository.existsById("999")).thenReturn(false);

        assertThrows(ProductNotFoundException.class, () -> productService.deleteProduct("999"));
        verify(productRepository, never()).deleteById(any());
    }
}
