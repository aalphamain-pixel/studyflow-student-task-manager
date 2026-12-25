package com.studyflow.repository;
import com.studyflow.model.Announcement;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface AnnouncementRepository extends JpaRepository<Announcement,Long>{
 List<Announcement> findBySchoolClassIdInOrderByCreatedAtDesc(List<Long> classIds);
 List<Announcement> findByTeacherIdOrderByCreatedAtDesc(Long teacherId);
 void deleteBySchoolClassId(Long classId);
}
