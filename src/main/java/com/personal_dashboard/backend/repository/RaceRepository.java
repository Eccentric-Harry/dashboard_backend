package com.personal_dashboard.backend.repository;

import com.personal_dashboard.backend.model.Race;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RaceRepository extends MongoRepository<Race, String> {

    List<Race> findByUserIdOrderByDateAsc(String userId);

    long countByUserId(String userId);

    Optional<Race> findByIdAndUserId(String id, String userId);
}
