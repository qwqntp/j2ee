package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.response.SupportAnswer;
import com.j2ee.tour.dto.response.SupportChatResponse;
import com.j2ee.tour.security.AuthPrincipal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
@ConditionalOnProperty(prefix = "app.support", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportChatService {

    private static final int MAX_MESSAGE_LENGTH = 2000;
    private static final Set<String> CATEGORIES = Set.of("POLICY", "TOUR", "BOOKING", "ACCOUNT", "OTHER");

    private final ChatClient chatClient;
    private final SupportTourTools tourTools;
    private final BookingService bookingService;
    private final ProfileService profileService;
    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    public SupportChatService(ChatClient chatClient, SupportTourTools tourTools, BookingService bookingService,
                              ProfileService profileService, PaymentService paymentService, ObjectMapper objectMapper) {
        this.chatClient = chatClient;
        this.tourTools = tourTools;
        this.bookingService = bookingService;
        this.profileService = profileService;
        this.paymentService = paymentService;
        this.objectMapper = objectMapper;
    }

    public SupportChatResponse chat(String message, AuthPrincipal principal) {
        if (message == null || message.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Message is required");
        }
        if (message.length() > MAX_MESSAGE_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Message is too long");
        }
        String memoryKey = "support:" + principal.id();
        try {
            String content = chatClient.prompt()
                    .user(message)
                    .tools(tourTools, new SupportAccountTools(bookingService, profileService, paymentService, principal))
                    .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, memoryKey))
                    .call()
                    .content();
            SupportAnswer parsed = parse(content);
            if (parsed == null || parsed.answer() == null || parsed.answer().isBlank()) {
                return new SupportChatResponse("I could not answer that. Please contact support.", "OTHER", true);
            }
            String category = parsed.category() == null ? "OTHER" : parsed.category().strip().toUpperCase(Locale.ROOT);
            category = CATEGORIES.contains(category) ? category : "OTHER";
            return new SupportChatResponse(parsed.answer(), category, parsed.escalateToHuman());
        } catch (RuntimeException ex) {
            log.warn("Support chat failed: {}", ex.getClass().getSimpleName());
            return new SupportChatResponse("The support assistant is unavailable right now. Please try again later or contact support.", "OTHER", true);
        }
    }

    private SupportAnswer parse(String content) {
        return parseAnswer(content, objectMapper);
    }

    private static final Pattern ANSWER_FIELD = Pattern.compile("\"answer\"\\s*:\\s*\"([^\"]*)\"?");

    static SupportAnswer parseAnswer(String content, ObjectMapper objectMapper) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String json = content.strip();
        if (json.startsWith("```")) {
            int newline = json.indexOf('\n');
            json = newline >= 0 ? json.substring(newline + 1) : json.substring(3);
            json = json.strip();
        }
        if (json.endsWith("```")) {
            json = json.substring(0, json.length() - 3).strip();
        }
        try {
            return objectMapper.readValue(json, SupportAnswer.class);
        } catch (JacksonException ignored) {
            // Lenient extraction below handles missing fields and truncated JSON.
        }
        try {
            var root = objectMapper.readTree(json);
            var answerNode = root == null ? null : root.get("answer");
            if (answerNode != null && answerNode.isTextual() && !answerNode.asText().isBlank()) {
                String category = root.path("category").asText("OTHER");
                boolean escalate = root.path("escalateToHuman").asBoolean(false);
                return new SupportAnswer(answerNode.asText(), category, escalate);
            }
        } catch (JacksonException ignored) {
            // Salvage below handles truncated JSON.
        }
        String salvaged = salvageAnswer(json);
        return salvaged != null
                ? new SupportAnswer(salvaged, "OTHER", true)
                : new SupportAnswer(content.strip(), "OTHER", false);
    }

    private static String salvageAnswer(String json) {
        Matcher matcher = ANSWER_FIELD.matcher(json);
        if (!matcher.find()) {
            return null;
        }
        String raw = matcher.group(1);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(++i);
                switch (next) {
                    case 'n' -> text.append('\n');
                    case 't' -> text.append('\t');
                    case 'r' -> text.append('\r');
                    default -> text.append(next);
                }
            } else {
                text.append(c);
            }
        }
        String salvaged = text.toString().strip();
        return salvaged.isBlank() ? null : salvaged;
    }
}
