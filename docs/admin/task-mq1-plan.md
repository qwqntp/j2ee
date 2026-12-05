# MQ1 implementation plan

Goal: opt-in RabbitMQ foundation in `tour/`, without migrating email or touching domain/frontend behavior.

Design: manually configure Spring AMQP behind `app.rabbitmq.enabled=false` by default and exclude its automatic fallback. Require an AMQPS URI, system CA trust and hostname verification. Use durable direct exchanges, email queue and DLQ, persistent JSON, mandatory publishing with correlated confirms, bounded listener retries and rejection to the DLQ. No production listener is registered in MQ1.

Constraints: no Git commands, real `.env` reads/writes, live broker or database access, broad regressions, or edits to phone/toast work.

- [x] Add dependency and focused failing tests for opt-in configuration, TLS, topology, publishing and typed consumption.
- [x] Implement conditional configuration and reusable publisher/consumer; run focused tests.
- [x] Document placeholders, setup, limitations and manual verification in result report.
- [x] Review touched files and report exact focused test results.

Review focus: disabled mode creates no broker beans; URI errors never expose credentials; no trust-all TLS; returned/nacked publishes fail visibly; poison messages stop retrying and are not requeued forever. Consumers must use a fixed Java type, not a type supplied by message headers.
