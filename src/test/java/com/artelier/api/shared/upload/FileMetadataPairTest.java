package com.artelier.api.shared.upload;

import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class FileMetadataPairTest {

    @Test
    void accessorsAndEquality() {
        MultipartFile f1 = mock(MultipartFile.class);
        MultipartFile f2 = mock(MultipartFile.class);
        FileMetadataPair<String> a = new FileMetadataPair<>(f1, "meta");
        FileMetadataPair<String> b = new FileMetadataPair<>(f1, "meta");
        FileMetadataPair<String> c = new FileMetadataPair<>(f2, "meta");

        assertThat(a)
                .satisfies(pair -> {
                    assertThat(pair.file()).isSameAs(f1);
                    assertThat(pair.metadata()).isEqualTo("meta");
                })
                .isEqualTo(b)
                .hasSameHashCodeAs(b)
                .isNotEqualTo(c);
    }
}