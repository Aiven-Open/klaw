package io.aiven.klaw.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.aiven.klaw.error.KlawNotAuthorizedException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import javax.crypto.SecretKey;
import org.assertj.core.api.AbstractThrowableAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;

class JwtTokenUtilServiceTest {
  private final String app2appSecret = "dGhpcyBpcyBhIHNlY3JldCB0byBhY2Nlc3MgY2x1c3RlcmFwaQ==";
  private final byte[] decodedSecret = Base64.getDecoder().decode(app2appSecret);
  private final SecretKey hmacKey = Keys.hmacShaKeyFor(decodedSecret);
  JwtTokenUtilService jwtTokenUtilService;
  UserDetailsService userDetailsService;

  @BeforeEach
  public void setUp() {
    jwtTokenUtilService = new JwtTokenUtilService();
    userDetailsService = mock(UserDetailsService.class);
    ReflectionTestUtils.setField(jwtTokenUtilService, "app2AppSecret", app2appSecret);
    ReflectionTestUtils.setField(jwtTokenUtilService, "decodedSecret", decodedSecret);
    ReflectionTestUtils.setField(jwtTokenUtilService, "userDetailsService", userDetailsService);
  }

  @Test
  void getUsernameFromToken() {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .claim("name", "John Doe")
            .claim("Roles", "admin")
            .signWith(hmacKey)
            .compact();

    String actual = jwtTokenUtilService.getUsernameFromToken(token);

    assertThat(actual).isEqualTo(username);
  }

  @Test
  void validateToken() {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .expiration(
                Date.from(LocalDateTime.now().atZone(ZoneId.of("UTC")).plusDays(1).toInstant()))
            .claim("name", "John Doe")
            .claim("Roles", "admin")
            .signWith(hmacKey)
            .compact();

    Boolean actual = jwtTokenUtilService.validateToken(token);

    assertThat(actual).isTrue();
  }

  @Test
  void validateExpiredToken() {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .expiration(
                Date.from(LocalDateTime.now().atZone(ZoneId.of("UTC")).minusDays(1).toInstant()))
            .claim("name", "John Doe")
            .claim("Roles", "admin")
            .signWith(hmacKey)
            .compact();

    assertThatThrownBy(() -> jwtTokenUtilService.validateToken(token))
        .hasMessageContaining("JWT expired");
  }

  @Test
  void validateRoleToken() throws KlawNotAuthorizedException {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .expiration(
                Date.from(LocalDateTime.now().atZone(ZoneId.of("UTC")).plusDays(1).toInstant()))
            .claim("name", "John Doe")
            .claim("Roles", List.of("admin"))
            .signWith(hmacKey)
            .compact();
    UserDetails userDetails = mock(UserDetails.class);
    when(userDetailsService.loadUserByUsername(eq(username))).thenReturn(userDetails);
    jwtTokenUtilService.validateRole("Bearer " + token, "admin");
  }

  @Test
  void validateRoleTokenExpiredTokenExceptException() throws KlawNotAuthorizedException {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .expiration(
                Date.from(LocalDateTime.now().atZone(ZoneId.of("UTC")).minusDays(1).toInstant()))
            .claim("name", "John Doe")
            .claim("Roles", List.of("admin"))
            .signWith(hmacKey)
            .compact();
    UserDetails userDetails = mock(UserDetails.class);
    when(userDetailsService.loadUserByUsername(eq(username))).thenReturn(userDetails);
    assertThatThrownBy(() -> jwtTokenUtilService.validateRole("Bearer " + token, "admin"))
        .hasMessageContaining("JWT expired");
  }

  @Test
  void validateRoleTokenUserDoesNotExistExceptException() throws KlawNotAuthorizedException {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .expiration(
                Date.from(LocalDateTime.now().atZone(ZoneId.of("UTC")).minusDays(1).toInstant()))
            .claim("name", "John Doe")
            .claim("Roles", List.of("admin"))
            .signWith(hmacKey)
            .compact();
    when(userDetailsService.loadUserByUsername(eq(username))).thenReturn(null);
    assertThatThrownBy(() -> jwtTokenUtilService.validateRole("Bearer " + token, "admin"))
        .hasMessageContaining("JWT expired");
  }

  @Test
  void validateRoleTokenNoRolesExceptException() throws KlawNotAuthorizedException {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .expiration(
                Date.from(LocalDateTime.now().atZone(ZoneId.of("UTC")).plusDays(1).toInstant()))
            .claim("name", "John Doe")
            .claim("Roles", List.of())
            .signWith(hmacKey)
            .compact();
    UserDetails userDetails = mock(UserDetails.class);
    when(userDetailsService.loadUserByUsername(eq(username))).thenReturn(userDetails);
    assertThatThrownBy(() -> jwtTokenUtilService.validateRole("Bearer " + token, "admin"))
        .hasMessageContaining("UnAuthorized");
  }

  @Test
  void validateRoleTokenIncorrectRolesExceptException() throws KlawNotAuthorizedException {
    String username = "user123";
    String token =
        Jwts.builder()
            .subject(username)
            .expiration(
                Date.from(LocalDateTime.now().atZone(ZoneId.of("UTC")).plusDays(1).toInstant()))
            .claim("name", "John Doe")
            .claim("Roles", List.of("admin"))
            .signWith(hmacKey)
            .compact();
    UserDetails userDetails = mock(UserDetails.class);
    when(userDetailsService.loadUserByUsername(eq(username))).thenReturn(userDetails);
    assertThatThrownBy(() -> jwtTokenUtilService.validateRole("Bearer " + token, "user"))
        .hasMessageContaining("UnAuthorized");
  }

  @Test
  void afterPropertiesSet_PropertyNotConfigured() {
    ReflectionTestUtils.setField(jwtTokenUtilService, "app2AppSecret", "");

    AbstractThrowableAssert<?, ? extends Throwable> exception =
        assertThatThrownBy(() -> jwtTokenUtilService.afterPropertiesSet());
    exception.isInstanceOf(Exception.class);
    exception.hasMessage("Property not configured. klaw.core.app2app.base64.secret");
  }

  @Test
  void afterPropertiesSet_InvalidBase64Value() {
    ReflectionTestUtils.setField(jwtTokenUtilService, "app2AppSecret", "token");

    AbstractThrowableAssert<?, ? extends Throwable> exception =
        assertThatThrownBy(() -> jwtTokenUtilService.afterPropertiesSet());
    exception.isInstanceOf(Exception.class);
    exception.hasMessage("Invalid Base64 value configured. klaw.core.app2app.base64.secret");
  }
}
