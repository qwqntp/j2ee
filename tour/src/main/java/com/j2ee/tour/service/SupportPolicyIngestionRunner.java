package com.j2ee.tour.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@ConditionalOnProperty(prefix = "app.support", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportPolicyIngestionRunner {

    private final SupportPolicyIngestionService ingestionService;
    private final boolean ingestionEnabled;

    public SupportPolicyIngestionRunner(
            SupportPolicyIngestionService ingestionService,
            @Value("${app.support.ingestion-enabled:true}") boolean ingestionEnabled) {
        this.ingestionService = ingestionService;
        this.ingestionEnabled = ingestionEnabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ingestOnStartup() {
        if (!ingestionEnabled) {
            return;
        }
        try {
            var outcome = ingestionService.ingest();
            log.info("Policy ingestion: {}", outcome);
        } catch (RuntimeException ex) {
            log.warn("Policy ingestion failed: {}", ex.getClass().getSimpleName());
        }
    }
}
