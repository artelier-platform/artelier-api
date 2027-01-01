package com.artelier.api.customorder.repository;

import com.artelier.api.customorder.entity.CustomOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.UUID;

public interface CustomOrderRepository
        extends JpaRepository<CustomOrder, UUID>, JpaSpecificationExecutor<CustomOrder> {
}
