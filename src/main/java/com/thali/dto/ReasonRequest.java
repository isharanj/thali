package com.thali.dto;

import jakarta.validation.constraints.Size;

/** Optional body for cancel and reject. */
public record ReasonRequest(@Size(max = 255) String reason) {
}
