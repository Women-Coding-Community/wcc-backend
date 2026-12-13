package com.wcc.platform.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@WebMvcTest(ApiKeyFilter.class)
class ApiKeyFilterTest {

  private static final List<String> ALLOWED_ORIGINS = List.of("http://localhost:3001");

  @MockitoBean private FilterChain filterChain;

  @Test
  void shouldAllowRequestWhenSecurityDisabled() throws Exception {
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ApiKeyFilter apiKeyFilter = createFilter(false, objectMapper);

    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");

    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(filterChain).doFilter(request, response);
    verifyNoInteractions(response);
  }

  @Test
  void shouldAllowRequestWhenApiKeyMatches() throws Exception {
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ApiKeyFilter apiKeyFilter = createFilter(true, objectMapper);

    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");
    when(request.getHeader("X-API-KEY")).thenReturn("test-api-key");

    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(filterChain).doFilter(request, response);
    verifyNoInteractions(response);
  }

  @Test
  @DisplayName("Given valid api_key in query string, when filtering, then allow request")
  void shouldAllowRequestWhenApiKeyInQueryParamMatches() throws Exception {
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ApiKeyFilter apiKeyFilter = createFilter(true, objectMapper);

    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");
    when(request.getHeader("X-API-KEY")).thenReturn(null);
    when(request.getQueryString()).thenReturn("other=123&api_key=test-api-key");

    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(filterChain).doFilter(request, response);
    verifyNoInteractions(response);
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldRejectRequestWhenApiKeyDoesNotMatch() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ServletOutputStream servletOutputStream = mock(ServletOutputStream.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");
    when(request.getHeader("X-API-KEY")).thenReturn("invalid-api-key");
    when(response.getOutputStream()).thenReturn(servletOutputStream);

    ApiKeyFilter apiKeyFilter = createFilter(true, objectMapper);
    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    verify(response).setContentType("application/json");
    verify(response).setCharacterEncoding("UTF-8");

    ArgumentCaptor<Map<String, String>> mapCaptor = ArgumentCaptor.forClass(Map.class);
    verify(objectMapper).writeValue(eq(servletOutputStream), mapCaptor.capture());

    Map<String, String> actualMap = mapCaptor.getValue();
    assertThat(actualMap).containsEntry("error", "Unauthorized")
        .containsEntry("message", "Invalid API Key");

    verifyNoInteractions(filterChain);
  }

  @Test
  @SuppressWarnings("unchecked")
  void shouldRejectRequestWhenApiKeyIsMissing() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ServletOutputStream servletOutputStream = mock(ServletOutputStream.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");
    when(request.getHeader("X-API-KEY")).thenReturn(null);
    when(response.getOutputStream()).thenReturn(servletOutputStream);

    var apiKeyFilter = createFilter(true, objectMapper);
    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    verify(response).setContentType("application/json");
    verify(response).setCharacterEncoding("UTF-8");

    ArgumentCaptor<Map<String, String>> mapCaptor = ArgumentCaptor.forClass(Map.class);
    verify(objectMapper).writeValue(eq(servletOutputStream), mapCaptor.capture());

    Map<String, String> actualMap = mapCaptor.getValue();
    assertThat(actualMap).containsEntry("error", "Unauthorized")
        .containsEntry("message", "Invalid API Key");

    verifyNoInteractions(filterChain);
  }

  @Test
  void shouldAllowRequestForNonProtectedUri() throws Exception {
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ApiKeyFilter apiKeyFilter = createFilter(true, objectMapper);

    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);

    when(request.getRequestURI()).thenReturn("/public/test");

    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(filterChain).doFilter(request, response);
    verifyNoInteractions(response);
  }

  @Test
  @DisplayName("Given OPTIONS request, when filtering, then allow without API key")
  void shouldAllowOptionsPreflightRequest() throws Exception {
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ApiKeyFilter apiKeyFilter = createFilter(true, objectMapper);

    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);

    when(request.getMethod()).thenReturn("OPTIONS");
    when(request.getRequestURI()).thenReturn("/api/platform/v1/resources/member-profile-picture");

    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(filterChain).doFilter(request, response);
    verifyNoInteractions(response);
  }

  @Test
  @DisplayName("Given allowed Origin, when API key is missing, then attach CORS headers to response")
  void shouldAttachCorsHeadersWhenUnauthorizedWithAllowedOrigin() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ServletOutputStream servletOutputStream = mock(ServletOutputStream.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");
    when(request.getHeader("X-API-KEY")).thenReturn(null);
    when(request.getHeader("Origin")).thenReturn("http://localhost:3001");
    when(response.getOutputStream()).thenReturn(servletOutputStream);

    var apiKeyFilter = createFilter(true, objectMapper);
    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(response).setHeader("Access-Control-Allow-Origin", "http://localhost:3001");
    verify(response).setHeader("Vary", "Origin");
    verify(response).setHeader("Access-Control-Allow-Credentials", "true");
    verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
  }

  @Test
  @DisplayName("Given untrusted Origin, when API key is missing, then omit CORS headers")
  void shouldNotAttachCorsHeadersWhenUnauthorizedWithUntrustedOrigin() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ServletOutputStream servletOutputStream = mock(ServletOutputStream.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");
    when(request.getHeader("X-API-KEY")).thenReturn(null);
    when(request.getHeader("Origin")).thenReturn("https://attacker.example");
    when(response.getOutputStream()).thenReturn(servletOutputStream);

    var apiKeyFilter = createFilter(true, objectMapper);
    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(response, never()).setHeader(anyString(), anyString());
    verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
  }

  @Test
  @DisplayName("Given malformed api_key encoding, when filtering, then reject with unauthorized")
  void shouldRejectRequestWhenApiKeyQueryParamIsMalformed() throws Exception {
    HttpServletRequest request = mock(HttpServletRequest.class);
    HttpServletResponse response = mock(HttpServletResponse.class);
    ObjectMapper objectMapper = mock(ObjectMapper.class);
    ServletOutputStream servletOutputStream = mock(ServletOutputStream.class);

    when(request.getRequestURI()).thenReturn("/api/cms/v1/test");
    when(request.getHeader("X-API-KEY")).thenReturn(null);
    when(request.getQueryString()).thenReturn("api_key=%zz");
    when(response.getOutputStream()).thenReturn(servletOutputStream);

    var apiKeyFilter = createFilter(true, objectMapper);
    apiKeyFilter.doFilterInternal(request, response, filterChain);

    verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    verifyNoInteractions(filterChain);
  }

  private ApiKeyFilter createFilter(
      final boolean securityEnabled, final ObjectMapper objectMapper) {
    return new ApiKeyFilter(securityEnabled, "test-api-key", ALLOWED_ORIGINS, objectMapper);
  }

  @Configuration
  static class TestConfig {
    @Bean
    public ApiKeyFilter apiKeyFilter(
        final @Value("${security.enabled:false}") boolean securityEnabled,
        final @Value("${security.api.key:test-api-key}") String apiKey,
        final @Value("${app.cors.allowed-origins:http://localhost:3001}")
            List<String> allowedOrigins,
        final ObjectMapper objectMapper) {
      return new ApiKeyFilter(securityEnabled, apiKey, allowedOrigins, objectMapper);
    }
  }
}
