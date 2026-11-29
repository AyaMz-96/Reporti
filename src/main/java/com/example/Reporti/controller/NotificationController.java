package com.example.Reporti.controller;

import com.example.Reporti.dto.NotificationResponse;
import com.example.Reporti.service.AdminUserService;
import com.example.Reporti.service.AgentNotificationService;
import com.example.Reporti.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private static final String CITIZEN_HEADER = "X-Citizen-Id"; // TEMPORARY until real authentication exists

    private final NotificationService notificationService;
    private final AgentNotificationService agentNotificationService;
    private final AdminUserService userService;

    public NotificationController(NotificationService notificationService,
                                  AgentNotificationService agentNotificationService,
                                  AdminUserService userService) {
        this.notificationService = notificationService;
        this.agentNotificationService = agentNotificationService;
        this.userService = userService;
    }

    // Agents and sector managers (identified by their token) get their own notifications
    // (e.g. assignment requests); everyone else keeps the citizen notifications.

    @GetMapping
    public List<NotificationResponse> list(
            @RequestHeader(CITIZEN_HEADER) Long userId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo staff = userService.staffOrNull(auth);
        return staff != null ? agentNotificationService.list(staff.id()) : notificationService.list(userId);
    }

    @PatchMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAsRead(@PathVariable Long id,
                           @RequestHeader(CITIZEN_HEADER) Long userId,
                           @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo staff = userService.staffOrNull(auth);
        if (staff != null) agentNotificationService.markAsRead(id, staff.id());
        else notificationService.markAsRead(id, userId);
    }

    @PatchMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllAsRead(@RequestHeader(CITIZEN_HEADER) Long userId,
                              @RequestHeader(value = "Authorization", required = false) String auth) {
        AdminUserService.AgentInfo staff = userService.staffOrNull(auth);
        if (staff != null) agentNotificationService.markAllAsRead(staff.id());
        else notificationService.markAllAsRead(userId);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<Map<String, String>> handleMissingHeader(MissingRequestHeaderException ex) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", "Missing required header: " + ex.getHeaderName()));
    }
}