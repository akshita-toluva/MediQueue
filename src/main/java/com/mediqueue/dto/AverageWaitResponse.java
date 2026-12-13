package com.mediqueue.dto;

// Average REAL wait per department over the last N days (minutes).
// averageWaitMin is null when there are no finished visits: "no data" ≠ "0 minutes".
public record AverageWaitResponse(String department, int visits, Double averageWaitMin) {
}