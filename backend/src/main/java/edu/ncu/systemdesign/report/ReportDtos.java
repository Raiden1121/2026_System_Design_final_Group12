package edu.ncu.systemdesign.report;

import java.time.Instant;

public final class ReportDtos {
    private ReportDtos() {}

    public record Request(Integer productId, String reason) {}
    public record ReportView(int id, int userId, int productId, String reason, Instant createdAt) {
        static ReportView from(Report report) {
            return new ReportView(report.getId(), report.getUser().getId(),
                    report.getProduct().getId(), report.getReason(), report.getCreatedAt());
        }
    }
    public record Created(String message, ReportView report) {}
}
