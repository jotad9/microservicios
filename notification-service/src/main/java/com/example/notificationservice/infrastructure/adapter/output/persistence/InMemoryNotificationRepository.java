package com.example.notificationservice.infrastructure.adapter.output.persistence;

import com.example.notificationservice.domain.model.Notification;
import com.example.notificationservice.domain.port.output.NotificationRepositoryPort;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ADAPTADOR DRIVEN: Repositorio de notificaciones en memoria.
 */
@Component
public class InMemoryNotificationRepository implements NotificationRepositoryPort {

    private final Map<String, Notification> notifications = new ConcurrentHashMap<>();

    @Override
    public Notification save(Notification notification) {
        notifications.put(notification.getId(), notification);
        return notification;
    }

    @Override
    public List<Notification> findAll() {
        return new ArrayList<>(notifications.values());
    }

    @Override
    public int count() {
        return notifications.size();
    }
}

