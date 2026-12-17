package com.artelier.api.shared.upload;

import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.integration.cloudinary.service.CloudinaryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("CloudinaryBatchUploader")
class CloudinaryBatchUploaderTest {

    private static final String IMAGE = CloudinaryService.RESOURCE_IMAGE;

    @Mock
    private CloudinaryService cloudinaryService;

    private CloudinaryBatchUploader uploader() {
        return new CloudinaryBatchUploader(cloudinaryService);
    }

    private static MultipartFile file(String name) {
        return new MockMultipartFile("file", name, "image/png", new byte[]{1, 2, 3});
    }

    private static CloudinaryUploadResponse uploaded(String publicId) {
        CloudinaryUploadResponse response = mock(CloudinaryUploadResponse.class);
        when(response.getPublicId()).thenReturn(publicId);
        return response;
    }

    @Nested
    @DisplayName("uploadAll")
    class UploadAll {

        @Test
        @DisplayName("empty list: returns an empty list and never talks to Cloudinary")
        void emptyList() {
            List<CloudinaryUploadResponse> result = uploader().uploadAll(List.of());

            assertThat(result).isEmpty();
            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("all uploads succeed: responses keep the input order, files are uploaded in order, nothing is deleted")
        void allSucceed() {
            MultipartFile f1 = file("a.png");
            MultipartFile f2 = file("b.png");
            MultipartFile f3 = file("c.png");
            CloudinaryUploadResponse r1 = uploaded("img/a");
            CloudinaryUploadResponse r2 = uploaded("img/b");
            CloudinaryUploadResponse r3 = uploaded("img/c");
            when(cloudinaryService.upload(f1)).thenReturn(r1);
            when(cloudinaryService.upload(f2)).thenReturn(r2);
            when(cloudinaryService.upload(f3)).thenReturn(r3);

            List<CloudinaryUploadResponse> result = uploader().uploadAll(List.of(f1, f2, f3));

            assertThat(result).containsExactly(r1, r2, r3);
            InOrder order = inOrder(cloudinaryService);
            order.verify(cloudinaryService).upload(f1);
            order.verify(cloudinaryService).upload(f2);
            order.verify(cloudinaryService).upload(f3);
            verify(cloudinaryService, never()).delete(anyString(), anyString());
            verifyNoMoreInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("first upload fails: the same exception is rethrown and there is nothing to roll back")
        void firstUploadFails() {
            MultipartFile f1 = file("a.png");
            MultipartFile f2 = file("b.png");
            RuntimeException failure = new IllegalStateException("cloudinary down");
            when(cloudinaryService.upload(f1)).thenThrow(failure);
            List<MultipartFile> files = List.of(f1, f2);
            CloudinaryBatchUploader uploader = uploader();

            assertThatThrownBy(() -> uploader.uploadAll(files)).isSameAs(failure);

            verify(cloudinaryService, never()).upload(f2);
            verify(cloudinaryService, never()).delete(anyString(), anyString());
        }

        @Test
        @DisplayName("a later upload fails: already uploaded assets are deleted as images, in upload order, "
                + "the failed file is not deleted and the remaining files are not uploaded")
        void laterUploadFails_rollsBack() {
            MultipartFile f1 = file("a.png");
            MultipartFile f2 = file("b.png");
            MultipartFile f3 = file("c.png");
            MultipartFile f4 = file("d.png");
            RuntimeException failure = new IllegalStateException("quota exceeded");
            CloudinaryUploadResponse r1 = uploaded("img/a");
            CloudinaryUploadResponse r2 = uploaded("img/b");
            when(cloudinaryService.upload(f1)).thenReturn(r1);
            when(cloudinaryService.upload(f2)).thenReturn(r2);
            when(cloudinaryService.upload(f3)).thenThrow(failure);
            List<MultipartFile> files = List.of(f1, f2, f3, f4);
            CloudinaryBatchUploader uploader = uploader();

            assertThatThrownBy(() -> uploader.uploadAll(files)).isSameAs(failure);

            InOrder order = inOrder(cloudinaryService);
            order.verify(cloudinaryService).delete("img/a", IMAGE);
            order.verify(cloudinaryService).delete("img/b", IMAGE);
            verify(cloudinaryService, never()).upload(f4);
            verify(cloudinaryService, times(2)).delete(anyString(), eq(IMAGE));
            verify(cloudinaryService, never()).delete(anyString(), eq(CloudinaryService.RESOURCE_RAW));
        }

        @Test
        @DisplayName("rollback is best effort: a failing delete does not stop the others and the original error wins")
        void rollbackFailureDoesNotMaskOriginalError() {
            MultipartFile f1 = file("a.png");
            MultipartFile f2 = file("b.png");
            MultipartFile f3 = file("c.png");
            RuntimeException uploadFailure = new IllegalStateException("upload failed");
            CloudinaryUploadResponse r1 = uploaded("img/a");
            CloudinaryUploadResponse r2 = uploaded("img/b");
            when(cloudinaryService.upload(f1)).thenReturn(r1);
            when(cloudinaryService.upload(f2)).thenReturn(r2);
            when(cloudinaryService.upload(f3)).thenThrow(uploadFailure);
            doThrow(new IllegalStateException("delete failed")).when(cloudinaryService).delete("img/a", IMAGE);
            List<MultipartFile> files = List.of(f1, f2, f3);
            CloudinaryBatchUploader uploader = uploader();

            assertThatThrownBy(() -> uploader.uploadAll(files)).isSameAs(uploadFailure);

            verify(cloudinaryService).delete("img/a", IMAGE);
            verify(cloudinaryService).delete("img/b", IMAGE);
        }
    }

    @Nested
    @DisplayName("deleteAll")
    class DeleteAll {

        @Test
        @DisplayName("null list: nothing to do, no error")
        void nullList() {
            CloudinaryBatchUploader uploader = uploader();

            assertThatCode(() -> uploader.deleteAll(null)).doesNotThrowAnyException();

            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("empty list: nothing to do, no error")
        void emptyList() {
            CloudinaryBatchUploader uploader = uploader();

            assertThatCode(() -> uploader.deleteAll(List.of())).doesNotThrowAnyException();

            verifyNoInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("every public id is deleted exactly once as an image resource, never as raw")
        void deletesEveryIdAsImage() {
            uploader().deleteAll(List.of("img/a", "img/b", "img/c"));

            verify(cloudinaryService).delete("img/a", IMAGE);
            verify(cloudinaryService).delete("img/b", IMAGE);
            verify(cloudinaryService).delete("img/c", IMAGE);
            verifyNoMoreInteractions(cloudinaryService);
        }

        @Test
        @DisplayName("one delete fails: the others are still attempted and nothing is thrown")
        void oneFailureDoesNotStopTheRest() {
            doThrow(new IllegalStateException("not found")).when(cloudinaryService).delete("img/b", IMAGE);
            CloudinaryBatchUploader uploader = uploader();
            List<String> ids = List.of("img/a", "img/b", "img/c");

            assertThatCode(() -> uploader.deleteAll(ids)).doesNotThrowAnyException();

            verify(cloudinaryService).delete("img/a", IMAGE);
            verify(cloudinaryService).delete("img/b", IMAGE);
            verify(cloudinaryService).delete("img/c", IMAGE);
        }

        @Test
        @DisplayName("every delete fails: all are attempted and nothing is thrown")
        void allFailuresAreSwallowed() {
            doThrow(new IllegalStateException("down")).when(cloudinaryService).delete(anyString(), anyString());
            CloudinaryBatchUploader uploader = uploader();
            List<String> ids = List.of("img/a", "img/b");

            assertThatCode(() -> uploader.deleteAll(ids)).doesNotThrowAnyException();

            verify(cloudinaryService, times(2)).delete(anyString(), eq(IMAGE));
        }
    }
}