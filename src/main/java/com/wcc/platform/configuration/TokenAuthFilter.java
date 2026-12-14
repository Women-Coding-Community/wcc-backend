package com.wcc.platform.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.exceptions.ErrorDetails;
import com.wcc.platform.domain.auth.UserAccount.User;
import com.wcc.platform.service.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * TokenAuthFilter is a Spring Security filter responsible for processing authentication based on a
 * Bearer token. It intercepts each HTTP request, checks for the presence of a valid Authorization
 * header, and delegates token authentication to the AuthService.
 *
 * <p>The filter only processes requests that have the Authorization header starting with "Bearer ".
 *
 * <p>Methods: - doFilterInternal: Handles the filtering logic for token-based authentication. It
 * validates the token and sets the authentication in the SecurityContext if the token is valid.
 */
@Component
@ConditionalOnBean(AuthService.class)
public class TokenAuthFilter extends OncePerRequestFilter {

  private static final String AUTHORIZATION = "Authorization";
  private static final String BEARER = "Bearer ";
  private static final int AUTH_TOKEN_START = 7;
  private static final String EXPIRED_MESSAGE = "Session expired. Please log in again.";
  private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
  private static final List<String> PUBLIC_PATH_PREFIXES =
      List.of("/api/auth/", "/api/cms/", "/actuator/", "/v3/api-docs", "/swagger-ui");
  private final AuthService authService;

  public TokenAuthFilter(final AuthService authService) {
    super();
    this.authService = authService;
  }

  /**
   * Processes incoming HTTP requests to handle authentication based on a Bearer token provided in
   * the Authorization header. If a valid token is found and successfully authenticated, an
   * authentication object is created and stored in the SecurityContext. Delegates the request to
   * the next filter in the filter chain after processing.
   *
   * @param request the {@link HttpServletRequest} object containing the client request
   * @param response the {@link HttpServletResponse} object for sending the server response
   * @param filterChain the {@link FilterChain} object allowing the next filter to be invoked
   * @throws ServletException if an error occurs during request processing
   * @throws IOException if an I/O error occurs during request or response handling
   */
  @Override
  protected void doFilterInternal(
      final HttpServletRequest request,
      final HttpServletResponse response,
      final FilterChain filterChain)
      throws ServletException, IOException {

    final String authHeader = request.getHeader(AUTHORIZATION);
    if (StringUtils.hasText(authHeader) && authHeader.startsWith(BEARER)) {
      final String token = extractToken(authHeader);
      final Optional<User> userOpt = authService.authenticateByTokenWithMember(token);
      if (userOpt.isPresent()) {
        final UserAccount.User user = userOpt.get();

        final var authorities = List.of(new SimpleGrantedAuthority(user.getPrimaryRole().name()));
        final UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken(user, null, authorities);

        SecurityContextHolder.getContext().setAuthentication(authentication);
      } else {
        final Optional<UserAccount> userAccount = authService.authenticateByToken(token);
        if (userAccount.isPresent()) {
          final UserAccount account = userAccount.get();
          final var authorities =
              account.getRoles() == null
                  ? List.<SimpleGrantedAuthority>of()
                  : account.getRoles().stream()
                      .map(role -> new SimpleGrantedAuthority(role.name()))
                      .toList();
          final UsernamePasswordAuthenticationToken authentication =
              new UsernamePasswordAuthenticationToken(
                  new UserAccount.User(account, null), null, authorities);
          SecurityContextHolder.getContext().setAuthentication(authentication);
        } else if (!isPublicPath(request) && rejectIfExpired(token, response)) {
          return;
        }
      }
    }
    filterChain.doFilter(request, response);
  }

  /**
   * Strips the Bearer prefix, including any duplicated prefixes, from the Authorization header.
   *
   * @param authHeader the Authorization header value starting with "Bearer "
   * @return the raw token value
   */
  private static String extractToken(final String authHeader) {
    String token = authHeader.substring(AUTH_TOKEN_START).trim();
    while (token.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
      token = token.substring(AUTH_TOKEN_START).trim();
    }
    return token;
  }

  /**
   * Checks whether the request targets a publicly accessible endpoint. Stale Bearer tokens on these
   * paths must not block the request, so the session-expired response is skipped for them.
   *
   * @param request the incoming {@link HttpServletRequest}
   * @return {@code true} if the request URI starts with one of the public path prefixes
   */
  private static boolean isPublicPath(final HttpServletRequest request) {
    final String uri = request.getRequestURI();
    return uri != null && PUBLIC_PATH_PREFIXES.stream().anyMatch(uri::startsWith);
  }

  /**
   * Writes a 401 JSON response telling the client that its Bearer token has expired, when the token
   * is known but expired.
   *
   * @param token the Bearer token presented by the client
   * @param response the {@link HttpServletResponse} to write to
   * @return {@code true} if the session-expired response was written, {@code false} otherwise
   * @throws IOException if the response body cannot be written
   */
  private boolean rejectIfExpired(final String token, final HttpServletResponse response)
      throws IOException {
    if (!authService.isExpiredToken(token)) {
      return false;
    }
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setContentType("application/json");
    response.setCharacterEncoding("UTF-8");
    response
        .getWriter()
        .write(
            OBJECT_MAPPER.writeValueAsString(
                new ErrorDetails(HttpServletResponse.SC_UNAUTHORIZED, EXPIRED_MESSAGE, null)));
    return true;
  }
}
