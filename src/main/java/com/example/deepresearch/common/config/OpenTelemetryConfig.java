package com.example.deepresearch.common.config;

import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenTelemetry + Micrometer Tracing 手动集成配置.
 * <p>
 * <b>背景</b>：Spring Boot 4.1 移除了内置的 OTLP Tracing 自动配置
 *（仅保留 {@code OtlpMetricsExportAutoConfiguration} 用于 Metrics），
 * 因此需要手动创建 {@link OpenTelemetry} 和 {@link Tracer} Bean。
 * </p>
 *
 * <h3>数据流</h3>
 * <pre>
 *   .env.docker (OTEL_EXPORTER_OTLP_ENDPOINT, OTEL_SERVICE_NAME)
 *     → AutoConfiguredOpenTelemetrySdk.initialize() 读取并初始化 OTel SDK
 *     → OpenTelemetry Bean (包含 OTLP HTTP Span Exporter)
 *     → OtelTracer (Micrometer Tracer 桥接)
 *     → WorkflowTracingHelper 注入 Tracer → 创建 Span → 导出到 OTel Collector → Jaeger
 * </pre>
 *
 * <h3>环境变量要求</h3>
 * <ul>
 *   <li>{@code OTEL_EXPORTER_OTLP_ENDPOINT} — OTel Collector 地址（如 http://otel-collector:4318）</li>
 *   <li>{@code OTEL_SERVICE_NAME} — 服务名（在 Jaeger 中显示为 Service）</li>
 * </ul>
 *
 * @see AutoConfiguredOpenTelemetrySdk
 * @see WorkflowTracingHelper
 */
@Configuration(proxyBeanMethods = false)
public class OpenTelemetryConfig {

    private static final Logger log = LoggerFactory.getLogger(OpenTelemetryConfig.class);

    /**
     * 使用 OTel SDK AutoConfiguration SPI 初始化 OpenTelemetry.
     * <p>
     * 读取标准 OTel 环境变量（{@code OTEL_EXPORTER_OTLP_ENDPOINT}、
     * {@code OTEL_SERVICE_NAME} 等），自动创建 OTLP HTTP Span Exporter、
     * SdkTracerProvider 和 OpenTelemetry 实例。
     * </p>
     */
    @Bean
    public OpenTelemetry openTelemetry() {
        log.info("[OpenTelemetry] 正在从环境变量初始化 OTel SDK...");
        AutoConfiguredOpenTelemetrySdk sdk = AutoConfiguredOpenTelemetrySdk.initialize();
        log.info("[OpenTelemetry] SDK 初始化完成 — TracerProvider: {}, Propagators: {}",
                sdk.getOpenTelemetrySdk().getTracerProvider(),
                sdk.getOpenTelemetrySdk().getPropagators());
        return sdk.getOpenTelemetrySdk();
    }

    /**
     * 创建 Micrometer {@link Tracer} Bean（桥接 OTel → Micrometer Tracing API）.
     * <p>
     * 使用 {@link OtelTracer} 包装 OTel 原生 Tracer，使 {@link WorkflowTracingHelper}
     * 可以通过 {@code ObjectProvider<Tracer>} 注入并使用统一的 Micrometer Tracing API
     * 创建 Span、管理 baggage、写入 MDC traceId。
     * </p>
     */
    @Bean
    public Tracer otelMicrometerTracer(OpenTelemetry openTelemetry) {
        log.info("[OpenTelemetry] 创建 Micrometer Tracer 桥接 (OtelTracer)");
        OtelCurrentTraceContext context = new OtelCurrentTraceContext();
        return new OtelTracer(
                openTelemetry.getTracer("deep-research-agent"),
                context,
                event -> {
                    // no-op EventPublisher：在此项目中 Span 生命周期由 WorkflowTracingHelper 管理，
                    // 不需要将 Micrometer Observation 事件转发到 OTel Span
                }
        );
    }
}
