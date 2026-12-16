package com.devicemon.alert.service;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.repository.AlertInstanceRepository;
import com.devicemon.common.access.DeviceProjectionStore;
import com.devicemon.common.security.CurrentUser;
import com.devicemon.common.security.Roles;
import com.devicemon.common.web.NotFoundException;
import com.devicemon.events.Severity;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class AlertQueryService {

    private final AlertInstanceRepository alerts;
    private final DeviceProjectionStore devices;

    public AlertInstance get(CurrentUser user, UUID id) {
        AlertInstance alert = alerts.findById(id).orElseThrow(() -> new NotFoundException("Alert", id));
        if (!devices.canAccess(user, alert.getDeviceId())) {
            throw new NotFoundException("Alert", id);
        }
        return alert;
    }

    public Page<AlertInstance> search(CurrentUser user, AlertStatus status, UUID deviceId, UUID ruleId,
                                      Severity severity, Pageable pageable) {
        return alerts.searchVisible(status == null ? null : status.name(), deviceId, ruleId,
                severity == null ? null : severity.name(), user.isAdmin(),
                user.hasRole(Roles.CUSTOMER) ? user.customerOrgId() : null, user.id(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
    }
}
