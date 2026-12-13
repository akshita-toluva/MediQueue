package com.mediqueue.repository;

import com.mediqueue.entity.AdminToolAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AdminToolAuditRepository extends JpaRepository<AdminToolAudit, Long> {
    long countByAdminUserId(Long adminUserId);                                 // tests: "exactly one row"
    List<AdminToolAudit> findByAdminUserIdIn(Collection<Long> adminUserIds);   // tests: clean-up
}