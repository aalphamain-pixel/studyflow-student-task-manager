package com.studyflow.model;
import jakarta.persistence.*;
import java.time.Instant;
/** History of backup exports / scheduled snapshots (metadata only, no file bytes). */
@Entity
@Table(name="backup_logs",indexes={@Index(name="idx_backup_time",columnList="created_at")})
public class BackupLog {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false,length=40) private String type; // MANUAL_EXPORT or SCHEDULED_SNAPSHOT
 @Column(name="admin_email",length=190) private String adminEmail;
 @Column(name="include_files",nullable=false) private boolean includeFiles;
 @Column(name="total_records",nullable=false) private long totalRecords;
 @Column(name="counts_json",length=4000) private String countsJson;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
 public Long getId(){return id;}
 public String getType(){return type;} public void setType(String v){type=v;}
 public String getAdminEmail(){return adminEmail;} public void setAdminEmail(String v){adminEmail=v;}
 public boolean isIncludeFiles(){return includeFiles;} public void setIncludeFiles(boolean v){includeFiles=v;}
 public long getTotalRecords(){return totalRecords;} public void setTotalRecords(long v){totalRecords=v;}
 public String getCountsJson(){return countsJson;} public void setCountsJson(String v){countsJson=v;}
 public Instant getCreatedAt(){return createdAt;}
}
