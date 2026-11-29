package com.example.Reporti.repository;

import com.example.Reporti.model.AssignmentRequest;
import com.example.Reporti.model.AssignmentRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssignmentRequestRepository extends JpaRepository<AssignmentRequest, Long> {

    List<AssignmentRequest> findByAgentIdAndStatusOrderByCreatedAtDesc(UUID agentId, AssignmentRequestStatus status);

    List<AssignmentRequest> findByReportIdAndStatus(Long reportId, AssignmentRequestStatus status);

    List<AssignmentRequest> findByReportIdInAndStatus(Collection<Long> reportIds, AssignmentRequestStatus status);

    Optional<AssignmentRequest> findByIdAndAgentId(Long id, UUID agentId);
}
