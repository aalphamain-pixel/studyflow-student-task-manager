package com.studyflow.repository;

import com.studyflow.model.AttendanceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {
    List<AttendanceRecord> findByTeacherIdAndDate(Long teacherId, LocalDate date);
    List<AttendanceRecord> findByTeacherIdOrderByDateDesc(Long teacherId);
    Optional<AttendanceRecord> findByRosterStudentIdAndDate(Long rosterStudentId, LocalDate date);
    List<AttendanceRecord> findByRosterStudentIdInOrderByDateDesc(List<Long> rosterIds);
    void deleteByRosterStudentId(Long rosterStudentId);
}
