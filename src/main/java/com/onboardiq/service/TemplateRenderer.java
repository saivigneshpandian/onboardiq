package com.onboardiq.service;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.onboardiq.domain.User;

/**
 * Replaces {{name}}, {{day}} and {{role}} in a subject or body. Any other {{placeholder}}
 * is left exactly as written, so a typo is visible in the email instead of silently vanishing.
 */
@Component
public class TemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*(\\w+)\\s*}}");

    public String render(String text, User user, int day) {
        if (text == null) {
            return null;
        }
        Map<String, String> values = Map.of(
                "name", firstNonBlank(user.getName(), "there"),
                "day", String.valueOf(day),
                "role", firstNonBlank(user.getRole(), ""));

        Matcher m = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = values.get(m.group(1).toLowerCase());
            m.appendReplacement(out, Matcher.quoteReplacement(value != null ? value : m.group()));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
