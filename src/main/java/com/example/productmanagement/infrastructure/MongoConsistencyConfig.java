package com.example.productmanagement.infrastructure;

import com.mongodb.ReadConcern;
import com.mongodb.ReadPreference;
import com.mongodb.WriteConcern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.mongo.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;


@Configuration
public class MongoConsistencyConfig {

    @Value("${app.cap.write-concern:acknowledged}")
    private String writeConcernMode;

    @Value("${app.cap.read-concern:local}")
    private String readConcernMode;

    @Value("${app.cap.server-selection-timeout-ms:5000}")
    private long serverSelectionTimeoutMs;

    @Value("${app.cap.connect-timeout-ms:3000}")
    private int connectTimeoutMs;

    @Bean
    public MongoClientSettingsBuilderCustomizer cpConsistencyCustomizer() {
        return builder -> builder
                .readPreference(ReadPreference.primary())
                .writeConcern(resolveWriteConcern(writeConcernMode))
                .readConcern(resolveReadConcern(readConcernMode))
                .retryWrites(true)
                .retryReads(true)
                .applyToClusterSettings(cluster ->
                        cluster.serverSelectionTimeout(serverSelectionTimeoutMs, TimeUnit.MILLISECONDS))
                .applyToSocketSettings(socket ->
                        socket.connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS));
    }

    WriteConcern resolveWriteConcern(String mode) {
        if ("majority".equalsIgnoreCase(mode)) {
            return WriteConcern.MAJORITY.withJournal(true);
        }
        return WriteConcern.ACKNOWLEDGED;
    }

    ReadConcern resolveReadConcern(String mode) {
        if ("majority".equalsIgnoreCase(mode)) {
            return ReadConcern.MAJORITY;
        }
        return ReadConcern.LOCAL;
    }
}
