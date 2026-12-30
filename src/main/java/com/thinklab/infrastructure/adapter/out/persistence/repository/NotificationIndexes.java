package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.IndexModel;
import com.thinklab.kit.data.DeclaredIndexes;
import jakarta.inject.Singleton;

import java.util.List;

/** The index of the list, which the kit creates at startup (kit ADR-018). */
@Singleton
public class NotificationIndexes implements DeclaredIndexes {

    @Override
    public String collection() {
        return NotificationMongoRepositoryAdapter.COLLECTION_NAME;
    }

    @Override
    public List<IndexModel> indexes() {
        return List.of(NotificationMongoRepositoryAdapter.NEWEST_FIRST.index("organisationId"));
    }
}
