package com.comparehub.repository;

import com.comparehub.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findByUnsubscribeTokenHash(String unsubscribeTokenHash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE users
            SET email_alerts_consent = FALSE,
                push_alerts_consent = FALSE,
                unsubscribe_token_hash = NULL
            WHERE unsubscribe_token_hash = :tokenHash
            """, nativeQuery = true)
    int consumeLegacyUnsubscribeToken(@Param("tokenHash") String tokenHash);
}
