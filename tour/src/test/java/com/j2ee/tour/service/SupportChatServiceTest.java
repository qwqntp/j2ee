package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.response.SupportChatResponse;
import com.j2ee.tour.security.AuthPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupportChatServiceTest {

    private static final AuthPrincipal PRINCIPAL = new AuthPrincipal(7L, "a", "ROLE_USER");
    private static final String JSON_OK = "{\"answer\":\"ok\",\"category\":\"OTHER\",\"escalateToHuman\":false}";

    private static MessageWindowChatMemory memory() {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(20)
                .build();
    }

    private static SupportChatService service(ChatClient chatClient) {
        return service(chatClient, new SupportTourTools(mock(TourService.class)));
    }

    private static SupportChatService service(ChatClient chatClient, SupportTourTools tourTools) {
        return new SupportChatService(
                chatClient,
                tourTools,
                mock(BookingService.class),
                mock(ProfileService.class),
                mock(PaymentService.class),
                tools.jackson.databind.json.JsonMapper.builder().build());
    }

    private static ChatResponse jsonResponse(String json) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
    }

    @Test
    void memoryIsIsolatedPerAccount() {
        List<Prompt> captured = new ArrayList<>();
        ChatModel fake = prompt -> {
            captured.add(prompt);
            return jsonResponse(JSON_OK);
        };
        ChatClient chatClient = ChatClient.builder(fake)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(memory()).build())
                .build();
        SupportChatService service = service(chatClient);

        String marker = "SECRET-MARKER-42";
        service.chat(marker, PRINCIPAL);
        service.chat("hello", new AuthPrincipal(8L, "b", "ROLE_USER"));

        assertThat(captured).hasSize(2);
        String secondPromptText = captured.get(1).getInstructions().stream()
                .map(m -> m.getText() == null ? "" : m.getText())
                .collect(Collectors.joining("\n"));
        assertThat(secondPromptText).doesNotContain(marker);
    }

    @Test
    void toolCallResponseIsInvokedAndThenParsed() {
        TourService tourService = mock(TourService.class);
        when(tourService.listTours(eq(0), eq(5), any()))
                .thenReturn(new PageResponse<>(List.of(), 0, 5, 0, 0, true));

        AtomicInteger calls = new AtomicInteger();
        // shortcut: a lambda ChatModel defaults to non-tool options, so Spring AI 2.0 drops tool callbacks; report tool options like a real provider model.
        ChatModel fake = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                if (calls.incrementAndGet() == 1) {
                    return new ChatResponse(List.of(new Generation(
                            AssistantMessage.builder()
                                    .toolCalls(List.of(new AssistantMessage.ToolCall(
                                            "call-1", "function", "searchTours", "{\"keyword\":\"Hoi An\"}")))
                                    .build())));
                }
                return jsonResponse("{\"answer\":\"Hoi An tours\",\"category\":\"TOUR\",\"escalateToHuman\":false}");
            }

            @Override
            public ChatOptions getOptions() {
                return ToolCallingChatOptions.builder().build();
            }
        };
        SupportChatService service = service(ChatClient.builder(fake).build(), new SupportTourTools(tourService));

        SupportChatResponse response = service.chat("tours in Hoi An?", PRINCIPAL);

        verify(tourService).listTours(eq(0), eq(5), any());
        assertThat(response.answer()).isEqualTo("Hoi An tours");
        assertThat(response.category()).isEqualTo("TOUR");
        assertThat(response.escalateToHuman()).isFalse();
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void modelFailureReturnsAGenericMessageWithoutTheExceptionText() {
        ChatModel fake = prompt -> {
            throw new RuntimeException("API key sk-secret");
        };
        SupportChatService service = service(ChatClient.builder(fake).build());

        SupportChatResponse response = service.chat("hi", PRINCIPAL);

        assertThat(response.answer()).contains("unavailable").doesNotContain("sk-secret");
        assertThat(response.category()).isEqualTo("OTHER");
        assertThat(response.escalateToHuman()).isTrue();
    }

    @Test
    void rejectsBlankAndOversizedMessages() {
        SupportChatService service = service(ChatClient.builder(prompt -> jsonResponse(JSON_OK)).build());

        assertThatThrownBy(() -> service.chat(" ", PRINCIPAL))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getMessage()).isEqualTo("Message is required");
                });
        assertThatThrownBy(() -> service.chat(null, PRINCIPAL))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getMessage()).isEqualTo("Message is required");
                });
        assertThatThrownBy(() -> service.chat("x".repeat(2001), PRINCIPAL))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getMessage()).isEqualTo("Message is too long");
                });
    }

    @Test
    void fencedJsonWithPaddedCategoryIsNormalized() {
        ChatModel fake = prompt -> jsonResponse("```json\n{\"answer\":\"ok\",\"category\":\" policy \",\"escalateToHuman\":false}\n```");
        SupportChatService service = service(ChatClient.builder(fake).build());

        SupportChatResponse response = service.chat("hi", PRINCIPAL);

        assertThat(response.answer()).isEqualTo("ok");
        assertThat(response.category()).isEqualTo("POLICY");
    }

    @Test
    void unknownCategoryAndUnknownFieldFallBackToOtherWithoutLosingAnswer() {
        ChatModel fake = prompt -> jsonResponse("{\"answer\":\"still here\",\"category\":\"BOGUS\",\"escalateToHuman\":false,\"extra\":\"x\"}");
        SupportChatService service = service(ChatClient.builder(fake).build());

        SupportChatResponse response = service.chat("hi", PRINCIPAL);

        assertThat(response.answer()).isEqualTo("still here");
        assertThat(response.category()).isEqualTo("OTHER");
        assertThat(response.escalateToHuman()).isFalse();
    }

    @Test
    void jsonMissingEscalateFieldStillExtractsAnswer() {
        ChatModel fake = prompt -> jsonResponse("{\"answer\":\"Gia tu 3.990.000 VND\",\"category\":\"TOUR\"}");
        SupportChatService service = service(ChatClient.builder(fake).build());

        SupportChatResponse response = service.chat("tour nay gia bao nhieu?", PRINCIPAL);

        assertThat(response.answer()).isEqualTo("Gia tu 3.990.000 VND");
        assertThat(response.category()).isEqualTo("TOUR");
        assertThat(response.escalateToHuman()).isFalse();
    }

    @Test
    void truncatedJsonSalvagesPartialAnswerInsteadOfRawJson() {
        ChatModel fake = prompt -> jsonResponse("{\"answer\":\"Tour Ha Long co gia tu");
        SupportChatService service = service(ChatClient.builder(fake).build());

        SupportChatResponse response = service.chat("tour nay gia bao nhieu?", PRINCIPAL);

        assertThat(response.answer()).contains("Tour Ha Long co gia tu");
        assertThat(response.answer()).doesNotContain("{\"answer\"");
    }

    @Test
    void unparseableAnswerFallsBackToPlainText() {
        ChatModel fake = prompt -> jsonResponse("plain answer");
        SupportChatService service = service(ChatClient.builder(fake).build());

        SupportChatResponse response = service.chat("hi", PRINCIPAL);

        assertThat(response.answer()).isEqualTo("plain answer");
        assertThat(response.category()).isEqualTo("OTHER");
    }
}
