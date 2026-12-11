package com.onboardiq.service;

/**
 * Sends one email. An interface so the job can be tested with a mock and never send real mail.
 * Implementations throw on failure; the caller records the error.
 */
public interface EmailSender {

    void send(String to, String subject, String body);
}
