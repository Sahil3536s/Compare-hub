package com.comparehub.repository;

import com.comparehub.model.EmailUnsubscribeToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmailUnsubscribeTokenRepository extends JpaRepository<EmailUnsubscribeToken, Long> {

    Optional<EmailUnsubscribeToken> findByTokenHash(String tokenHash);

    List<EmailUnsubscribeToken> findByUserIdAndStatus(Long userId, String status);

    long countByUserIdAndStatusAndExpiresAtAfter(Long userId, String status, Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE email_unsubscribe_tokens
            SET status = 'USED',
                used_at = CURRENT_TIMESTAMP
            WHERE token_hash = :tokenHash
              AND status = 'ACTIVE'
              AND used_at IS NULL
              AND revoked_at IS NULL
              AND expires_at > CURRENT_TIMESTAMP
            """, nativeQuery = true)
    int consumeActiveToken(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query(value = """
            DELETE FROM email_unsubscribe_tokens
            WHERE id IN (
                SELECT id FROM email_unsubscribe_tokens
                WHERE expires_at < :expiredCutoff
                   OR (status = 'USED' AND used_at IS NOT NULL AND used_at < :settledCutoff)
                   OR (status = 'REVOKED' AND revoked_at IS NOT NULL AND revoked_at < :settledCutoff)
                LIMIT :batchSize
            )
            """, nativeQuery = true)
    int deleteExpiredOrSettledBatch(@Param("expiredCutoff") Instant expiredCutoff,
                                    @Param("settledCutoff") Instant settledCutoff,
                                    @Param("batchSize") int batchSize);
}
