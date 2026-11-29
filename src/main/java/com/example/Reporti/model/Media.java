package com.example.Reporti.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

@Entity
@Table(name = "media")
public class Media {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String url;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "type", nullable = false)
    private MediaKind type;

    @Column(name = "uploaded_at")
    private OffsetDateTime uploadedAt;

    @Column(name = "report_id", nullable = false)
    private Long reportId;

    /** Set when this media was moved here from a report merged as a duplicate (lets the merge be undone). */
    @Column(name = "merged_from_report_id")
    private Long mergedFromReportId;

    @PrePersist
    void onCreate() {
        uploadedAt = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public MediaKind getType() { return type; }
    public void setType(MediaKind type) { this.type = type; }
    public OffsetDateTime getUploadedAt() { return uploadedAt; }
    public Long getReportId() { return reportId; }
    public void setReportId(Long reportId) { this.reportId = reportId; }
    public Long getMergedFromReportId() { return mergedFromReportId; }
    public void setMergedFromReportId(Long mergedFromReportId) { this.mergedFromReportId = mergedFromReportId; }
}