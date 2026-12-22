package io.aiven.klaw.clusterapi.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.UnrecoverableKeyException;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
}
