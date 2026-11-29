package com.example.Reporti.controller;

import com.example.Reporti.dto.NotificationResponse;
import com.example.Reporti.service.AdminUserService; // NEW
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
import java.util.UUID; // NEW

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final AdminUserService userService; // NEW

    // CHANGED : injection de AdminUserService pour lire le token
    public NotificationController(NotificationService notificationService,
                                  AdminUserService userService) {
        this.notificationService = notificationService;
        this.userService = userService;
    }

    // CHANGED : l'utilisateur est identifié par son token Supabase (plus par X-Citizen-Id)
    @GetMapping
    public List<NotificationResponse> list(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return notificationService.list(currentUser(authorization));
    }

    @PatchMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAsRead(@PathVariable Long id,
                           @RequestHeader(value = "Authorization", required = false) String authorization) {
        notificationService.markAsRead(id, currentUser(authorization));
    }

    @PatchMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllAsRead(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        notificationService.markAllAsRead(currentUser(authorization));
    }

    // NEW : UUID de l'utilisateur connecté, déduit uniquement du token (401 si absent/invalide)
    private UUID currentUser(String authorization) {
        return UUID.fromString(userService.resolveUserFromToken(authorization).id());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<Map<String, String>> handleMissingHeader(MissingRequestHeaderException ex) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", "Missing required header: " + ex.getHeaderName()));
    }
}