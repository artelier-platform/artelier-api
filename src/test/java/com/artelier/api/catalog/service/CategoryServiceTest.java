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

    /** Stubs mapper.toEntity -> repository.save -> mapper.toResponse and returns the saved entity. */
    private Category stubCreate(CategoryRequest request, String slug) {
        Category toSave = category(null, request.name(), slug, request.description());
        Category saved = category(UUID.randomUUID(), request.name(), slug, request.description());
        lenient().when(categoryMapper.toEntity(request, slug)).thenReturn(toSave);
        lenient().when(categoryRepository.save(toSave)).thenReturn(saved);
        lenient().when(categoryMapper.toResponse(saved)).thenReturn(responseOf(saved));
        return saved;
    }

    @Nested
    @DisplayName("getAll()")
    class GetAll {

        @Test
        @DisplayName("returns every category mapped, in the order the repository gives them")
        void mapsAllKeepingOrder() {
            Category textiles = category(UUID.randomUUID(), "Textiles", "textiles", null);
            Category ceramics = category(UUID.randomUUID(), "Ceramics", "ceramics", "Handmade");
            when(categoryRepository.findAll()).thenReturn(List.of(textiles, ceramics));
            when(categoryMapper.toResponse(textiles)).thenReturn(responseOf(textiles));
            when(categoryMapper.toResponse(ceramics)).thenReturn(responseOf(ceramics));

            assertEquals(List.of(responseOf(textiles), responseOf(ceramics)), service.getAll());
        }

        @Test
        @DisplayName("no categories: empty list and the mapper is not used")
        void empty() {
            when(categoryRepository.findAll()).thenReturn(List.of());

            assertTrue(service.getAll().isEmpty());
            verifyNoInteractions(categoryMapper);
        }

        @Test
        @DisplayName("a repository failure is propagated untouched")
        void repositoryFailure() {
            when(categoryRepository.findAll()).thenThrow(new DataAccessResourceFailureException("db down"));

            assertThrows(DataAccessResourceFailureException.class, () -> service.getAll());
        }

        @Test
        @DisplayName("a mapper failure is not swallowed")
        void mapperFailure() {
            Category broken = category(UUID.randomUUID(), "Broken", "broken", null);
            when(categoryRepository.findAll()).thenReturn(List.of(broken));
            when(categoryMapper.toResponse(broken)).thenThrow(new IllegalStateException("cannot map"));

            assertThrows(IllegalStateException.class, () -> service.getAll());
        }
    }

    @Nested
    @DisplayName("create(request)")
    class Create {

        @Test
        @DisplayName("derives the slug from the name, maps the request with it and returns the mapped SAVED entity")
        void createsCategory() {
            CategoryRequest request = new CategoryRequest("Ceramics", "Handmade ceramic products");
            Category saved = stubCreate(request, "ceramics");
            when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);

            CategoryResponse result = service.create(request);

            assertEquals(responseOf(saved), result);
            verify(categoryMapper).toEntity(request, "ceramics");
            verify(categoryRepository).save(any(Category.class));
        }

        @Test
        @DisplayName("a missing description is accepted")
        void nullDescription() {
            CategoryRequest request = new CategoryRequest("Textiles", null);
            Category saved = stubCreate(request, "textiles");

            assertEquals(responseOf(saved), service.create(request));
            verify(categoryMapper).toEntity(request, "textiles");
        }

        @Test
        @DisplayName("slug availability is checked BEFORE saving")
        void checksSlugBeforeSaving() {
            CategoryRequest request = new CategoryRequest("Jewelry", null);
            stubCreate(request, "jewelry");
            when(categoryRepository.existsBySlug("jewelry")).thenReturn(false);

            service.create(request);

            InOrder order = inOrder(categoryRepository);
            order.verify(categoryRepository).existsBySlug("jewelry");
            order.verify(categoryRepository).save(any(Category.class));
        }

        @Test
        @DisplayName("409 – slug already in use: DuplicateSlugException carrying the slug, nothing mapped or saved")
        void duplicatedSlug() {
            when(categoryRepository.existsBySlug("ceramics")).thenReturn(true);
            CategoryRequest request = new CategoryRequest("Ceramics", "Another");

            DuplicateSlugException exception =
                    assertThrows(DuplicateSlugException.class, () -> service.create(request));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            assertEquals("ceramics", exception.getSlug());
            verify(categoryRepository, never()).save(any(Category.class));
            verifyNoInteractions(categoryMapper);
        }

        @Test
        @DisplayName("409 – a unique violation at save time (concurrent create) is a conflict, not a 500")
        void uniqueViolationOnSaveIsConflict() {
            CategoryRequest request = new CategoryRequest("Ceramics", null);
            Category toSave = category(null, "Ceramics", "ceramics", null);
            lenient().when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
            when(categoryMapper.toEntity(request, "ceramics")).thenReturn(toSave);
            when(categoryRepository.save(toSave)).thenThrow(new DataIntegrityViolationException("duplicate key"));

            ArtelierException exception = assertThrows(ArtelierException.class, () -> service.create(request));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            verify(categoryMapper, never()).toResponse(any(Category.class));
        }

        @Test
        @DisplayName("an infrastructure failure while saving is propagated and nothing is mapped to a response")
        void saveInfrastructureFailure() {
            CategoryRequest request = new CategoryRequest("Ceramics", null);
            Category toSave = category(null, "Ceramics", "ceramics", null);
            lenient().when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
            when(categoryMapper.toEntity(request, "ceramics")).thenReturn(toSave);
            when(categoryRepository.save(toSave)).thenThrow(new DataAccessResourceFailureException("db down"));

            assertThrows(DataAccessResourceFailureException.class, () -> service.create(request));
            verify(categoryMapper, never()).toResponse(any(Category.class));
        }
    }
}