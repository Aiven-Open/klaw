package io.aiven.klaw.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;

public class CustomJwtDecoderTest {

  private static final String ISSUER = "https://keycloak.example.com/auth/realms/klaw";
  private static final String CLIENT_ID = "klaw-client";
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static RSAKey signingKey;
  private static RSAKey otherKey;
  private static ECKey ecSigningKey;

  private ClientRegistration registration;
  private CustomJwtDecoder customJwtDecoder;

  @BeforeAll
  static void generateKeys() throws Exception {
    signingKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
    otherKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
    ecSigningKey = new ECKeyGenerator(Curve.P_256).keyID("kid-ec").generate();
  }

  @BeforeEach
  public void setUp() {
    registration = clientRegistration("https://keycloak.example.com/certs");
    customJwtDecoder =
        new CustomJwtDecoder(
            new ImmutableJWKSet<>(
                new JWKSet(List.of(signingKey.toPublicJWK(), ecSigningKey.toPublicJWK()))),
            CustomJwtDecoder.defaultValidator(registration));
  }

  @Test
  public void decodeValidSignedToken() throws Exception {
    Jwt jwt = customJwtDecoder.decode(sign(json(validClaims()), signingKey));

    assertThat(jwt.getSubject()).isEqualTo("jane");
    assertThat(jwt.getClaims()).containsEntry("name", "Jane Doe");
    assertThat(jwt.getExpiresAt()).isAfter(Instant.now());
    assertThat(jwt.getIssuedAt()).isBeforeOrEqualTo(Instant.now());
  }

  @Test
  public void decodeTokenSignedWithOtherRsaAlgorithms() throws Exception {
    for (JWSAlgorithm alg : List.of(JWSAlgorithm.RS512, JWSAlgorithm.PS256)) {
      JWSObject jws =
          new JWSObject(
              new JWSHeader.Builder(alg).keyID(signingKey.getKeyID()).build(),
              new Payload(json(validClaims())));
      jws.sign(new RSASSASigner(signingKey));

      assertThat(customJwtDecoder.decode(jws.serialize()).getSubject()).isEqualTo("jane");
    }
  }

  @Test
  public void decodeTokenSignedWithEcKey() throws Exception {
    JWSObject jws =
        new JWSObject(
            new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(ecSigningKey.getKeyID()).build(),
            new Payload(json(validClaims())));
    jws.sign(new ECDSASigner(ecSigningKey));

    assertThat(customJwtDecoder.decode(jws.serialize()).getSubject()).isEqualTo("jane");
  }

  @Test
  public void factoryReusesDecoderPerClientRegistration() {
    CustomJwtDecoder.CustomJwtDecoderFactory factory =
        new CustomJwtDecoder.CustomJwtDecoderFactory();

    assertThat(factory.createDecoder(registration)).isSameAs(factory.createDecoder(registration));
  }

  @Test
  public void decodeSignedTokenWithDuplicateClaims() throws Exception {
    // Keycloak 10.x may emit duplicate claim names (KEYCLOAK-14309), the reason this decoder exists
    long now = Instant.now().getEpochSecond();
    String payload =
        """
        {"iss":"%s","aud":"%s","sub":"first","iat":%d,"exp":%d,"name":"Jane Doe","sub":"jane"}"""
            .formatted(ISSUER, CLIENT_ID, now, now + 300);

    Jwt jwt = customJwtDecoder.decode(sign(payload, signingKey));

    assertThat(jwt.getSubject()).isEqualTo("jane");
  }

  @Test
  public void rejectsTokenSignedWithUnknownKey() throws Exception {
    String forged = sign(json(validClaims()), otherKey);

    assertThatThrownBy(() -> customJwtDecoder.decode(forged))
        .isInstanceOf(BadJwtException.class)
        .hasMessageContaining("Invalid signature");
  }

  @Test
  public void rejectsUnsignedToken() throws Exception {
    String unsigned = new PlainJWT(JWTClaimsSet.parse(validClaims())).serialize();

    assertThatThrownBy(() -> customJwtDecoder.decode(unsigned))
        .isInstanceOf(BadJwtException.class)
        .hasMessageContaining("only signed JWTs are accepted");
  }

  @Test
  public void rejectsTokenWithTamperedPayload() throws Exception {
    String[] parts = sign(json(validClaims()), signingKey).split("\\.");
    Map<String, Object> tampered = validClaims();
    tampered.put("sub", "superadmin");
    String token = parts[0] + "." + Base64URL.encode(json(tampered)) + "." + parts[2];

    assertThatThrownBy(() -> customJwtDecoder.decode(token))
        .isInstanceOf(BadJwtException.class)
        .hasMessageContaining("Invalid signature");
  }

  @Test
  public void rejectsHmacTokenUsingPublicKeyAsSecret() throws Exception {
    // algorithm confusion: HS256 signed with the RSA public key bytes
    byte[] secret = signingKey.toPublicJWK().toRSAPublicKey().getEncoded();
    JWSObject jws =
        new JWSObject(
            new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("kid-1").build(),
            new Payload(json(validClaims())));
    jws.sign(new MACSigner(secret));

    assertThatThrownBy(() -> customJwtDecoder.decode(jws.serialize()))
        .isInstanceOf(BadJwtException.class)
        .hasMessageContaining("no matching key");
  }

  @Test
  public void rejectsExpiredToken() throws Exception {
    Map<String, Object> claims = validClaims();
    Instant past = Instant.now().minus(1, ChronoUnit.HOURS);
    claims.put("iat", past.minus(5, ChronoUnit.MINUTES).getEpochSecond());
    claims.put("exp", past.getEpochSecond());

    assertThatThrownBy(() -> customJwtDecoder.decode(sign(json(claims), signingKey)))
        .isInstanceOf(JwtValidationException.class)
        .hasMessageContaining("expired");
  }

  @Test
  public void rejectsTokenWithWrongIssuer() throws Exception {
    Map<String, Object> claims = validClaims();
    claims.put("iss", "https://attacker.example.com/realms/klaw");

    assertThatThrownBy(() -> customJwtDecoder.decode(sign(json(claims), signingKey)))
        .isInstanceOf(JwtValidationException.class)
        .hasMessageContaining("iss");
  }

  @Test
  public void rejectsTokenWithWrongAudience() throws Exception {
    Map<String, Object> claims = validClaims();
    claims.put("aud", "some-other-client");

    assertThatThrownBy(() -> customJwtDecoder.decode(sign(json(claims), signingKey)))
        .isInstanceOf(JwtValidationException.class)
        .hasMessageContaining("aud");
  }

  @Test
  public void rejectsMalformedToken() {
    assertThatThrownBy(() -> customJwtDecoder.decode("not-a-jwt"))
        .isInstanceOf(BadJwtException.class);
  }

  @Test
  public void factoryRequiresJwkSetUri() {
    ClientRegistration noJwks = clientRegistration(null);

    assertThatThrownBy(() -> new CustomJwtDecoder.CustomJwtDecoderFactory().createDecoder(noJwks))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("JwkSet URI");
  }

  @Test
  public void toJSONObject() {
    Payload payload = new Payload(getPayLoad());
    Map<String, Object> jsonMap = customJwtDecoder.toJSONObject(payload);
    assertThat(jsonMap.size()).isEqualTo(13); // ignores duplicates
  }

  private static ClientRegistration clientRegistration(String jwkSetUri) {
    return ClientRegistration.withRegistrationId("keycloak")
        .clientId(CLIENT_ID)
        .clientSecret("secret")
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
        .scope("openid")
        .authorizationUri(ISSUER + "/protocol/openid-connect/auth")
        .tokenUri(ISSUER + "/protocol/openid-connect/token")
        .jwkSetUri(jwkSetUri)
        .issuerUri(ISSUER)
        .build();
  }

  private static Map<String, Object> validClaims() {
    Instant now = Instant.now();
    Map<String, Object> claims = new LinkedHashMap<>();
    claims.put("iss", ISSUER);
    claims.put("aud", CLIENT_ID);
    claims.put("sub", "jane");
    claims.put("name", "Jane Doe");
    claims.put("iat", now.getEpochSecond());
    claims.put("exp", now.plus(5, ChronoUnit.MINUTES).getEpochSecond());
    return claims;
  }

  private static String json(Map<String, Object> claims) throws Exception {
    return MAPPER.writeValueAsString(claims);
  }

  private static String sign(String payloadJson, RSAKey key) throws Exception {
    JWSObject jws =
        new JWSObject(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
            new Payload(payloadJson));
    jws.sign(new RSASSASigner(key));
    return jws.serialize();
  }

  // number of keys 14, with duplicate key (sub)
  private String getPayLoad() {
    return """
            {
              "exp": 1675788223,
              "iat": 1675787923,
              "auth_time": 1675787563,
              "jti": "c07d2db2f",
              "iss": "https://login.test.com/auth/realms/appid-123",
              "aud": "dbb-dev",
              "sub": "abcdefgh:test@test.com",
              "typ": "ID",
              "azp": "dbb-dev",
              "nonce": "fgdjkshfs",
              "session_state": "fds567534g78346",
              "acr": "0",
              "sub": "test@test.com",
              "groups": [
                "GRP-AuthUser",
                "GRP-admin"
              ]
            }""";
  }
}
