package com.studyflow.repository;

import com.studyflow.model.GeneratedPaper;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GeneratedPaperRepository extends JpaRepository<GeneratedPaper, Long> {
    List<GeneratedPaper> findByOwnerIdOrderByCreatedAtDesc(Long ownerId);
    Optional<GeneratedPaper> findByIdAndOwnerId(Long id, Long ownerId);
}
