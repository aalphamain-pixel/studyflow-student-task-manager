package com.studyflow.repository;

import com.studyflow.model.PaperReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaperReportRepository extends JpaRepository<PaperReport, Long> {
    List<PaperReport> findAllByOrderByCreatedAtDesc();
    void deleteByPaperId(Long paperId);
}
