package com.thinklab.infrastructure.adapter.out.channel;

import com.thinklab.domain.model.Notification;
import com.thinklab.domain.model.Notification.NotificationChannel;
import com.thinklab.infrastructure.adapter.out.channel.EmailProperties.Security;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmailNotificationChannelTest {

    private static Notification to(String recipient, String subject) {
        return Notification.createNew(UUID.randomUUID(), UUID.randomUUID(), recipient, subject, "Olá, há um incidente.", NotificationChannel.EMAIL);
    }

    private static EmailNotificationChannel channel(int port, Security security, String username) {
        return new EmailNotificationChannel(new EmailProperties(true, "localhost", port, security, username, "not-a-secret", "thinklab@localhost"));
    }

    @Test
    @DisplayName("one plain text message goes to the recipient, and a line break in the subject never becomes a header")
    void delivers() throws Exception {
        try (Smtp server = new Smtp("250 OK")) {
            EmailNotificationChannel channel = channel(server.port(), Security.NONE, null);

            channel.send(to("ada@thinklab.com", "Incident\r\nBcc: eve@evil.example")).block();

            String session = server.session();
            assertEquals(NotificationChannel.EMAIL, channel.type());
            assertTrue(session.contains("RCPT TO:<ada@thinklab.com>"), session);
            assertTrue(session.contains("Subject: Incident Bcc: eve@evil.example"), session);
            assertFalse(session.contains("RCPT TO:<eve"), session);
            assertFalse(session.contains("AUTH"), session);
        }
    }

    @Test
    @DisplayName("with a user it signs in first, and what the server refuses is kept as a kind of failure, not as its words")
    void refused() throws Exception {
        try (Smtp server = new Smtp("550 mailbox of a secret name unavailable")) {
            Throwable failure = assertThrows(Exception.class, () -> channel(server.port(), Security.NONE, "thinklab").send(to("ada@thinklab.com", "s")).block());

            assertEquals("The e-mail was not sent (SendFailedException).", failure.getCause().getMessage());
            assertTrue(server.session().contains("AUTH"));
        }
    }

    @Test
    @DisplayName("a server that offers no encryption gets nothing when encryption is asked for, and neither does a list of addresses or a blank user")
    void refusesToSend() throws Exception {
        try (Smtp server = new Smtp("250 OK")) {
            assertThrows(Exception.class, () -> channel(server.port(), Security.STARTTLS, " ").send(to("ada@thinklab.com", "s")).block());
            assertFalse(server.session().contains("MAIL FROM"));
        }
        assertThrows(Exception.class, () -> channel(1, Security.TLS, null).send(to("ada@thinklab.com, eve@evil.example", "s")).block());
    }

    /** As little of an SMTP server as one message needs. */
    private static final class Smtp implements AutoCloseable {

        private final ServerSocket listening = new ServerSocket(0);
        private final CompletableFuture<String> session;

        Smtp(String answerToRecipient) throws IOException {
            this.session = CompletableFuture.supplyAsync(() -> talk(answerToRecipient));
        }

        int port() {
            return listening.getLocalPort();
        }

        String session() throws Exception {
            return session.get(10, TimeUnit.SECONDS);
        }

        private String talk(String answerToRecipient) {
            StringBuilder heard = new StringBuilder();
            try (Socket client = listening.accept(); BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))) {
                answer(client, "220 test");
                boolean content = false;
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    heard.append(line).append('\n');
                    if (content) {
                        content = !".".equals(line);
                        if (!content) {
                            answer(client, "250 OK");
                        }
                    } else if (line.startsWith("EHLO")) {
                        answer(client, "250-test\r\n250 AUTH PLAIN");
                    } else if (line.startsWith("AUTH")) {
                        answer(client, "235 OK");
                    } else if (line.startsWith("RCPT")) {
                        answer(client, answerToRecipient);
                    } else if (line.startsWith("DATA")) {
                        content = true;
                        answer(client, "354 go on");
                    } else {
                        answer(client, "250 OK");
                    }
                }
            } catch (IOException closed) {
                heard.append("closed");
            }
            return heard.toString();
        }

        private static void answer(Socket client, String line) throws IOException {
            client.getOutputStream().write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
            client.getOutputStream().flush();
        }

        @Override
        public void close() throws IOException {
            listening.close();
        }
    }
}
