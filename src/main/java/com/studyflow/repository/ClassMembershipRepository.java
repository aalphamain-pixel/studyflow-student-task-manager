package com.studyflow.repository;
import com.studyflow.model.ClassMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List; import java.util.Optional;
public interface ClassMembershipRepository extends JpaRepository<ClassMembership,Long>{
 List<ClassMembership> findByStudentIdOrderByCreatedAtDesc(Long studentId);
 List<ClassMembership> findBySchoolClassIdOrderByCreatedAtAsc(Long classId);
 Optional<ClassMembership> findBySchoolClassIdAndStudentId(Long classId,Long studentId);
 boolean existsBySchoolClassIdAndStudentId(Long classId,Long studentId);
 long countBySchoolClassId(Long classId);
 void deleteBySchoolClassId(Long classId);
 void deleteByRosterStudentId(Long rosterStudentId);
}
