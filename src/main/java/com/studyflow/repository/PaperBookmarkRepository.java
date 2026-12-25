package com.studyflow.repository;

import com.studyflow.model.PaperBookmark;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaperBookmarkRepository extends JpaRepository<PaperBookmark, Long> {
    Optional<PaperBookmark> findByUserIdAndPaperId(Long userId, Long paperId);
    List<PaperBookmark> findByUserIdOrderByCreatedAtDesc(Long userId);
    void deleteByPaperId(Long paperId);
}
