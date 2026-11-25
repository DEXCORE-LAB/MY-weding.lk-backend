package com.startmywedding.common.config;

import org.springframework.boot.mongodb.autoconfigure.MongoConnectionDetails;
import org.springframework.context.annotation.Configuration;

// Fails startup early when MONGO_ROOT_PASSWORD is missing, instead of a later "Authentication failed"
@Configuration
public class MongoPasswordCheck {

    public MongoPasswordCheck(MongoConnectionDetails connectionDetails) {
        // Checks the connection really used, so @ServiceConnection tests aren't affected
        String uri = connectionDetails.getConnectionString().getConnectionString();
        if (uri.contains("${")) {
            throw new IllegalStateException("MongoDB password is not set. Add MONGO_ROOT_PASSWORD to your .env file.");
        }
    }
}
