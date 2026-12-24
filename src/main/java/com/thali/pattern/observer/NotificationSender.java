package com.thali.pattern.observer;

/** Delivers one notification. Today it only logs; an email or push implementation can replace it without touching the observers. */
public interface NotificationSender {

    void send(String recipientEmail, String subject, String message);
}
