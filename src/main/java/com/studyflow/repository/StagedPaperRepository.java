package com.studyflow.repository;

import com.studyflow.model.StagedPaper;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StagedPaperRepository extends JpaRepository<StagedPaper, Long> {
    Optional<StagedPaper> findFirstBySourceUrl(String sourceUrl);
    Optional<StagedPaper> findFirstByFileHashAndStatusNot(String fileHash, StagedPaper.Status status);
    List<StagedPaper> findAllByOrderByCreatedAtDesc();
    long countByStatus(StagedPaper.Status status);
    long countByBoardIgnoreCase(String board);
}
