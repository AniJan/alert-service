package com.devicemon.alert.service;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.common.outbox.OutboxWriter;
import com.devicemon.events.AlertEvent;
import com.devicemon.events.Topics;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AlertEventPublisher {

    private final OutboxWriter outbox;
    private final MeterRegistry meterRegistry;

    public void opened(AlertInstance a) {
        publish(AlertEvent.Type.OPENED, a);
    }

    public void closed(AlertInstance a) {
        publish(AlertEvent.Type.CLOSED, a);
    }

    private void publish(AlertEvent.Type type, AlertInstance a) {
        var event = new AlertEvent(UUID.randomUUID(), type, a.getId(), a.getDeviceId(), a.getRuleId(),
                a.getMetricName(), a.getTriggerValue(), a.getSeverity(), a.getOpenedAt(), a.getClosedAt(),
                a.getCloseReason() == null ? null : a.getCloseReason().name());
        // Keyed by device: notification consumers see OPENED before CLOSED for the same alert.
        outbox.append(Topics.ALERT_EVENTS, a.getDeviceId().toString(), event);
        meterRegistry.counter("alerts.transitions", "type", type.name(), "severity", a.getSeverity().name())
                .increment();
    }
}
