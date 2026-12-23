package io.aiven.klaw.clusterapi.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.UnrecoverableKeyException;
import java.util.Collections;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

class SslContextConfigTest {

  private static final String KEYSTORE = "src/test/resources/selfsignedcerts/keystore.p12";
  private static final String TRUSTSTORE = "src/test/resources/selfsignedcerts/truststore.jks";
  private static final String PASSWORD = "klaw1234";

  private HttpsServer server;
  private String url;

  @BeforeEach
  void startServer() throws Exception {
    KeyStore keyStore = KeyStore.getInstance("PKCS12");
    try (InputStream in = Files.newInputStream(Path.of(KEYSTORE))) {
      keyStore.load(in, PASSWORD.toCharArray());
    }
    KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    kmf.init(keyStore, PASSWORD.toCharArray());
    SSLContext serverContext = SSLContext.getInstance("TLS");
    serverContext.init(kmf.getKeyManagers(), null, null);

    server = HttpsServer.create(new InetSocketAddress(0), 0);
    server.setHttpsConfigurator(new HttpsConfigurator(serverContext));
    server.createContext(
        "/",
        exchange -> {
          byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    url = "https://localhost:" + server.getAddress().getPort() + "/";
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  private SslContextConfig config(String trustStore, boolean insecure) {
    return config(KEYSTORE, trustStore, insecure);
  }

  private SslContextConfig config(String keyStore, String trustStore, boolean insecure) {
    SslContextConfig config = new SslContextConfig();
    ReflectionTestUtils.setField(config, "keyStore", keyStore);
    ReflectionTestUtils.setField(config, "keyPwd", "null");
    ReflectionTestUtils.setField(config, "keyStorePwd", PASSWORD);
    ReflectionTestUtils.setField(config, "keyStoreType", "PKCS12");
    ReflectionTestUtils.setField(config, "trustStore", trustStore);
    ReflectionTestUtils.setField(config, "trustStorePwd", PASSWORD);
    ReflectionTestUtils.setField(config, "trustStoreType", "JKS");
    ReflectionTestUtils.setField(config, "serverTrustStore", "null");
    ReflectionTestUtils.setField(config, "serverTrustStorePwd", "null");
    ReflectionTestUtils.setField(config, "serverTrustStoreType", "JKS");
    ReflectionTestUtils.setField(config, "insecureSkipVerification", insecure);
    return config;
  }

  @Test
  void rejectsUntrustedCertificateWhenNoTrustStoreConfigured() throws Exception {
    HttpComponentsClientHttpRequestFactory factory = config("null", false).buildSslRequestFactory();

    assertThatThrownBy(() -> new RestTemplate(factory).getForObject(url, String.class))
        .isInstanceOf(ResourceAccessException.class)
        .hasCauseInstanceOf(SSLHandshakeException.class)
        .hasMessageContaining("PKIX path building failed");
  }

  @Test
  void trustsConfiguredTrustStoreAndStillVerifiesHostname() throws Exception {
    // The test certificate is trusted by the truststore but issued for CN=FN, not localhost, so
    // the chain is accepted and the hostname check must reject the connection.
    HttpComponentsClientHttpRequestFactory factory =
        config(TRUSTSTORE, false).buildSslRequestFactory();

    assertThatThrownBy(() -> new RestTemplate(factory).getForObject(url, String.class))
        .isInstanceOf(ResourceAccessException.class)
        .hasCauseInstanceOf(SSLPeerUnverifiedException.class)
        .hasMessageContaining("doesn't match common name");
  }

  @Test
  void acceptsAnyCertificateWhenInsecureSkipVerificationEnabled() throws Exception {
    HttpComponentsClientHttpRequestFactory factory = config("null", true).buildSslRequestFactory();

    assertThat(new RestTemplate(factory).getForObject(url, String.class)).isEqualTo("ok");
  }

  @Test
  void verifiesServerWhenNoClientKeyStoreConfigured() throws Exception {
    // the request factory must exist without server.ssl.key-store, previously it was null
    SslContextConfig config = config("null", "null", false);
    config.afterPropertiesSet();
    HttpComponentsClientHttpRequestFactory factory = config.getClientHttpRequestFactory();

    assertThat(factory).isNotNull();
    assertThatThrownBy(() -> new RestTemplate(factory).getForObject(url, String.class))
        .isInstanceOf(ResourceAccessException.class)
        .hasCauseInstanceOf(SSLHandshakeException.class);
  }

  @Test
  void insecureSkipVerificationWorksWithoutClientKeyStore() throws Exception {
    HttpComponentsClientHttpRequestFactory factory =
        config("null", "null", true).buildSslRequestFactory();

    assertThat(new RestTemplate(factory).getForObject(url, String.class)).isEqualTo("ok");
  }

  @Test
  void loadsTrustStoreFromClasspathLocation() throws Exception {
    HttpComponentsClientHttpRequestFactory factory =
        config("classpath:selfsignedcerts/truststore.jks", false).buildSslRequestFactory();

    // reaching the hostname check proves the classpath truststore was loaded and trusted
    assertThatThrownBy(() -> new RestTemplate(factory).getForObject(url, String.class))
        .isInstanceOf(ResourceAccessException.class)
        .hasCauseInstanceOf(SSLPeerUnverifiedException.class);
  }

  @Test
  void usesKeyPasswordForPrivateKey() {
    SslContextConfig config = config("null", false);
    ReflectionTestUtils.setField(config, "keyPwd", "wrong-key-password");

    assertThatThrownBy(config::buildSslRequestFactory)
        .isInstanceOf(UnrecoverableKeyException.class);
  }

  @Test
  void failsFastWhenKeyStoreHasNoPassword() {
    SslContextConfig config = config("null", false);
    ReflectionTestUtils.setField(config, "keyStorePwd", "null");

    assertThatThrownBy(config::buildSslRequestFactory)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("server.ssl.key-password");
  }

  // The repo's truststore.jks is actually PKCS12 (keytool's default format since JDK 9)
  private static Path copyTrustStore(Path dir, String type) throws Exception {
    KeyStore source = KeyStore.getInstance("PKCS12");
    try (InputStream in = Files.newInputStream(Path.of(TRUSTSTORE))) {
      source.load(in, PASSWORD.toCharArray());
    }
    KeyStore target = KeyStore.getInstance(type);
    target.load(null, null);
    for (String alias : Collections.list(source.aliases())) {
      target.setCertificateEntry(alias, source.getCertificate(alias));
    }
    Path path = dir.resolve("truststore." + type.toLowerCase(java.util.Locale.ROOT));
    try (OutputStream out = Files.newOutputStream(path)) {
      target.store(out, PASSWORD.toCharArray());
    }
    return path;
  }

  @Test
  void failsFastOnPkcs12TrustStoreReadWithoutPassword(@TempDir Path dir) throws Exception {
    // a password protected PKCS12 truststore loads silently empty when no password is given
    SslContextConfig config = config(copyTrustStore(dir, "PKCS12").toString(), false);
    ReflectionTestUtils.setField(config, "trustStorePwd", "null");
    ReflectionTestUtils.setField(config, "trustStoreType", "PKCS12");

    assertThatThrownBy(config::buildSslRequestFactory)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("contains no certificates");
  }

  @Test
  void jksTrustStoreWithoutPasswordIsAccepted(@TempDir Path dir) throws Exception {
    // JKS only uses the password for an integrity check, the certificates are still readable
    SslContextConfig config = config(copyTrustStore(dir, "JKS").toString(), false);
    ReflectionTestUtils.setField(config, "trustStorePwd", "null");
    HttpComponentsClientHttpRequestFactory factory = config.buildSslRequestFactory();

    assertThatThrownBy(() -> new RestTemplate(factory).getForObject(url, String.class))
        .isInstanceOf(ResourceAccessException.class)
        .hasCauseInstanceOf(SSLPeerUnverifiedException.class);
  }

  @Test
  void fallsBackToServerTrustStoreWhenOutboundTrustStoreNotSet() throws Exception {
    // keeps setups following the earlier docs (CA in server.ssl.trust-store) working
    SslContextConfig config = config("null", false);
    ReflectionTestUtils.setField(config, "serverTrustStore", TRUSTSTORE);
    ReflectionTestUtils.setField(config, "serverTrustStorePwd", PASSWORD);
    HttpComponentsClientHttpRequestFactory factory = config.buildSslRequestFactory();

    // reaching the hostname check proves the server truststore was used
    assertThatThrownBy(() -> new RestTemplate(factory).getForObject(url, String.class))
        .isInstanceOf(ResourceAccessException.class)
        .hasCauseInstanceOf(SSLPeerUnverifiedException.class);
  }

  @Test
  void outboundTrustStoreTakesPrecedenceOverServerTrustStore() throws Exception {
    SslContextConfig config = config(TRUSTSTORE, false);
    ReflectionTestUtils.setField(config, "serverTrustStore", "/does/not/exist.jks");

    assertThat(config.buildSslRequestFactory()).isNotNull();
  }

  @Test
  void serverTrustStoreErrorsNameTheServerProperty() {
    SslContextConfig config = config("null", false);
    ReflectionTestUtils.setField(config, "serverTrustStore", TRUSTSTORE);

    assertThatThrownBy(config::buildSslRequestFactory)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("server.ssl.trust-store-password");
  }
}
