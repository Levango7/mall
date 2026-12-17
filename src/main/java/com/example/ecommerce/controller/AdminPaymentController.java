package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.PaymentOpsDetailView;
import com.example.ecommerce.dto.PaymentOpsView;
import com.example.ecommerce.dto.PaymentReviewRequest;
import com.example.ecommerce.dto.PaymentSummaryView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.PaymentOpsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;

/**
 * 支付运营后台：异常支付单查询、人工处理标记、对账汇总与明细导出。
 * 所有接口仅管理员可访问。
 */
@RestController
@RequestMapping("/api/admin/payment")
public class AdminPaymentController {
    private static final int MAX_RANGE_DAYS = 92;
    private static final int EXPORT_LIMIT = 5000;

    private final PaymentOpsService paymentOpsService;

    public AdminPaymentController(PaymentOpsService paymentOpsService) {
        this.paymentOpsService = paymentOpsService;
    }

    @GetMapping("/list")
    public ApiResponse<List<PaymentOpsView>> list(@RequestParam(required = false) Integer status,
                                                  @RequestParam(required = false) String provider,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(required = false) Integer limit,
                                                  HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(paymentOpsService.list(status, provider, keyword, limit));
    }

    @GetMapping("/detail")
    public ApiResponse<PaymentOpsDetailView> detail(@RequestParam String paymentNo, HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(paymentOpsService.detail(paymentNo));
    }

    @PostMapping("/{paymentNo}/review")
    public ApiResponse<PaymentOpsView> review(@PathVariable String paymentNo,
                                              @Valid @RequestBody(required = false) PaymentReviewRequest request,
                                              HttpSession session) {
        User operator = CurrentUser.get(session);
        requireAdmin(operator);
        return ApiResponse.success(paymentOpsService.review(paymentNo, operator.getId(),
                request == null ? null : request.getRemark()));
    }

    @GetMapping("/summary")
    public ApiResponse<PaymentSummaryView> summary(@RequestParam(required = false) String from,
                                                   @RequestParam(required = false) String to,
                                                   HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        LocalDate endDate = parseDate(isBlank(to) ? today() : to, "结束日期");
        LocalDate startDate = parseDate(isBlank(from) ? endDate.toString() : from, "开始日期");
        if (startDate.isAfter(endDate)) {
            throw BusinessException.badRequest("开始日期不能晚于结束日期");
        }
        if (startDate.plusDays(MAX_RANGE_DAYS).isBefore(endDate)) {
            throw BusinessException.badRequest("对账时间范围不能超过 " + MAX_RANGE_DAYS + " 天");
        }
        Date fromTime = atStartOfDay(startDate);
        Date toTime = atStartOfDay(endDate.plusDays(1));
        return ApiResponse.success(paymentOpsService.summary(fromTime, toTime));
    }

    @GetMapping("/export")
    public void export(@RequestParam(required = false) Integer status,
                       @RequestParam(required = false) String provider,
                       @RequestParam(required = false) String keyword,
                       HttpSession session,
                       HttpServletResponse response) throws IOException {
        requireAdmin(CurrentUser.get(session));
        List<PaymentOpsView> list = paymentOpsService.list(status, provider, keyword, EXPORT_LIMIT);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"payments-" + today() + ".csv\"");
        PrintWriter writer = response.getWriter();
        writer.write('\uFEFF');
        writer.print("支付单号,订单号,用户ID,渠道,金额,状态,渠道交易号,支付时间,创建时间,处理状态,处理备注,处理人,处理时间\r\n");
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        for (PaymentOpsView view : list) {
            writer.print(csv(view.getPaymentNo()));
            writer.print(',');
            writer.print(csv(view.getOrderNo()));
            writer.print(',');
            writer.print(view.getUserId() == null ? "" : view.getUserId());
            writer.print(',');
            writer.print(csv(view.getProvider()));
            writer.print(',');
            writer.print(amountOf(view.getAmount()));
            writer.print(',');
            writer.print(csv(view.getStatusText()));
            writer.print(',');
            writer.print(csv(view.getChannelTradeNo()));
            writer.print(',');
            writer.print(formatDate(format, view.getPaidTime()));
            writer.print(',');
            writer.print(formatDate(format, view.getCreateTime()));
            writer.print(',');
            writer.print(view.getReviewStatus() != null && view.getReviewStatus() == 1 ? "已处理" : "未处理");
            writer.print(',');
            writer.print(csv(view.getReviewRemark()));
            writer.print(',');
            writer.print(view.getReviewedBy() == null ? "" : view.getReviewedBy());
            writer.print(',');
            writer.print(formatDate(format, view.getReviewedTime()));
            writer.print("\r\n");
        }
        writer.flush();
    }

    private String formatDate(SimpleDateFormat format, Date value) {
        return value == null ? "" : format.format(value);
    }

    private String amountOf(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** CSV 字段转义：包含逗号、引号或换行时加引号，内部引号双写 */
    private String csv(String value) {
        if (value == null) {
            return "";
        }
        if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }

    private void requireAdmin(User user) {
        if (user == null || user.getRole() == null || user.getRole() != 1) {
            throw BusinessException.forbidden("只有管理员可以访问支付运营后台");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String today() {
        return LocalDate.now().toString();
    }

    private LocalDate parseDate(String value, String field) {
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw BusinessException.badRequest(field + " 格式应为 yyyy-MM-dd");
        }
    }

    private Date atStartOfDay(LocalDate date) {
        return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
