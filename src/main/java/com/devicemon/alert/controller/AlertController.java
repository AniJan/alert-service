package com.devicemon.alert.controller;

import com.devicemon.alert.dto.AlertResponse;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.service.AlertQueryService;
import com.devicemon.common.security.CurrentUser;
import com.devicemon.events.Severity;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Alerts are created and closed only by the system, so the API is read-only.
 * Results are always scoped: ADMIN all, CUSTOMER own devices, TECHNICIAN assigned devices.
 */
@RestController
@RequestMapping("/api/v1/alerts")
@PreAuthorize("hasAnyRole('ADMIN','CUSTOMER','TECHNICIAN')")
@RequiredArgsConstructor
public class AlertController {

    private final AlertQueryService service;

    @GetMapping("/{id}")
    public AlertResponse get(CurrentUser user, @PathVariable UUID id) {
        return AlertResponse.from(service.get(user, id));
    }

    /** Newest first. */
    @GetMapping
    public Page<AlertResponse> search(CurrentUser user,
                                      @RequestParam(required = false) AlertStatus status,
                                      @RequestParam(required = false) UUID deviceId,
                                      @RequestParam(required = false) UUID ruleId,
                                      @RequestParam(required = false) Severity severity,
                                      @PageableDefault(size = 50) Pageable pageable) {
        return service.search(user, status, deviceId, ruleId, severity, pageable).map(AlertResponse::from);
    }
}
