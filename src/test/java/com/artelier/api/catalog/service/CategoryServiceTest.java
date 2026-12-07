package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.exception.DuplicateSlugException;
import com.artelier.api.catalog.mapper.CategoryMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.service.impl.CategoryServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Specification of {@link CategoryServiceImpl}. Repository and mapper are mocked.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CategoryService")
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private CategoryMapper categoryMapper;

    private CategoryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CategoryServiceImpl(categoryRepository, categoryMapper);
    }

    private static Category category(UUID id, String name, String slug, String description) {
        Category category = new Category();
        category.setId(id);
        category.setName(name);
        category.setSlug(slug);
        category.setDescription(description);
        return category;
    }

    private static CategoryResponse responseOf(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getSlug(), c.getDescription());
    }

    private Category savedCategory() {
        ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
        verify(categoryRepository).save(captor.capture());
        return captor.getValue();
    }

    /**
     * Wraps an assertion that is expected to throw, so the lambda body contains exactly one
     * invocation that may throw a runtime exception (SonarQube rule java:S5778).
     */
    private static <T extends Throwable> T assertThrowsOneInvocation(
            Class<T> expectedType, Executable executable) {
        return assertThrows(expectedType, executable);
    }

    @Nested
    @DisplayName("getAll()")
    class GetAll {

        @Test
        @DisplayName("returns every category mapped, in the order the repository gives them")
        void mapsAllKeepingOrder() {
            Category textiles = category(UUID.randomUUID(), "Textiles", "textiles", null);
            Category ceramics = category(UUID.randomUUID(), "Ceramics", "ceramics", "Handmade");
            CategoryResponse textilesResponse = responseOf(textiles);
            CategoryResponse ceramicsResponse = responseOf(ceramics);
            when(categoryRepository.findAll()).thenReturn(List.of(textiles, ceramics));
            when(categoryMapper.toResponse(textiles)).thenReturn(textilesResponse);
            when(categoryMapper.toResponse(ceramics)).thenReturn(ceramicsResponse);

            assertEquals(List.of(textilesResponse, ceramicsResponse), service.getAll());
        }

        @Test
        @DisplayName("no categories: empty list (never null) and the mapper is not used")
        void empty() {
            when(categoryRepository.findAll()).thenReturn(List.of());

            List<CategoryResponse> result = service.getAll();

            assertTrue(result.isEmpty());
            verifyNoInteractions(categoryMapper);
        }

        @Test
        @DisplayName("a repository failure is propagated untouched")
        void repositoryFailure() {
            when(categoryRepository.findAll()).thenThrow(new DataAccessResourceFailureException("db down"));

            assertThrowsOneInvocation(DataAccessResourceFailureException.class,
                    () -> service.getAll());
        }

        @Test
        @DisplayName("a mapper failure is not swallowed")
        void mapperFailure() {
            Category broken = category(UUID.randomUUID(), "Broken", "broken", null);
            when(categoryRepository.findAll()).thenReturn(List.of(broken));
            when(categoryMapper.toResponse(broken)).thenThrow(new IllegalStateException("cannot map"));

            assertThrowsOneInvocation(IllegalStateException.class,
                    () -> service.getAll());
        }
    }

    @Nested
    @DisplayName("create(request)")
    class Create {

        @Test
        @DisplayName("saves a NEW entity with the request data and returns the mapped SAVED entity")
        void createsCategory() {
            CategoryRequest request = new CategoryRequest("Ceramics", "ceramics", "Handmade ceramic products");
            Category saved = category(UUID.randomUUID(), "Ceramics", "ceramics", "Handmade ceramic products");
            CategoryResponse expected = responseOf(saved);
            when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
            when(categoryRepository.save(any(Category.class))).thenReturn(saved);
            when(categoryMapper.toResponse(saved)).thenReturn(expected);

            CategoryResponse result = service.create(request);

            assertSame(expected, result);
            Category persisted = savedCategory();
            assertNull(persisted.getId());
            assertEquals("Ceramics", persisted.getName());
            assertEquals("ceramics", persisted.getSlug());
            assertEquals("Handmade ceramic products", persisted.getDescription());
        }

        @Test
        @DisplayName("a missing description is stored as null")
        void nullDescription() {
            Category saved = category(UUID.randomUUID(), "Textiles", "textiles", null);
            lenient().when(categoryRepository.save(any(Category.class))).thenReturn(saved);
            lenient().when(categoryMapper.toResponse(saved)).thenReturn(responseOf(saved));

            service.create(new CategoryRequest("Textiles", "textiles", null));

            assertNull(savedCategory().getDescription());
        }

        @Test
        @DisplayName("slug availability is checked BEFORE saving")
        void checksSlugBeforeSaving() {
            Category saved = category(UUID.randomUUID(), "Jewelry", "jewelry", null);
            when(categoryRepository.existsBySlug("jewelry")).thenReturn(false);
            when(categoryRepository.save(any(Category.class))).thenReturn(saved);
            when(categoryMapper.toResponse(saved)).thenReturn(responseOf(saved));

            service.create(new CategoryRequest("Jewelry", "jewelry", null));

            InOrder order = inOrder(categoryRepository);
            order.verify(categoryRepository).existsBySlug("jewelry");
            order.verify(categoryRepository).save(any(Category.class));
        }

        @Test
        @DisplayName("409 – slug already in use: DuplicateSlugException carrying the slug, nothing saved or mapped")
        void duplicatedSlug() {
            when(categoryRepository.existsBySlug("ceramics")).thenReturn(true);

            CategoryRequest request = new CategoryRequest("Ceramics 2", "ceramics", "Another");
            DuplicateSlugException exception = assertThrowsOneInvocation(DuplicateSlugException.class,
                    () -> service.create(request));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            assertEquals("ceramics", exception.getSlug());
            verify(categoryRepository, never()).save(any(Category.class));
            verifyNoInteractions(categoryMapper);
        }

        @Test
        @DisplayName("409 – a unique violation at save time (concurrent create) is a conflict, not a 500")
        void uniqueViolationOnSaveIsConflict() {
            lenient().when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
            when(categoryRepository.save(any(Category.class)))
                    .thenThrow(new DataIntegrityViolationException("duplicate key"));

            CategoryRequest request = new CategoryRequest("Ceramics", "ceramics", null);
            ArtelierException exception = assertThrowsOneInvocation(ArtelierException.class,
                    () -> service.create(request));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            verifyNoInteractions(categoryMapper);
        }

        @Test
        @DisplayName("an infrastructure failure while saving is propagated and nothing is mapped")
        void saveInfrastructureFailure() {
            lenient().when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
            when(categoryRepository.save(any(Category.class)))
                    .thenThrow(new DataAccessResourceFailureException("db down"));

            CategoryRequest request = new CategoryRequest("Ceramics", "ceramics", null);
            assertThrowsOneInvocation(DataAccessResourceFailureException.class,
                    () -> service.create(request));

            verifyNoInteractions(categoryMapper);
        }
    }
}