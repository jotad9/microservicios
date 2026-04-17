package com.example.notificationservice.domain.port.output;

import com.example.notificationservice.domain.model.Notification;

import java.util.List;

/**
 * PUERTO DE SALIDA: Persistencia de notificaciones.
 */
public interface NotificationRepositoryPort {

    Notification save(Notification notification);

    List<Notification> findAll();

    int count();
}

