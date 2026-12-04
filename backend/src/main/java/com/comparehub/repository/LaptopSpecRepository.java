package com.comparehub.repository;

import com.comparehub.model.LaptopSpec;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface LaptopSpecRepository extends JpaRepository<LaptopSpec, Long> {

    Optional<LaptopSpec> findByProductId(Long productId);

    Optional<LaptopSpec> findByCanonicalKey(String canonicalKey);

    Optional<LaptopSpec> findByProductSourceAndSourceProductId(String productSource, String sourceProductId);
}
