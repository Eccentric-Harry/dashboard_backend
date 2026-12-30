package com.personal_dashboard.backend.repository;

import com.personal_dashboard.backend.model.YearPlan;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface YearPlanRepository extends MongoRepository<YearPlan, String> {

    Optional<YearPlan> findFirstByUserIdAndYear(String userId, int year);
}
