package com.startmywedding.common.entity;

import org.springframework.data.mongodb.repository.MongoRepository;

// Test-only repository for TestAuditDocument
public interface TestAuditDocumentRepository extends MongoRepository<TestAuditDocument, String> {
}
