package com.studyflow.model;
import jakarta.persistence.*;
import java.time.Instant;
@Entity
@Table(name="announcements",indexes={@Index(name="idx_ann_class",columnList="class_id"),@Index(name="idx_ann_teacher",columnList="teacher_id")})
public class Announcement {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false,length=150) private String title;
 @Column(nullable=false,length=2000) private String message;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="teacher_id",nullable=false,foreignKey=@ForeignKey(name="fk_ann_teacher")) private Student teacher;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="class_id",foreignKey=@ForeignKey(name="fk_ann_class")) private SchoolClass schoolClass;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
 public Long getId(){return id;} public String getTitle(){return title;} public void setTitle(String v){title=v;}
 public String getMessage(){return message;} public void setMessage(String v){message=v;}
 public Student getTeacher(){return teacher;} public void setTeacher(Student v){teacher=v;}
 public SchoolClass getSchoolClass(){return schoolClass;} public void setSchoolClass(SchoolClass v){schoolClass=v;}
 public Instant getCreatedAt(){return createdAt;}
}
