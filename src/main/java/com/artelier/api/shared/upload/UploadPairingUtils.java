package com.artelier.api.shared.upload;

import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility methods for pairing uploaded files with their per-file metadata.
 *
 * <p>Clients typically send a list of files and a parallel list of metadata
 * descriptors. This utility pairs them by index: the file at position {@code i}
 * is matched with the metadata at position {@code i}. When the metadata list
 * is shorter than the file list, the extra files are paired with {@code null},
 * letting the caller apply its own defaults.</p>
 *
 * <p>Pairing is deliberately free of business rules: it does not validate the
 * files, enforce a single primary, assign sort orders, or reject anything.
 * Those decisions belong to the calling service, which knows the domain
 * invariants of the entity it is handling.</p>
 *
 * <p>All methods are pure and stateless.</p>
 */
public final class UploadPairingUtils {

    private UploadPairingUtils() {
        // utility class
    }

    /**
     * Pairs each file with the metadata at the same index.
     *
     * <p>If {@code files} is {@code null} or empty, an empty list is returned.
     * If {@code metadata} is {@code null} or shorter than {@code files}, the
     * unmatched files are paired with {@code null} metadata. Metadata entries
     * beyond the number of files are ignored.</p>
     *
     * @param files    the uploaded files; may be {@code null}
     * @param metadata the per-file metadata; may be {@code null}
     * @param <M>      the metadata type
     * @return an immutable list of pairs, in file order; never {@code null}
     */
    public static <M> List<FileMetadataPair<M>> pair(
            List<MultipartFile> files,
            List<M> metadata
    ) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }

        List<FileMetadataPair<M>> pairs = new ArrayList<>(files.size());
        for (int i = 0; i < files.size(); i++) {
            M meta = (metadata != null && i < metadata.size()) ? metadata.get(i) : null;
            pairs.add(new FileMetadataPair<>(files.get(i), meta));
        }
        return List.copyOf(pairs);
    }
}

