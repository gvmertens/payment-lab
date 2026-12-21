PaymentLab
A Java 21 portfolio project that demonstrates how a payment workflow handles a lost gateway response and how a transactional outbox handles duplicate delivery. A separate diagnostic exercise compares a deterministic Java answer with an LLM's interpretation of the same incident logs.
Architecture
```mermaid
flowchart TD
    Service["Payment application service"] --> Processor["Payment processor"]
    Service --> Repository["JDBC payment repository"]
    Processor --> Gateway["Simulated payment gateway"]
    Repository --> DB["PostgreSQL"]
    DB --> Publisher["Outbox publisher"]
    Publisher --> Consumer["Approval consumer"]
    Consumer --> DB
```
Java 21, Maven, JUnit 5, JDBC, and PostgreSQL in Docker. The optional diagnostic demo uses an OpenAI model and synthetic logs.
Decision	Behavior demonstrated
Idempotency backed by a PostgreSQL unique constraint	Concurrent submissions with the same key retrieve the same payment ID. Reusing the key with a different amount raises a conflict.
Reconciliation after an ambiguous timeout	The service restores a pending payment and queries the simulated gateway by the original payment ID. The scenario records one charge call.
Transactional outbox	The state change to APPROVED and the PaymentApproved event are written together.
Idempotent consumer	A simulated crash after delivery leaves the event eligible for retry. The publisher sends the same event ID again and the consumer records one approval.
Failure and recovery
```mermaid
sequenceDiagram
    participant S as Payment service
    participant G as Gateway simulator
    participant D as PostgreSQL
    participant P as Outbox publisher
    participant C as Approval consumer
    S->>G: Charge using payment ID
    Note over G: Record approval
    G-->>S: Simulate lost response
    S->>D: Persist pending confirmation
    Note over S: Recover from a new service instance
    S->>G: Query the original payment ID
    G-->>S: Approved
    S->>D: Persist approval and outbox event together
    P->>D: Read pending event
    P->>C: Deliver event ID
    C->>D: Record approval once
    Note over P: Simulate failure before marking publication
    P->>C: Deliver the same event ID again
    C-->>P: Return after ignoring duplicate
    P->>D: Mark event as published
```
Run the demonstration
Start the project's PostgreSQL container with Java 21 and Maven available. The integration tests require the lab schema, including payments.amount, payments.processing_deadline, payment_outbox, and approved_payments. Use the dedicated test database with an empty pending outbox.
docker compose up -d
mvn "-Dtest=OutboxPublisherIntegrationTest" test
mvn "-Dtest=IncidentDiagnosisServiceTest" test
1. In the outbox test logs, follow the same paymentId and eventId through the first delivery, the simulated failure, the retry, and the duplicate being ignored.
2. In the diagnostic demo, compare the seven-line history with the first four lines. Java reports two publication attempts with the complete history and leaves the retry unconfirmed with the truncated history.
3. For the optional LLM comparison, run IncidentDiagnosisDemo with OPENAI_API_KEY available to the Java process.
   Diagnostic evaluation
   Ten scenarios were evaluated. Eight passed, one was partial, and one failed. The Java tests covered exact event ID matching, empty histories, interleaved events, and invalid citation numbers. In the failed open-ended case, the model inferred a second attempt from a truncated history. In the partial case, it missed a publication confirmation while correctly leaving the consumer's effect unconfirmed. These are recorded results for this evaluation run.
   60-second walkthrough
   PaymentLab starts with an ambiguous gateway timeout. The gateway records the charge, but the application loses the response. A new service instance reconciles the payment using the original ID and saves the approval and its outbox event together. I then simulate a crash after the consumer records the approval. The publisher retries with the same event ID, and the approval is recorded once. Finally, I cut the incident logs before the retry. The Java diagnostic leaves the retry unconfirmed, while the model evaluation sh