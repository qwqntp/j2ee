package com.j2ee.tour.common;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.template.st.StTemplateRenderer;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.util.Map;

@Configuration
@ConditionalOnProperty(prefix = "app.support", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportAiConfig {

    public static String renderSystemPrompt(Resource resource, String storeName, String contactEmail) {
        return PromptTemplate.builder()
                .renderer(StTemplateRenderer.builder()
                        .startDelimiterToken('<')
                        .endDelimiterToken('>')
                        .build())
                .resource(resource)
                .build()
                .render(Map.of("storeName", storeName, "contactEmail", contactEmail));
    }

    @Bean
    public ChatClient supportChatClient(
            ChatClient.Builder builder,
            ChatMemory chatMemory,
            VectorStore vectorStore,
            @Value("${app.support.system-prompt-location:classpath:prompts/support-system.st}") Resource systemPrompt,
            @Value("${app.support.store-name}") String storeName,
            @Value("${app.support.contact-email}") String contactEmail,
            @Value("${app.support.retrieval-top-k:4}") int topK,
            @Value("${app.support.similarity-threshold:0.35}") double threshold,
            @Value("${app.support.memory-window:20}") int memoryWindow) {
        // shortcut: in-memory history is per process; move to a shared store if the app scales past one instance.
        ChatMemory effectiveMemory = memoryWindow == 20
                ? chatMemory
                : MessageWindowChatMemory.builder()
                        .chatMemoryRepository(new InMemoryChatMemoryRepository())
                        .maxMessages(memoryWindow)
                        .build();
        return buildChatClient(builder, effectiveMemory, vectorStore, systemPrompt, storeName, contactEmail, topK, threshold);
    }

    public static ChatClient buildChatClient(
            ChatClient.Builder builder,
            ChatMemory chatMemory,
            VectorStore vectorStore,
            Resource systemPrompt,
            String storeName,
            String contactEmail,
            int topK,
            double threshold) {
        return builder
                .defaultSystem(renderSystemPrompt(systemPrompt, storeName, contactEmail))
                .defaultOptions(GoogleGenAiChatOptions.builder().maxOutputTokens(2048))
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build(),
                        QuestionAnswerAdvisor.builder(vectorStore)
                                .searchRequest(SearchRequest.builder()
                                        .topK(topK)
                                        .similarityThreshold(threshold)
                                        .filterExpression("source == 'policy.docx'")
                                        .build())
                                .build())
                .build();
    }
}
