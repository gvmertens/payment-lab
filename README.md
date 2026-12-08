# Laboratório de pagamentos

Projeto de estudo com Java 21, Maven e JUnit 5.

## Primeira sessão

Abra a pasta `payment-lab` na IDE como projeto Maven e selecione o JDK 21.
Na raiz do projeto, rode `mvn test` para verificar a configuração. A execução inicial deve encontrar zero testes.

1. Crie `PaymentStatus` em `src/main/java/br/com/paymentlab/domain` com `PENDING`, `PROCESSING` e `APPROVED`.
2. Crie `Payment` no mesmo pacote. Todo pagamento novo começa em `PENDING`.
3. Permita iniciar o processamento de um pagamento pendente e aprovar um pagamento em processamento. Proteja essas regras dentro de `Payment`.
4. Crie `PaymentTest` em `src/test/java/br/com/paymentlab/domain`. Verifique que um pagamento em processamento pode ser aprovado e que um pagamento aprovado rejeita voltar para processamento.
5. Rode `mvn test` novamente.
