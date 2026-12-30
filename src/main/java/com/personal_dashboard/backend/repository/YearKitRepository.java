package com.personal_dashboard.backend.repository;

import com.personal_dashboard.backend.model.YearKit;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface YearKitRepository extends MongoRepository<YearKit, String> {

    Optional<YearKit> findByUserId(String userId);
}
