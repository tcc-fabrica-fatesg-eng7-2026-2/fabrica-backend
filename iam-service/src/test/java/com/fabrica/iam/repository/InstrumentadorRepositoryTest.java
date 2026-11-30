package com.fabrica.iam.repository;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class InstrumentadorRepositoryTest {

    @Autowired
    private InstrumentadorRepository repository;

    @Test
    void shouldSeedDefaultAdminOnStartup() {
        Instrumentador admin = repository.findByLoginIgnoreCase("admin").orElse(null);

        assertNotNull(admin);
        assertEquals(Role.ADMINISTRADOR, admin.getRole());
        assertEquals("-1", admin.getFilialId());
        assertEquals("ADM-0001", admin.getMatricula());
        assertEquals("admin@fabrica.local", admin.getEmail());
        assertTrue(admin.isAtivo());
        assertNotNull(admin.getCreatedAt());
        assertNotNull(admin.getUpdatedAt());
    }

    @Test
    void shouldNormalizeAndDetectCaseInsensitiveUniqueness() {
        Instrumentador inst = new Instrumentador();
        inst.setNome("Maria Oliveira");
        inst.setMatricula("INST-1001");
        inst.setEmail("Maria.Oliveira@Industria.com");
        inst.setLogin("Maria.Oliveira");
        inst.setSenhaHash("hash-dummy");
        inst.setRole(Role.INSTRUMENTADOR);
        inst.setFilialId("filial-neropolis");
        inst.setAtivo(true);

        Instrumentador saved = repository.saveAndFlush(inst);

        assertEquals("maria.oliveira", saved.getLogin());
        assertEquals("maria.oliveira@industria.com", saved.getEmail());
        assertTrue(repository.existsByLoginIgnoreCase("MARIA.OLIVEIRA"));
        assertTrue(repository.existsByEmailIgnoreCase("MARIA.OLIVEIRA@INDUSTRIA.COM"));
        assertTrue(repository.existsByMatricula("INST-1001"));
        assertTrue(repository.countByRoleAndAtivoTrue(Role.ADMINISTRADOR) >= 1);
    }
}
