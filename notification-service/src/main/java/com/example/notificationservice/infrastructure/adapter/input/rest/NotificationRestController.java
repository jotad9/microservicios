package com.example.notificationservice.infrastructure.adapter.input.rest;

import com.example.notificationservice.domain.model.Notification;
import com.example.notificationservice.domain.port.input.GetNotificationsUseCase;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * ADAPTADOR DRIVING: API REST para consultar notificaciones.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationRestController {

    private final GetNotificationsUseCase getNotificationsUseCase;

    public NotificationRestController(GetNotificationsUseCase getNotificationsUseCase) {
        this.getNotificationsUseCase = getNotificationsUseCase;
    }

    @GetMapping
    public ResponseEntity<List<Notification>> getAllNotifications() {
        return ResponseEntity.ok(getNotificationsUseCase.findAll());
    }

    @GetMapping("/count")
    public ResponseEntity<Map<String, Integer>> getNotificationCount() {
        return ResponseEntity.ok(Map.of("total", getNotificationsUseCase.count()));
    }
}

