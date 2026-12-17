package com.example.ecommerce.mq;

import com.example.ecommerce.config.MqAppProperties;
import com.example.ecommerce.config.RabbitTopologyConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OrderTimeoutPublisherTest {
    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final MqAppProperties properties = new MqAppProperties();
    private final OrderTimeoutPublisher publisher = new OrderTimeoutPublisher(rabbitTemplate, properties, 30);

    @Test
    void publishesPersistentDelayedMessageWithExpirationAndCorrelationId() {
        publisher.publishTimeout(42L);

        ArgumentCaptor<MessagePostProcessor> postProcessorCaptor =
                ArgumentCaptor.forClass(MessagePostProcessor.class);
        ArgumentCaptor<CorrelationData> correlationCaptor = ArgumentCaptor.forClass(CorrelationData.class);
        verify(rabbitTemplate).convertAndSend(eq(RabbitTopologyConfig.ORDER_EXCHANGE),
                eq(RabbitTopologyConfig.ROUTING_DELAY), eq("42"),
                postProcessorCaptor.capture(), correlationCaptor.capture());

        Message message = postProcessorCaptor.getValue().postProcessMessage(new Message(new byte[0]));
        assertThat(message.getMessageProperties().getExpiration())
                .isEqualTo(String.valueOf(30 * 60_000L + 2000L));
        assertThat(message.getMessageProperties().getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(message.getMessageProperties().getMessageId()).startsWith("order-timeout-42-");
        assertThat(correlationCaptor.getValue().getId())
                .isEqualTo(message.getMessageProperties().getMessageId());
    }

    @Test
    void publishFailureDoesNotThrowAndSkipsFurtherSendDuringBackoff() {
        doThrow(new RuntimeException("broker down")).when(rabbitTemplate).convertAndSend(
                any(String.class), any(String.class), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));

        publisher.publishTimeout(1L);
        publisher.publishTimeout(2L);

        verify(rabbitTemplate, times(1)).convertAndSend(any(String.class), any(String.class),
                any(Object.class), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void disabledPublisherSendsNothing() {
        properties.setEnabled(false);
        publisher.publishTimeout(1L);
        verifyNoInteractions(rabbitTemplate);
    }
}
