package com.example.Reporti.service;

import com.example.Reporti.dto.NotificationResponse;
import com.example.Reporti.model.Notification;
import com.example.Reporti.model.NotificationType;
import com.example.Reporti.repository.NotificationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> list(UUID userUuid) {
        return notificationRepository.findByUserUuidOrderByCreatedAtDesc(userUuid).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @Transactional
    public void markAsRead(Long id, UUID userUuid) {
        Notification notification = notificationRepository.findByIdAndUserUuid(id, userUuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found"));
        notification.setRead(true);
    }

    @Transactional
    public void markAllAsRead(UUID userUuid) {
        notificationRepository.markAllAsRead(userUuid);
    }

    /** Used by the other services to notify a user (new report, status change, etc.). */
    @Transactional
    public void create(UUID userUuid, NotificationType type, String message, Long reportId) {
        Notification notification = new Notification();
        notification.setUserUuid(userUuid);
        notification.setType(type);
        notification.setMessage(message);
        notification.setReportId(reportId);
        notificationRepository.save(notification);
    }
}