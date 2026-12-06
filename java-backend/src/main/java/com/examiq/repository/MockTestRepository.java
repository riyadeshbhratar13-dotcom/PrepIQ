package com.examiq.repository;

import com.examiq.model.MockTest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MockTestRepository extends JpaRepository<MockTest, Long> {
    List<MockTest> findByUserIdOrderByTakenAtDesc(Long userId);
    List<MockTest> findTop5ByOrderByTakenAtDesc();
    long countByUserId(Long userId);
}
