package com.startmywedding.common.entity;

import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Test-only document, used to check BaseDocument auditing
@Getter
@Setter
@NoArgsConstructor
@Document(collection = "test_audit_documents")
public class TestAuditDocument extends BaseDocument {

    private String name;

    public TestAuditDocument(String name) {
        this.name = name;
    }
}
