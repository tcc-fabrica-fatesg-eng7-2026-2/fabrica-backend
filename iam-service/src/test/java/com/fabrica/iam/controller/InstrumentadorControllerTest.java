package com.fabrica.iam.controller;

import com.fabrica.iam.domain.Instrumentador;
import com.fabrica.iam.domain.Role;
import com.fabrica.iam.repository.InstrumentadorRepository;
import com.fabrica.iam.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InstrumentadorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InstrumentadorRepository repository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private String globalAdminToken() {
        Instrumentador admin = repository.findByLoginIgnoreCase("admin").orElseThrow();
        return jwtService.generateAccessToken(admin);
    }

    private Instrumentador persistUser(String login, String matricula, String email, Role role, String filialId, boolean ativo) {
        Instrumentador i = new Instrumentador();
        i.setNome("Usuario " + login);
        i.setMatricula(matricula);
        i.setEmail(email);
        i.setLogin(login);
        i.setSenhaHash(passwordEncoder.encode("senha123"));
        i.setRole(role);
        i.setFilialId(filialId);
        i.setAtivo(ativo);
        return repository.saveAndFlush(i);
    }

    @Test
    void shouldCreateListUpdateAndLogicallyDeactivateInstrumentador() throws Exception {
        String adminToken = globalAdminToken();

        MvcResult created = mockMvc.perform(post("/api/v1/instrumentadores")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Carlos Eduardo Silva",
                    "matricula", "INST-0042",
                    "email", "Carlos.Silva@Industria.com.br",
                    "telefone", "(62) 99999-1234",
                    "login", "Carlos.Silva",
                    "senha", "senha123",
                    "role", "INSTRUMENTADOR",
                    "filialId", "filial-neropolis"
                ))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNotEmpty())
            .andExpect(jsonPath("$.login").value("carlos.silva"))
            .andExpect(jsonPath("$.email").value("carlos.silva@industria.com.br"))
            .andExpect(jsonPath("$.ativo").value(true))
            .andExpect(jsonPath("$.senha").doesNotExist())
            .andExpect(jsonPath("$.senhaHash").doesNotExist())
            .andReturn();

        JsonNode createdNode = objectMapper.readTree(created.getResponse().getContentAsString());
        UUID id = UUID.fromString(createdNode.get("id").asText());

        mockMvc.perform(get("/api/v1/instrumentadores")
                .header("Authorization", "Bearer " + adminToken)
                .param("filialId", "filial-neropolis")
                .param("ativo", "true")
                .param("q", "Carlos"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].matricula").value("INST-0042"))
            .andExpect(jsonPath("$.meta.totalElements").value(1));

        mockMvc.perform(patch("/api/v1/instrumentadores/" + id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Carlos E. Silva",
                    "telefone", "(62) 98888-9999"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nome").value("Carlos E. Silva"))
            .andExpect(jsonPath("$.telefone").value("(62) 98888-9999"));

        mockMvc.perform(delete("/api/v1/instrumentadores/" + id)
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isNoContent());

        Instrumentador afterDeactivation = repository.findById(id).orElseThrow();
        assertFalse(afterDeactivation.isAtivo(), "Desativação deve ser lógica preservando o registro");
    }

    @Test
    void shouldRejectDuplicatesAndValidationErrorsWithRfc7807() throws Exception {
        String adminToken = globalAdminToken();
        persistUser("lucas.reis", "INST-DUP-1", "lucas@fabrica.local", Role.INSTRUMENTADOR, "filial-neropolis", true);

        mockMvc.perform(post("/api/v1/instrumentadores")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Outro Lucas",
                    "matricula", "INST-DUP-2",
                    "email", "outro@fabrica.local",
                    "login", "LUCAS.REIS",
                    "senha", "senha123",
                    "role", "INSTRUMENTADOR",
                    "filialId", "filial-neropolis"
                ))))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.errors[0].field").value("login"));

        mockMvc.perform(post("/api/v1/instrumentadores")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "",
                    "matricula", "A",
                    "email", "email-invalido",
                    "login", "ab",
                    "senha", "123",
                    "role", "INSTRUMENTADOR",
                    "filialId", "filial-neropolis"
                ))))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.errors").isArray());

        mockMvc.perform(post("/api/v1/instrumentadores")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Tecnico Global Invalido",
                    "matricula", "INST-GLOB-1",
                    "email", "glob@fabrica.local",
                    "login", "glob.invalido",
                    "senha", "senha123",
                    "role", "INSTRUMENTADOR",
                    "filialId", "-1"
                ))))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void shouldEnforceRbacMultiBranchScopeAndProtectLastAdmin() throws Exception {
        Instrumentador adminGlobal = repository.findByLoginIgnoreCase("admin").orElseThrow();
        String adminGlobalToken = jwtService.generateAccessToken(adminGlobal);

        // Auto-inativação e último administrador ativo bloqueados com 409
        mockMvc.perform(delete("/api/v1/instrumentadores/" + adminGlobal.getId())
                .header("Authorization", "Bearer " + adminGlobalToken))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        Instrumentador adminFilialA = persistUser("admin.a", "ADM-A-01", "admin.a@fabrica.local", Role.ADMINISTRADOR, "filial-a", true);
        Instrumentador instFilialA = persistUser("inst.a", "INST-A-01", "inst.a@fabrica.local", Role.INSTRUMENTADOR, "filial-a", true);
        Instrumentador instFilialB = persistUser("inst.b", "INST-B-01", "inst.b@fabrica.local", Role.INSTRUMENTADOR, "filial-b", true);

        String adminAToken = jwtService.generateAccessToken(adminFilialA);
        String instAToken = jwtService.generateAccessToken(instFilialA);

        // Admin local da filial-a NÃO pode consultar ou inativar instrumento da filial-b
        mockMvc.perform(get("/api/v1/instrumentadores/" + instFilialB.getId())
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(delete("/api/v1/instrumentadores/" + instFilialB.getId())
                .header("Authorization", "Bearer " + adminAToken))
            .andExpect(status().isForbidden());

        // INSTRUMENTADOR não pode criar, editar ou inativar
        mockMvc.perform(post("/api/v1/instrumentadores")
                .header("Authorization", "Bearer " + instAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nome", "Nao Autorizado",
                    "matricula", "INST-NO-1",
                    "email", "no@fabrica.local",
                    "login", "nao.autorizado",
                    "senha", "senha123",
                    "role", "INSTRUMENTADOR",
                    "filialId", "filial-a"
                ))))
            .andExpect(status().isForbidden());

        // INSTRUMENTADOR pode listar ativos da própria filial
        mockMvc.perform(get("/api/v1/instrumentadores")
                .header("Authorization", "Bearer " + instAToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].filialId").value("filial-a"));

        // ID inexistente -> 404 RFC 7807
        mockMvc.perform(get("/api/v1/instrumentadores/" + UUID.randomUUID())
                .header("Authorization", "Bearer " + adminGlobalToken))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }
}
