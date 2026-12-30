package com.thinklab.infrastructure.adapter.out.persistence;

import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import com.thinklab.kit.test.Containers;
import com.mongodb.client.model.Filters;
import com.mongodb.reactivestreams.client.MongoClient;
import com.thinklab.domain.exception.NotificationNotFoundException;
import com.thinklab.domain.model.Notification;
import com.thinklab.domain.model.Notification.NotificationChannel;
import com.thinklab.domain.model.Notification.NotificationStatus;
import com.thinklab.domain.repository.NotificationRepository;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.test.support.TestPropertyProvider;
import jakarta.inject.Inject;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Notifications through {@link NotificationRepository} against a real MongoDB. */
@MicronautTest(packages = "com.thinklab", transactional = false)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NotificationPersistenceIT implements TestPropertyProvider {

    private static final String DATABASE = "notification_persistence_it";

    @Override
    public Map<String, String> getProperties() {
        return Map.of("mongodb.uri", Containers.mongoUri(DATABASE));
    }

    @Inject
    NotificationRepository notifications;

    @Inject
    MongoClient mongoClient;

    private Notification newNotification(UUID organisationId) {
        return notifications.create(Notification.createNew(UUID.randomUUID(), organisationId, "ada@thinklab.com",
                "Welcome", "Hello", NotificationChannel.LOG)).block();
    }

    @Test
    @DisplayName("a created notification is read back, in the database named by mongodb.uri")
    void createAndFind() {
        Notification created = newNotification(UUID.randomUUID());

        Notification found = notifications.findById(created.getId(), created.getOrganisationId()).block();
        assertNull(notifications.findById(created.getId(), UUID.randomUUID()).block(), "another tenant's notification is the same as none");

        assertEquals("ada@thinklab.com", found.getRecipient());
        assertEquals(NotificationStatus.PENDING, found.getStatus());
        assertEquals(NotificationChannel.LOG, found.getChannel());
        Document stored = Mono.from(mongoClient.getDatabase(DATABASE).getCollection("notifications")
                .find(Filters.eq("_id", created.getId())).first()).block();
        assertNotNull(stored, "notification not found in " + DATABASE);
    }

    @Test
    @DisplayName("a status update records attempts and the last error, and the status filters the tenant listing")
    void statusAndListing() {
        UUID organisation = UUID.randomUUID();
        Notification failed = newNotification(organisation);
        Notification pending = newNotification(organisation);
        newNotification(UUID.randomUUID());

        notifications.updateStatus(failed.getId(), NotificationStatus.PENDING, 0, NotificationStatus.FAILED, 3, "smtp timeout").block();

        Notification found = notifications.findById(failed.getId(), failed.getOrganisationId()).block();
        assertEquals(NotificationStatus.FAILED, found.getStatus());
        assertEquals(3, found.getAttempts());
        assertEquals("smtp timeout", found.getLastError());
        assertEquals(Set.of(failed.getId(), pending.getId()),
                notifications.findAllByOrganisationId(organisation, null, PageRequest.first()).flatMapIterable(Page::items).map(Notification::getId).collect(Collectors.toSet()).block());
        assertEquals(Set.of(pending.getId()),
                notifications.findAllByOrganisationId(organisation, NotificationStatus.PENDING, PageRequest.first()).flatMapIterable(Page::items).map(Notification::getId).collect(Collectors.toSet()).block());
    }

    @Test
    @DisplayName("an unknown notification is empty on read and NotificationNotFoundException on update")
    void notFound() {
        UUID unknown = UUID.randomUUID();

        assertNull(notifications.findById(unknown, UUID.randomUUID()).block());
        assertThrows(NotificationNotFoundException.class,
                () -> notifications.updateStatus(unknown, NotificationStatus.PENDING, 0, NotificationStatus.CANCELLED, 0, null).block());
    }

    @Test
    @DisplayName("the list comes in parts, newest first: what is created in between repeats nothing and leaves nothing out")
    void notificationsInParts() {
        UUID organisation = UUID.randomUUID();
        List<UUID> stored = Flux.range(0, 5).delayElements(Duration.ofMillis(5)).concatMap(i -> notifications.create(Notification.createNew(UUID.randomUUID(), organisation, "ada@thinklab.com", "s", "b", NotificationChannel.LOG))).map(Notification::getId).collectList().block();

        Page<Notification> first = notifications.findAllByOrganisationId(organisation, null, PageRequest.of(2, null)).block();
        notifications.create(Notification.createNew(UUID.randomUUID(), organisation, "ada@thinklab.com", "s", "b", NotificationChannel.LOG)).block();
        Page<Notification> second = notifications.findAllByOrganisationId(organisation, null, PageRequest.of(2, first.next())).block();
        Page<Notification> last = notifications.findAllByOrganisationId(organisation, null, PageRequest.of(2, second.next())).block();

        List<UUID> read = Stream.of(first, second, last).flatMap(part -> part.items().stream()).map(Notification::getId).toList();
        assertEquals(stored.reversed(), read);
        assertNull(last.next());
    }
}
