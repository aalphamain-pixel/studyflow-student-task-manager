package com.studyflow.model;
import jakarta.persistence.*;
import java.time.Instant;
@Entity
@Table(name="notifications",indexes={@Index(name="idx_notif_user",columnList="user_id"),@Index(name="idx_notif_user_read",columnList="user_id,is_read")})
public class AppNotification {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false,length=40) private String type;
 @Column(nullable=false,length=150) private String title;
 @Column(nullable=false,length=1000) private String message;
 @Column(name="is_read",nullable=false) private boolean read;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="user_id",nullable=false,foreignKey=@ForeignKey(name="fk_notif_user")) private Student user;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
 public Long getId(){return id;} public String getType(){return type;} public void setType(String v){type=v;}
 public String getTitle(){return title;} public void setTitle(String v){title=v;}
 public String getMessage(){return message;} public void setMessage(String v){message=v;}
 public boolean isRead(){return read;} public void setRead(boolean v){read=v;}
 public Student getUser(){return user;} public void setUser(Student v){user=v;}
 public Instant getCreatedAt(){return createdAt;}
}
