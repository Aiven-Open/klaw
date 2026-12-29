package io.aiven.klaw.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import io.aiven.klaw.config.ManageDatabase;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.KeyStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

class ClusterApiServiceSslTest {

  private ClusterApiService service(String keyStore, String trustStore) {
    ClusterApiService service = new ClusterApiService(mock(ManageDatabase.class));
    ReflectionTestUtils.setField(service, "keyStore", keyStore);
    ReflectionTestUtils.setField(service, "keyStorePwd", "null");
    ReflectionTestUtils.setField(service, "keyStoreType", "PKCS12");
    ReflectionTestUtils.setField(service, "keyPwd", "null");
    ReflectionTestUtils.setField(service, "trustStore", trustStore);
    ReflectionTestUtils.setField(service, "trustStorePwd", "null");
    ReflectionTestUtils.setField(service, "trustStoreType", "JKS");
    ReflectionTestUtils.setField(service, "serverTrustStore", "null");
    ReflectionTestUtils.setField(service, "serverTrustStorePwd", "null");
    ReflectionTestUtils.setField(service, "serverTrustStoreType", "JKS");
    return service;
  }

  @Test
  void buildsRequestFactoryWithoutClientKeyStore() throws Exception {
    // previously the https request factory was only created when server.ssl.key-store was set
    assertThat(service("null", "null").buildSslRequestFactory()).isNotNull();
  }

  @Test
  void failsFastOnMissingOutboundTrustStore() {
    assertThatThrownBy(() -> service("null", "/does/not/exist.jks").buildSslRequestFactory())
        .isInstanceOf(NoSuchFileException.class);
  }

  @Test
  void failsFastOnMissingClasspathTrustStore() {
    assertThatThrownBy(
            () -> service("null", "classpath:does-not-exist.jks").buildSslRequestFactory())
        .hasMessageContaining("does-not-exist.jks");
  }

  @Test
  void failsFastWhenKeyStoreHasNoPassword() {
    assertThatThrownBy(() -> service("/some/keystore.p12", "null").buildSslRequestFactory())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("server.ssl.key-password");
  }

  @Test
  void failsFastOnEmptyOutboundTrustStore(@TempDir Path dir) throws Exception {
    KeyStore empty = KeyStore.getInstance("JKS");
    empty.load(null, null);
    Path emptyStore = dir.resolve("empty.jks");
    try (OutputStream out = Files.newOutputStream(emptyStore)) {
      empty.store(out, "changeit".toCharArray());
    }

    assertThatThrownBy(() -> service("null", emptyStore.toString()).buildSslRequestFactory())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("contains no certificates");
  }

  @Test
  void fallsBackToServerTrustStoreWhenOutboundTrustStoreNotSet() {
    ClusterApiService service = service("null", "null");
    ReflectionTestUtils.setField(service, "serverTrustStore", "/does/not/exist.jks");

    // the missing file proves the server truststore is the one being loaded
    assertThatThrownBy(service::buildSslRequestFactory).isInstanceOf(NoSuchFileException.class);
  }
}
