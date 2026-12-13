package com.mediqueue.ai.agent;

import com.mediqueue.Service.AdminService;
import com.mediqueue.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

// The ONLY things the AI is allowed to do. Rules that keep this safe:
//  1. Single dependency: AdminService (@Transactional(readOnly = true)) → no tool can write.
//  2. No free-text / SQL parameters → the AI can't run its own queries.
//  3. Only aggregates per department → no patient or doctor names leave here.
@Component
@RequiredArgsConstructor
public class AdminAnalyticsTools {

    static final int MAX_DAYS = 90;   // tighter than the dashboard's 365: keeps AI queries cheap

    private final AdminService adminService;

    @Tool(name = "departmentLoadToday",
            description = "Today's live load for every hospital department (the hospital has 4: Cardiology, "
                    + "General Medicine, Gynecology, Orthopedics): active (waiting or in-consultation) "
                    + "appointments, total doctors, available doctors, and patients per available doctor "
                    + "(null means no doctor is available).")
    public List<DepartmentLoadResponse> departmentLoadToday() {
        return adminService.getDepartmentLoad();
    }

    @Tool(name = "peakBookingHours",
            description = "Number of bookings for each hour of the day (0-23) over the last N days. "
                    + "Use it to find the busiest booking hours.")
    public List<HourlyCount> peakBookingHours(
            @ToolParam(description = "How many past days to include, 1 to 90") int days) {
        return adminService.getPeakHours(checkDays(days));
    }

    @Tool(name = "noShowRates",
            description = "No-show rate per department over the last N days: no-shows, resolved "
                    + "appointments, and rate between 0 and 1.")
    public List<NoShowRateResponse> noShowRates(
            @ToolParam(description = "How many past days to include, 1 to 90") int days) {
        return adminService.getNoShowRates(checkDays(days));
    }

    @Tool(name = "averageWaitTime",
            description = "Average ACTUAL patient wait in minutes per department over the last N days, "
                    + "with the number of finished visits it is based on.")
    public List<AverageWaitResponse> averageWaitTime(
            @ToolParam(description = "How many past days to include, 1 to 90") int days) {
        return adminService.getAverageWait(checkDays(days));
    }

    @Tool(name = "waitTimeEstimateAccuracy",
            description = "How accurate MediQueue's wait-time ESTIMATES were over the last N days: "
                    + "% of visits within the tolerance, mean absolute error and bias in minutes, "
                    + "overall and per department.")
    public WaitAccuracyResponse waitTimeEstimateAccuracy(
            @ToolParam(description = "How many past days to include, 1 to 90") int days) {
        return adminService.getWaitAccuracy(checkDays(days));
    }

    // Reject out-of-range input instead of silently fixing it: the error goes back to the AI
    // (and into the audit row), so it can retry with a valid value.
    static int checkDays(int days) {
        if (days < 1 || days > MAX_DAYS) {
            throw new IllegalArgumentException("days must be between 1 and " + MAX_DAYS);
        }
        return days;
    }
}