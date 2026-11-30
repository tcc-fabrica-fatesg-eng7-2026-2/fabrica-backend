package com.fabrica.integration.observability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.filter.ThresholdFilter;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.spi.FilterReply;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CriticalLogPolicyTest {

    private static final List<String> SERVICES = List.of(
        "iam-service",
        "equipment-service",
        "scheduling-service",
        "integration-service"
    );

    @Test
    void allFourServicesDeclareLogbackSpringWithErrorThresholdAndTraceCorrelation() throws Exception {
        Path repoRoot = Path.of("..").toAbsolutePath().normalize();
        for (String service : SERVICES) {
            Path logback = repoRoot.resolve(service).resolve("src/main/resources/logback-spring.xml");
            assertThat(logback).as("logback-spring.xml ausente em " + service).exists();
            String xml = Files.readString(logback);
            assertThat(xml).contains("OTEL_LOG_LEVEL_THRESHOLD:-ERROR");
            assertThat(xml).contains("ThresholdFilter");
            assertThat(xml).contains("traceId");
            assertThat(xml).contains("spanId");
            assertThat(xml).contains("OpenTelemetryAppender");
        }
    }

    @Test
    void thresholdFilterDropsDebugInfoWarnAndAcceptsError() {
        ThresholdFilter filter = new ThresholdFilter();
        filter.setLevel("ERROR");
        filter.start();

        Logger logger = (Logger) LoggerFactory.getLogger("test.critical");
        assertThat(filter.decide(event(logger, Level.DEBUG, "debug msg"))).isEqualTo(FilterReply.DENY);
        assertThat(filter.decide(event(logger, Level.INFO, "info msg"))).isEqualTo(FilterReply.DENY);
        assertThat(filter.decide(event(logger, Level.WARN, "warn msg"))).isEqualTo(FilterReply.DENY);
        assertThat(filter.decide(event(logger, Level.ERROR, "error msg"))).isEqualTo(FilterReply.NEUTRAL);
    }

    @Test
    void sensitiveDataMaskingConverterRedactsTokensAndPasswords() throws Exception {
        Class<?> converterClass = Class.forName("com.fabrica.integration.observability.SensitiveDataMaskingConverter");
        Method mask = converterClass.getMethod("mask", String.class);

        String raw = "Falha Auth Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.abc.def password=calibre123 secret=meuSegredo access_token=tok999";
        String masked = (String) mask.invoke(null, raw);

        assertThat(masked).doesNotContain("eyJhbGciOiJIUzI1NiJ9");
        assertThat(masked).doesNotContain("calibre123");
        assertThat(masked).doesNotContain("meuSegredo");
        assertThat(masked).doesNotContain("tok999");
        assertThat(masked).contains("[REDACTED]");
    }

    private LoggingEvent event(Logger logger, Level level, String msg) {
        return new LoggingEvent("fqcn", logger, level, msg, null, null);
    }
}
