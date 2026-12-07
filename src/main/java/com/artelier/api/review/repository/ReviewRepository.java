package com.artelier.api.review.repository;

import com.artelier.api.review.entity.Review;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

@SuppressWarnings("unused")
public interface ReviewRepository extends JpaRepository<Review, UUID> {

}
