package com.example.ecommerce.dto;

import java.util.Date;

/** 物流轨迹节点 */
public class LogisticsTraceView {
    private Date time;
    private String status;
    private String description;

    public LogisticsTraceView() {
    }

    public LogisticsTraceView(Date time, String status, String description) {
        this.time = time;
        this.status = status;
        this.description = description;
    }

    public Date getTime() { return time; }
    public void setTime(Date time) { this.time = time; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
