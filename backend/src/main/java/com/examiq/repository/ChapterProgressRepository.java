package com.examiq.repository;

import com.examiq.model.ChapterProgress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ChapterProgressRepository extends JpaRepository<ChapterProgress, Long> {
    List<ChapterProgress> findByUserIdAndExamId(Long userId, Long examId);
    Optional<ChapterProgress> findByUserIdAndExamIdAndChapterId(Long userId, Long examId, Long chapterId);
    long countByUserIdAndCompletedTrue(Long userId);
    long countByCompletedTrue();
}
