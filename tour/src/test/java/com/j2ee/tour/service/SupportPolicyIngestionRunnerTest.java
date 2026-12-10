package com.j2ee.tour.service;

import org.junit.jupiter.api.Test;

import static com.j2ee.tour.service.SupportPolicyIngestionService.IngestionOutcome.INGESTED;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SupportPolicyIngestionRunnerTest {

    private final SupportPolicyIngestionService ingestionService =
            mock(SupportPolicyIngestionService.class);

    @Test
    void startupIngestionRunsWhenEnabled() {
        when(ingestionService.ingest()).thenReturn(INGESTED);
        SupportPolicyIngestionRunner runner = new SupportPolicyIngestionRunner(ingestionService, true);

        runner.ingestOnStartup();

        verify(ingestionService).ingest();
    }

    @Test
    void disabledIngestionSkipsStartup() {
        SupportPolicyIngestionRunner runner = new SupportPolicyIngestionRunner(ingestionService, false);

        runner.ingestOnStartup();

        verifyNoInteractions(ingestionService);
    }

    @Test
    void startupFailureIsLoggedAndDoesNotStopTheApplication() {
        when(ingestionService.ingest()).thenThrow(new RuntimeException("quota"));
        SupportPolicyIngestionRunner runner = new SupportPolicyIngestionRunner(ingestionService, true);

        assertThatCode(runner::ingestOnStartup).doesNotThrowAnyException();
    }
}
