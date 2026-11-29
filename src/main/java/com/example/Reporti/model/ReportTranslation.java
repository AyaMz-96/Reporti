package com.example.Reporti.model;

import jakarta.persistence.*;

import java.time.OffsetDateTime;

/** Cached AI translation of one report into one language (see database/report_translations.sql). */
@Entity
@Table(name = "report_translations")
public class ReportTranslation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "report_id", nullable = false)
    private Long reportId;

    @Column(name = "target_lang", nullable = false)
    private String targetLang;

    @Column(name = "source_lang")
    private String sourceLang;

    @Column(name = "same_language", nullable = false)
    private boolean sameLanguage;

    @Column(name = "title")
    private String title;

    @Column(name = "description", length = 8000)
    private String description;

    @Column(name = "source_hash", nullable = false)
    private String sourceHash;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() { createdAt = OffsetDateTime.now(); }

    public Long getId() { return id; }
    public Long getReportId() { return reportId; }
    public void setReportId(Long reportId) { this.reportId = reportId; }
    public String getTargetLang() { return targetLang; }
    public void setTargetLang(String targetLang) { this.targetLang = targetLang; }
    public String getSourceLang() { return sourceLang; }
    public void setSourceLang(String sourceLang) { this.sourceLang = sourceLang; }
    public boolean isSameLanguage() { return sameLanguage; }
    public void setSameLanguage(boolean sameLanguage) { this.sameLanguage = sameLanguage; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getSourceHash() { return sourceHash; }
    public void setSourceHash(String sourceHash) { this.sourceHash = sourceHash; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
