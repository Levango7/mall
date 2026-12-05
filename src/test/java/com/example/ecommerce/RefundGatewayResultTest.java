package com.example.ecommerce;

import com.alipay.api.AlipayClient;
import com.alipay.api.response.AlipayTradeRefundResponse;
import com.example.ecommerce.payment.AlipayPaymentGateway;
import com.example.ecommerce.payment.RefundCommand;
import com.example.ecommerce.payment.RefundResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import com.alipay.api.request.AlipayTradeRefundRequest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RefundGatewayResultTest {
    @SuppressWarnings("unchecked")
    @Test
    void onlyFundChangeYIsSuccessAndSystemErrorIsUnknown() throws Exception {
        AlipayClient client = mock(AlipayClient.class);
        AlipayPaymentGateway gateway = new AlipayPaymentGateway(client, "app", "public", "UTF-8", "RSA2");
        RefundCommand command = new RefundCommand("PAY1", "TRADE1", "REF1",
                new BigDecimal("100.00"), "test");

        AlipayTradeRefundResponse fundNotChanged = new AlipayTradeRefundResponse();
        fundNotChanged.setCode("10000");
        fundNotChanged.setMsg("Success");
        fundNotChanged.setFundChange("N");
        when(client.execute(any(AlipayTradeRefundRequest.class))).thenReturn(fundNotChanged);
        assertThat(gateway.refund(command).getOutcome()).isEqualTo(RefundResult.Outcome.UNKNOWN);

        AlipayTradeRefundResponse systemError = new AlipayTradeRefundResponse();
        systemError.setCode("40004");
        systemError.setSubCode("SYSTEM_ERROR");
        when(client.execute(any(AlipayTradeRefundRequest.class))).thenReturn(systemError);
        assertThat(gateway.refund(command).getOutcome()).isEqualTo(RefundResult.Outcome.UNKNOWN);

        for (String unknownCode : new String[]{"aop.unknow-error", "20000", "isv.app-call-limited"}) {
            AlipayTradeRefundResponse unknown = new AlipayTradeRefundResponse();
            unknown.setCode("40004");
            unknown.setSubCode(unknownCode);
            when(client.execute(any(AlipayTradeRefundRequest.class))).thenReturn(unknown);
            assertThat(gateway.refund(command).getOutcome())
                    .as(unknownCode).isEqualTo(RefundResult.Outcome.UNKNOWN);
        }

        AlipayTradeRefundResponse missingFundChange = new AlipayTradeRefundResponse();
        missingFundChange.setCode("10000");
        when(client.execute(any(AlipayTradeRefundRequest.class))).thenReturn(missingFundChange);
        assertThat(gateway.refund(command).getOutcome()).isEqualTo(RefundResult.Outcome.UNKNOWN);

        AlipayTradeRefundResponse rejected = new AlipayTradeRefundResponse();
        rejected.setCode("40004");
        rejected.setSubCode("ACQ.TRADE_NOT_EXIST");
        when(client.execute(any(AlipayTradeRefundRequest.class))).thenReturn(rejected);
        assertThat(gateway.refund(command).getOutcome()).isEqualTo(RefundResult.Outcome.FAILED);

        AlipayTradeRefundResponse success = new AlipayTradeRefundResponse();
        success.setCode("10000");
        success.setFundChange("Y");
        success.setTradeNo("TRADE1");
        when(client.execute(any(AlipayTradeRefundRequest.class))).thenReturn(success);
        RefundResult result = gateway.refund(command);
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getChannelRefundNo()).isEqualTo("TRADE1");
    }
}
