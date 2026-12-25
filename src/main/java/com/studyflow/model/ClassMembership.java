package com.studyflow.model;
import jakarta.persistence.*;
import java.time.Instant;
/** A registered student joined to a class (roster entry auto-created/linked). */
@Entity
@Table(name="class_memberships",uniqueConstraints=@UniqueConstraint(name="uq_membership_class_student",columnNames={"class_id","student_id"}),
 indexes={@Index(name="idx_membership_class",columnList="class_id"),@Index(name="idx_membership_student",columnList="student_id")})
public class ClassMembership {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="class_id",nullable=false,foreignKey=@ForeignKey(name="fk_membership_class")) private SchoolClass schoolClass;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="student_id",nullable=false,foreignKey=@ForeignKey(name="fk_membership_student")) private Student student;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="roster_student_id",foreignKey=@ForeignKey(name="fk_membership_roster")) private RosterStudent rosterStudent;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
 public Long getId(){return id;} public SchoolClass getSchoolClass(){return schoolClass;} public void setSchoolClass(SchoolClass v){schoolClass=v;}
 public Student getStudent(){return student;} public void setStudent(Student v){student=v;}
 public RosterStudent getRosterStudent(){return rosterStudent;} public void setRosterStudent(RosterStudent v){rosterStudent=v;}
 public Instant getCreatedAt(){return createdAt;}
}
