package com.healthify.guardian.platform.healthmonitoring.infrastructure.messaging.mqtt;

import com.healthify.guardian.platform.healthmonitoring.domain.model.events.WearableDeviceLinkedEvent;
import com.healthify.guardian.platform.healthmonitoring.domain.model.events.WearableDeviceUnlinkedEvent;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Publishes every wearable link and unlink to the same MQTT broker the telemetry comes from
 * ({@code guardian/devices/linked} and {@code guardian/devices/unlinked}), so the wearables (or the IoT simulator)
 * pick up a new device right away instead of only when they start.
 *
 * <p>Only created when {@code health-monitoring.telemetry.mqtt.enabled=true}, and it shares that broker URL. Like
 * the telemetry subscriber it connects in the background; a change made while the broker is down is logged and
 * dropped, never failing the link or unlink itself.</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "health-monitoring.telemetry.mqtt.enabled", havingValue = "true")
public class WearableDeviceSyncMqttPublisher implements SmartLifecycle {

    private static final long PUBLISH_TIMEOUT_MILLIS = 3000;

    private final String brokerUrl;
    private final String clientId;
    private final String topicPrefix;
    private final int qos;
    private final long reconnectDelaySeconds;

    private final ScheduledExecutorService connector = Executors.newSingleThreadScheduledExecutor(runnable -> {
        var thread = new Thread(runnable, "health-monitoring-devices-mqtt-connector");
        thread.setDaemon(true);
        return thread;
    });
    private MqttClient client;
    private volatile boolean running;

    public WearableDeviceSyncMqttPublisher(
            @Value("${health-monitoring.telemetry.mqtt.broker-url:ws://localhost:9001}") String brokerUrl,
            @Value("${health-monitoring.devices.mqtt.client-id:guardian-plus-health-monitoring-devices}") String clientId,
            @Value("${health-monitoring.devices.mqtt.topic-prefix:guardian/devices}") String topicPrefix,
            @Value("${health-monitoring.devices.mqtt.qos:1}") int qos,
            @Value("${health-monitoring.telemetry.mqtt.reconnect-delay-seconds:5}") long reconnectDelaySeconds) {
        this.brokerUrl = brokerUrl;
        this.clientId = clientId;
        this.topicPrefix = topicPrefix;
        this.qos = qos;
        this.reconnectDelaySeconds = reconnectDelaySeconds;
    }

    @EventListener
    public void on(WearableDeviceLinkedEvent event) {
        publish(WearableDeviceSyncMessage.from(event));
    }

    @EventListener
    public void on(WearableDeviceUnlinkedEvent event) {
        publish(WearableDeviceSyncMessage.from(event));
    }

    private void publish(WearableDeviceSyncMessage message) {
        var topic = message.topic(topicPrefix);
        if (client == null || !client.isConnected()) {
            log.warn("MQTT broker {} not connected, {} not sent for device {}", brokerUrl, topic, message.id());
            return;
        }
        try {
            client.publish(topic, message.toPayload(), qos, false);
            log.info("Published {} for device {}", topic, message.id());
        } catch (MqttException e) {
            log.warn("Could not publish {} for device {}: {}", topic, message.id(), e.getMessage());
        }
    }

    @Override
    public void start() {
        try {
            client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());
        } catch (MqttException e) {
            throw new IllegalStateException("Invalid MQTT broker URL " + brokerUrl, e);
        }
        // a link must not hang on a slow broker
        client.setTimeToWait(PUBLISH_TIMEOUT_MILLIS);
        running = true;
        connector.execute(this::connect);
    }

    private void connect() {
        if (!running) {
            return;
        }
        var options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        options.setKeepAliveInterval(30);
        try {
            client.connect(options);
            log.info("Connected to MQTT broker {} to publish wearable link changes on {}/+", brokerUrl, topicPrefix);
        } catch (MqttException e) {
            // automatic reconnect only kicks in after a first successful connection
            log.warn("MQTT broker {} not reachable ({}), retrying in {}s", brokerUrl, e.getMessage(), reconnectDelaySeconds);
            connector.schedule(this::connect, reconnectDelaySeconds, TimeUnit.SECONDS);
        }
    }

    @Override
    public void stop() {
        running = false;
        connector.shutdownNow();
        try {
            if (client.isConnected()) {
                client.disconnect();
            }
            client.close();
        } catch (MqttException e) {
            log.warn("Error closing the MQTT connection to {}", brokerUrl, e);
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
