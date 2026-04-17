package com.example.notificationservice.domain.port.input;

import com.example.notificationservice.domain.model.Notification;

import java.util.List;

/**
 * PUERTO DE ENTRADA: Consultar historial de notificaciones.
 */
public interface GetNotificationsUseCase {

    List<Notification> findAll();

    int count();
}

