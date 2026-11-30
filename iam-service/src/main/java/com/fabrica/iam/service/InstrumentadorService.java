package com.fabrica.iam.service;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;
import com.fabrica.iam.dto.CreateInstrumentadorRequest;
import com.fabrica.iam.dto.InstrumentadorPageResponse;
import com.fabrica.iam.dto.InstrumentadorResponse;
import com.fabrica.iam.dto.UpdateInstrumentadorRequest;
import com.fabrica.iam.exception.AccessScopeDeniedException;
import com.fabrica.iam.exception.BusinessRuleViolationException;
import com.fabrica.iam.exception.DuplicateResourceException;
import com.fabrica.iam.exception.ResourceNotFoundException;
import com.fabrica.iam.messaging.TechnicianEvent;
import com.fabrica.iam.messaging.TechnicianEventPayload;
import com.fabrica.iam.messaging.TechnicianEventType;
import com.fabrica.iam.repository.InstrumentadorRepository;
import com.fabrica.iam.security.AuthenticatedActor;
import jakarta.persistence.criteria.Predicate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class InstrumentadorService {

    private final InstrumentadorRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    public InstrumentadorService(
        InstrumentadorRepository repository,
        PasswordEncoder passwordEncoder,
        ApplicationEventPublisher eventPublisher
    ) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public InstrumentadorResponse create(CreateInstrumentadorRequest request, AuthenticatedActor actor) {
        requireAdmin(actor);

        String normalizedLogin = request.login().trim().toLowerCase(Locale.ROOT);
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String normalizedMatricula = request.matricula().trim();
        String normalizedFilial = request.filialId().trim();

        validateBranchAccessForWrite(actor, normalizedFilial);
        validateRoleBranchInvariant(request.role(), normalizedFilial);

        if (repository.existsByLoginIgnoreCase(normalizedLogin)) {
            throw new DuplicateResourceException("login", "Já existe um cadastro com o login informado.");
        }
        if (repository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateResourceException("email", "Já existe um cadastro com o e-mail informado.");
        }
        if (repository.existsByMatricula(normalizedMatricula)) {
            throw new DuplicateResourceException("matricula", "Já existe um cadastro com a matrícula informada.");
        }

        Instrumentador entity = new Instrumentador();
        entity.setNome(request.nome().trim());
        entity.setMatricula(normalizedMatricula);
        entity.setEmail(normalizedEmail);
        entity.setTelefone(request.telefone());
        entity.setLogin(normalizedLogin);
        entity.setSenhaHash(passwordEncoder.encode(request.senha()));
        entity.setRole(request.role());
        entity.setFilialId(normalizedFilial);
        entity.setAtivo(true);

        Instrumentador saved = repository.saveAndFlush(entity);
        publishEvent(TechnicianEventType.TechnicianCreated, saved);

        return InstrumentadorResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public InstrumentadorPageResponse list(
        String filialId,
        Boolean ativo,
        Role role,
        String q,
        int page,
        int size,
        AuthenticatedActor actor
    ) {
        String effectiveFilialId = resolveEffectiveFilialForRead(filialId, actor);
        Boolean effectiveAtivo = actor.isAdmin() ? ativo : Boolean.TRUE;

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "nome"));

        Specification<Instrumentador> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveFilialId != null && !effectiveFilialId.isBlank()) {
                predicates.add(cb.equal(root.get("filialId"), effectiveFilialId.trim()));
            }
            if (effectiveAtivo != null) {
                predicates.add(cb.equal(root.get("ativo"), effectiveAtivo));
            }
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("nome")), pattern),
                    cb.like(cb.lower(root.get("matricula")), pattern),
                    cb.like(cb.lower(root.get("email")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Instrumentador> result = repository.findAll(spec, pageable);
        List<InstrumentadorResponse> items = result.getContent().stream()
            .map(InstrumentadorResponse::from)
            .toList();

        return new InstrumentadorPageResponse(
            items,
            new InstrumentadorPageResponse.PageMeta(
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
            )
        );
    }

    @Transactional(readOnly = true)
    public InstrumentadorResponse getById(UUID id, AuthenticatedActor actor) {
        Instrumentador target = findOrThrow(id);
        validateBranchAccessForRead(actor, target);
        if (!actor.isAdmin() && !target.isAtivo()) {
            throw new AccessScopeDeniedException("Instrumentadores só podem consultar cadastros ativos da própria filial.");
        }
        return InstrumentadorResponse.from(target);
    }

    @Transactional
    public InstrumentadorResponse update(UUID id, UpdateInstrumentadorRequest request, AuthenticatedActor actor) {
        requireAdmin(actor);
        Instrumentador target = findOrThrow(id);
        validateBranchAccessForWrite(actor, target.getFilialId());

        Role newRole = request.role() != null ? request.role() : target.getRole();
        String newFilialId = request.filialId() != null ? request.filialId().trim() : target.getFilialId();
        boolean wasActive = target.isAtivo();
        boolean newAtivo = request.ativo() != null ? request.ativo() : target.isAtivo();

        validateBranchAccessForWrite(actor, newFilialId);
        validateRoleBranchInvariant(newRole, newFilialId);

        if (wasActive && !newAtivo) {
            validateDeactivationRules(target, actor);
        }
        if (wasActive && target.getRole() == Role.ADMINISTRADOR && newRole != Role.ADMINISTRADOR) {
            validateNotLastActiveAdmin(target);
        }

        if (request.matricula() != null) {
            String normalizedMatricula = request.matricula().trim();
            if (repository.existsByMatriculaAndIdNot(normalizedMatricula, id)) {
                throw new DuplicateResourceException("matricula", "Já existe um cadastro com a matrícula informada.");
            }
            target.setMatricula(normalizedMatricula);
        }

        if (request.email() != null) {
            String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
            if (repository.existsByEmailIgnoreCaseAndIdNot(normalizedEmail, id)) {
                throw new DuplicateResourceException("email", "Já existe um cadastro com o e-mail informado.");
            }
            target.setEmail(normalizedEmail);
        }

        if (request.nome() != null) {
            target.setNome(request.nome().trim());
        }
        if (request.telefone() != null) {
            target.setTelefone(request.telefone());
        }
        if (request.senha() != null) {
            target.setSenhaHash(passwordEncoder.encode(request.senha()));
        }

        target.setRole(newRole);
        target.setFilialId(newFilialId);
        target.setAtivo(newAtivo);

        Instrumentador saved = repository.saveAndFlush(target);
        TechnicianEventType eventType = (wasActive && !newAtivo)
            ? TechnicianEventType.TechnicianDeactivated
            : TechnicianEventType.TechnicianUpdated;
        publishEvent(eventType, saved);

        return InstrumentadorResponse.from(saved);
    }

    @Transactional
    public void deactivate(UUID id, AuthenticatedActor actor) {
        requireAdmin(actor);
        Instrumentador target = findOrThrow(id);
        validateBranchAccessForWrite(actor, target.getFilialId());
        validateDeactivationRules(target, actor);

        if (!target.isAtivo()) {
            return;
        }

        target.setAtivo(false);
        Instrumentador saved = repository.saveAndFlush(target);
        publishEvent(TechnicianEventType.TechnicianDeactivated, saved);
    }

    private Instrumentador findOrThrow(UUID id) {
        return repository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Instrumentador não encontrado."));
    }

    private void requireAdmin(AuthenticatedActor actor) {
        if (!actor.isAdmin()) {
            throw new AccessScopeDeniedException("Apenas administradores podem gerenciar cadastros de instrumentadores.");
        }
    }

    private void validateBranchAccessForWrite(AuthenticatedActor actor, String targetFilialId) {
        if (actor.isGlobalAdmin()) {
            return;
        }
        if (AuthenticatedActor.GLOBAL_FILIAL_ID.equals(targetFilialId) || !actor.filialId().equals(targetFilialId)) {
            throw new AccessScopeDeniedException("Operação não permitida fora da filial autorizada.");
        }
    }

    private void validateBranchAccessForRead(AuthenticatedActor actor, Instrumentador target) {
        if (actor.isGlobalAdmin()) {
            return;
        }
        if (!actor.filialId().equals(target.getFilialId())) {
            throw new AccessScopeDeniedException("Consulta não permitida fora da filial autorizada.");
        }
    }

    private String resolveEffectiveFilialForRead(String requestedFilialId, AuthenticatedActor actor) {
        if (actor.isGlobalAdmin()) {
            return requestedFilialId;
        }
        if (requestedFilialId != null && !requestedFilialId.isBlank() && !actor.filialId().equals(requestedFilialId.trim())) {
            throw new AccessScopeDeniedException("Consulta não permitida fora da filial autorizada.");
        }
        return actor.filialId();
    }

    private void validateRoleBranchInvariant(Role role, String filialId) {
        if (role == Role.INSTRUMENTADOR && AuthenticatedActor.GLOBAL_FILIAL_ID.equals(filialId)) {
            throw new BusinessRuleViolationException(
                "filialId",
                "Usuários com perfil INSTRUMENTADOR devem estar vinculados a uma filial específica."
            );
        }
    }

    private void validateDeactivationRules(Instrumentador target, AuthenticatedActor actor) {
        if (target.getId().equals(actor.id())) {
            throw new BusinessRuleViolationException("Não é permitido inativar o próprio usuário autenticado.");
        }
        if (target.getRole() == Role.ADMINISTRADOR && target.isAtivo()) {
            validateNotLastActiveAdmin(target);
        }
    }

    private void validateNotLastActiveAdmin(Instrumentador target) {
        long activeAdmins = repository.countByRoleAndAtivoTrue(Role.ADMINISTRADOR);
        if (activeAdmins <= 1) {
            throw new BusinessRuleViolationException("Não é permitido inativar ou rebaixar o último administrador ativo do sistema.");
        }
    }

    private void publishEvent(TechnicianEventType type, Instrumentador saved) {
        TechnicianEvent event = TechnicianEvent.of(
            type,
            TechnicianEventPayload.from(saved),
            UUID.randomUUID().toString()
        );
        eventPublisher.publishEvent(event);
    }
}
