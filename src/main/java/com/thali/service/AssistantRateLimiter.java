package com.thali.service;

import com.thali.assistant.AssistantProperties;
import com.thali.exception.AssistantBusyException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Counts assistant messages: a few per minute for each customer, and a number per day for everyone together, because all of them share one
 * AI quota. The counts are kept in memory, so they restart with the app and are right for a single instance only; several instances would
 * need a shared store such as Redis.
 */
@Component
public class AssistantRateLimiter {

    private final AssistantProperties properties;
    private final Clock clock;

    private final Map<String, Integer> sentThisMinute = new HashMap<>(); // only the current minute's customers, so it cannot keep growing
    private LocalDateTime minute;
    private LocalDate day;
    private int sentToday;

    public AssistantRateLimiter(AssistantProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** Counts one message, or refuses it. A refused message is not counted. */
    public synchronized void countMessage(String customerEmail) {
        LocalDateTime now = LocalDateTime.now(clock);
        startNewPeriods(now);
        if (sentToday >= properties.messagesPerDay()) {
            throw new AssistantBusyException("The assistant has answered its maximum number of questions for today. Please try again tomorrow.");
        }
        int sentByCustomer = sentThisMinute.getOrDefault(customerEmail, 0);
        if (sentByCustomer >= properties.messagesPerMinute()) {
            throw new AssistantBusyException("You are sending messages very quickly. Please wait a minute and try again.");
        }
        sentThisMinute.put(customerEmail, sentByCustomer + 1);
        sentToday++;
    }

    private void startNewPeriods(LocalDateTime now) {
        LocalDateTime currentMinute = now.truncatedTo(ChronoUnit.MINUTES);
        if (!currentMinute.equals(minute)) {
            minute = currentMinute;
            sentThisMinute.clear();
        }
        if (!now.toLocalDate().equals(day)) {
            day = now.toLocalDate();
            sentToday = 0;
        }
    }
}
