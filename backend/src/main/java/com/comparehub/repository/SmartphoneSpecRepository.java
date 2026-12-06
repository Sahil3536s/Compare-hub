package com.comparehub.repository;

import com.comparehub.model.SmartphoneSpec;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SmartphoneSpecRepository extends JpaRepository<SmartphoneSpec, Long> {

    Optional<SmartphoneSpec> findByProductId(Long productId);

    Optional<SmartphoneSpec> findByCanonicalKey(String canonicalKey);

    Optional<SmartphoneSpec> findByProductSourceAndSourceProductId(String productSource, String sourceProductId);
}
