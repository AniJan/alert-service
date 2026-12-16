package com.devicemon.alert.listener;

import com.devicemon.alert.service.AlertEvaluator;
import com.devicemon.alert.service.ProjectionService;
import com.devicemon.common.kafka.EventJson;
import com.devicemon.events.DeviceSnapshotEvent;
import com.devicemon.events.MetricReceivedEvent;
import com.devicemon.events.RuleSnapshotEvent;
import com.devicemon.events.Topics;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Thin adapters: deserialize, delegate. Offsets are committed by the container after the method
 * returns (AckMode.BATCH/RECORD with auto-commit disabled), i.e. after the DB transaction commits.
 */
@Component
@RequiredArgsConstructor
public class AlertServiceListeners {

    private final EventJson json;
    private final AlertEvaluator evaluator;
    private final ProjectionService projections;
    private final ObservationRegistry observations;

    @KafkaListener(topics = Topics.METRICS_RAW, groupId = "alert-service.evaluator",
            concurrency = "${alerting.evaluator-concurrency:3}")
    public void onMetric(ConsumerRecord<String, String> record) {
        if (record.value() == null) {
            return;
        }
        MetricReceivedEvent metric = json.read(record.value(), MetricReceivedEvent.class);
        // A named child span of the Kafka consumer span (which continues the ingest request's trace):
        // HTTP POST /metrics -> Kafka -> "alert evaluation" -> outbox -> alert.events, one trace.
        Observation.createNotStarted("alert.evaluation", observations)
                .contextualName("alert evaluation")
                .lowCardinalityKeyValue("metric.name", metric.metricName())
                .highCardinalityKeyValue("device.id", metric.deviceId().toString())
                .highCardinalityKeyValue("metric.id", metric.metricId().toString())
                .observe(() -> evaluator.evaluate(metric));
    }

    @KafkaListener(topics = Topics.RULE_EVENTS, groupId = "alert-service.rule-projection")
    public void onRule(ConsumerRecord<String, String> record) {
        if (record.value() != null) { // null = compaction tombstone, the "deleted" snapshot preceded it
            projections.onRuleSnapshot(json.read(record.value(), RuleSnapshotEvent.class));
        }
    }

    @KafkaListener(topics = Topics.DEVICE_EVENTS, groupId = "alert-service.device-projection")
    public void onDevice(ConsumerRecord<String, String> record) {
        if (record.value() != null) {
            projections.onDeviceSnapshot(json.read(record.value(), DeviceSnapshotEvent.class));
        }
    }
}
