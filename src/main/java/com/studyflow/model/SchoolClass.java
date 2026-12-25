package com.studyflow.model;
import jakarta.persistence.*;
import java.time.Instant;
/** A class created by a teacher; students join with the unique join code. */
@Entity
@Table(name="school_classes", indexes={@Index(name="idx_classes_teacher",columnList="teacher_id"),@Index(name="idx_classes_code",columnList="join_code",unique=true)})
public class SchoolClass {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false,length=100) private String name;
 @Column(length=100) private String subject;
 @Column(name="join_code",nullable=false,unique=true,length=12) private String joinCode;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="teacher_id",nullable=false,foreignKey=@ForeignKey(name="fk_classes_teacher")) private Student teacher;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
 public Long getId(){return id;} public String getName(){return name;} public void setName(String v){name=v;}
 public String getSubject(){return subject;} public void setSubject(String v){subject=v;}
 public String getJoinCode(){return joinCode;} public void setJoinCode(String v){joinCode=v;}
 public Student getTeacher(){return teacher;} public void setTeacher(Student v){teacher=v;}
 public Instant getCreatedAt(){return createdAt;}
}
