package vn.vifarm.core.telemetry;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.messaging.MessageChannel;

@Configuration
@ConditionalOnProperty(name = "vifarm.mqtt.enabled", havingValue = "true")
class MqttObservationConfig {
    @Bean
    MessageChannel observationMqttChannel() {
        return new DirectChannel();
    }

    @Bean
    MqttPahoMessageDrivenChannelAdapter observationMqttAdapter(
        @Value("${vifarm.mqtt.url}") String url,
        @Value("${vifarm.mqtt.topic}") String topic,
        MessageChannel observationMqttChannel) {
        MqttPahoMessageDrivenChannelAdapter adapter = new MqttPahoMessageDrivenChannelAdapter(
            url, "vifarm-core-" + UUID.randomUUID(), topic);
        adapter.setQos(1);
        adapter.setOutputChannel(observationMqttChannel);
        return adapter;
    }

}
