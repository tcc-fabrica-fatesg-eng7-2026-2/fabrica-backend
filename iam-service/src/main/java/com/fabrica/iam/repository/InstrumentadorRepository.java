package com.fabrica.iam.repository;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface InstrumentadorRepository extends JpaRepository<Instrumentador, UUID>, JpaSpecificationExecutor<Instrumentador> {

    Optional<Instrumentador> findByLoginIgnoreCase(String login);

    boolean existsByLoginIgnoreCase(String login);

    boolean existsByLoginIgnoreCaseAndIdNot(String login, UUID id);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    boolean existsByMatricula(String matricula);

    boolean existsByMatriculaAndIdNot(String matricula, UUID id);

    boolean existsByRole(Role role);

    long countByRoleAndAtivoTrue(Role role);
}
