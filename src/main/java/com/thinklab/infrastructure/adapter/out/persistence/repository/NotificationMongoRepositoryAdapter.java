package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.domain.exception.InvalidNotificationStatusException;
import com.thinklab.domain.exception.NotificationNotFoundException;
import com.thinklab.domain.model.Notification;
import com.thinklab.domain.model.Notification.NotificationStatus;
import com.thinklab.domain.repository.NotificationRepository;
import com.thinklab.infrastructure.adapter.out.persistence.entity.NotificationDocument;
import com.thinklab.infrastructure.adapter.out.persistence.entity.NotificationDocument.NotificationPersistenceMapper;
import com.thinklab.kit.data.ListOrder;
import com.thinklab.kit.data.MongoPages;
import com.thinklab.kit.data.ServiceDatabase;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import jakarta.inject.Singleton;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * MongoDB Reactive Repository Adapter.
 * Implements the pure Domain Port using the low-level Reactive Streams MongoDB Driver.
 */
@Singleton
public class NotificationMongoRepositoryAdapter implements NotificationRepository {

    private static final Logger log = LoggerFactory.getLogger(NotificationMongoRepositoryAdapter.class);
    static final String COLLECTION_NAME = "notifications";
    static final ListOrder<NotificationDocument> NEWEST_FIRST = ListOrder.descending("createdAt", NotificationDocument::getCreatedAt, NotificationDocument::getId);
    private static final String FIELD_ID = "_id";

    private final ServiceDatabase database;

    public NotificationMongoRepositoryAdapter(ServiceDatabase database) {
        this.database = database;
    }

    private MongoCollection<NotificationDocument> getCollection() {
        return database.collection(COLLECTION_NAME, NotificationDocument.class);
    }

    @Override
    public Mono<Notification> create(Notification notification) {
        log.debug("[PERSISTENCE] Monolithic create for Notification Aggregate: {}", notification.getId());

        NotificationDocument document = NotificationPersistenceMapper.toDocument(notification);

        return Mono.from(getCollection().insertOne(document))
                .doOnSuccess(result -> log.debug("[PERSISTENCE] Aggregate successfully created in MongoDB"))
                .map(result -> notification);
    }

    @Override
    public Mono<Notification> findById(UUID id, UUID organisationId) {
        log.debug("[PERSISTENCE] Fetching Notification Aggregate by ID: {}", id);

        return Mono.from(getCollection().find(Filters.and(Filters.eq(FIELD_ID, id), Filters.eq("organisationId", organisationId))).first())
                .map(NotificationPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Page<Notification>> findAllByOrganisationId(UUID organisationId, NotificationStatus status, PageRequest part) {
        log.debug("[PERSISTENCE] Fetching Notifications for organisation {} status {}", organisationId, status);

        List<Bson> filters = new ArrayList<>();
        filters.add(Filters.eq("organisationId", organisationId));
        if (status != null) {
            filters.add(Filters.eq("status", status.name()));
        }

        return MongoPages.read(getCollection(), Filters.and(filters), NEWEST_FIRST, part).map(page -> page.map(NotificationPersistenceMapper::toDomain));
    }

    @Override
    public Mono<Void> updateStatus(UUID id, NotificationStatus expectedStatus, int expectedAttempts,
                                   NotificationStatus status, int attempts, String lastError) {
        log.debug("[PERSISTENCE] Partial Mutation: updateStatus for ID: {}", id);

        Bson update = Updates.combine(
                Updates.set("status", status.name()),
                Updates.set("attempts", attempts),
                Updates.set("lastError", lastError),
                Updates.set("updatedAt", Instant.now())
        );

        Bson guard = Filters.and(Filters.eq(FIELD_ID, id), Filters.eq("status", expectedStatus.name()),
                Filters.eq("attempts", expectedAttempts));
        return Mono.from(getCollection().updateOne(guard, update))
                .flatMap(result -> {
                    if (result.getMatchedCount() > 0) {
                        return Mono.<Void>empty();
                    }
                    // Nothing matched: either there is no such notification or it changed since it was read.
                    return Mono.from(getCollection().countDocuments(Filters.eq(FIELD_ID, id)))
                            .flatMap(count -> count == 0
                                    ? Mono.<Void>error(new NotificationNotFoundException(id))
                                    : Mono.<Void>error(new InvalidNotificationStatusException(
                                            "The notification changed while it was being processed; read it again and retry.")));
                });
    }
}
