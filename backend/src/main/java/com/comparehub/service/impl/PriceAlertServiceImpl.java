package com.comparehub.service.impl;

import com.comparehub.dto.PriceAlertEventDto;
import com.comparehub.dto.PriceAlertRequestDto;
import com.comparehub.dto.PriceAlertResponseDto;
import com.comparehub.exception.BadRequestException;
import com.comparehub.exception.DuplicateResourceException;
import com.comparehub.exception.ResourceNotFoundException;
import com.comparehub.model.PriceAlert;
import com.comparehub.model.PriceAlertEvent;
import com.comparehub.model.Product;
import com.comparehub.model.User;
import com.comparehub.repository.PriceAlertEventRepository;
import com.comparehub.repository.PriceAlertRepository;
import com.comparehub.repository.ProductRepository;
import com.comparehub.repository.UserRepository;
import com.comparehub.service.PriceAlertService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PriceAlertServiceImpl implements PriceAlertService {

    private final PriceAlertRepository priceAlertRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;

    private PriceAlertEventRepository priceAlertEventRepository;

    @Autowired(required = false)
    public void setPriceAlertEventRepository(PriceAlertEventRepository priceAlertEventRepository) {
        this.priceAlertEventRepository = priceAlertEventRepository;
    }

    @Override
    @Transactional
    public PriceAlertResponseDto createPriceAlert(PriceAlertRequestDto request) {
        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + request.getUserId()));

        Product product = productRepository.findById(request.getProductId())
                .orElseGet(() -> {
                    if (request.getProductName() != null && !request.getProductName().isBlank()) {
                        List<Product> matches = productRepository.findByNameContainingIgnoreCase(request.getProductName());
                        if (!matches.isEmpty()) {
                            return matches.get(0);
                        }
                        return productRepository.save(Product.builder()
                                .name(request.getProductName())
                                .category("General")
                                .build());
                    }
                    List<Product> all = productRepository.findAll();
                    if (!all.isEmpty()) {
                        return all.get(0);
                    }
                    return productRepository.save(Product.builder()
                            .name("Sample Product")
                            .category("General")
                            .build());
                });

        // Prevent accidental duplicate alerts for the same product
        List<PriceAlert> existingActive = priceAlertRepository.findByUserIdAndActiveTrue(request.getUserId());
        boolean alreadyExists = existingActive.stream()
                .anyMatch(a -> a.getProduct().getId().equals(product.getId()));
        if (alreadyExists) {
            throw new DuplicateResourceException("An active price alert already exists for " + product.getName() + ".");
        }

        boolean active = request.getActive() != null ? request.getActive() : true;
        PriceAlert alert = PriceAlert.builder()
                .user(user)
                .product(product)
                .targetPrice(request.getTargetPrice())
                .preferredMerchant(request.getMerchant())
                .active(active)
                .alertStatus(active ? "ACTIVE" : "PAUSED")
                .notificationStatus("PENDING")
                .build();

        PriceAlert savedAlert = priceAlertRepository.save(alert);
        return mapToDto(savedAlert);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriceAlertResponseDto> getAlertsByUserId(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found with id: " + userId);
        }
        return priceAlertRepository.findByUserId(userId).stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriceAlertResponseDto> getAllActiveAlerts() {
        return priceAlertRepository.findAll().stream()
                .filter(PriceAlert::getActive)
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void toggleAlertStatus(Long alertId, boolean active) {
        PriceAlert alert = priceAlertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Price alert not found with id: " + alertId));
        alert.setActive(active);
        alert.setAlertStatus(active ? "ACTIVE" : "PAUSED");
        priceAlertRepository.save(alert);
    }

    @Override
    @Transactional
    public void toggleAlertStatus(Long userId, Long alertId, boolean active) {
        PriceAlert alert = priceAlertRepository.findByIdAndUserId(alertId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Price alert not found with id: " + alertId + " for user: " + userId));
        alert.setActive(active);
        alert.setAlertStatus(active ? "ACTIVE" : "PAUSED");
        priceAlertRepository.save(alert);
    }

    @Override
    @Transactional
    public void deleteAlert(Long alertId) {
        if (!priceAlertRepository.existsById(alertId)) {
            throw new ResourceNotFoundException("Price alert not found with id: " + alertId);
        }
        priceAlertRepository.deleteById(alertId);
    }

    @Override
    @Transactional
    public void deleteAlert(Long userId, Long alertId) {
        if (!priceAlertRepository.findByIdAndUserId(alertId, userId).isPresent()) {
            throw new ResourceNotFoundException("Price alert not found with id: " + alertId + " for user: " + userId);
        }
        priceAlertRepository.deleteByIdAndUserId(alertId, userId);
    }

    @Override
    @Transactional
    public Map<String, Object> updateUserNotificationPreferences(
            Long userId,
            Boolean emailAlertsConsent,
            Boolean pushAlertsConsent
    ) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        if (Boolean.TRUE.equals(emailAlertsConsent) && !Boolean.TRUE.equals(user.getEmailVerified())) {
            throw new BadRequestException("Please verify your email address before enabling email price-drop alerts.");
        }
        if (emailAlertsConsent != null) {
            user.setEmailAlertsConsent(emailAlertsConsent);
        }
        if (pushAlertsConsent != null) {
            user.setPushAlertsConsent(pushAlertsConsent);
        }
        User saved = userRepository.save(user);
        return Map.of(
                "userId", saved.getId(),
                "emailVerified", Boolean.TRUE.equals(saved.getEmailVerified()),
                "emailAlertsConsent", Boolean.TRUE.equals(saved.getEmailAlertsConsent()),
                "pushAlertsConsent", Boolean.TRUE.equals(saved.getPushAlertsConsent())
        );
    }

    private PriceAlertResponseDto mapToDto(PriceAlert alert) {
        List<PriceAlertEventDto> history = Collections.emptyList();
        if (priceAlertEventRepository != null && alert.getId() != null) {
            history = priceAlertEventRepository.findTop10ByAlertIdOrderByCreatedAtDesc(alert.getId())
                    .stream()
                    .map(this::mapEventToDto)
                    .collect(Collectors.toList());
        }

        User user = alert.getUser();
        return PriceAlertResponseDto.builder()
                .id(alert.getId())
                .userId(user.getId())
                .userName(user.getName())
                .userEmail(user.getEmail())
                .emailVerified(user.getEmailVerified())
                .emailAlertsConsent(user.getEmailAlertsConsent())
                .pushAlertsConsent(user.getPushAlertsConsent())
                .productId(alert.getProduct().getId())
                .productName(alert.getProduct().getName())
                .preferredMerchant(alert.getPreferredMerchant())
                .targetPrice(alert.getTargetPrice())
                .active(alert.getActive())
                .alertStatus(alert.getAlertStatus())
                .lastCheckedAt(alert.getLastCheckedAt())
                .lastCheckedPrice(alert.getLastCheckedPrice())
                .triggeredAt(alert.getTriggeredAt())
                .triggeredPrice(alert.getTriggeredPrice())
                .triggeredMerchant(alert.getTriggeredMerchant())
                .triggeredProductUrl(alert.getTriggeredProductUrl())
                .lastNotifiedPrice(alert.getLastNotifiedPrice())
                .lastNotifiedAt(alert.getLastNotifiedAt())
                .notificationStatus(alert.getNotificationStatus())
                .notificationError(alert.getNotificationError())
                .history(history)
                .createdAt(alert.getCreatedAt())
                .build();
    }

    private PriceAlertEventDto mapEventToDto(PriceAlertEvent e) {
        return PriceAlertEventDto.builder()
                .id(e.getId())
                .eventType(e.getEventType())
                .observedPrice(e.getObservedPrice())
                .merchant(e.getMerchant())
                .productUrl(e.getProductUrl())
                .channel(e.getChannel())
                .deliveryStatus(e.getDeliveryStatus())
                .message(e.getMessage())
                .createdAt(e.getCreatedAt())
                .build();
    }
}
