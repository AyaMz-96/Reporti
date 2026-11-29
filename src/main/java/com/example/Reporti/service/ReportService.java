package com.example.Reporti.service;

import com.example.Reporti.ai.ReportCreatedEvent;
import com.example.Reporti.dto.CreateReportRequest;
import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.model.AssignmentRequestStatus;
import com.example.Reporti.model.DuplicateStatus;
import com.example.Reporti.model.Media;
import com.example.Reporti.model.MediaKind;
import com.example.Reporti.model.Report;
import com.example.Reporti.model.ReportStatus;
import com.example.Reporti.repository.AssignmentRequestRepository;
import com.example.Reporti.repository.CategoryRepository;
import com.example.Reporti.repository.MediaRepository;
import com.example.Reporti.repository.ReportRepository;
import com.example.Reporti.repository.SectorRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ReportService {

    private final ReportRepository reportRepository;
    private final MediaRepository mediaRepository;
    private final CategoryRepository categoryRepository;
    private final SectorRepository sectorRepository;
    private final SupabaseStorageService storage;
    private final AssignmentRequestRepository assignmentRequestRepository;
    private final ApplicationEventPublisher events;

    public ReportService(ReportRepository reportRepository,
                         MediaRepository mediaRepository,
                         CategoryRepository categoryRepository,
                         SectorRepository sectorRepository,
                         SupabaseStorageService storage,
                         AssignmentRequestRepository assignmentRequestRepository,
                         ApplicationEventPublisher events) {
        this.reportRepository = reportRepository;
        this.mediaRepository = mediaRepository;
        this.categoryRepository = categoryRepository;
        this.sectorRepository = sectorRepository;
        this.storage = storage;
        this.assignmentRequestRepository = assignmentRequestRepository;
        this.events = events;
    }

    @Transactional
    public ReportResponse create(CreateReportRequest request, Long citizenId) {
        if (!categoryRepository.existsById(request.categoryId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown category");
        }
        if (!sectorRepository.existsById(request.sectorId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown sector");
        }
        Report report = new Report();
        report.setTitle(request.title().trim());
        report.setDescription(request.description().trim());
        report.setLatitude(request.latitude());
        report.setLongitude(request.longitude());
        report.setCategoryId(request.categoryId());
        report.setSectorId(request.sectorId());
        report.setCitizenId(citizenId);
        // Entity defaults to NORMAL; only override when the client sent a value
        if (request.priority() != null) {
            report.setPriority(request.priority());
        }
        Report saved = reportRepository.save(report);
        // Picked up by the AI duplicate check once this transaction has committed (runs in the background).
        events.publishEvent(new ReportCreatedEvent(saved.getId()));
        return ReportResponse.from(saved, List.of());
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> listClaimableForAgent(List<Integer> categoryIds, Integer sectorId) {
        if ((categoryIds == null || categoryIds.isEmpty()) && sectorId == null) {
            return List.of();
        }
        return reportRepository.findByArchivedFalseOrderByCreatedAtDesc().stream()
            .filter(r -> r.getStatus() == ReportStatus.RECEIVED && r.getAgentId() == null)
            .filter(r -> categoryIds == null || categoryIds.isEmpty()
                    || categoryIds.contains(r.getCategoryId().intValue()))
            .filter(r -> sectorId == null || r.getSectorId().equals(sectorId.longValue()))
            .map(r -> ReportResponse.from(r, mediaRepository.findByReportId(r.getId())))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> listActiveForAgent(String agentId) {
        return reportRepository.findByArchivedFalseOrderByCreatedAtDesc().stream()
            .filter(r -> r.getAgentId() != null && r.getAgentId().toString().equals(agentId))
            .map(r -> ReportResponse.from(r, mediaRepository.findByReportId(r.getId())))
            .toList();
    }

    @Transactional
    public ReportResponse claimReport(Long reportId, String agentId, List<Integer> categoryIds, Integer sectorId) {
        Report report = findReport(reportId);
        if (report.getStatus() != ReportStatus.RECEIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is no longer available");
        }
        if (report.getAgentId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already assigned to another agent");
        }
        if ((categoryIds == null || categoryIds.isEmpty()) && sectorId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Configure at least one category or sector in your profile before taking assignments");
        }
        if (categoryIds != null && !categoryIds.isEmpty()
                && !categoryIds.contains(report.getCategoryId().intValue())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "This report's category is not in your profile");
        }
        if (sectorId != null && !report.getSectorId().equals(sectorId.longValue())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "This report is outside your sector");
        }
        report.setAgentId(UUID.fromString(agentId));
        report.setStatus(ReportStatus.IN_PROGRESS);
        // The report is taken: any open request sent to an agent is now void
        assignmentRequestRepository.findByReportIdAndStatus(reportId, AssignmentRequestStatus.PENDING).forEach(r -> {
            r.setStatus(AssignmentRequestStatus.CANCELLED);
            r.setRespondedAt(OffsetDateTime.now());
        });
        return ReportResponse.from(reportRepository.save(report), mediaRepository.findByReportId(reportId));
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> listForSector(Long sectorId) {
        return reportRepository.findByArchivedFalseOrderByCreatedAtDesc().stream()
                .filter(r -> sectorId.equals(r.getSectorId()))
                .map(r -> ReportResponse.from(r, mediaRepository.findByReportId(r.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> list() {
        return reportRepository.findByArchivedFalseOrderByCreatedAtDesc().stream()
                .map(report -> ReportResponse.from(report, mediaRepository.findByReportId(report.getId())))
                .toList();
    }

    public ReportResponse get(Long reportId) {
        Report report = findReport(reportId);
        return ReportResponse.from(report, mediaRepository.findByReportId(reportId));
    }

    public List<String> addMedia(Long reportId, Long citizenId, List<MultipartFile> files) {
        Report report = findReport(reportId);
        if (!report.getCitizenId().equals(citizenId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This report belongs to another citizen");
        }
        // If the AI already merged this report into another one, its photos go to the report that stays
        // (merged_from_report_id remembers where they came from, so a merge can be undone).
        Long mediaOwnerId = reportId;
        Long mergedFrom = null;
        if (report.getDuplicateStatus() == DuplicateStatus.MERGED && report.getDuplicateOfReportId() != null) {
            mediaOwnerId = report.getDuplicateOfReportId();
            mergedFrom = reportId;
        }
        List<String> urls = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file.isEmpty()) continue;
            String contentType = file.getContentType() == null ? "" : file.getContentType();
            MediaKind kind;
            if (contentType.startsWith("image/")) kind = MediaKind.PHOTO;
            else if (contentType.startsWith("video/")) kind = MediaKind.VIDEO;
            else throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only photos and videos are accepted");

            byte[] bytes;
            try { bytes = file.getBytes(); } catch (IOException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read the uploaded file");
            }
            String path = "reports/" + mediaOwnerId + "/" + UUID.randomUUID() + "." + extensionOf(file.getOriginalFilename());
            String url = storage.upload(path, bytes, contentType);
            Media media = new Media();
            media.setReportId(mediaOwnerId);
            media.setMergedFromReportId(mergedFrom);
            media.setType(kind);
            media.setUrl(url);
            mediaRepository.save(media);
            urls.add(url);
        }
        return urls;
    }

    private Report findReport(Long reportId) {
        return reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
    }

    private String extensionOf(String filename) {
        if (filename == null) return "bin";
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) return "bin";
        String ext = filename.substring(dot + 1).toLowerCase();
        return ext.matches("[a-z0-9]{1,5}") ? ext : "bin";
    }
}
