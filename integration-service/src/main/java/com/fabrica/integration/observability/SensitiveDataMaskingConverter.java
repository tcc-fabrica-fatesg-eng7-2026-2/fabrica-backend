package com.fabrica.integration.observability;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

import java.util.regex.Pattern;

public class SensitiveDataMaskingConverter extends MessageConverter {

    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9\\-._~+/]+=*");
    private static final Pattern SECRET_KV_PATTERN = Pattern.compile(
        "(?i)(password|senha|secret|access_token|refresh_token|jwt)(\\s*[:=]\\s*\"?)([^\\s,;&\"']+)"
    );

    @Override
    public String convert(ILoggingEvent event) {
        return mask(super.convert(event));
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String masked = BEARER_PATTERN.matcher(input).replaceAll("Bearer [REDACTED]");
        return SECRET_KV_PATTERN.matcher(masked).replaceAll("$1$2[REDACTED]");
    }
}
