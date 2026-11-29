package com.example.Reporti.controller;

import com.example.Reporti.dto.AssignmentRequestResponse;
import com.example.Reporti.dto.ReportResponse;
import com.example.Reporti.service.AdminUserService;
import com.example.Reporti.service.AssignmentRequestService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Agent side of the assignment requests: see the pending ones, accept or decline. */
@RestController
@RequestMapping("/api/agents/me/requests")
public class AgentRequestController {

    private final AdminUserService userService;
    private final AssignmentRequestService requestService;

    public AgentRequestController(AdminUserService userService, AssignmentRequestService requestService) {
        this.userService = userService;
        this.requestService = requestService;
    }

    @GetMapping
    public List<AssignmentRequestResponse> pending(@RequestHeader("Authorization") String auth) {
        return requestService.listPendingForAgent(userService.resolveAgentFromToken(auth).id());
    }

    @PostMapping("/{id}/accept")
    public ReportResponse accept(@PathVariable Long id, @RequestHeader("Authorization") String auth) {
        return requestService.accept(id, userService.resolveAgentFromToken(auth));
    }

    @PostMapping("/{id}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(@PathVariable Long id, @RequestHeader("Authorization") String auth) {
        requestService.decline(id, userService.resolveAgentFromToken(auth));
    }
}
