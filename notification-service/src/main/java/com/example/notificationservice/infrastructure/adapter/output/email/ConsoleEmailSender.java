package com.example.notificationservice.infrastructure.adapter.output.email;

import com.example.notificationservice.domain.port.output.EmailSenderPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * ADAPTADOR DRIVEN: Simulador de envío de emails por consola.
 * En producción se reemplazaría por SendGrid, Amazon SES, etc.
 */
@Component
public class ConsoleEmailSender implements EmailSenderPort {

    private static final Logger log = LoggerFactory.getLogger(ConsoleEmailSender.class);

    @Override
    public void sendEmail(String to, String subject, String body) {
        log.info("📧 ═══════════════════════════════════════════");
        log.info("📧 EMAIL ENVIADO");
        log.info("📧 Para: {}", to);
        log.info("📧 Asunto: {}", subject);
        log.info("📧 Contenido: {}", body);
        log.info("📧 ═══════════════════════════════════════════");
    }
}

