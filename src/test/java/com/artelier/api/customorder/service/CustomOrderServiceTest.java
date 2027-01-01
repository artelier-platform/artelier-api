package com.artelier.api.customorder.service;

import com.artelier.api.customorder.dto.request.CustomOrderRequest;
import com.artelier.api.customorder.entity.CustomOrder;
import com.artelier.api.customorder.enums.CustomOrderStatus;
import com.artelier.api.customorder.repository.CustomOrderRepository;
import com.artelier.api.customorder.service.impl.CustomOrderServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.upload.CloudinaryBatchUploader;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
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
}
