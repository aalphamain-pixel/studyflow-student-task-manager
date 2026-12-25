package com.studyflow.service;

import com.studyflow.model.ActivityLog;
import com.studyflow.model.Student;
import com.studyflow.repository.ActivityLogRepository;
import org.springframework.stereotype.Service;

@Service
public class ActivityService {

    private final ActivityLogRepository repository;

    public ActivityService(ActivityLogRepository repository) {
        this.repository = repository;
    }

    public void record(Student student, String type, String message) {
        repository.save(new ActivityLog(student, type, message));
    }
}
