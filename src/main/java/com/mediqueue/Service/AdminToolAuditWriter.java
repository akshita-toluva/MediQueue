package com.mediqueue.Service;

import com.mediqueue.entity.AdminToolAudit;
import com.mediqueue.repository.AdminToolAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// Separate bean ON PURPOSE (same reason as AiGenerationLogWriter):
// @Transactional only works through Spring's proxy.
@Service
@RequiredArgsConstructor
public class AdminToolAuditWriter {

    private final AdminToolAuditRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save(AdminToolAudit row) {
        repository.save(row);
    }
}