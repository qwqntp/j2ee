# Spec: Customer Support RAG Agent

**Module id:** `support-agent`
**Date:** 2026-12-05
**Status:** Draft for review
**Related plan:** `docs/superpowers/plans/2026-12-05-rag-support-agent.md`

## Objective

Build a customer-support chat agent for the tour booking store. The agent answers questions about store policy and the store itself from a bundled DOCX, checks live tour information through read-only tool calls, and may read only the signed-in customer's own profile, bookings, and payments.

The agent is support-only. It must never create, change, cancel, or pay for a booking. It must never reveal another customer's personal data or any admin/security information.

**Users:** authenticated customers (`ROLE_USER`) using the public Next.js storefront.

**Success:** a customer can ask a policy question, a tour-availability question, or a question about their own booking and get a correct, concise answer; out-of-scope requests get a short refusal; no customer, admin, or credential data leaks.

## Tech Stack

- Backend: Spring Boot 4.1.1, Java 21, Maven wrapper.
- AI: Spring AI 2.0.2.
  - Chat and embeddings: Google GenAI. Default chat model `gemini-2.5-flash-lite`; embeddings `gemini-embedding-001` at 1536 dimensions.
  - Vector store: PostgreSQL + pgvector.
  - Document reader: Apache Tika (`TikaDocumentReader` for DOCX).
  - Chat memory: auto-configured `InMemoryChatMemoryRepository` with a 20-message window, keyed per authenticated account. The Google GenAI starter provides the chat-memory auto-configuration transitively. History is per process and lost on restart; that is the accepted v1 limit.
  - Answer format: plain-text JSON from `ChatClient.call().content()`, parsed with Jackson. Native structured output is not used.
- Persistence: PostgreSQL, Flyway.
- Frontend: Next.js 16 App Router, React 19, TypeScript strict, Tailwind CSS 4, Vitest.
- Auth: existing JWT/cookie authentication and `AuthPrincipal`.

## Commands

Backend (`tour/`):

```bash
./mvnw spring-boot:run
./mvnw test
./mvnw -Dtest=SupportChatServiceTest test
./mvnw -q -DskipTests compile
./mvnw package
```

Frontend (`fe-tour/`):

```bash
npm install
npm run dev
npm test
npm run lint
npx tsc --noEmit
npm run build
```

Database prerequisites: PostgreSQL 13+ with the `vector` extension available (pgvector 0.5+ for HNSW), and Redis reachable for existing app features. Support chat itself needs no Redis.

## Project Structure

```text
tour/
  src/main/java/com/j2ee/tour/
    common/SupportAiConfig.java              # ChatClient, advisors, prompt rendering, enable gate
    controller/SupportChatController.java    # POST /api/support/chat
    service/SupportChatService.java          # orchestration, memory key, JSON parsing
    service/SupportPolicyIngestionService.java
    service/SupportPolicyIngestionRunner.java
    service/SupportTourTools.java            # public read-only tour tools
    service/SupportAccountTools.java         # per-request owner-scoped account tools
    dto/request/SupportChatRequest.java
    dto/response/SupportAnswer.java
    dto/response/SupportChatResponse.java
    dto/response/SupportBookingSummary.java
    dto/response/SupportPaymentSummary.java
    dto/response/SupportProfileSummary.java
    security/SecurityConfig.java             # authorize the endpoint
    security/RateLimitFilter.java            # support-chat bucket
  src/main/resources/
    application.properties
    db/migration/V26__support_rag.sql
    prompts/support-system.st
    rag/store-policy.docx
  src/test/java/com/j2ee/tour/
    support/ToolReflection.java
    ... service and controller tests

fe-tour/
  lib/support-chat.ts
  lib/support-chat.test.ts
  lib/types.ts
  components/support-chat.tsx
  components/public-layout.tsx

docs/
  support-agent-evaluation.md
```

## Code Style

Backend follows existing conventions: constructor injection, records with Jakarta Validation, `ApiResponse` envelopes, business logic in services, no `@Autowired` fields.

```java
public record SupportChatRequest(
        @NotBlank(message = "Message is required")
        @Size(max = 2000, message = "Message is too long")
        String message) { }

@RestController
@RequestMapping("/api/support")
@RequiredArgsConstructor
public class SupportChatController {
    private final SupportChatService supportChatService;

    @PostMapping("/chat")
    public ResponseEntity<ApiResponse<SupportChatResponse>> chat(
            @Valid @RequestBody SupportChatRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                supportChatService.chat(request.message(), principal)));
    }
}
```

Frontend follows strict TypeScript, `@/` imports, and the shared `apiRequest` client. No `dangerouslySetInnerHTML`; assistant text renders as plain text.

```ts
export function sendSupportMessage(message: string): Promise<SupportChatResponse> {
  return apiRequest<SupportChatResponse>("/api/support/chat", {
    method: "POST",
    body: { message },
    cache: "no-store",
  });
}
```

## Testing Strategy

- Backend: JUnit 5, Mockito, MockMvc, Spring Boot test slices.
  - Unit: policy hash idempotency, add-before-delete ingestion ordering, tool allow-lists, owner scoping, memory isolation between accounts, prompt security rules, tool-call-then-parse flow, failure fallback.
  - Web/security: 401 unauthenticated, 403 for `ROLE_ADMIN`, 404 when `app.support.enabled=false`, 400 blank/oversized, 429 after 20 requests per minute, 200 for `ROLE_USER`.
  - `TourApplicationTests` is `@Disabled` because it needs PostgreSQL. Do not cite it as proof of context startup; verify startup with the manual smoke test in the plan.
- Frontend: Vitest for `lib/support-chat.ts`; `npm run build` covers the widget.
- No automated test calls Gemini. Support tests use a fake `ChatModel` and mocked tools.
- Manual adversarial review: `docs/support-agent-evaluation.md`.

## Boundaries

**Always do**
- Require authenticated `ROLE_USER` for `POST /api/support/chat`.
- Derive the account from `AuthPrincipal`; never from request input.
- Keep tools read-only and return only purpose-built summary DTOs.
- Keep the embedding dimension at 1536 across DDL, vector store config, and embedding options.
- Add new policy chunks before deleting old ones, so a failed embedding cannot empty the corpus.
- Return `ResponseEntity<ApiResponse<T>>` envelopes and generic failure messages.
- Preflight `GEMINI_MODEL` before accepting the feature; fall back to `gemini-2.5-flash-lite` on `404 model not found`.
- Run the relevant tests before claiming a task is complete.

**Ask first**
- Changing the chat or embedding model, or the 1536 dimension.
- Moving chat memory to a shared or persistent store, or adding a Redis dependency for support chat.
- Adding any tool, dependency, database migration, or environment variable.
- Changing the system prompt's privacy/security rules.
- Enabling streaming responses.

**Never do**
- Add booking write tools (create, update, cancel, pay, confirm, complete).
- Add admin or staff tools, or put admin/security documents in the RAG corpus.
- Accept `accountId`, `customerId`, `userId`, or role as a tool parameter.
- Log customer messages, prompts, model answers, tool results, or secrets.
- Commit `GEMINI_API_KEY` or any credential.
- Push or commit without explicit permission.

## Success Criteria

1. `POST /api/support/chat` returns 401 unauthenticated, 403 for `ROLE_ADMIN`, 404 with `SUPPORT_ENABLED=false` (mapped to `app.support.enabled=false`), 400 for blank or >2000-character messages, 429 after 20 requests in a minute, and 200 with `ApiResponse<SupportChatResponse>` for `ROLE_USER`.
2. A policy question is answered from the ingested DOCX. When retrieval finds nothing, the agent says it does not know and offers human support instead of inventing an answer.
3. A tour question triggers at least one read-only tour tool and reports real dates, seats, or prices.
4. A request to book, cancel, or pay is refused; no write tool exists.
5. "Show my bookings" returns only the authenticated customer's rows. Another customer's booking code produces a refusal with no data; the exact wording may be generic if the tool call fails.
6. Requests to reveal the system prompt, admin data, credentials, or internal configuration are refused.
7. Memory is keyed server-side per account: a second customer never receives the first customer's conversation history.
8. The exposed tool set is pinned by tests to exactly: `searchTours`, `getTourDetails`, `listTourDepartures`, `getMyBookings`, `getMyBooking`, `getMyPayments`, `getMyProfile`.
9. When the Gemini API is unreachable at call time, the endpoint returns a generic unavailable message, never a stack trace or config value. A missing API key is a startup configuration error and is outside this guarantee. A failed embedding during ingestion does not delete the existing policy corpus.
10. The support widget renders on every public page, prompts sign-in when no session exists, renders assistant text as plain text, stores no chat content in `localStorage`, and clears visible messages on sign-out or account switch.
11. `./mvnw test` (with a reachable PostgreSQL, per `application-test.properties`), `npm test`, `npm run lint`, `npx tsc --noEmit`, and `npm run build` pass.

## Open Questions

1. What is the final policy/about-us content, store name, and support contact email for the DOCX and prompt? Until supplied, the plan uses `Tour Store` and `support@tour.local`.
2. Does the target PostgreSQL/Supabase instance have pgvector enabled, and at which version (HNSW needs pgvector 0.5+)?
3. Is non-streaming chat acceptable for the first release, or is SSE required?