package com.devicemon.alert.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.enums.CloseReason;
import com.devicemon.alert.entity.RuleEvaluationState;
import com.devicemon.alert.entity.RuleProjection;
import com.devicemon.alert.repository.AlertInstanceRepository;
import com.devicemon.alert.repository.RuleEvaluationStateRepository;
import com.devicemon.alert.repository.RuleProjectionRepository;
import com.devicemon.common.access.DeviceProjectionStore;
import com.devicemon.events.ComparisonOperator;
import com.devicemon.events.DeviceStatus;
import com.devicemon.events.MetricReceivedEvent;
import com.devicemon.events.Severity;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AlertEvaluatorTest {

    private static final UUID DEVICE = UUID.randomUUID();
    private static final UUID RULE_ID = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-03-20T10:15:00Z");

    @Mock RuleProjectionRepository rules;
    @Mock DeviceProjectionStore devices;
    @Mock RuleEvaluationStateRepository states;
    @Mock AlertInstanceRepository alerts;
    @Mock AlertEventPublisher events;

    private AlertEvaluator evaluator;
    private final RuleProjection tempAbove80 =
            new RuleProjection(RULE_ID, DEVICE, "temperature", ComparisonOperator.GREATER_THAN, 80.0, Severity.HIGH);

    @BeforeEach
    void setUp() {
        evaluator = new AlertEvaluator(rules, devices, states, alerts, events, new SimpleMeterRegistry());
        when(devices.lockStatus(DEVICE)).thenReturn(Optional.of(DeviceStatus.ACTIVE.name()));
    }

    @Test
    void opensAlertWhenThresholdViolatedAndNoAlertOpen() {
        givenRule();
        when(alerts.findByRuleIdAndStatus(RULE_ID, AlertStatus.OPEN)).thenReturn(Optional.empty());
        when(alerts.save(any())).thenAnswer(inv -> inv.getArgument(0));

        evaluator.evaluate(metric(87.3, T0));

        var captor = ArgumentCaptor.forClass(AlertInstance.class);
        verify(alerts).save(captor.capture());
        AlertInstance opened = captor.getValue();
        assertThat(opened.getStatus()).isEqualTo(AlertStatus.OPEN);
        assertThat(opened.getTriggerValue()).isEqualTo(87.3);
        assertThat(opened.getSeverity()).isEqualTo(Severity.HIGH);
        assertThat(opened.getOpenedAt()).isEqualTo(T0);
        verify(events).opened(opened);
    }

    @Test
    void doesNotOpenDuplicateWhileAlertAlreadyOpen() {
        givenRule();
        AlertInstance existing = AlertInstance.open(tempAbove80, metric(87.3, T0));
        when(alerts.findByRuleIdAndStatus(RULE_ID, AlertStatus.OPEN)).thenReturn(Optional.of(existing));

        evaluator.evaluate(metric(90.0, T0.plusSeconds(60)));

        verify(alerts, never()).save(any());
        verifyNoInteractions(events);
        assertThat(existing.getStatus()).isEqualTo(AlertStatus.OPEN);
    }

    @Test
    void closesOpenAlertWhenValueBackToNormal() {
        givenRule();
        AlertInstance existing = AlertInstance.open(tempAbove80, metric(87.3, T0));
        when(alerts.findByRuleIdAndStatus(RULE_ID, AlertStatus.OPEN)).thenReturn(Optional.of(existing));

        evaluator.evaluate(metric(75.0, T0.plusSeconds(60)));

        assertThat(existing.getStatus()).isEqualTo(AlertStatus.CLOSED);
        assertThat(existing.getCloseReason()).isEqualTo(CloseReason.RECOVERED);
        assertThat(existing.getClosedAt()).isEqualTo(T0.plusSeconds(60));
        assertThat(existing.getCloseValue()).isEqualTo(75.0);
        verify(events).closed(existing);
    }

    @Test
    void ignoresStaleOrDuplicateReadings() {
        when(rules.lockEvaluableRules(DEVICE, "temperature")).thenReturn(List.of(tempAbove80));
        RuleEvaluationState state = new RuleEvaluationState(RULE_ID);
        state.advance(UUID.randomUUID(), T0.plusSeconds(120), 75.0);
        when(states.findAllById(anyList())).thenReturn(List.of(state));

        evaluator.evaluate(metric(99.0, T0)); // older than the high-water mark

        verifyNoInteractions(alerts, events);
    }

    @Test
    void skipsMetricsOfInactiveDevice() {
        when(devices.lockStatus(DEVICE)).thenReturn(Optional.of(DeviceStatus.INACTIVE.name()));

        evaluator.evaluate(metric(99.0, T0));

        verifyNoInteractions(rules, alerts, events);
    }

    private void givenRule() {
        when(rules.lockEvaluableRules(DEVICE, "temperature")).thenReturn(List.of(tempAbove80));
        when(states.findAllById(anyList())).thenReturn(List.of());
    }

    private static MetricReceivedEvent metric(double value, Instant measuredAt) {
        return new MetricReceivedEvent(UUID.randomUUID(), DEVICE, "temperature", value, measuredAt, Instant.now());
    }
}
