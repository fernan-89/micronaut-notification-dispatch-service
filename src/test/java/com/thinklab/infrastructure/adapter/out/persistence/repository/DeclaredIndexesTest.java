package com.thinklab.infrastructure.adapter.out.persistence.repository;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which index the service asks the kit for. That MongoDB creates and uses it is proved in the integration suite. */
class DeclaredIndexesTest {

    @Test
    @DisplayName("the list has an index for its order")
    void indexes() {
        NotificationIndexes declared = new NotificationIndexes();

        assertEquals(NotificationMongoRepositoryAdapter.COLLECTION_NAME, declared.collection());
        assertEquals(List.of("organisationId_1_createdAt_-1__id_-1"), declared.indexes().stream().map(index -> index.getOptions().getName()).toList());
    }
}
