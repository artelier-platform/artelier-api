package com.artelier.api.catalog.service;

import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.mapper.ProductMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.impl.ProductServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.NullArgumentException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Adversarial tests for the contract of ProductService#searchProducts.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProductService.searchProducts")
class ProductSearchServiceTest {

    @Mock
    private ProductImageService productImageService;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductMapper productMapper;

    private ProductServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProductServiceImpl(productImageService, categoryRepository, productRepository, productMapper);
        lenient().when(productRepository.findAll(anySpec(), any(Pageable.class))).thenReturn(Page.empty());
    }

    private static Specification<Product> anySpec() {
        return ArgumentMatchers.<Specification<Product>>any();
    }

    private Pageable searchWith(Pageable input) {
        service.searchProducts("mug", null, input);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).findAll(anySpec(), captor.capture());
        return captor.getValue();
    }

    @ParameterizedTest(name = "term [{0}]")
    @ValueSource(strings = {"", " ", "     ", "\t", "\n", " \t\r\n "})
    @DisplayName("a blank term is rejected instead of returning the whole catalog")
    void blankTermIsRejected(String term) {
        ArtelierException exception = assertThrows(ArtelierException.class,
                () -> service.searchProducts(term, null, PageRequest.of(0, 20)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("a null term is a caller error")
    void nullTerm() {
        assertThrows(NullArgumentException.class,
                () -> service.searchProducts(null, null, PageRequest.of(0, 20)));
        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("a null pageable is a caller error")
    void nullPageable() {
        assertThrows(NullArgumentException.class, () -> service.searchProducts("mug", null, null));
        verifyNoInteractions(productRepository);
    }

    @ParameterizedTest(name = "size {0}")
    @ValueSource(ints = {101, 2000, Integer.MAX_VALUE})
    @DisplayName("page size is clamped to 100, as in the product listing")
    void clampsPageSize(int size) {
        assertEquals(100, searchWith(PageRequest.of(0, size)).getPageSize());
    }

    @ParameterizedTest(name = "sort by {0}")
    @ValueSource(strings = {"password", "deletedAt", "category.name", "orderItems", "name;DROP TABLE products"})
    @DisplayName("internal, unknown or hostile sort properties never reach the database")
    void dropsForbiddenSort(String property) {
        Pageable sent = searchWith(PageRequest.of(0, 20, Sort.by(property)));

        assertNull(sent.getSort().getOrderFor(property));
    }

    @Test
    @DisplayName("an allowed sort and the page number survive sanitizing")
    void keepsAllowedSort() {
        Pageable sent = searchWith(PageRequest.of(3, 10, Sort.by(Sort.Direction.DESC, "price")));

        assertEquals(3, sent.getPageNumber());
        Sort.Order order = sent.getSort().getOrderFor("price");
        assertNotNull(order);
        assertEquals(Sort.Direction.DESC, order.getDirection());
    }

    @Test
    @DisplayName("a repository failure is propagated untouched")
    void repositoryFailure() {
        when(productRepository.findAll(anySpec(), any(Pageable.class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertThrows(DataAccessResourceFailureException.class,
                () -> service.searchProducts("mug", null, PageRequest.of(0, 20)));
    }
}