package com.j2ee.tour.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "audit_log")
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long auditId;

    @Column(nullable = false, length = 64)
    private String entityType;

    private Long entityId;

    @Column(nullable = false, length = 64)
    private String action;

    private Long actorAccountId;

    @Column(columnDefinition = "text")
    private String details;

    @Column(nullable = false)
    private LocalDateTime createdAt;
}
