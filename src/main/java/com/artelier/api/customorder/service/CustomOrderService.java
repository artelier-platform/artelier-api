package com.artelier.api.customorder.service;

import com.artelier.api.customorder.dto.request.CustomOrderRequest;
import com.artelier.api.customorder.dto.response.CustomOrderResponse;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface CustomOrderService {

    CustomOrderResponse create(UUID userId, CustomOrderRequest request, List<MultipartFile> images);

    Page<CustomOrderResponse> list(String search, CustomOrderStatus status, Pageable pageable);

    CustomOrderResponse getById(UUID id);

    CustomOrderResponse updateStatus(UUID id, CustomOrderStatus status);
}
