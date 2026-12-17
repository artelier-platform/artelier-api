package com.artelier.api.shared.upload;

import org.springframework.web.multipart.MultipartFile;

/**
 * A file paired with its per-file metadata after index-based matching.
 *
 * <p>Generic over the metadata type so the same pairing utility can serve
 * products, banners, or any other entity that accepts a list of uploads plus
 * a list of per-upload descriptors.</p>
 *
 * @param file     the uploaded file; never {@code null}
 * @param metadata the metadata that applies to this file; may be {@code null}
 *                 when the client did not provide a descriptor for this index
 * @param <M>      the metadata type
 */
public record FileMetadataPair<M>(MultipartFile file, M metadata) {
}
