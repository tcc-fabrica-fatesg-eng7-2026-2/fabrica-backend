package com.fabrica.scheduling.hardening;

import com.fabrica.scheduling.service.VencimentoMonitorService;
import com.fabrica.scheduling.support.TestJwtFactory;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityAndInfraHardeningTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void monitoramentoExecutarRejectsInstrumentadorWith403() throws Exception {
        String tokenInst = TestJwtFactory.instrumentador(UUID.randomUUID(), UUID.randomUUID());
        mockMvc.perform(post("/api/v1/monitoramento/executar")
                .header("Authorization", "Bearer " + tokenInst))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void corsPreflightWorksForAllowedOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/painel/vencimentos")
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "GET"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }

    @Test
    void scheduledJobsUseShedLockAndProdProfilesDockerfilesAndCiExist() throws Exception {
        Method m = VencimentoMonitorService.class.getMethod("executarAgendado");
        assertThat(m.isAnnotationPresent(SchedulerLock.class)).isTrue();

        Path root = Path.of("..").toAbsolutePath().normalize();
        for (String svc : List.of("iam-service", "equipment-service", "scheduling-service", "integration-service")) {
            Path prodYml = root.resolve(svc).resolve("src/main/resources/application-prod.yml");
            assertThat(prodYml).as("application-prod.yml ausente em " + svc).exists();
            String yml = Files.readString(prodYml);
            assertThat(yml).contains("ddl-auto: validate");
            assertThat(yml).contains("enabled: true");
            assertThat(yml).doesNotContain("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970");
            assertThat(yml).doesNotContain("admin123");

            Path dockerfile = root.resolve(svc).resolve("Dockerfile");
            assertThat(dockerfile).as("Dockerfile ausente em " + svc).exists();
            String df = Files.readString(dockerfile);
            assertThat(df).contains("eclipse-temurin:21-jre-alpine", "USER fabrica", "/api/v1/health");
        }

        String iamProd = Files.readString(root.resolve("iam-service/src/main/resources/application-prod.yml"));
        assertThat(iamProd).contains("900000");

        Path ci = root.resolve(".github/workflows/ci.yml");
        assertThat(ci).exists();
        assertThat(Files.readString(ci)).contains("mvn test -B", "docker-compose.observability.prod.yml");
    }
}
