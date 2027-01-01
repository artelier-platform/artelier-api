
package com.artelier.api.catalog.service;

import com.artelier.api.catalog.dto.request.ProductImageRequest;
import com.artelier.api.catalog.dto.response.ProductImageResponse;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.entity.ProductImage;
import com.artelier.api.catalog.mapper.ProductImageMapper;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.catalog.service.impl.ProductImageServiceImpl;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.upload.CloudinaryBatchUploader;
import com.artelier.api.shared.upload.ImageValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProductImageServiceImpl} covering attachment,
 * replacement, single-image removal, and asset cleanup.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProductImageServiceImpl")
class ProductImageServiceTest {

    @Mock
    private ProductImageMapper mapper;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CloudinaryBatchUploader batchUploader;

    @InjectMocks
    private ProductImageServiceImpl service;

    private MultipartFile file1;
    private MultipartFile file2;
    private ProductImageRequest metaPrimary;

    @BeforeEach
    void setUp() {
        file1 = mock(MultipartFile.class);
        file2 = mock(MultipartFile.class);
        metaPrimary = mock(ProductImageRequest.class);
    }

    // -------------------------------------------------------------------------
    // attachImages
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("attachImages")
    class AttachImages {

        @Test
        @DisplayName("returns empty list when files are null")
        void attachImages_nullFiles_returnsEmpty() {
            assertThat(service.attachImages(new Product(), null, null)).isEmpty();
            verifyNoInteractions(batchUploader);
        }

        @Test
        @DisplayName("returns empty list when files are empty")
        void attachImages_emptyFiles_returnsEmpty() {
            assertThat(service.attachImages(new Product(), List.of(), null)).isEmpty();
            verifyNoInteractions(batchUploader);
        }

        @Test
        @DisplayName("throws bad request when more than one image is marked primary")
        void attachImages_moreThanOnePrimary_throwsBadRequest() {
            when(metaPrimary.isPrimary()).thenReturn(true);
            ProductImageRequest metaPrimary2 = mock(ProductImageRequest.class);
            when(metaPrimary2.isPrimary()).thenReturn(true);

            Product product = new Product();
            List<MultipartFile> files = List.of(file1, file2);
            List<ProductImageRequest> metas = List.of(metaPrimary, metaPrimary2);

            try (MockedStatic<ImageValidator> iv = mockStatic(ImageValidator.class)) {
                assertThatThrownBy(() -> service.attachImages(product, files, metas))
                        .isInstanceOf(ArtelierException.class);
                iv.verify(() -> ImageValidator.validate(any()), times(2));
                verifyNoInteractions(batchUploader);
            }
        }

        @Test
        @DisplayName("marks first image as primary when none is specified")
        void attachImages_noPrimary_marksFirstAsPrimary() {
            CloudinaryUploadResponse up1 = mock(CloudinaryUploadResponse.class);
            CloudinaryUploadResponse up2 = mock(CloudinaryUploadResponse.class);
            when(batchUploader.uploadAll(anyList())).thenReturn(List.of(up1, up2));

            ProductImage img1 = imageWithId();
            ProductImage img2 = imageWithId();
            when(mapper.toEntity(up1, true, 0)).thenReturn(img1);
            when(mapper.toEntity(up2, false, 1)).thenReturn(img2);

            ProductImageResponse r1 = mock(ProductImageResponse.class);
            ProductImageResponse r2 = mock(ProductImageResponse.class);
            when(mapper.toResponse(img1)).thenReturn(r1);
            when(mapper.toResponse(img2)).thenReturn(r2);

            Product product = new Product();
            List<ProductImageResponse> result;
            try (MockedStatic<ImageValidator> iv = mockStatic(ImageValidator.class)) {
                result = service.attachImages(product, List.of(file1, file2), null);
                iv.verify(() -> ImageValidator.validate(any()), times(2));
            }

            assertThat(result).containsExactly(r1, r2);
            assertThat(product.getImages()).containsExactly(img1, img2);
            assertThat(img1.getProduct()).isSameAs(product);
            assertThat(img2.getProduct()).isSameAs(product);
        }

        @Test
        @DisplayName("rolls back uploaded assets when entity mapping fails")
        void attachImages_mapperFails_rollsBackUploadedAssets() {
            CloudinaryUploadResponse up1 = mock(CloudinaryUploadResponse.class);
            when(up1.getPublicId()).thenReturn("id1");
            when(batchUploader.uploadAll(anyList())).thenReturn(List.of(up1));
            when(mapper.toEntity(any(), anyBoolean(), anyInt()))
                    .thenThrow(new RuntimeException("map fail"));

            Product product = new Product();
            List<MultipartFile> files = List.of(file1);

            try (MockedStatic<ImageValidator> iv = mockStatic(ImageValidator.class)) {
                assertThatThrownBy(() -> service.attachImages(product, files, null))
                        .isInstanceOf(RuntimeException.class)
                        .hasMessage("map fail");
                iv.verify(() -> ImageValidator.validate(any()), times(1));
            }

            verify(batchUploader).deleteAll(List.of("id1"));
        }
    }

    // -------------------------------------------------------------------------
    // replaceImages
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("replaceImages")
    class ReplaceImages {

        @Test
        @DisplayName("clears existing images and schedules old assets for deletion")
        void replaceImages_clearsOldAndDeletesOldAssets() {
            ProductImage oldImg = new ProductImage();
            oldImg.setCloudinaryId("old-id");
            Product product = new Product();
            product.getImages().add(oldImg);

            CloudinaryUploadResponse up = mock(CloudinaryUploadResponse.class);
            when(batchUploader.uploadAll(anyList())).thenReturn(List.of(up));
            ProductImage newImg = imageWithId();
            when(mapper.toEntity(up, true, 0)).thenReturn(newImg);
            ProductImageResponse response = mock(ProductImageResponse.class);
            when(mapper.toResponse(newImg)).thenReturn(response);

            try (MockedStatic<ImageValidator> iv = mockStatic(ImageValidator.class)) {
                service.replaceImages(product, List.of(file1), null);
                iv.verify(() -> ImageValidator.validate(any()), times(1));
            }

            assertThat(product.getImages()).containsExactly(newImg);
            verify(productRepository).flush();
            verify(batchUploader).deleteAll(List.of("old-id"));
        }

        @Test
        @DisplayName("returns empty list when files are empty")
        void replaceImages_emptyFiles_returnsEmpty() {
            assertThat(service.replaceImages(new Product(), List.of(), null)).isEmpty();
            verifyNoInteractions(batchUploader);
        }
    }

    // -------------------------------------------------------------------------
    // deleteAssets
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("deleteAssets")
    class DeleteAssets {

        @Test
        @DisplayName("does nothing when list is null")
        void deleteAssets_nullList_noOp() {
            service.deleteAssets(null);
            verifyNoInteractions(batchUploader);
        }

        @Test
        @DisplayName("does nothing when list is empty")
        void deleteAssets_emptyList_noOp() {
            service.deleteAssets(List.of());
            verifyNoInteractions(batchUploader);
        }

        @Test
        @DisplayName("delegates cloudinary IDs to batch uploader")
        void deleteAssets_delegatesIds() {
            ProductImage a = new ProductImage();
            a.setCloudinaryId("a");
            ProductImage b = new ProductImage();
            b.setCloudinaryId("b");

            service.deleteAssets(List.of(a, b));

            verify(batchUploader).deleteAll(List.of("a", "b"));
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static ProductImage imageWithId() {
        ProductImage img = new ProductImage();
        img.setId(UUID.randomUUID());
        img.setCloudinaryId(UUID.randomUUID().toString());
        return img;
    }
}
