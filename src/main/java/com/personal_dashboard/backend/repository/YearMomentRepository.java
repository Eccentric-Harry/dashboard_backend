package com.personal_dashboard.backend.repository;

import com.personal_dashboard.backend.model.YearMoment;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface YearMomentRepository extends MongoRepository<YearMoment, String> {

    @Query("{ 'userId': ?0, 'date': { $gte: ?1 } }")
    List<YearMoment> findByUserIdSince(String userId, LocalDate from);

    Optional<YearMoment> findByIdAndUserId(String id, String userId);
}
