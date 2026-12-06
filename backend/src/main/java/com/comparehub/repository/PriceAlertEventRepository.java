package com.comparehub.repository;

import com.comparehub.model.PriceAlertEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PriceAlertEventRepository extends JpaRepository<PriceAlertEvent, Long> {

    List<PriceAlertEvent> findTop10ByAlertIdOrderByCreatedAtDesc(Long alertId);
}
