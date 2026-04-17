package com.example.notificationservice.domain.port.output;

/**
 * PUERTO DE SALIDA: Envío de emails.
 * Abstrae el mecanismo de envío real (SendGrid, SES, consola, etc.).
 */
public interface EmailSenderPort {

    void sendEmail(String to, String subject, String body);
}

