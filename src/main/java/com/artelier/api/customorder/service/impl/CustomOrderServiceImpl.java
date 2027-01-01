package com.artelier.api.customorder.service.impl;

import com.artelier.api.customorder.dto.request.CustomOrderRequest;
import com.artelier.api.customorder.dto.response.CustomOrderResponse;
import com.artelier.api.customorder.entity.CustomOrder;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.repository.CustomOrderRepository;
import com.artelier.api.customorder.repository.CustomOrderSpecs;
import com.artelier.api.customorder.service.CustomOrderService;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.upload.CloudinaryBatchUploader;
import com.artelier.api.shared.upload.ImageValidator;
import com.artelier.api.shared.web.PageUtils;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomOrderServiceImpl implements CustomOrderService {

    static final int MAX_IMAGES = 5;
    static final String FOLDER = "artelier/custom-orders";

    private static final PageUtils.PagePolicy PAGE_POLICY = new PageUtils.PagePolicy(
            Set.of("createdAt", "status"),
            Sort.by(Sort.Direction.DESC, "createdAt"),
            100
    );

    private final CustomOrderRepository customOrderRepository;
    private final UserRepository userRepository;
    private final CloudinaryBatchUploader uploader;
    private final TransactionTemplate transactionTemplate;

    /** Uploads run outside the transaction; assets are removed if persisting fails. */
    @Override
    public CustomOrderResponse create(UUID userId, CustomOrderRequest request, List<MultipartFile> images) {
        List<MultipartFile> files = images == null ? List.of() : images;
        if (files.size() > MAX_IMAGES) {
            throw ArtelierException.badRequest("A custom order accepts up to " + MAX_IMAGES + " images");
        }
        files.forEach(ImageValidator::validate);

        List<CloudinaryUploadResponse> uploads = uploader.uploadAll(files, FOLDER);
        try {
            return transactionTemplate.execute(tx -> {
                CustomOrder order = CustomOrder.builder()
                        .user(userRepository.findById(userId)
                                .orElseThrow(() -> UserNotFoundException.of(userId)))
                        .description(request.description().trim())
                        .build();
                uploads.forEach(u -> order.addImage(u.getSecureUrl(), u.getPublicId()));
                return CustomOrderResponse.from(customOrderRepository.saveAndFlush(order));
            });
        } catch (RuntimeException e) {
            uploader.deleteAll(uploads.stream().map(CloudinaryUploadResponse::getPublicId).toList());
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CustomOrderResponse> list(String search, CustomOrderStatus status, Pageable pageable) {
        Specification<CustomOrder> spec = Specification
                .where(CustomOrderSpecs.hasStatus(status))
                .and(CustomOrderSpecs.matches(search));
        return customOrderRepository.findAll(spec, PageUtils.sanitize(pageable, PAGE_POLICY))
                .map(CustomOrderResponse::from);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomOrderResponse getById(UUID id) {
        return CustomOrderResponse.from(find(id));
    }

    @Override
    @Transactional
    public CustomOrderResponse updateStatus(UUID id, CustomOrderStatus status) {
        CustomOrder order = find(id);
        if (!order.getStatus().canTransitionTo(status)) {
            throw ArtelierException.conflict(
                    "Cannot change a custom order from " + order.getStatus() + " to " + status);
        }
        order.setStatus(status);
        return CustomOrderResponse.from(customOrderRepository.saveAndFlush(order));
    }

    private CustomOrder find(UUID id) {
        return customOrderRepository.findById(id)
                .orElseThrow(() -> ArtelierException.notFound("Custom order not found"));
    }
}
