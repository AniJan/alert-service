package com.devicemon.alert.service;

import com.devicemon.alert.entity.AlertInstance;
import com.devicemon.alert.enums.AlertStatus;
import com.devicemon.alert.entity.RuleEvaluationState;
import com.devicemon.alert.entity.RuleProjection;
import com.devicemon.alert.repository.AlertInstanceRepository;
import com.devicemon.alert.repository.RuleEvaluationStateRepository;
import com.devicemon.alert.repository.RuleProjectionRepository;
import com.devicemon.common.access.DeviceProjectionStore;
import com.devicemon.events.DeviceStatus;
import com.devicemon.events.MetricReceivedEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Evaluates one measurement against the enabled rules of its device/metric.
 *
 * <p>Concurrency model: metrics.raw is keyed by deviceId, so all readings of one device are
 * processed sequentially by a single consumer thread. Rule/device changes arriving on other
 * topics are serialized against evaluation with row locks (see the repositories). The partial
 * unique index {@code alert_one_open_per_rule} is the last line of defence.
 *
 * <p>Everything (alert change, high-water mark, outbox event) commits in ONE transaction:
 * the Kafka offset is committed only after it, giving effectively-once alert transitions.
 */
@Service
@Slf4j
public class AlertEvaluator {

    private final RuleProjectionRepository rules;
    private final DeviceProjectionStore devices;
    private final RuleEvaluationStateRepository states;
    private final AlertInstanceRepository alerts;
    private final AlertEventPublisher events;
    private final Counter staleCounter;
    private final Timer lagTimer;

    public AlertEvaluator(RuleProjectionRepository rules, DeviceProjectionStore devices,
                          RuleEvaluationStateRepository states, AlertInstanceRepository alerts,
                          AlertEventPublisher events, MeterRegistry meterRegistry) {
        this.rules = rules;
        this.devices = devices;
        this.states = states;
        this.alerts = alerts;
        this.events = events;
        this.staleCounter = meterRegistry.counter("alerts.evaluation.skipped", "reason", "stale");
        this.lagTimer = Timer.builder("alerts.evaluation.lag")
                .description("Time from ingestion to evaluation")
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(meterRegistry);
    }

    @Transactional
    public void evaluate(MetricReceivedEvent metric) {
        lagTimer.record(Duration.between(metric.receivedAt(), Instant.now()));

        if (devices.lockStatus(metric.deviceId()).filter(s -> DeviceStatus.INACTIVE.name().equals(s)).isPresent()) {
            log.debug("Skipping metric {} of inactive device {}", metric.metricId(), metric.deviceId());
            return;
        }
        List<RuleProjection> applicable = rules.lockEvaluableRules(metric.deviceId(), metric.metricName());
        if (applicable.isEmpty()) {
            return;
        }
        Map<UUID, RuleEvaluationState> stateByRule = states
                .findAllById(applicable.stream().map(RuleProjection::getRuleId).toList())
                .stream().collect(Collectors.toMap(RuleEvaluationState::getRuleId, Function.identity()));

        for (RuleProjection rule : applicable) {
            RuleEvaluationState state = stateByRule.getOrDefault(rule.getRuleId(),
                    new RuleEvaluationState(rule.getRuleId()));
            if (state.isStale(metric.measuredAt())) {
                staleCounter.increment();
                continue;
            }
            applyRule(rule, metric);
            state.advance(metric.metricId(), metric.measuredAt(), metric.value());
            states.save(state);
        }
    }

    private void applyRule(RuleProjection rule, MetricReceivedEvent metric) {
        boolean violated = rule.isViolatedBy(metric.value());
        Optional<AlertInstance> open = alerts.findByRuleIdAndStatus(rule.getRuleId(), AlertStatus.OPEN);

        if (violated && open.isEmpty()) {
            AlertInstance alert = alerts.save(AlertInstance.open(rule, metric));
            events.opened(alert);
            log.info("Alert {} OPENED: device={} rule={} {}={} ({} {})", alert.getId(), metric.deviceId(),
                    rule.getRuleId(), metric.metricName(), metric.value(), rule.getOperator(), rule.getThreshold());
        } else if (!violated && open.isPresent()) {
            AlertInstance alert = open.get();
            alert.recover(metric);
            events.closed(alert);
            log.info("Alert {} CLOSED (recovered): device={} {}={}", alert.getId(), metric.deviceId(),
                    metric.metricName(), metric.value());
        }
        // violated && open      -> still firing, nothing to do (no duplicate alerts)
        // !violated && !open    -> normal, nothing to do
    }
}
