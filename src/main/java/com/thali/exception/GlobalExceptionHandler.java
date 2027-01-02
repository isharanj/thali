package com.thali.exception;

import com.thali.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every exception into the same {@link ErrorResponse} JSON, so the frontend handles errors in one way.
 * Extends Spring's base handler so framework errors (unknown URL 404, wrong HTTP method 405, bad path value 400, ...)
 * keep their proper status instead of falling into the catch-all 500.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), request.getRequestURI(), List.of());
    }

    @ExceptionHandler(BusinessRuleException.class)
    public ResponseEntity<ErrorResponse> handleBusinessRule(BusinessRuleException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request.getRequestURI(), List.of());
    }

    @ExceptionHandler(CartRestaurantConflictException.class)
    public ResponseEntity<ErrorResponse> handleCartConflict(CartRestaurantConflictException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(
            ErrorResponse.withCode(status.value(), status.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), ex.getCode()));
    }

    @ExceptionHandler(InvalidOrderTransitionException.class)
    public ResponseEntity<ErrorResponse> handleInvalidTransition(InvalidOrderTransitionException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(
            ErrorResponse.withCode(status.value(), status.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), ex.getCode()));
    }

    @ExceptionHandler(InvalidCouponException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCoupon(InvalidCouponException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(
            ErrorResponse.withCode(status.value(), status.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), ex.getCode()));
    }

    @ExceptionHandler(PaymentVerificationException.class)
    public ResponseEntity<ErrorResponse> handlePaymentVerification(PaymentVerificationException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).body(
            ErrorResponse.withCode(status.value(), status.getReasonPhrase(), ex.getMessage(), request.getRequestURI(), ex.getCode()));
    }

    /** The provider's own error text is logged for us but never sent to the customer. */
    @ExceptionHandler(PaymentGatewayException.class)
    public ResponseEntity<ErrorResponse> handlePaymentGateway(PaymentGatewayException ex, HttpServletRequest request) {
        log.error("Payment gateway failure on {}", request.getRequestURI(), ex);
        HttpStatus status = HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(status).body(ErrorResponse.withCode(status.value(), status.getReasonPhrase(),
            "The payment provider is not responding. Nothing was charged; please try again.", request.getRequestURI(),
            PaymentGatewayException.CODE));
    }

    @ExceptionHandler(PaymentsNotConfiguredException.class)
    public ResponseEntity<ErrorResponse> handlePaymentsNotConfigured(PaymentsNotConfiguredException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(ErrorResponse.withCode(status.value(), status.getReasonPhrase(),
            ex.getMessage(), request.getRequestURI(), PaymentsNotConfiguredException.CODE));
    }

    @ExceptionHandler(AssistantNotConfiguredException.class)
    public ResponseEntity<ErrorResponse> handleAssistantNotConfigured(AssistantNotConfiguredException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(ErrorResponse.withCode(status.value(), status.getReasonPhrase(),
            ex.getMessage(), request.getRequestURI(), AssistantNotConfiguredException.CODE));
    }

    @ExceptionHandler(AssistantBusyException.class)
    public ResponseEntity<ErrorResponse> handleAssistantBusy(AssistantBusyException ex, HttpServletRequest request) {
        if (ex.getCause() != null) { // the provider's quota, not our own limit
            log.warn("AI provider quota reached: {}", ex.getCause().getMessage());
        }
        HttpStatus status = HttpStatus.TOO_MANY_REQUESTS;
        return ResponseEntity.status(status).body(ErrorResponse.withCode(status.value(), status.getReasonPhrase(),
            ex.getMessage(), request.getRequestURI(), AssistantBusyException.CODE));
    }

    /** As with payments: the provider's own error text is logged for us but never sent to the customer. */
    @ExceptionHandler(AssistantUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleAssistantUnavailable(AssistantUnavailableException ex, HttpServletRequest request) {
        log.error("AI provider failure on {}", request.getRequestURI(), ex);
        HttpStatus status = HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(status).body(ErrorResponse.withCode(status.value(), status.getReasonPhrase(),
            "The assistant is not responding. Please try again in a moment.", request.getRequestURI(), AssistantUnavailableException.CODE));
    }

    @ExceptionHandler(ActionNotPermittedException.class)
    public ResponseEntity<ErrorResponse> handleActionNotPermitted(ActionNotPermittedException ex, HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, ex.getMessage(), request.getRequestURI(), List.of());
    }

    /** Two people changed the same row at once (see @Version on Order): the loser is told to reload and retry. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleConcurrentModification(ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(ErrorResponse.withCode(status.value(), status.getReasonPhrase(),
            "Someone else changed this at the same moment. Reload and try again.", request.getRequestURI(), "CONCURRENT_MODIFICATION"));
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request.getRequestURI(), List.of());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(InvalidCredentialsException ex, HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, ex.getMessage(), request.getRequestURI(), List.of());
    }

    /** Safety net for races, e.g. two sign-ups with the same email at once: the database unique key rejects the second. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Data integrity violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return build(HttpStatus.CONFLICT, "The request conflicts with existing data", request.getRequestURI(), List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected error on {}", request.getRequestURI(), ex);
        // Never leak internals to the client.
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong", request.getRequestURI(), List.of());
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + ": " + error.getDefaultMessage())
            .toList();
        return respond(HttpStatus.BAD_REQUEST, "Validation failed", path(request), details);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "Malformed JSON request body", path(request), List.of());
    }

    /** Constraint annotations directly on controller parameters (e.g. ?size=0 with @Min(1)). */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex, HttpHeaders headers,
                                                                            HttpStatusCode status, WebRequest request) {
        List<String> details = ex.getAllValidationResults().stream()
            .flatMap(result -> result.getResolvableErrors().stream()
                .map(error -> result.getMethodParameter().getParameterName() + ": " + error.getDefaultMessage()))
            .toList();
        return respond(HttpStatus.BAD_REQUEST, "Validation failed", path(request), details);
    }

    /** Every other framework exception ends up here: keep Spring's status, use our JSON shape. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.valueOf(statusCode.value());
        String message = status.getReasonPhrase();
        if (ex instanceof org.springframework.web.ErrorResponse frameworkError && frameworkError.getBody().getDetail() != null) {
            message = frameworkError.getBody().getDetail();
        }
        return respond(status, message, path(request), List.of());
    }

    private static String path(WebRequest request) {
        return ((ServletWebRequest) request).getRequest().getRequestURI();
    }

    private static ResponseEntity<ErrorResponse> build(HttpStatus status, String message, String path, List<String> details) {
        return ResponseEntity.status(status)
            .body(ErrorResponse.of(status.value(), status.getReasonPhrase(), message, path, details));
    }

    /** Same as {@link #build} but typed for the overridden base-class methods, which return ResponseEntity&lt;Object&gt;. */
    private static ResponseEntity<Object> respond(HttpStatus status, String message, String path, List<String> details) {
        return ResponseEntity.status(status)
            .body(ErrorResponse.of(status.value(), status.getReasonPhrase(), message, path, details));
    }
}
