package com.personal_dashboard.backend.repository;

import com.personal_dashboard.backend.model.Connection;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConnectionRepository extends MongoRepository<Connection, String> {

    List<Connection> findByUserId(String userId);

    Optional<Connection> findByUserIdAndProvider(String userId, String provider);

    /** Across users, for the hourly sync only; each is then synced as its owner. */
    List<Connection> findByStatus(String status);
}
