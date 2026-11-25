package com.startmywedding.common.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

import com.startmywedding.common.config.MongoConfig;

// Saves and reads a document in a throwaway Mongo container (skipped if Docker isn't running)
@DataMongoTest
@Import(MongoConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class BaseDocumentAuditingTest {

    // @ServiceConnection replaces spring.mongodb.uri, so the dev database is never used
    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8.0");

    @Autowired
    private TestAuditDocumentRepository repository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Test
    void usesTheTestContainerNotTheDevDatabase() {
        assertThat(mongoTemplate.getDb().getName()).isNotEqualTo("start_my_wedding");
    }

    @Test
    void saveSetsIdAndTimestampsAndFindByIdReadsItBack() {
        TestAuditDocument saved = repository.save(new TestAuditDocument("first"));

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();

        TestAuditDocument found = repository.findById(saved.getId()).orElseThrow();
        assertThat(found.getName()).isEqualTo("first");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void secondSaveChangesUpdatedAtButNotCreatedAt() throws InterruptedException {
        TestAuditDocument saved = repository.save(new TestAuditDocument("before"));
        TestAuditDocument first = repository.findById(saved.getId()).orElseThrow();
        Instant createdAt = first.getCreatedAt();
        Instant updatedAt = first.getUpdatedAt();

        // Mongo stores dates in milliseconds, so wait a little to get a different time
        Thread.sleep(20);

        first.setName("after");
        repository.save(first);
        TestAuditDocument second = repository.findById(saved.getId()).orElseThrow();

        assertThat(second.getName()).isEqualTo("after");
        assertThat(second.getCreatedAt()).isEqualTo(createdAt);
        assertThat(second.getUpdatedAt()).isAfter(updatedAt);
    }
}
