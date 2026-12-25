package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** AI Question Paper Generator output saved by its owner. */
@Entity
@Table(name = "generated_papers", indexes = {
        @Index(name = "idx_genpapers_owner", columnList = "owner_id")
})
public class GeneratedPaper {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_genpapers_owner"))
    private Student owner;

    @Column(nullable = false, length = 200) private String title;
    @Column(nullable = false, length = 100) private String subject;
    @Lob @Column(name = "config_json", columnDefinition = "LONGTEXT") private String configJson;
    @Lob @Column(name = "content_json", nullable = false, columnDefinition = "LONGTEXT") private String contentJson;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Student getOwner() { return owner; } public void setOwner(Student v) { owner = v; }
    public String getTitle() { return title; } public void setTitle(String v) { title = v; }
    public String getSubject() { return subject; } public void setSubject(String v) { subject = v; }
    public String getConfigJson() { return configJson; } public void setConfigJson(String v) { configJson = v; }
    public String getContentJson() { return contentJson; } public void setContentJson(String v) { contentJson = v; }
    public Instant getCreatedAt() { return createdAt; }
}
