package com.startmywedding.common.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.mongodb.autoconfigure.MongoConnectionDetails;

import com.mongodb.ConnectionString;

// Plain unit test, no Spring or Docker needed
class MongoPasswordCheckTest {

    @Test
    void failsWhenPasswordPlaceholderWasNotFilledIn() {
        MongoConnectionDetails details = detailsFor(
                "mongodb://root:${MONGO_ROOT_PASSWORD}@localhost:27017/start_my_wedding?authSource=admin");

        assertThatThrownBy(() -> new MongoPasswordCheck(details))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("MongoDB password is not set. Add MONGO_ROOT_PASSWORD to your .env file.");
    }

    @Test
    void passesWithARealPassword() {
        MongoConnectionDetails details = detailsFor(
                "mongodb://root:secret123@localhost:27017/start_my_wedding?authSource=admin");

        assertThatCode(() -> new MongoPasswordCheck(details)).doesNotThrowAnyException();
    }

    private static MongoConnectionDetails detailsFor(String uri) {
        MongoConnectionDetails details = mock(MongoConnectionDetails.class);
        when(details.getConnectionString()).thenReturn(new ConnectionString(uri));
        return details;
    }
}
