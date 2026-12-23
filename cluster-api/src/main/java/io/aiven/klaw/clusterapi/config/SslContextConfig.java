package io.aiven.klaw.clusterapi.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.util.ResourceUtils;

@Configuration
@Slf4j
public class SslContextConfig implements InitializingBean {

  private HttpComponentsClientHttpRequestFactory requestFactory;

  // Optional client certificate presented on outbound HTTPS connections (mutual TLS)
  @Value("${server.ssl.key-store:null}")
  private String keyStore;

  @Value("${server.ssl.key-store-password:null}")
  private String keyStorePwd;

  @Value("${server.ssl.key-store-type:JKS}")
  private String keyStoreType;

  @Value("${server.ssl.key-password:null}")
  private String keyPwd;

  // Truststore used to verify servers on outbound HTTPS connections. When not set, the
  // server.ssl.trust-store set is used (as documented for earlier Klaw versions), and when neither
  // is set, the JVM default truststore. The two sets are never mixed: the outbound password and
  // type only apply to the outbound truststore.
  @Value("${klaw.ssl.outbound.trust-store:null}")
  private String trustStore;

  @Value("${klaw.ssl.outbound.trust-store-password:null}")
  private String trustStorePwd;

  @Value("${klaw.ssl.outbound.trust-store-type:JKS}")
  private String trustStoreType;

  @Value("${server.ssl.trust-store:null}")
  private String serverTrustStore;

  @Value("${server.ssl.trust-store-password:null}")
  private String serverTrustStorePwd;

  @Value("${server.ssl.trust-store-type:JKS}")
  private String serverTrustStoreType;

  // Disables certificate and hostname verification for outbound HTTPS calls. Insecure, only
  // intended as a temporary migration aid for deployments relying on unverifiable certificates.
  @Value("${klaw.ssl.insecure-skip-verification:false}")
  private boolean insecureSkipVerification;

  public HttpComponentsClientHttpRequestFactory getClientHttpRequestFactory() {
    return requestFactory;
  }

  private void setKwSSLContext() {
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

  HttpComponentsClientHttpRequestFactory buildSslRequestFactory()
      throws NoSuchAlgorithmException,
          KeyStoreException,
          CertificateException,
          UnrecoverableKeyException,
          IOException,
          KeyManagementException {
    SSLContextBuilder builder = SSLContextBuilder.create();
    if (isConfigured(keyStore)) {
      // Same as Tomcat/Spring Boot: the key password defaults to the keystore password
      String keyPassword = isConfigured(keyPwd) ? keyPwd : keyStorePwd;
      if (!isConfigured(keyPassword)) {
        throw new IllegalStateException(
            "server.ssl.key-store is set, but neither server.ssl.key-password nor"
                + " server.ssl.key-store-password is configured to read its private key.");
      }
      builder.loadKeyMaterial(
          loadStore(keyStore, keyStorePwd, keyStoreType), keyPassword.toCharArray());
    }
    SSLConnectionSocketFactory sslsf;
    if (insecureSkipVerification) {
      log.warn(
          "klaw.ssl.insecure-skip-verification is enabled. TLS certificate and hostname"
              + " verification are disabled for outbound HTTPS connections. Do not use this in"
              + " production.");
      builder.loadTrustMaterial((X509Certificate[] chain, String authType) -> true);
      sslsf = new SSLConnectionSocketFactory(builder.build(), NoopHostnameVerifier.INSTANCE);
    } else {
      OutboundTrustStore outboundTrust = resolveOutboundTrustStore();
      if (outboundTrust != null) {
        String location = outboundTrust.location();
        String property = outboundTrust.property();
        KeyStore outboundTrustStore =
            loadStore(location, outboundTrust.password(), outboundTrust.type());
        // A PKCS12 truststore read without its password loads silently empty
        if (outboundTrustStore.size() == 0) {
          throw new IllegalStateException(
              property
                  + " '"
                  + location
                  + "' contains no certificates. Check "
                  + property
                  + "-password: PKCS12 truststores cannot be read without it.");
        }
        log.info("Verifying outbound HTTPS connections with truststore from {}", property);
        builder.loadTrustMaterial(outboundTrustStore, null);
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

  private record OutboundTrustStore(
      String location, String password, String type, String property) {}

  // The truststore for outbound connections, or null to use the JVM default truststore
  private OutboundTrustStore resolveOutboundTrustStore() {
    if (isConfigured(trustStore)) {
      return new OutboundTrustStore(
          trustStore, trustStorePwd, trustStoreType, "klaw.ssl.outbound.trust-store");
    }
    if (isConfigured(serverTrustStore)) {
      return new OutboundTrustStore(
          serverTrustStore, serverTrustStorePwd, serverTrustStoreType, "server.ssl.trust-store");
    }
    return null;
  }

  private static boolean isConfigured(String value) {
    return value != null && !value.isBlank() && !value.equals("null");
  }

  private static char[] toPassword(String value) {
    return isConfigured(value) ? value.toCharArray() : null;
  }

  // Supports plain file paths as well as Spring resource locations (classpath:, file:)
  private static KeyStore loadStore(String location, String secret, String storeType)
      throws KeyStoreException, IOException, CertificateException, NoSuchAlgorithmException {
    final KeyStore store = KeyStore.getInstance(storeType);
    try (InputStream inputStream =
        ResourceUtils.isUrl(location)
            ? new DefaultResourceLoader().getResource(location).getInputStream()
            : Files.newInputStream(Path.of(location))) {
      store.load(inputStream, toPassword(secret));
    }
    return store;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    setKwSSLContext();
  }
}
