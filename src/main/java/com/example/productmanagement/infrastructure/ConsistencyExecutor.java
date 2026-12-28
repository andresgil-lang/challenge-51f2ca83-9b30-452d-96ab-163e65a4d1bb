package com.example.productmanagement.infrastructure;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
public class ConsistencyExecutor {

    private final int maxRetries;
    private final long retryDelayMs;

    @Autowired
    public ConsistencyExecutor(
            @Value("${app.cap.max-retries:2}") int maxRetries,
            @Value("${app.cap.retry-delay-ms:150}") long retryDelayMs) {
        this.maxRetries = Math.max(0, maxRetries);
        this.retryDelayMs = Math.max(0, retryDelayMs);
    }

    public <T> T executeWithRetry(Supplier<T> operation) {
        int attempt = 0;
        while (true) {
            try {
                return operation.get();
            } catch (TransientDataAccessResourceException ex) {
                attempt++;
                if (attempt > maxRetries) {
                    throw ex;
                }
                sleepQuietly();
            }
        }
    }

    public void executeWithRetry(Runnable operation) {
        executeWithRetry(() -> {
            operation.run();
            return null;
        });
    }

    private void sleepQuietly() {
        if (retryDelayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(retryDelayMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
