package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Date;

public class PaymentNotifyLog implements Serializable {
    private Long id;
    private String paymentNo;
    private String channelTradeNo;
    private String tradeStatus;
    private String totalAmount;
    private Integer signVerified;
    private String processResult;
    private String rawParams;
    private Date createTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getPaymentNo() { return paymentNo; }
    public void setPaymentNo(String paymentNo) { this.paymentNo = paymentNo; }

    public String getChannelTradeNo() { return channelTradeNo; }
    public void setChannelTradeNo(String channelTradeNo) { this.channelTradeNo = channelTradeNo; }

    public String getTradeStatus() { return tradeStatus; }
    public void setTradeStatus(String tradeStatus) { this.tradeStatus = tradeStatus; }

    public String getTotalAmount() { return totalAmount; }
    public void setTotalAmount(String totalAmount) { this.totalAmount = totalAmount; }

    public Integer getSignVerified() { return signVerified; }
    public void setSignVerified(Integer signVerified) { this.signVerified = signVerified; }

    public String getProcessResult() { return processResult; }
    public void setProcessResult(String processResult) { this.processResult = processResult; }

    public String getRawParams() { return rawParams; }
    public void setRawParams(String rawParams) { this.rawParams = rawParams; }

    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
