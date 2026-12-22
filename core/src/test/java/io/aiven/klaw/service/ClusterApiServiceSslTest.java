package io.aiven.klaw.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import io.aiven.klaw.config.ManageDatabase;
import java.nio.file.NoSuchFileException;
import org.junit.jupiter.api.Test;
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
}
