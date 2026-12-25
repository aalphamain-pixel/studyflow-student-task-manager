package com.studyflow.repository;
import com.studyflow.model.AppNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List; import java.util.Optional;
public interface AppNotificationRepository extends JpaRepository<AppNotification,Long>{
 List<AppNotification> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);
 long countByUserIdAndReadFalse(Long userId);
 Optional<AppNotification> findByIdAndUserId(Long id,Long userId);
 List<AppNotification> findByUserIdAndReadFalse(Long userId);
}
