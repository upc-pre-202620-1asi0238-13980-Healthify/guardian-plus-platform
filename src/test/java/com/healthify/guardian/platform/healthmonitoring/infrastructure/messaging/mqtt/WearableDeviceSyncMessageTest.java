package com.healthify.guardian.platform.healthmonitoring.infrastructure.messaging.mqtt;

import com.healthify.guardian.platform.healthmonitoring.domain.model.events.WearableDeviceLinkedEvent;
import com.healthify.guardian.platform.healthmonitoring.domain.model.events.WearableDeviceUnlinkedEvent;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.CareRecipientProfileId;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.SerialNumber;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.WearableDeviceId;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link WearableDeviceSyncMessage}, the payload the IoT simulator reads to start or stop a device.
 */
class WearableDeviceSyncMessageTest {

    private static final WearableDeviceId DEVICE = new WearableDeviceId(UUID.randomUUID());
    private static final CareRecipientProfileId RECIPIENT = new CareRecipientProfileId(UUID.randomUUID());
    private static final SerialNumber SERIAL = new SerialNumber("GP-WB-001");
    private static final Instant AT = Instant.parse("2026-11-30T13:00:00Z");

    @Test
    void announcesALinkedDeviceOnTheLinkedTopic() {
        var message = WearableDeviceSyncMessage.from(new WearableDeviceLinkedEvent(DEVICE, RECIPIENT, SERIAL, AT));

        assertThat(message.topic("guardian/devices")).isEqualTo("guardian/devices/linked");
        var json = JsonMapper.builder().build().readTree(message.toPayload());
        // the simulator reads `id` as the deviceId its telemetry carries, like the REST resource
        assertThat(json.get("id").asString()).isEqualTo(DEVICE.value().toString());
        assertThat(json.get("careRecipientProfileId").asString()).isEqualTo(RECIPIENT.value().toString());
        assertThat(json.get("serialNumber").asString()).isEqualTo("GP-WB-001");
        assertThat(json.get("occurredAt").asString()).isEqualTo("2026-11-30T13:00:00Z");
    }

    @Test
    void announcesAnUnlinkedDeviceOnTheUnlinkedTopic() {
        var message = WearableDeviceSyncMessage.from(new WearableDeviceUnlinkedEvent(DEVICE, RECIPIENT, SERIAL, AT));

        assertThat(message.topic("guardian/devices")).isEqualTo("guardian/devices/unlinked");
        assertThat(message.id()).isEqualTo(DEVICE.value().toString());
    }
}
