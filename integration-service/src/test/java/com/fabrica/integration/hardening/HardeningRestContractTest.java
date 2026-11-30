package com.fabrica.integration.hardening;

import com.fabrica.integration.exception.GlobalExceptionHandler;
import com.fabrica.integration.support.TestJwtFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HardeningRestContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GlobalExceptionHandler exceptionHandler;

    @Test
    void sincronizarEndpointRejectsInstrumentadorWith403Rfc7807() throws Exception {
        String tokenInst = TestJwtFactory.instrumentador(UUID.randomUUID(), UUID.randomUUID());
        mockMvc.perform(post("/api/v1/integracoes/sincronizar")
                .header("Authorization", "Bearer " + tokenInst))
            .andExpect(status().isForbidden())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void corsPreflightAllowsConfiguredOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/integracoes/status")
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "GET"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }

    @Test
    void globalExceptionHandlerHandlesUnexpectedExceptionsAs500ProblemJson() throws Exception {
        Method handler = GlobalExceptionHandler.class.getMethod(
            "handleUnexpected", Exception.class, jakarta.servlet.http.HttpServletRequest.class
        );
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/integracoes/status");
        @SuppressWarnings("unchecked")
        ResponseEntity<ProblemDetail> resp = (ResponseEntity<ProblemDetail>) handler.invoke(
            exceptionHandler, new RuntimeException("Falha secreta password=123"), req
        );

        assertThat(resp.getStatusCode().value()).isEqualTo(500);
        assertThat(resp.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().getType().toString()).isEqualTo("https://fabrica.local/problems/internal-error");
        assertThat(resp.getBody().getDetail()).doesNotContain("password=123");
    }
}
