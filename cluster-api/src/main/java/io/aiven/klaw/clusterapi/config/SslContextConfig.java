package io.aiven.klaw.clusterapi.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.io.HttpClientConnectionManager;
import org.apache.hc.client5.http.socket.ConnectionSocketFactory;
import org.apache.hc.client5.http.socket.PlainConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.core5.http.config.Registry;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.ssl.SSLContextBuilder;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.util.ResourceUtils;

@Configuration
@Slf4j
public class SslContextConfig implements InitializingBean {

  private HttpComponentsClientHttpRequestFactory requestFactory;

  @Value("${server.ssl.trust-store:null}")
  private String trustStore;

  @Value("${server.ssl.trust-store-password:null}")
  private String trustStorePwd;

  @Value("${server.ssl.key-store:null}")
  private String keyStore;

  @Value("${server.ssl.key-store-password:null}")
  private String keyStorePwd;

  @Value("${server.ssl.key-store-type:JKS}")
  private String keyStoreType;

  @Value("${server.ssl.trust-store-type:JKS}")
  private String trustStoreType;

  // Disables certificate and hostname verification for outbound HTTPS calls. Insecure, only
  // intended as a temporary migration aid for deployments relying on unverifiable certificates.
  @Value("${klaw.ssl.insecure-skip-verification:false}")
  private boolean insecureSkipVerification;

  public HttpComponentsClientHttpRequestFactory getClientHttpRequestFactory() {
    return requestFactory;
  }

  private void setKwSSLContext() {
    if (isConfigured(keyStore)) {
      try {
        requestFactory = buildSslRequestFactory();
      } catch (NoSuchAlgorithmException
          | KeyStoreException
          | CertificateException
          | UnrecoverableKeyException
          | IOException
          | KeyManagementException e) {
        log.error("Exception: ", e);
        throw new RuntimeException(e);
      }
    }
  }

  HttpComponentsClientHttpRequestFactory buildSslRequestFactory()
      throws NoSuchAlgorithmException,
          KeyStoreException,
          CertificateException,
          UnrecoverableKeyException,
          IOException,
          KeyManagementException {
    SSLContextBuilder builder =
        SSLContextBuilder.create()
            .loadKeyMaterial(
                getStore(keyStorePwd, keyStore, keyStoreType), keyStorePwd.toCharArray());
    SSLConnectionSocketFactory sslsf;
    if (insecureSkipVerification) {
      log.warn(
          "klaw.ssl.insecure-skip-verification is enabled. TLS certificate and hostname"
              + " verification are disabled for outbound HTTPS connections. Do not use this in"
              + " production.");
      builder.loadTrustMaterial((X509Certificate[] chain, String authType) -> true);
      sslsf = new SSLConnectionSocketFactory(builder.build(), NoopHostnameVerifier.INSTANCE);
    } else {
      if (isConfigured(trustStore)) {
        builder.loadTrustMaterial(getStore(trustStorePwd, trustStore, trustStoreType), null);
      } else {
        // fall back to the JVM default truststore
        builder.loadTrustMaterial((KeyStore) null, null);
      }
      sslsf = new SSLConnectionSocketFactory(builder.build());
    }
    Registry<ConnectionSocketFactory> registry =
        RegistryBuilder.<ConnectionSocketFactory>create()
            .register("http", new PlainConnectionSocketFactory())
            .register("https", sslsf)
            .build();
    HttpClientConnectionManager poolingConnManager =
        new PoolingHttpClientConnectionManager(registry);
    CloseableHttpClient httpClient =
        HttpClients.custom().setConnectionManager(poolingConnManager).build();
    HttpComponentsClientHttpRequestFactory factory = new HttpComponentsClientHttpRequestFactory();
    factory.setHttpClient(httpClient);
    return factory;
  }

  private static boolean isConfigured(String value) {
    return value != null && !value.isBlank() && !value.equals("null");
  }

  protected KeyStore getStore(String secret, String storeLoc, String storeType)
      throws KeyStoreException, IOException, CertificateException, NoSuchAlgorithmException {

    File key = ResourceUtils.getFile(storeLoc);

    final KeyStore store = KeyStore.getInstance(storeType);
    try (InputStream inputStream = Files.newInputStream(key.toPath())) {
      store.load(inputStream, isConfigured(secret) ? secret.toCharArray() : null);
    }
    return store;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    setKwSSLContext();
  }
}
