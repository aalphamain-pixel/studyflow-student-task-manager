package com.studyflow.model;
import jakarta.persistence.*;
import java.time.Instant;
/** Per-user GPA grade bands as JSON: [{"minPercent":90,"points":10},...] */
@Entity
@Table(name="grading_configs",indexes={@Index(name="idx_grading_user",columnList="user_id",unique=true)})
public class GradingConfig {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="bands_json",nullable=false,length=2000) private String bandsJson;
 @OneToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="user_id",nullable=false,unique=true,foreignKey=@ForeignKey(name="fk_grading_user")) private Student user;
 @Column(name="updated_at",nullable=false) private Instant updatedAt=Instant.now();
 public Long getId(){return id;} public String getBandsJson(){return bandsJson;} public void setBandsJson(String v){bandsJson=v;}
 public Student getUser(){return user;} public void setUser(Student v){user=v;}
 public Instant getUpdatedAt(){return updatedAt;} public void setUpdatedAt(Instant v){updatedAt=v;}
}
