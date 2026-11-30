# Specification Quality Checklist: Fechamento do Fluxo de Calibração, API Gateway e Notificações Externas

**Purpose**: Validate specification completeness before planning and implementation  
**Created**: 2026-11-30  
**Feature**: [spec.md](../spec.md)

## Content Quality

- [x] Covers all 5 practical gaps identified in the functional completeness audit (PDF proxy, cancel propagation, REPROVADO metrological rule, dynamic `DIAS_ANTECEDENCIA_AVISO`, `AN-NR-MAN-1001` batch import + full stack compose)
- [x] Covers both architectural expansions requested by the user (`api-gateway` and `notification-service` for SMTP email + external HTTP Webhook)
- [x] Focused on measurable user and operational outcomes with clear Given/When/Then acceptance criteria
- [x] All mandatory sections completed

## Requirement Completeness

- [x] No `[NEEDS CLARIFICATION]` markers remain
- [x] Requirements are testable and unambiguous (`FR-001`–`FR-018`)
- [x] Success criteria are measurable (`SC-001`–`SC-008`)
- [x] All 7 User Stories (P1–P2) have independent tests and acceptance scenarios
- [x] Edge cases documented (secret masking, import idempotency, concurrent cancel vs certificate collected, Metrika PDF errors, invalid parameter values, Constitution v1.1.0 amendment governance)
- [x] Database-per-Service preserved (`notification_db` isolated for `notification-service`; `api-gateway` stateless without database)

## Feature Readiness

- [x] Ready for `/speckit-plan` and human review (including explicit approval of Constitution v1.1.0 amendment)
- [x] Explicit note on backwards-compatibility impact for US3 (`dataProximaCalibracao` now advances on `APROVADO` instead of `CertificateCollected`, requiring explicit update to existing Saga test assertion)
- [x] Security and multi-tenancy enforced across all new endpoints (PDF proxy `filialId`, import `ADMINISTRADOR`, gateway edge JWT + rate limit, notifications multi-filial)
- [x] Observability preserved and extended (`service.name=api-gateway`, `service.name=notification-service`, `fabrica.notifications.sent` metric, OTel trace propagation across gateway)
- [x] TCC traceability included (`ADR-007`, Constitution v1.1.0 proposal, `Documentos auxiliares/`)
- [x] All 16 items PASS.
