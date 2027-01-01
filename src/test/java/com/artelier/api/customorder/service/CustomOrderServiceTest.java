package com.artelier.api.customorder.service;

import com.artelier.api.customorder.dto.request.CustomOrderRequest;
import com.artelier.api.customorder.entity.CustomOrder;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.repository.CustomOrderRepository;
import com.artelier.api.integration.cloudinary.dto.response.CloudinaryUploadResponse;
import com.artelier.api.customorder.service.impl.CustomOrderServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.upload.CloudinaryBatchUploader;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomOrderServiceTest {

    @Mock private CustomOrderRepository customOrderRepository;
    @Mock private UserRepository userRepository;
    @Mock private CloudinaryBatchUploader uploader;
    @Mock private TransactionTemplate transactionTemplate;
    @InjectMocks private CustomOrderServiceImpl service;

    @Test
    void rejectsMoreThanFiveImagesBeforeUploading() {
        List<MultipartFile> files = Collections.nCopies(6, mock(MultipartFile.class));

        assertThatThrownBy(() -> service.create(UUID.randomUUID(), new CustomOrderRequest("A bowl"), files))
                .isInstanceOf(ArtelierException.class);

        verifyNoInteractions(uploader, customOrderRepository);
    }

    @Test
    void rejectsInvalidStatusTransition() {
        UUID id = UUID.randomUUID();
        CustomOrder order = CustomOrder.builder().id(id).status(CustomOrderStatus.COMPLETED).build();
        when(customOrderRepository.findById(id)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.updateStatus(id, CustomOrderStatus.NEW))
                .isInstanceOf(ArtelierException.class);
    }

    @Test
    void finalStatusesCannotChange() {
        for (CustomOrderStatus target : CustomOrderStatus.values()) {
            assertThat(CustomOrderStatus.REJECTED.canTransitionTo(target)).isFalse();
            assertThat(CustomOrderStatus.COMPLETED.canTransitionTo(target)).isFalse();
        }
    }

    private static List<MultipartFile> onePng() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        return List.of(new MockMultipartFile("images", "ref.png", "image/png", png));
    }

    private static CloudinaryUploadResponse uploaded() {
        CloudinaryUploadResponse response = new CloudinaryUploadResponse();
        response.setPublicId("artelier/custom-orders/ref");
        response.setSecureUrl("https://res.cloudinary.com/demo/ref.png");
        return response;
    }

    private void runTransactionsInline() {
        when(transactionTemplate.execute(any())).thenAnswer(invocation ->
                invocation.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
    }

    private static CustomOrder order(UUID id, CustomOrderStatus status) {
        User user = User.builder().id(UUID.randomUUID()).firstName("Ana").lastName("Perez").build();
        return CustomOrder.builder().id(id).user(user).description("A bowl").status(status).build();
    }

    @Test
    void createsOrderWithUploadedImages() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).firstName("Ana").lastName("Perez").build();
        runTransactionsInline();
        when(uploader.uploadAll(anyList(), eq("artelier/custom-orders"))).thenReturn(List.of(uploaded()));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(customOrderRepository.saveAndFlush(any(CustomOrder.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.create(userId, new CustomOrderRequest("  A bowl  "), onePng());

        assertThat(response.description()).isEqualTo("A bowl");
        assertThat(response.status()).isEqualTo(CustomOrderStatus.NEW);
        assertThat(response.imageUrls()).containsExactly("https://res.cloudinary.com/demo/ref.png");
    }

    @Test
    void removesUploadsWhenPersistingFails() {
        UUID userId = UUID.randomUUID();
        runTransactionsInline();
        when(uploader.uploadAll(anyList(), eq("artelier/custom-orders"))).thenReturn(List.of(uploaded()));
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(userId, new CustomOrderRequest("A bowl"), onePng()))
                .isInstanceOf(ArtelierException.class);

        verify(uploader).deleteAll(List.of("artelier/custom-orders/ref"));
    }

    @Test
    void listsAndReturnsDetail() {
        UUID id = UUID.randomUUID();
        CustomOrder order = order(id, CustomOrderStatus.NEW);
        when(customOrderRepository.findAll(
                org.mockito.ArgumentMatchers.<Specification<CustomOrder>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order)));
        when(customOrderRepository.findById(id)).thenReturn(Optional.of(order));

        assertThat(service.list(null, null, PageRequest.of(0, 20)).getContent()).hasSize(1);
        assertThat(service.getById(id).id()).isEqualTo(id);
    }

    @Test
    void failsWhenOrderDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(customOrderRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getById(id)).isInstanceOf(ArtelierException.class);
    }

    @Test
    void appliesValidStatusChange() {
        UUID id = UUID.randomUUID();
        CustomOrder order = order(id, CustomOrderStatus.NEW);
        when(customOrderRepository.findById(id)).thenReturn(Optional.of(order));
        when(customOrderRepository.saveAndFlush(order)).thenReturn(order);

        assertThat(service.updateStatus(id, CustomOrderStatus.IN_REVIEW).status())
                .isEqualTo(CustomOrderStatus.IN_REVIEW);
    }
}
