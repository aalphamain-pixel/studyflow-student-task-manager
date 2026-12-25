package com.studyflow.repository;
import com.studyflow.model.GradingConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface GradingConfigRepository extends JpaRepository<GradingConfig,Long>{
 Optional<GradingConfig> findByUserId(Long userId);
}
