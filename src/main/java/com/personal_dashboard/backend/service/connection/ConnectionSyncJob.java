package com.personal_dashboard.backend.service.connection;

import com.personal_dashboard.backend.model.Connection;
import com.personal_dashboard.backend.repository.ConnectionRepository;
import com.personal_dashboard.backend.security.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/** Hourly, so the numbers are already there when the app opens. One user failing never stops the rest. */
@Component
@RequiredArgsConstructor
@Slf4j
public class ConnectionSyncJob {

    private final ConnectionRepository connections;
    private final ConnectionService service;

    @Scheduled(fixedDelayString = "${connections.sync-interval-ms:3600000}", initialDelayString = "${connections.sync-initial-delay-ms:120000}")
    public void run() {
        List<String> users = connections.findByStatus(Connection.CONNECTED).stream().map(Connection::getUserId).distinct().toList();
        for (String userId : users) {
            UserContext.setUserId(userId);
            try {
                service.sync(false);
            } catch (RuntimeException e) {
                log.error("Connection sync failed for user {}", userId, e);
            } finally {
                UserContext.clear();
            }
        }
    }
}
