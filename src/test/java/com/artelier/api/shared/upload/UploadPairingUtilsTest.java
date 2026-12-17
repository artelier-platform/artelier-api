package com.artelier.api.shared.upload;

import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class UploadPairingUtilsTest {

    @Test
    void pair_nullFiles_returnsEmpty() {
        assertThat(UploadPairingUtils.pair(null, List.of("a"))).isEmpty();
    }

    @Test
    void pair_emptyFiles_returnsEmpty() {
        assertThat(UploadPairingUtils.pair(List.of(), List.of("a"))).isEmpty();
    }

    @Test
    void pair_nullMetadata_allNulls() {
        MultipartFile f1 = mock(MultipartFile.class);
        MultipartFile f2 = mock(MultipartFile.class);
        List<FileMetadataPair<String>> pairs = UploadPairingUtils.pair(List.of(f1, f2), null);

        assertThat(pairs)
                .hasSize(2)
                .allMatch(p -> p.metadata() == null)
                .extracting(FileMetadataPair::file)
                .containsExactly(f1, f2);
    }

    @Test
    void pair_shorterMetadata_fillsNulls() {
        MultipartFile f1 = mock(MultipartFile.class);
        MultipartFile f2 = mock(MultipartFile.class);
        List<FileMetadataPair<String>> pairs = UploadPairingUtils.pair(List.of(f1, f2), List.of("m1"));
        assertThat(pairs).extracting(FileMetadataPair::metadata).containsExactly("m1", null);
    }

    @Test
    void pair_longerMetadata_ignoresExtra() {
        MultipartFile f1 = mock(MultipartFile.class);
        List<FileMetadataPair<String>> pairs =
                UploadPairingUtils.pair(List.of(f1), List.of("m1", "m2"));
        assertThat(pairs).hasSize(1);
        assertThat(pairs.getFirst().metadata()).isEqualTo("m1");
    }

    @Test
    void pair_sameSize_pairs1to1() {
        MultipartFile f1 = mock(MultipartFile.class);
        MultipartFile f2 = mock(MultipartFile.class);
        List<FileMetadataPair<String>> pairs =
                UploadPairingUtils.pair(List.of(f1, f2), List.of("a", "b"));
        assertThat(pairs).extracting(FileMetadataPair::metadata).containsExactly("a", "b");
        assertThat(pairs).extracting(FileMetadataPair::file).containsExactly(f1, f2);
    }
}