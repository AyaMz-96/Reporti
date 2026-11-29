package com.example.Reporti.model;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "reports")
public class Report {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false)
    private ReportStatus status = ReportStatus.RECEIVED;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false)
    private PriorityLevel priority = PriorityLevel.NORMAL;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    private boolean archived = false;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Column(name = "sector_id", nullable = false)
    private Long sectorId;

    @Column(name = "citizen_id", nullable = false)
    private Long citizenId;

    /** UUID of the agent assigned to this report (from Supabase Auth). Stored as native uuid. */
    @Column(name = "agent_id", columnDefinition = "uuid")
    private UUID agentId;

    /** Report this one duplicates (set when the AI or a manager flags it). */
    @Column(name = "duplicate_of_report_id")
    private Long duplicateOfReportId;

    @Enumerated(EnumType.STRING)
    @Column(name = "duplicate_status")
    private DuplicateStatus duplicateStatus;

    @Column(name = "duplicate_confidence")
    private Double duplicateConfidence;

    @Column(name = "duplicate_reason")
    private String duplicateReason;

    @Column(name = "duplicate_checked_at")
    private OffsetDateTime duplicateCheckedAt;

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() { updatedAt = OffsetDateTime.now(); }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public ReportStatus getStatus() { return status; }
    public void setStatus(ReportStatus status) { this.status = status; }
    public PriorityLevel getPriority() { return priority; }
    public void setPriority(PriorityLevel priority) { this.priority = priority; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public boolean isArchived() { return archived; }
    public void setArchived(boolean archived) { this.archived = archived; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
    public Long getSectorId() { return sectorId; }
    public void setSectorId(Long sectorId) { this.sectorId = sectorId; }
    public Long getCitizenId() { return citizenId; }
    public void setCitizenId(Long citizenId) { this.citizenId = citizenId; }
    public UUID getAgentId() { return agentId; }
    public void setAgentId(UUID agentId) { this.agentId = agentId; }
    public Long getDuplicateOfReportId() { return duplicateOfReportId; }
    public void setDuplicateOfReportId(Long duplicateOfReportId) { this.duplicateOfReportId = duplicateOfReportId; }
    public DuplicateStatus getDuplicateStatus() { return duplicateStatus; }
    public void setDuplicateStatus(DuplicateStatus duplicateStatus) { this.duplicateStatus = duplicateStatus; }
    public Double getDuplicateConfidence() { return duplicateConfidence; }
    public void setDuplicateConfidence(Double duplicateConfidence) { this.duplicateConfidence = duplicateConfidence; }
    public String getDuplicateReason() { return duplicateReason; }
    public void setDuplicateReason(String duplicateReason) { this.duplicateReason = duplicateReason; }
    public OffsetDateTime getDuplicateCheckedAt() { return duplicateCheckedAt; }
    public void setDuplicateCheckedAt(OffsetDateTime duplicateCheckedAt) { this.duplicateCheckedAt = duplicateCheckedAt; }
}