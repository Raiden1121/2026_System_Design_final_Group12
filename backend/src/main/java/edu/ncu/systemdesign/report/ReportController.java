package edu.ncu.systemdesign.report;

import edu.ncu.systemdesign.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {
    private final ReportService reports;
    private final CurrentUser currentUser;

    public ReportController(ReportService reports, CurrentUser currentUser) {
        this.reports = reports;
        this.currentUser = currentUser;
    }

    @PostMapping
    ResponseEntity<ReportDtos.Created> create(@RequestBody ReportDtos.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reports.create(currentUser.id(), request));
    }
}
