package com.example.ecommerce.mq;

import com.example.ecommerce.service.OrderTimeoutService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderTimeoutConsumerTest {
    private final OrderTimeoutService orderTimeoutService = mock(OrderTimeoutService.class);
    private final Channel channel = mock(Channel.class);
    private final OrderTimeoutConsumer consumer = new OrderTimeoutConsumer(orderTimeoutService);

    @Test
    void acksAfterSuccessfulClose() throws Exception {
        when(orderTimeoutService.closeIfExpired(42L)).thenReturn(true);

        consumer.onOrderTimeoutMessage(" 42 ", channel, 7L);

        verify(orderTimeoutService).closeIfExpired(42L);
        verify(channel).basicAck(7L, false);
        verify(channel, never()).basicReject(anyLong(), anyBoolean());
    }

    @Test
    void acksEvenWhenOrderNoLongerNeedsClosing() throws Exception {
        when(orderTimeoutService.closeIfExpired(43L)).thenReturn(false);

        consumer.onOrderTimeoutMessage("43", channel, 8L);

        verify(channel).basicAck(8L, false);
        verify(channel, never()).basicReject(anyLong(), anyBoolean());
    }

    @Test
    void rejectsMalformedPayloadToDeadLetterQueue() throws Exception {
        consumer.onOrderTimeoutMessage("not-a-number", channel, 9L);

        verify(channel).basicReject(9L, false);
        verify(orderTimeoutService, never()).closeIfExpired(anyLong());
    }

    @Test
    void propagatesFailureForContainerRetryWithoutAck() throws Exception {
        when(orderTimeoutService.closeIfExpired(44L)).thenThrow(new RuntimeException("db down"));

        assertThatThrownBy(() -> consumer.onOrderTimeoutMessage("44", channel, 10L))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("db down");
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(channel, never()).basicReject(anyLong(), anyBoolean());
    }
}
