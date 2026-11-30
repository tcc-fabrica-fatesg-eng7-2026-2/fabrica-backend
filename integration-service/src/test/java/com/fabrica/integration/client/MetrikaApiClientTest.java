package com.fabrica.integration.client;

import com.fabrica.integration.config.MetrikaProperties;
import com.fabrica.integration.support.FakeMetrikaServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetrikaApiClientTest {

    private FakeMetrikaServer server;
    private MetrikaApiClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new FakeMetrikaServer();
        MetrikaProperties props = new MetrikaProperties();
        props.setBaseUrl(server.baseUrl());
        props.setUsername("667de2b4");
        props.setPassword("calibre123");
        props.setMaxRetries(3);
        props.setRetryDelayMs(5);
        client = new MetrikaApiClient(props);
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void cachesTokenAndReauthenticatesTransparentlyOn401() {
        int seededId = server.seedEquipment("BAL-001");

        Optional<String> first = client.findEquipmentIdByTag("BAL-001");
        Optional<String> second = client.findEquipmentIdByTag("BAL-001");
        assertThat(first).contains(String.valueOf(seededId));
        assertThat(second).contains(String.valueOf(seededId));
        assertThat(server.getLoginCount()).isEqualTo(1);

        server.expireCurrentToken();
        Optional<String> afterReauth = client.findEquipmentIdByTag("BAL-001");
        assertThat(afterReauth).contains(String.valueOf(seededId));
        assertThat(server.getLoginCount()).isEqualTo(2);
    }

    @Test
    void retriesTransient503CreatesEquipmentOpensCalibrationWithIdempotencyKeyAndReadsCertificate() {
        server.failNextCallsWith503(2);
        String createdEquipmentId = client.createEquipment("MAN-900", "UTILIDADES", 180, "1213");
        assertThat(createdEquipmentId).isNotBlank();

        String idemKey = "idem-agendamento-1";
        String calId = client.openCalibration(createdEquipmentId, LocalDate.of(2026, 12, 10), "UTILIDADES", idemKey);
        assertThat(calId).isNotBlank();
        assertThat(server.getLastIdempotencyKey()).isEqualTo(idemKey);

        MetrikaCalibrationStatus inProgress = client.fetchCalibrationStatus(calId);
        assertThat(inProgress.hasValidCertificate()).isFalse();

        // Finalizada (situacao=99) mas ainda sem numero de certificado -> nao considerada pronta
        server.finishCalibration(Integer.parseInt(calId), null, "2026-12-10", null, null);
        MetrikaCalibrationStatus missingCert = client.fetchCalibrationStatus(calId);
        assertThat(missingCert.situacao()).isEqualTo(99);
        assertThat(missingCert.hasValidCertificate()).isFalse();

        // Finalizada com numero de certificado valido
        server.finishCalibration(Integer.parseInt(calId), "CERT-2026-900", "2026-12-10", "2026-12-11", "CONFORME");
        MetrikaCalibrationStatus ready = client.fetchCalibrationStatus(calId);
        assertThat(ready.hasValidCertificate()).isTrue();
        assertThat(ready.numeroCertificado()).isEqualTo("CERT-2026-900");
        assertThat(ready.dataCalibracao()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(ready.dataEmissaoCertificado()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(ready.conformidadeExterna()).isEqualTo("CONFORME");
        assertThat(ready.urlPdfExterno()).contains("/calibracoes/" + calId + "/certificado");
    }

    @Test
    void doesNotLeakPasswordOrTokenWhenAuthenticationFails() {
        MetrikaProperties badProps = new MetrikaProperties();
        badProps.setBaseUrl(server.baseUrl());
        badProps.setUsername("667de2b4");
        badProps.setPassword("SUPER_SECRET_WRONG_PASSWORD");
        badProps.setMaxRetries(1);
        badProps.setRetryDelayMs(5);
        MetrikaApiClient badClient = new MetrikaApiClient(badProps);

        assertThatThrownBy(() -> badClient.findEquipmentIdByTag("ANY"))
            .isInstanceOf(MetrikaClientException.class)
            .satisfies(ex -> {
                assertThat(ex.getMessage()).doesNotContain("SUPER_SECRET_WRONG_PASSWORD");
                assertThat(ex.getMessage()).doesNotContain("secret-metrika-jwt");
            });
    }
}
