package com.wcc.platform.configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.wcc.platform.domain.exceptions.ApplicationWithdrawNotAllowedException;
import com.wcc.platform.domain.exceptions.DuplicatedMemberException;
import com.wcc.platform.domain.exceptions.ErrorDetails;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import com.wcc.platform.domain.exceptions.InvalidMentorshipTypeException;
import com.wcc.platform.domain.exceptions.ResourceNotFoundException;
import com.wcc.platform.domain.platform.mentorship.TechnicalAreaProficiency;
import java.io.EOFException;
import java.time.Month;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

class GlobalExceptionHandlerTest {

  private static final String DETAILS = "Test description";
  private GlobalExceptionHandler globalExceptionHandler;
  private WebRequest webRequest;

  @BeforeEach
  void setUp() {
    globalExceptionHandler = new GlobalExceptionHandler();
    webRequest = mock(WebRequest.class);
    when(webRequest.getDescription(false)).thenReturn(DETAILS);
  }

  @Test
  void givenHandleDuplicatedRecordWhenHandleDuplicatedRecordThenConsiderConflict() {
    var exception = new DuplicatedMemberException("Error");

    var response = globalExceptionHandler.handleConflicts(exception, webRequest);

    var expectation = new ErrorDetails(CONFLICT.value(), "Record already exists: Error", DETAILS);
    assertEquals(CONFLICT, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given withdrawal is not allowed, when handling, then return CONFLICT with the message")
  void shouldReturnConflictWhenWithdrawNotAllowed() {
    var exception = new ApplicationWithdrawNotAllowedException("Cannot withdraw");

    var response = globalExceptionHandler.handleConflicts(exception, webRequest);

    var expectation = new ErrorDetails(CONFLICT.value(), "Cannot withdraw", DETAILS);
    assertEquals(CONFLICT, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given validation errors, when handling MethodArgumentNotValidException, then return NOT_ACCEPTABLE with error messages")
  void shouldReturnNotAcceptableForMethodArgumentNotValidException() {
    var bindingResult = mock(BindingResult.class);
    var fieldError1 = new FieldError("object", "email", "must not be blank");
    var fieldError2 = new FieldError("object", "name", "size must be between 1 and 100");
    when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError1, fieldError2));

    var exception = mock(MethodArgumentNotValidException.class);
    when(exception.getBindingResult()).thenReturn(bindingResult);

    var response =
        globalExceptionHandler.handleMethodArgumentNotValidException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            BAD_REQUEST.value(),
            "email: must not be blank, name: size must be between 1 and 100",
            DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  void shouldReturnForbiddenForAccessDeniedException() {
    var exception = new ForbiddenException("Error");

    var response = globalExceptionHandler.handleForbiddenException(exception, webRequest);

    var expectation = new ErrorDetails(FORBIDDEN.value(), "Error", DETAILS);
    assertEquals(FORBIDDEN, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given DataAccessException, when handling, then return CONFLICT with generic message"
          + " without database details")
  void shouldReturnConflictForDataAccessException() {
    var rootCause = new RuntimeException("duplicate key value violates unique constraint");
    var exception =
        new DuplicateKeyException("PreparedStatementCallback; SQL [INSERT...]", rootCause);

    var response = globalExceptionHandler.handleConflicts(exception, webRequest);

    var expectation =
        new ErrorDetails(CONFLICT.value(), "The request conflicts with existing data", DETAILS);
    assertEquals(CONFLICT, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given InvalidMentorshipTypeException, when handling, then return BAD_REQUEST")
  void shouldReturnBadRequestForInvalidMentorshipTypeException() {
    var exception = new InvalidMentorshipTypeException("Cycle type mismatch");

    var response = globalExceptionHandler.handleBadRequest(exception, webRequest);

    var expectation = new ErrorDetails(BAD_REQUEST.value(), "Cycle type mismatch", DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given malformed JSON with unknown field, "
          + "when handling, then return BAD_REQUEST with field context")
  void shouldReturnBadRequestForHttpMessageNotReadableException() {
    var invalidJson =
        """
        {
          "name": "BACKEND",
          "proficiencyLevel": "BEGINNER"
        }
        """;
    var cause =
        assertThrows(
            com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException.class,
            () -> new ObjectMapper().readValue(invalidJson, TechnicalAreaProficiency.class));
    var exception =
        new HttpMessageNotReadableException(
            "JSON parse error", cause, new MockHttpInputMessage(invalidJson.getBytes()));

    var response =
        globalExceptionHandler.handleHttpMessageNotReadableException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            BAD_REQUEST.value(),
            "Unrecognized field 'name' at 'name'. "
                + "Allowed fields: proficiencyLevel, technicalArea",
            DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given malformed JSON with invalid enum value, "
          + "when handling, then return BAD_REQUEST with fallback message")
  void shouldReturnBadRequestWithFallbackMessageForInvalidEnumValue() {
    var invalidJson =
        """
        {
          "technicalArea": "NOT_A_REAL_AREA",
          "proficiencyLevel": "BEGINNER"
        }
        """;
    var cause =
        assertThrows(
            InvalidFormatException.class,
            () -> new ObjectMapper().readValue(invalidJson, TechnicalAreaProficiency.class));
    var exception =
        new HttpMessageNotReadableException(
            "JSON parse error", cause, new MockHttpInputMessage(invalidJson.getBytes()));

    var response =
        globalExceptionHandler.handleHttpMessageNotReadableException(exception, webRequest);

    var expectation = new ErrorDetails(BAD_REQUEST.value(), cause.getMessage(), DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given ResourceNotFoundException, when handling, then return NOT_FOUND with error message")
  void shouldReturnNotFoundForResourceNotFoundException() {
    var exception =
        new ResourceNotFoundException("Resource not found");

    var response = globalExceptionHandler.handleNotFoundException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            NOT_FOUND.value(), "Resource not found", DETAILS);
    assertEquals(NOT_FOUND, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given MaxUploadSizeExceededException, when handling, then return PAYLOAD_TOO_LARGE with size error message")
  void shouldReturnPayloadTooLargeForMaxUploadSizeExceededException() {
    var exception = new MaxUploadSizeExceededException(2_000_000);

    var response = globalExceptionHandler.handleMultipartException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            PAYLOAD_TOO_LARGE.value(),
            "Uploaded file exceeds the maximum allowed upload limit of 50MB",
            DETAILS);
    assertEquals(PAYLOAD_TOO_LARGE, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given the client drops the connection mid-upload, "
          + "when handling the multipart error, "
          + "then return BAD_REQUEST asking to retry instead of a size error")
  void shouldReturnBadRequestWhenClientAbortsUpload() {
    var exception =
        new MultipartException(
            "Failed to parse multipart servlet request",
            new IllegalStateException("Processing failed", new EOFException()));

    var response = globalExceptionHandler.handleMultipartException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            BAD_REQUEST.value(),
            "The upload was interrupted before the file was fully received. Please try again.",
            DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given a nested file size limit cause, "
          + "when handling the multipart error, "
          + "then return PAYLOAD_TOO_LARGE")
  void shouldReturnPayloadTooLargeForNestedSizeLimitCause() {
    var exception =
        new MultipartException(
            "Failed to parse multipart servlet request",
            new IllegalStateException("The field file exceeds its maximum permitted size limit"));

    var response = globalExceptionHandler.handleMultipartException(exception, webRequest);

    assertEquals(PAYLOAD_TOO_LARGE, response.getStatusCode());
  }

  @Test
  @DisplayName(
      "Given generic MultipartException, when handling, then return BAD_REQUEST with message")
  void shouldReturnBadRequestForGenericMultipartException() {
    var exception = new MultipartException("Failed to parse");

    var response = globalExceptionHandler.handleMultipartException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            BAD_REQUEST.value(),
            "Failed to process multipart upload request: Failed to parse",
            DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given MissingServletRequestPartException, when handling, then return BAD_REQUEST with part message")
  void shouldReturnBadRequestForMissingServletRequestPartException() {
    var exception =
        new MissingServletRequestPartException("file");

    var response =
        globalExceptionHandler.handleMissingServletRequestPartException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            BAD_REQUEST.value(),
            "Required part 'file' is not present. Please select a file to upload.",
            DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }

  @Test
  @DisplayName(
      "Given malformed JSON with invalid mentorship cycle month, "
          + "when handling, then return the cycle month validation message")
  void shouldReturnCycleMonthValidationMessageForInvalidMonth() {
    record CycleRequest(Month cycleMonth) {}

    var invalidJson = "{\"cycleMonth\":\"JANUAR\"}";
    var cause =
        assertThrows(
            InvalidFormatException.class,
            () -> new ObjectMapper().readValue(invalidJson, CycleRequest.class));
    var exception =
        new HttpMessageNotReadableException(
            "JSON parse error", cause, new MockHttpInputMessage(invalidJson.getBytes()));

    var response =
        globalExceptionHandler.handleHttpMessageNotReadableException(exception, webRequest);

    var expectation =
        new ErrorDetails(
            BAD_REQUEST.value(), "Cycle month must be between February and November", DETAILS);
    assertEquals(BAD_REQUEST, response.getStatusCode());
    assertEquals(expectation, response.getBody());
  }
}
