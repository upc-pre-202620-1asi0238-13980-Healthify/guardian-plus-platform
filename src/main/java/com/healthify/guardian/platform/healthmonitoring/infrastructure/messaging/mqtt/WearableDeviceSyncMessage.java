package com.healthify.guardian.platform.healthmonitoring.infrastructure.messaging.mqtt;

import com.healthify.guardian.platform.healthmonitoring.domain.model.events.WearableDeviceLinkedEvent;
import com.healthify.guardian.platform.healthmonitoring.domain.model.events.WearableDeviceUnlinkedEvent;
import tools.jackson.databind.json.JsonMapper;

/**
 * Wire format announcing on {@code guardian/devices/<action>} that a wearable was linked or unlinked, so the
 * wearable fleet (or the IoT simulator) starts or stops sending its telemetry without polling the REST API.
 * The fields match {@code WearableDeviceResource}: {@code id} is the device id the telemetry must carry as
 * {@code deviceId}.
 *
 * @param action     {@code linked} or {@code unlinked}, also the last level of the topic
 * @param occurredAt when the device was linked or unlinked, ISO-8601
 */
public record WearableDeviceSyncMessage(
        String action,
        String id,
        String careRecipientProfileId,
        String serialNumber,
        String occurredAt) {

    public static final String LINKED = "linked";
    public static final String UNLINKED = "unlinked";

    // Private mapper: the wire format must not depend on the REST API's Jackson customizations
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static WearableDeviceSyncMessage from(WearableDeviceLinkedEvent event) {
        return new WearableDeviceSyncMessage(LINKED,
                event.wearableDeviceId().value().toString(),
                event.careRecipientProfileId().value().toString(),
                event.serialNumber().value(),
                event.linkedAt().toString());
    }

    public static WearableDeviceSyncMessage from(WearableDeviceUnlinkedEvent event) {
        return new WearableDeviceSyncMessage(UNLINKED,
                event.wearableDeviceId().value().toString(),
                event.careRecipientProfileId().value().toString(),
                event.serialNumber().value(),
                event.unlinkedAt().toString());
    }

    public String topic(String topicPrefix) {
        return topicPrefix + "/" + action;
    }

    public byte[] toPayload() {
        return JSON.writeValueAsBytes(this);
    }
}
