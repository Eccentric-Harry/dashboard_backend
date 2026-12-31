package com.personal_dashboard.backend.repository;

import com.personal_dashboard.backend.model.YearPromise;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface YearPromiseRepository extends MongoRepository<YearPromise, String> {

    Optional<YearPromise> findByUserIdAndWeekStart(String userId, String weekStart);

    List<YearPromise> findByUserIdAndWeekStartGreaterThanEqualOrderByWeekStartAsc(String userId, String weekStart);
}
