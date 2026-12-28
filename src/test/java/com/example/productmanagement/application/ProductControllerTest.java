package com.example.productmanagement.application;

import com.example.productmanagement.domain.exception.DuplicateProductNameException;
import com.example.productmanagement.domain.exception.InvalidProductException;
import com.example.productmanagement.domain.exception.ProductNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ProductController.class)
@Import(GlobalExceptionHandler.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ProductService productService;

    @MockBean
    private CatalogSummaryService catalogSummaryService;

    @Test
    void getAllProducts_returnsOkAndList() throws Exception {
        List<ProductDTO> products = List.of(
                new ProductDTO("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología")
        );
        when(productService.getAllProducts()).thenReturn(products);

        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("1"))
                .andExpect(jsonPath("$[0].name").value("Laptop"));
    }

    @Test
    void getProductById_whenNotFound_returns404WithErrorBody() throws Exception {
        when(productService.getProductById("999")).thenThrow(new ProductNotFoundException("999"));

        mockMvc.perform(get("/products/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Producto no encontrado con id: 999"));
    }

    @Test
    void createProduct_whenValid_returns201Created() throws Exception {
        ProductDTO request = new ProductDTO(null, "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        ProductDTO response = new ProductDTO("1", "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productService.createProduct(any(ProductDTO.class))).thenReturn(response);

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("1"))
                .andExpect(jsonPath("$.name").value("Laptop"));
    }

    @Test
    void createProduct_whenNegativePrice_returns400BadRequest() throws Exception {
        ProductDTO request = new ProductDTO(null, "Laptop", new BigDecimal("-50.00"), 10, "Tecnología");
        when(productService.createProduct(any(ProductDTO.class)))
                .thenThrow(new InvalidProductException("El precio del producto no puede ser negativo"));

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("El precio del producto no puede ser negativo"));
    }

    @Test
    void createProduct_whenDuplicateName_returns409Conflict() throws Exception {
        ProductDTO request = new ProductDTO(null, "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productService.createProduct(any(ProductDTO.class)))
                .thenThrow(new DuplicateProductNameException("Laptop"));

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Ya existe un producto con el nombre: Laptop"));
    }

    @Test
    void updateProduct_whenValid_returns200Ok() throws Exception {
        ProductDTO request = new ProductDTO(null, "Laptop Pro", new BigDecimal("1500.00"), 5, "Tecnología");
        ProductDTO response = new ProductDTO("1", "Laptop Pro", new BigDecimal("1500.00"), 5, "Tecnología");
        when(productService.updateProduct(eq("1"), any(ProductDTO.class))).thenReturn(response);

        mockMvc.perform(put("/products/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Laptop Pro"))
                .andExpect(jsonPath("$.price").value(1500.00));
    }

    @Test
    void deleteProduct_whenExists_returns204NoContent() throws Exception {
        doNothing().when(productService).deleteProduct("1");

        mockMvc.perform(delete("/products/1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteProduct_whenNotFound_returns404NotFound() throws Exception {
        doThrow(new ProductNotFoundException("999")).when(productService).deleteProduct("999");

        mockMvc.perform(delete("/products/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void createProduct_whenDatabaseUnavailable_returns503ServiceUnavailable() throws Exception {
        ProductDTO request = new ProductDTO(null, "Laptop", new BigDecimal("1200.00"), 10, "Tecnología");
        when(productService.createProduct(any(ProductDTO.class)))
                .thenThrow(new DataAccessResourceFailureException("MongoDB primary unreachable"));

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value("La base de datos no está disponible temporalmente. Intente nuevamente más tarde."));
    }

    @Test
    void updateProduct_whenVersionConflict_returns409Conflict() throws Exception {
        ProductDTO request = new ProductDTO(null, "Laptop", new BigDecimal("1100.00"), 5, "Tecnología", 1L);
        when(productService.updateProduct(eq("1"), any(ProductDTO.class)))
                .thenThrow(new OptimisticLockingFailureException("Conflicto de versión"));

        mockMvc.perform(put("/products/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void getCatalogSummary_returns200WithEventualSummary() throws Exception {
        CatalogSummaryDTO summary = new CatalogSummaryDTO(
                3,
                45,
                Map.of("Tecnología", 2L, "Accesorios", 1L),
                Instant.now(),
                "CONVERGED"
        );
        when(catalogSummaryService.getSummary()).thenReturn(summary);

        mockMvc.perform(get("/products/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProducts").value(3))
                .andExpect(jsonPath("$.totalStock").value(45))
                .andExpect(jsonPath("$.consistencyState").value("CONVERGED"));
    }
}
