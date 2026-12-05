# Task MQ1 — RabbitMQ foundation

## Outcome and scope

Implemented in `tour/` only (plus this report/plan in `docs/admin/`):

- Boot-managed `spring-boot-starter-amqp`; resolved Spring AMQP 4.1.1 and Rabbit Java client 5.30.0.
- `RABBITMQ_ENABLED=false` default; `RABBITMQ_URL` mapped to `app.rabbitmq.url`.
- Explicit exclusion of Boot's Rabbit auto-configuration prevents an implicit localhost broker
  connection when disabled. The new configuration is conditional as a whole.
- AMQPS only, JVM CA trust and hostname verification. URI queries/fragments are rejected;
  invalid URI errors omit their original cause to avoid exposing credentials.
- Durable direct notification exchange, email queue, dead-letter exchange and DLQ.
- Persistent UTF-8 JSON, unique message IDs, mandatory sends and correlated publisher confirms.
- Publisher fails visibly on nack, return or confirm timeout; no blind publish retry.
- Reusable fixed-type JSON consumer and listener factory with 3 attempts total, bounded
  250/500 ms backoff, AUTO ack, prefetch 10, one consumer and no requeue after exhaustion.
- No active email consumer and no migration of existing mail flows. No booking, payment,
  authentication, phone-validation, toast or frontend behavior changes.
- Placeholder-only `.env.example` and backend README setup instructions.

Implementation files: `tour/src/main/java/com/j2ee/tour/messaging/` contains
`RabbitMessagingConfig`, `JsonMessagePublisher`, and `JsonMessageConsumer`.
Existing-file edits are limited to `tour/pom.xml`, `TourApplication.java`,
`application.properties`, `.env.example`, and `README.md`.

## Verification

Focused command from `tour/`:

```powershell
.\mvnw.cmd "-Dtest=RabbitFoundationTest,AfterCommitMailDispatcherTest" "-Dspring.config.import=" test
```

Latest result: **14 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**
(11 RabbitMQ foundation tests plus 3 existing after-commit mail dispatcher tests).
`tour/target/surefire-reports/com.j2ee.tour.messaging.RabbitFoundationTest.txt`
contains the focused test summary.

Tests cover disabled mode with an invalid URL, production environment-placeholder mapping,
valid Boot exclusion, enabled context without a network connection, TLS socket hostname checks
and absence of trust-all initialization, invalid/plaintext/option-bearing URI rejection,
durable topology and both bindings, persistent Unicode JSON, ack/nack/return/timeout publishing,
fixed-type consumption ignoring hostile type headers, malformed/null/non-JSON rejection,
handler failure propagation, transient recovery and exactly three attempts on exhaustion.

The initial test-first run failed because the infrastructure did not exist. A dedicated TLS
regression test then reproduced the Rabbit client's insecure intermediate AMQPS URI default.
Installing the JVM SSL context factory **before** URI parsing removed that default; the test
now passes. The retry test uses the container's `(Channel, Message)` advice boundary, matching
Spring AMQP 4.1.1 rather than advising a one-argument listener directly.
Review mutation check: temporarily inverting the publisher ACK condition caused
`publishesPersistentJsonAndWaitsForConfirm` to fail with `AmqpException`, proving that test
detects a broken confirm decision. The correct condition was restored before final verification.

No Git commands, real `.env` reads/writes, live CloudAMQP connections, shared database access,
application startup or full regression suite were performed. Test contexts are isolated
`ApplicationContextRunner` contexts; application properties are loaded as plain properties,
without executing their optional `.env` import.
Maven emitted repository metadata 401 warnings and standard Mockito/JVM agent warnings;
these did not fail the focused build.

## Manual connection verification — not performed by the agent

Use a **dedicated disposable vhost/instance**, never a shared workload, and synthetic data only.
The steps below open a real connection and declare named resources. Supply credentials securely
as process environment variables; never paste a real URI into a command, report, screenshot or
source file. No database is required by this isolated probe.

1. In a private terminal, set `RABBITMQ_URL` to the dedicated AMQPS URI using your normal secret
   injection mechanism. Confirm the host/vhost in the provider console without disclosing the URI.
   Use least-privilege configure/write/read permissions scoped to the notification resources.
2. From `tour/`, build the focused code and prepare the classpath:

   ```powershell
   .\mvnw.cmd "-Dtest=RabbitFoundationTest" "-Dspring.config.import=" test
   .\mvnw.cmd dependency:build-classpath "-Dmdep.outputFile=target/mq1-classpath.txt"
   $cp = "target/classes;" + (Get-Content target/mq1-classpath.txt -Raw).Trim()
   jshell --class-path $cp
   ```

3. In JShell, create **only** the messaging context. These statements read the process
   environment, not a real `.env` file. They do not start the backend or load database config.

   ```java
   import java.util.*;
   import org.springframework.context.annotation.AnnotationConfigApplicationContext;
   import org.springframework.core.env.MapPropertySource;
   import org.springframework.amqp.rabbit.core.RabbitAdmin;
   import com.j2ee.tour.messaging.*;
   var context = new AnnotationConfigApplicationContext();
   context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("probe", Map.of("app.rabbitmq.enabled", "true", "app.rabbitmq.url", Objects.requireNonNull(System.getenv("RABBITMQ_URL")))));
   context.register(RabbitMessagingConfig.class);
   context.refresh();
   context.getBean(RabbitAdmin.class).initialize();
   context.getBean(JsonMessagePublisher.class).publish("email", Map.of("probe", "mq1-synthetic"));
   ```

   Expected: TLS connection and declaration succeed; publish returns without exception.
   The provider console shows both durable exchanges, both durable queues, the `email` and
   `email.dead` bindings, and one ready message on `tour.notifications.email`.
   No consumer should be registered yet. Inspect only synthetic data; do not purge other queues.
4. In this isolated context, publish to `"mq1.unroutable"` and confirm an `AmqpException`
   rather than silent success:

   ```java
   context.getBean(JsonMessagePublisher.class).publish("mq1.unroutable", Map.of("probe", "mq1-synthetic"));
   ```

5. To verify the consumer/DLQ path **only in this empty disposable vhost**, attach a deliberately
   failing synthetic handler:

   ```java
   import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
   import tools.jackson.databind.json.JsonMapper;
   import java.util.concurrent.atomic.AtomicInteger;
   var attempts = new AtomicInteger();
   var container = context.getBean(SimpleRabbitListenerContainerFactory.class).createListenerContainer();
   container.setQueueNames(RabbitMessagingConfig.EMAIL_QUEUE);
   container.setMessageListener(new JsonMessageConsumer<Map>(JsonMapper.builder().build(), Map.class, payload -> { attempts.incrementAndGet(); throw new IllegalStateException("synthetic probe failure"); }));
   container.start();
   ```

   After the ready message is processed, evaluate `attempts.get()` (expected **3**).
   In the console verify email ready count 0 and DLQ ready count 1, with no redelivery loop.
   Stop the container and close the context:

   ```java
   container.stop();
   context.close();
   /exit
   ```

6. For positive consumption, repeat with another synthetic message and a handler that
   increments a counter without throwing. Expected: one handler call, message acknowledged,
   no additional DLQ message. Delete only your disposable probe resources/vhost when done.
7. A wrong hostname, untrusted certificate, bad credentials or denied vhost must fail.
   Investigate certificates/trust store, credentials, permissions, network allowlists and the
   AMQPS port (usually 5671); never disable TLS validation to make the probe pass.
8. Leave `RABBITMQ_ENABLED=false` for broker-free development/tests. Enabling the foundation
   does not reroute any existing email. A future migration must explicitly wire a handler and
   publisher, validate payloads, implement idempotency and consider an outbox.

## Reliability limits

Publisher confirmation means broker acceptance, not consumer success or SMTP delivery.
An interrupted/timed-out send can have an unknown outcome; callers must not retry blindly.
Durability/persistence do not establish exactly-once delivery. Classic queue dead-lettering
can lose a message if its target is unavailable; stronger guarantees require broker-supported
at-least-once dead-lettering and/or an outbox in a later task. DLQ retention, monitoring and
manual replay policy must be decided before real email payloads enter these queues.
There is intentionally no active listener, connection smoke on application startup, replay
worker, HTTP probe endpoint, schema migration or business-flow integration in MQ1.
