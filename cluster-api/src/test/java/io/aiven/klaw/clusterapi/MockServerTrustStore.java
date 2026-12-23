package io.aiven.klaw.clusterapi;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Builds a truststore containing the MockServer certificate authority so integration tests can call
 * MockServer over HTTPS with certificate and hostname verification enabled.
 */
public final class MockServerTrustStore {

  private static final String CA_RESOURCE =
      "org/mockserver/socket/CertificateAuthorityCertificate.pem";
  private static final String PASSWORD = "mockserver";
  private static final String CERTIFICATE_TYPE_X509 = "X.509";
  private static final String KEYSTORE_TYPE_PKCS12 = "PKCS12";
  private static final String TRUST_STORE_PROPERTY = "klaw.ssl.outbound.trust-store";
  private static Path trustStorePath;

  private MockServerTrustStore() {}

  public static void register(DynamicPropertyRegistry registry) {
    registry.add(TRUST_STORE_PROPERTY, () -> path().toString());
    registry.add(TRUST_STORE_PROPERTY + "-password", () -> PASSWORD);
    registry.add(TRUST_STORE_PROPERTY + "-type", () -> KEYSTORE_TYPE_PKCS12);
  }

  private static synchronized Path path() {
    if (trustStorePath == null) {
      try (InputStream ca =
          MockServerTrustStore.class.getClassLoader().getResourceAsStream(CA_RESOURCE)) {
        if (ca == null) {
          throw new IllegalStateException("MockServer CA certificate not found: " + CA_RESOURCE);
        }
        Certificate certificate =
            CertificateFactory.getInstance(CERTIFICATE_TYPE_X509).generateCertificate(ca);
        KeyStore store = KeyStore.getInstance(KEYSTORE_TYPE_PKCS12);
        store.load(null, null);
        store.setCertificateEntry("mockserver-ca", certificate);
        Path path = Files.createTempFile("mockserver-truststore", ".p12");
        path.toFile().deleteOnExit();
        try (OutputStream out = Files.newOutputStream(path)) {
          store.store(out, PASSWORD.toCharArray());
        }
        trustStorePath = path;
      } catch (Exception e) {
        throw new IllegalStateException("Could not create MockServer truststore", e);
      }
    }
    return trustStorePath;
  }
}
