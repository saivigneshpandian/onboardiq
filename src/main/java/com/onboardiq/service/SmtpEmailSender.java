package com.onboardiq.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.onboardiq.config.OnboardingProperties;

/** Sends through JavaMailSender (Gmail SMTP), or only logs the email when dry-run is on. */
@Component
public class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final OnboardingProperties properties;
    private final String from;

    public SmtpEmailSender(ObjectProvider<JavaMailSender> mailSender, OnboardingProperties properties,
                           @Value("${spring.mail.username:}") String from) {
        this.mailSender = mailSender;
        this.properties = properties;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String body) {
        if (properties.dryRun()) {
            log.info("[DRY-RUN] email to={} subject=\"{}\"\n{}", to, subject, body);
            return;
        }
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            throw new IllegalStateException("Mail is not configured (spring.mail.host missing)");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        if (from != null && !from.isBlank()) {
            message.setFrom(from);
        }
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        sender.send(message);
        log.info("Email sent to={} subject=\"{}\"", to, subject);
    }
}
