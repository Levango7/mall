package com.example.ecommerce.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public class RefundApplyRequest {
    @NotNull(message = "订单 ID 不能为空")
    private Long orderId;

    @DecimalMin(value = "0.01", message = "退款金额必须大于 0")
    @Digits(integer = 8, fraction = 2, message = "退款金额最多两位小数")
    private BigDecimal amount;

    /** 1 仅退款，2 退货退款；为空默认仅退款 */
    private Integer refundType;

    /** 明细模式；为空或空列表时兼容旧的金额模式 */
    @jakarta.validation.Valid
    private List<RefundItemRequest> items;

    @Size(max = 200, message = "退款原因不能超过 200 字")
    private String reason;

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public Integer getRefundType() { return refundType; }
    public void setRefundType(Integer refundType) { this.refundType = refundType; }
    public List<RefundItemRequest> getItems() { return items; }
    public void setItems(List<RefundItemRequest> items) { this.items = items; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
