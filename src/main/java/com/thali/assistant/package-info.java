/**
 * The chat assistant's connection to an AI provider (Google Gemini). Only {@code GeminiClient} knows the provider's JSON; the rest of
 * the application talks to {@code AssistantClient}. What the assistant can look up lives in {@code com.thali.pattern.strategy.assistant}.
 */
package com.thali.assistant;
