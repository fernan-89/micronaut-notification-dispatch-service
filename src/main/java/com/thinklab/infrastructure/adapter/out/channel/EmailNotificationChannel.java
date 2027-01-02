package com.thinklab.infrastructure.adapter.out.channel;

import com.thinklab.domain.model.Notification;
import com.thinklab.domain.model.Notification.NotificationChannel;
import com.thinklab.domain.port.NotificationChannelPort;
import com.thinklab.infrastructure.adapter.out.channel.EmailProperties.Security;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Properties;

/**
 * Opt-in delivery channel: one plain text e-mail to {@code recipient}, through the SMTP server of the configuration (ADR-027). What the server answers
 * stays in the log: the notification keeps only the kind of failure.
 */
@Singleton
@Requires(property = "thinklab.notifications.email.enabled", value = "true")
public class EmailNotificationChannel implements NotificationChannelPort {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationChannel.class);
    private static final String TIMEOUT_MS = "5000";

    private final EmailProperties properties;
    private final Session session;

    public EmailNotificationChannel(EmailProperties properties) {
        this.properties = properties;
        this.session = Session.getInstance(settings(properties));
    }

    private static Properties settings(EmailProperties properties) {
        Properties settings = new Properties();
        settings.setProperty("mail.smtp.host", properties.host());
        settings.setProperty("mail.smtp.port", String.valueOf(properties.port()));
        settings.setProperty("mail.smtp.auth", String.valueOf(properties.username() != null && !properties.username().isBlank()));
        settings.setProperty("mail.smtp.starttls.enable", String.valueOf(properties.security() == Security.STARTTLS));
        settings.setProperty("mail.smtp.starttls.required", String.valueOf(properties.security() == Security.STARTTLS));
        settings.setProperty("mail.smtp.ssl.enable", String.valueOf(properties.security() == Security.TLS));
        settings.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        settings.setProperty("mail.smtp.connectiontimeout", TIMEOUT_MS);
        settings.setProperty("mail.smtp.timeout", TIMEOUT_MS);
        settings.setProperty("mail.smtp.writetimeout", TIMEOUT_MS);
        return settings;
    }

    @Override
    public NotificationChannel type() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public Mono<Void> send(Notification notification) {
        return Mono.fromCallable(() -> {
            try {
                Transport.send(message(notification), properties.username(), properties.password());
                return true;
            } catch (MessagingException failure) {
                log.warn("[NOTIFICATION] The e-mail of notification {} was not sent: {}", notification.getId(), failure.toString());
                throw new IOException("The e-mail was not sent (" + failure.getClass().getSimpleName() + ").");
            }
        }).subscribeOn(Schedulers.boundedElastic()).then();
    }

    /** One address and no more: a line break or a second address in the recipient or in the subject never becomes a header of the message. */
    private MimeMessage message(Notification notification) throws MessagingException {
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(properties.from(), true));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(notification.getRecipient(), true));
        message.setSubject(notification.getSubject().replaceAll("\\p{Cntrl}+", " "), StandardCharsets.UTF_8.name());
        message.setText(notification.getBody(), StandardCharsets.UTF_8.name());
        message.setSentDate(new Date());
        message.setHeader("Auto-Submitted", "auto-generated");
        return message;
    }
}
