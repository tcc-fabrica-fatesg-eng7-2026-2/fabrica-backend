package com.fabrica.integration.observability;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.resources.Resource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
@ConditionalOnProperty(name = "management.otlp.logging.enabled", havingValue = "true")
public class OtelLogbackConfig {

    @Value("${spring.application.name:integration-service}")
    private String serviceName;

    @Value("${DEPLOYMENT_ENVIRONMENT:dev}")
    private String deploymentEnvironment;

    @Value("${management.otlp.logging.endpoint:http://localhost:4318/v1/logs}")
    private String logsEndpoint;

    private SdkLoggerProvider loggerProvider;

    @PostConstruct
    public void install() {
        Resource resource = Resource.getDefault().merge(Resource.create(
            Attributes.builder()
                .put("service.name", serviceName)
                .put("service.namespace", "fabrica-backend")
                .put("service.version", "0.1.0-SNAPSHOT")
                .put("deployment.environment", deploymentEnvironment)
                .build()
        ));

        OtlpHttpLogRecordExporter exporter = OtlpHttpLogRecordExporter.builder()
            .setEndpoint(logsEndpoint)
            .setTimeout(Duration.ofSeconds(3))
            .build();

        this.loggerProvider = SdkLoggerProvider.builder()
            .setResource(resource)
            .addLogRecordProcessor(BatchLogRecordProcessor.builder(exporter).build())
            .build();

        OpenTelemetrySdk logSdk = OpenTelemetrySdk.builder()
            .setLoggerProvider(this.loggerProvider)
            .build();

        OpenTelemetryAppender.install(logSdk);
    }

    @PreDestroy
    public void shutdown() {
        if (this.loggerProvider != null) {
            this.loggerProvider.close();
        }
    }
}
