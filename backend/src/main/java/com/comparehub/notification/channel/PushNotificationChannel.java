package com.comparehub.notification.channel;

import com.comparehub.model.Notification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Push notification channel abstraction (ready for FCM/WebPush provider wiring).
 */
@Slf4j
@Component
public class PushNotificationChannel implements NotificationChannel {

    @Value("${app.notifications.push.enabled:false}")
    private boolean pushEnabled = false;

    @Override
    public String getChannelName() {
        return "PUSH";
    }

    @Override
    public boolean isEnabled() {
        return pushEnabled;
    }

    @Override
    public void send(Notification notification) {
        if (!isEnabled()) {
            throw new IllegalStateException("Push notifications are disabled or provider is not configured.");
        }
        throw new IllegalStateException("Push notification provider gateway is not yet configured.");
    }
}
