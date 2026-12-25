package com.studyflow.repository;

import com.studyflow.model.PaperViewHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaperViewHistoryRepository extends JpaRepository<PaperViewHistory, Long> {
    Optional<PaperViewHistory> findByUserIdAndPaperId(Long userId, Long paperId);
    List<PaperViewHistory> findByUserIdOrderByLastViewedAtDesc(Long userId);
    void deleteByPaperId(Long paperId);
}
