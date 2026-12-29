package io.aiven.klaw.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.factories.DefaultJWSVerifierFactory;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.jwt.SignedJWT;
import java.net.MalformedURLException;
import java.net.URI;
import java.security.Key;
import java.text.ParseException;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.util.StringUtils;

/*
Below class is only applicable for keycloak provider with legacy version (10.x)
Known issue in keycloak https://issues.redhat.com/browse/KEYCLOAK-14309
If token contains duplicate keys, json parser in spring framework fails. Hence custom json parser
is applied here below for the claims. The token signature is still verified against the
provider's JWK set, and the standard OIDC ID token validations (iss, aud, azp, exp, iat) are
applied, equivalent to Spring's default OidcIdTokenDecoderFactory.
*/
@Slf4j
class CustomJwtDecoder implements JwtDecoder {

  public static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

  // Asymmetric signature algorithms Keycloak can be configured with. HMAC and "none" are never
  // accepted, which also rules out algorithm confusion with the public JWKS keys.
  static final Set<JWSAlgorithm> ACCEPTED_JWS_ALGORITHMS;

  static {
    Set<JWSAlgorithm> algorithms = new HashSet<>(JWSAlgorithm.Family.RSA);
    algorithms.addAll(JWSAlgorithm.Family.EC);
    ACCEPTED_JWS_ALGORITHMS = Collections.unmodifiableSet(algorithms);
  }

  // Nimbus defaults to 500 ms, too short for a busy identity provider
  static final int JWKS_HTTP_TIMEOUT_MS = 5000;

  private final JWSVerificationKeySelector<SecurityContext> keySelector;
  private final OAuth2TokenValidator<Jwt> validator;
  private final DefaultJWSVerifierFactory verifierFactory = new DefaultJWSVerifierFactory();

  static class CustomJwtDecoderFactory implements JwtDecoderFactory<ClientRegistration> {
    // Spring calls createDecoder on every login; reuse decoders so the JWK set cache is kept
    private final Map<String, JwtDecoder> decoders = new ConcurrentHashMap<>();

    public JwtDecoder createDecoder(ClientRegistration reg) {
      return decoders.computeIfAbsent(reg.getRegistrationId(), id -> buildDecoder(reg));
    }

    private static JwtDecoder buildDecoder(ClientRegistration reg) {
      String jwkSetUri = reg.getProviderDetails().getJwkSetUri();
      if (!StringUtils.hasText(jwkSetUri)) {
        throw new IllegalStateException(
            "Failed to find a Signature Verifier for Client Registration: '"
                + reg.getRegistrationId()
                + "'. Check to ensure you have configured the JwkSet URI.");
      }
      try {
        JWKSource<SecurityContext> jwkSource =
            JWKSourceBuilder.create(
                    URI.create(jwkSetUri).toURL(),
                    new DefaultResourceRetriever(
                        JWKS_HTTP_TIMEOUT_MS,
                        JWKS_HTTP_TIMEOUT_MS,
                        JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT))
                .build();
        return new CustomJwtDecoder(jwkSource, defaultValidator(reg));
      } catch (MalformedURLException e) {
        throw new IllegalStateException("Invalid JwkSet URI: " + jwkSetUri, e);
      }
    }
  }

  static OAuth2TokenValidator<Jwt> defaultValidator(ClientRegistration reg) {
    return new DelegatingOAuth2TokenValidator<>(
        new JwtTimestampValidator(), new OidcIdTokenValidator(reg));
  }

  CustomJwtDecoder(JWKSource<SecurityContext> jwkSource, OAuth2TokenValidator<Jwt> validator) {
    this.keySelector = new JWSVerificationKeySelector<>(ACCEPTED_JWS_ALGORITHMS, jwkSource);
    this.validator = validator;
  }

  @Override
  public Jwt decode(String token) throws JwtException {
    JWT parsedJwt;
    try {
      parsedJwt = JWTParser.parse(token);
    } catch (ParseException e) {
      log.error("Token parsing exception : ", e);
      throw new BadJwtException("There is a problem parsing the JWT: " + e.getMessage(), e);
    }
    if (!(parsedJwt instanceof SignedJWT signedJwt)) {
      throw new BadJwtException("Unsupported JWT type, only signed JWTs are accepted");
    }
    verifySignature(signedJwt);
    Jwt jwt = createJwt(token, signedJwt);
    OAuth2TokenValidatorResult result = validator.validate(jwt);
    if (result.hasErrors()) {
      throw new JwtValidationException(
          "Invalid JWT: " + result.getErrors().iterator().next().getDescription(),
          result.getErrors());
    }
    return jwt;
  }

  private void verifySignature(SignedJWT signedJwt) {
    JWSHeader header = signedJwt.getHeader();
    List<? extends Key> candidateKeys;
    try {
      candidateKeys = keySelector.selectJWSKeys(header, null);
    } catch (Exception e) {
      throw new JwtException("Failed to retrieve keys to verify the JWT: " + e.getMessage(), e);
    }
    if (candidateKeys.isEmpty()) {
      throw new BadJwtException(
          "Signed JWT rejected: no matching key found for algorithm " + header.getAlgorithm());
    }
    for (Key key : candidateKeys) {
      try {
        JWSVerifier verifier = verifierFactory.createJWSVerifier(header, key);
        if (signedJwt.verify(verifier)) {
          return;
        }
      } catch (JOSEException e) {
        log.debug("Key could not verify JWT signature", e);
      }
    }
    throw new BadJwtException("Signed JWT rejected: Invalid signature");
  }

  private Jwt createJwt(String token, SignedJWT parsedJwt) {
    try {
      Map<String, Object> headers = new LinkedHashMap<>(parsedJwt.getHeader().toJSONObject());
      Map<String, Object> claimsMap = new HashMap<>();
      Map<String, Object> claims = getJWTClaimsSet(parsedJwt).getClaims();

      for (Map.Entry<String, Object> claim : claims.entrySet()) {
        Object value = claim.getValue();
        // exp, iat and nbf are parsed as Date, Spring expects Instant
        if (value instanceof Date date) {
          value = date.toInstant();
        }
        claimsMap.put(claim.getKey(), value);
      }
      return Jwt.withTokenValue(token)
          .headers(h -> h.putAll(headers))
          .claims(c -> c.putAll(claimsMap))
          .build();
    } catch (Exception ex) {
      log.error("Exception while creating JWT : ", ex);
      if (ex instanceof ParseException || ex.getCause() instanceof ParseException) {
        throw new BadJwtException("There is a problem parsing the JWT: " + ex.getMessage(), ex);
      } else {
        throw new BadJwtException("There is a problem decoding the JWT: " + ex.getMessage(), ex);
      }
    }
  }

  public JWTClaimsSet getJWTClaimsSet(JWT parsedJwt) throws ParseException {
    Payload payload = new Payload(parsedJwt.getParsedParts()[1]);
    Map<String, Object> json = toJSONObject(payload);
    if (json == null) {
      log.error("Payload of JWS object is not a valid JSON object");
      throw new ParseException("Payload of JWS object is not a valid JSON object", 0);
    } else {
      return JWTClaimsSet.parse(json);
    }
  }

  public Map<String, Object> toJSONObject(Payload payload) {
    String payloadStr = payload.toString();
    if (payloadStr == null) {
      return null;
    } else {
      try {
        return OBJECT_MAPPER.readValue(payloadStr, new TypeReference<>() {});
      } catch (JsonProcessingException ex) {
        log.error("Exception while transforming payload to json object ", ex);
        return null;
      }
    }
  }
}
