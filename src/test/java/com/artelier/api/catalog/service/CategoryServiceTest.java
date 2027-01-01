package com.artelier.api.catalog.service;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.PageImpl;
import org.mockito.ArgumentMatchers;
import com.artelier.api.shared.exception.NullArgumentException;
import com.artelier.api.catalog.dto.request.CategoryRequest;
import com.artelier.api.catalog.dto.response.CategoryResponse;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.exception.CategoryHasProductsException;
import com.artelier.api.catalog.exception.CategoryNotFoundException;
import com.artelier.api.catalog.exception.DuplicateSlugException;
import com.artelier.api.catalog.mapper.CategoryMapper;
import com.artelier.api.catalog.repository.CategoryRepository;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.impl.CategoryServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock CategoryRepository categoryRepository;
    @Mock CategoryMapper categoryMapper;
    @Mock ProductRepository productRepository;
    @InjectMocks
    CategoryServiceImpl service;

    // ---------- getAll ----------
    @Test
    void getAll_mapsAll() {
        Category c = new Category();
        when(categoryRepository.findAll()).thenReturn(List.of(c));
        CategoryResponse resp = mock(CategoryResponse.class);
        when(categoryMapper.toResponse(c)).thenReturn(resp);

        assertThat(service.getAll()).containsExactly(resp);
    }

    // ---------- create ----------
    @Test
    void create_happyPath() {
        CategoryRequest req = mock(CategoryRequest.class);
        when(req.name()).thenReturn("Ceramics");
        when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
        Category entity = new Category();
        when(categoryMapper.toEntity(req, "ceramics")).thenReturn(entity);
        when(categoryRepository.save(entity)).thenReturn(entity);
        CategoryResponse resp = mock(CategoryResponse.class);
        when(categoryMapper.toResponse(entity)).thenReturn(resp);

        assertThat(service.create(req)).isSameAs(resp);
        verify(categoryRepository).save(entity);
    }

    @Test
    void create_duplicateSlug_throws() {
        CategoryRequest req = mock(CategoryRequest.class);
        when(req.name()).thenReturn("Ceramics");
        when(categoryRepository.existsBySlug("ceramics")).thenReturn(true);

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(DuplicateSlugException.class);
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void create_dataIntegrityViolation_throwsDuplicateSlug() {
        CategoryRequest req = mock(CategoryRequest.class);
        when(req.name()).thenReturn("Ceramics");
        when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
        when(categoryMapper.toEntity(req, "ceramics")).thenReturn(new Category());
        when(categoryRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(DuplicateSlugException.class);
    }

    // ---------- update ----------
    @Test
    void update_happyPath() {
        UUID id = UUID.randomUUID();
        CategoryRequest req = mock(CategoryRequest.class);
        when(req.name()).thenReturn("Ceramics");
        Category existing = new Category();
        existing.setSlug("old-slug");
        when(categoryRepository.findById(id)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
        CategoryResponse resp = mock(CategoryResponse.class);
        when(categoryMapper.toResponse(existing)).thenReturn(resp);

        assertThat(service.update(id, req)).isSameAs(resp);
        verify(categoryMapper).updateEntity(req, "ceramics", existing);
        verify(categoryRepository).flush();
    }

    @Test
    void update_sameSlug_doesNotCheckDuplicates() {
        UUID id = UUID.randomUUID();
        CategoryRequest req = mock(CategoryRequest.class);
        when(req.name()).thenReturn("Ceramics");
        Category existing = new Category();
        existing.setSlug("ceramics");
        when(categoryRepository.findById(id)).thenReturn(Optional.of(existing));

        CategoryResponse resp = mock(CategoryResponse.class);
        when(categoryMapper.toResponse(existing)).thenReturn(resp);

        service.update(id, req);

        verify(categoryRepository, never()).existsBySlug(anyString());
    }

    @Test
    void update_notFound_throws() {
        UUID id = UUID.randomUUID();
        when(categoryRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(id, mock(CategoryRequest.class)))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    void update_newSlugAlreadyUsed_throwsDuplicateSlug() {
        UUID id = UUID.randomUUID();
        CategoryRequest req = mock(CategoryRequest.class);
        when(req.name()).thenReturn("Ceramics");
        Category existing = new Category();
        existing.setSlug("old");
        when(categoryRepository.findById(id)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsBySlug("ceramics")).thenReturn(true);

        assertThatThrownBy(() -> service.update(id, req))
                .isInstanceOf(DuplicateSlugException.class);
    }

    @Test
    void update_dataIntegrityViolation_throwsDuplicateSlug() {
        UUID id = UUID.randomUUID();
        CategoryRequest req = mock(CategoryRequest.class);
        when(req.name()).thenReturn("Ceramics");
        Category existing = new Category();
        existing.setSlug("old");
        when(categoryRepository.findById(id)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsBySlug("ceramics")).thenReturn(false);
        doThrow(new DataIntegrityViolationException("dup"))
                .when(categoryRepository).flush();

        assertThatThrownBy(() -> service.update(id, req))
                .isInstanceOf(DuplicateSlugException.class);
    }

    // ---------- delete ----------
    @Test
    void delete_happyPath() {
        UUID id = UUID.randomUUID();
        Category cat = new Category();
        when(categoryRepository.findById(id)).thenReturn(Optional.of(cat));
        when(productRepository.countByCategoryId(id)).thenReturn(0L);

        service.delete(id);

        verify(categoryRepository).delete(cat);
    }

    @Test
    void delete_notFound_throws() {
        UUID id = UUID.randomUUID();
        when(categoryRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(id))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    void delete_hasProducts_throws() {
        UUID id = UUID.randomUUID();
        Category cat = new Category();
        when(categoryRepository.findById(id)).thenReturn(Optional.of(cat));
        when(productRepository.countByCategoryId(id)).thenReturn(3L);

        assertThatThrownBy(() -> service.delete(id))
                .isInstanceOf(CategoryHasProductsException.class);
        verify(categoryRepository, never()).delete((Category) any());
    }

    @Test
    void search_mapsPageAndCapsSize() {
        Category cat = new Category();
        CategoryResponse response = mock(CategoryResponse.class);
        when(categoryRepository.findAll(ArgumentMatchers.<Specification<Category>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(cat)));
        when(categoryMapper.toResponse(cat)).thenReturn(response);

        assertThat(service.search("cera", PageRequest.of(0, 500)).getContent()).containsExactly(response);

        verify(categoryRepository).findAll(ArgumentMatchers.<Specification<Category>>any(),
                eq(PageRequest.of(0, 100, Sort.by("name"))));
    }

    @Test
    void search_nullPageable_throws() {
        assertThatThrownBy(() -> service.search(null, null))
                .isInstanceOf(NullArgumentException.class);
        verifyNoInteractions(categoryRepository);
    }
}
