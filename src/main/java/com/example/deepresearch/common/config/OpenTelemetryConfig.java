package com.example.deepresearch.common.config;

import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * OpenTelemetry + Micrometer Tracing 手动集成配置.
 * <p>
 * Spring Boot 4.1 移除了内置 OTLP Tracing 自动配置，因此手动构建
 * {@link OtlpHttpSpanExporter} → {@link BatchSpanProcessor} →
 * {@link SdkTracerProvider} → {@link OpenTelemetrySdk} 导出链路。
 * </p>
 */
@Configuration(proxyBeanMethods = false)
public class OpenTelemetryConfig {

    private static final Logger log = LoggerFactory.getLogger(OpenTelemetryConfig.class);

    @Bean
    public OpenTelemetry openTelemetry(
            @Value("${OTEL_EXPORTER_OTLP_ENDPOINT:http://localhost:4318}") String otlpEndpoint) {

        String tracesEndpoint = otlpEndpoint + "/v1/traces";

        OtlpHttpSpanExporter spanExporter = OtlpHttpSpanExporter.builder()
                .setEndpoint(tracesEndpoint)
                .build();

        Resource resource = Resource.getDefault().toBuilder()
                .put("service.name", "deep-research-agent")
                .build();

        BatchSpanProcessor spanProcessor = BatchSpanProcessor.builder(spanExporter)
                .setMaxExportBatchSize(512)
                .setScheduleDelay(5, TimeUnit.SECONDS)
                .build();

        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(spanProcessor)
                .setResource(resource)
                .build();

        OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .buildAndRegisterGlobal();

        log.info("[OpenTelemetry] Tracing 已就绪: endpoint={}", tracesEndpoint);
        return sdk;
    }

    @Bean
    public Tracer otelMicrometerTracer(OpenTelemetry openTelemetry) {
        OtelCurrentTraceContext context = new OtelCurrentTraceContext();
        return new OtelTracer(
                openTelemetry.getTracer("deep-research-agent"),
                context,
                event -> {}
        );
    }
}
