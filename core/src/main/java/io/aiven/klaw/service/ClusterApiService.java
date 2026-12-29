package io.aiven.klaw.service;

import static io.aiven.klaw.error.KlawErrorMessages.*;
import static io.aiven.klaw.helpers.KwConstants.*;
import static io.aiven.klaw.helpers.UtilMethods.updateEnvStatus;

import io.aiven.klaw.config.ManageDatabase;
import io.aiven.klaw.dao.AclRequests;
import io.aiven.klaw.dao.Env;
import io.aiven.klaw.dao.KwClusters;
import io.aiven.klaw.dao.SchemaRequest;
import io.aiven.klaw.error.KlawException;
import io.aiven.klaw.error.KlawRestException;
import io.aiven.klaw.error.RestErrorResponse;
import io.aiven.klaw.model.ApiResponse;
import io.aiven.klaw.model.cluster.ClusterAclRequest;
import io.aiven.klaw.model.cluster.ClusterConnectorRequest;
import io.aiven.klaw.model.cluster.ClusterSchemaRequest;
import io.aiven.klaw.model.cluster.ClusterTopicRequest;
import io.aiven.klaw.model.cluster.ConnectorsStatus;
import io.aiven.klaw.model.cluster.LoadTopicsResponse;
import io.aiven.klaw.model.cluster.SchemasInfoOfClusterResponse;
import io.aiven.klaw.model.cluster.consumergroup.ResetConsumerGroupOffsetsRequest;
import io.aiven.klaw.model.enums.AclPatternType;
import io.aiven.klaw.model.enums.AclType;
import io.aiven.klaw.model.enums.AclsNativeType;
import io.aiven.klaw.model.enums.ApiResultStatus;
import io.aiven.klaw.model.enums.ClusterStatus;
import io.aiven.klaw.model.enums.KafkaClustersType;
import io.aiven.klaw.model.enums.KafkaFlavors;
import io.aiven.klaw.model.enums.KafkaSupportedProtocol;
import io.aiven.klaw.model.enums.RequestOperationType;
import io.aiven.klaw.model.enums.SchemaType;
import io.aiven.klaw.model.requests.KafkaConnectorRestartModel;
import io.aiven.klaw.model.response.OffsetDetails;
import io.aiven.klaw.model.response.ServiceAccountDetails;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Key;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.StringUtils;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.ResourceUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

@Service
@Slf4j
public class ClusterApiService {
  private static final String URL_DELIMITER = "/";
  public static final String URI_CONNECTOR_STATUS = "?connectorStatus=";
  public static final String TOPICS_NATIVE_TYPE = "topicsNativeType";
  public static final String RESET_CACHE = "resetCache";
  public static final String PARTITION_ID = "partitionId";
  public static final String RANGE_OFFSETS = "rangeOffsets";
  public static final String SELECTED_NUMBER_OF_OFFSETS = "selectedNumberOfOffsets";

  @Autowired private ManageDatabase manageDatabase;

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

  @Value("${klaw.clusterapi.access.username}")
  private String clusterApiUser;

  @Value("${klaw.clusterapi.access.base64.secret:#{''}}")
  private String clusterApiAccessBase64Secret;

  private static String clusterConnUrl;
  protected static HttpComponentsClientHttpRequestFactory requestFactory;
  RestTemplate httpRestTemplate, httpsRestTemplate;

  public ClusterApiService(ManageDatabase manageDatabase) {
    this.manageDatabase = manageDatabase;
  }

  private RestTemplate getRestTemplate(String clusterConnectivityUrl) {
    if (StringUtils.isEmpty(clusterConnectivityUrl)) {
      clusterConnectivityUrl = clusterConnUrl;
    }
    if (clusterConnectivityUrl.toLowerCase().startsWith("https")) {
      if (this.httpsRestTemplate == null) {
        this.httpsRestTemplate = new RestTemplate(requestFactory);
      }
      return this.httpsRestTemplate;
    } else {
      if (this.httpRestTemplate == null) {
        this.httpRestTemplate = new RestTemplate();
      }
      return this.httpRestTemplate;
    }
  }

  private void getClusterApiProperties(int tenantId) {
    clusterConnUrl = manageDatabase.getKwPropertyValue(CLUSTER_CONN_URL_KEY, tenantId);
    if (clusterApiAccessBase64Secret.isBlank()) {
      log.info(
          "CONFIGURE CLUSTER API SECRET FOR CLUSTER OPERATIONS. klaw.clusterapi.access.base64.secret");
    }
  }

  public ClusterStatus getClusterApiStatus(
      String clusterApiUrl, boolean testConnection, int tenantId) {
    log.info(
        "getClusterApiStatus clusterApiUrl {} testConnection{}", clusterApiUrl, testConnection);
    getClusterApiProperties(tenantId);
    try {
      String uriClusterApiStatus = URI_CLUSTER_API;
      String uri;
      RestTemplate restTemplate;
      if (testConnection) {
        uri = clusterApiUrl + uriClusterApiStatus;
        restTemplate = getRestTemplate(clusterApiUrl);
      } else {
        uri = clusterConnUrl + uriClusterApiStatus; // from stored kw props
        restTemplate = getRestTemplate(clusterConnUrl);
      }

      ResponseEntity<ClusterStatus> resultBody =
          restTemplate.exchange(uri, HttpMethod.GET, getHttpEntity(), ClusterStatus.class);
      return Objects.requireNonNull(resultBody.getBody());
    } catch (Exception e) {
      log.error("Error from getClusterApiStatus ", e);
      return ClusterStatus.OFFLINE;
    }
  }

  ClusterStatus getKafkaClusterStatus(
      String bootstrapHost,
      KafkaSupportedProtocol protocol,
      String clusterIdentification,
      String clusterType,
      String kafkaFlavor,
      int tenantId) {
    log.debug("getKafkaClusterStatus {} {}", bootstrapHost, protocol);
    getClusterApiProperties(tenantId);

    try {
      String uri =
          clusterConnUrl
              + URI_KAFKA_SR_CONN_STATUS
              + bootstrapHost
              + URL_DELIMITER
              + String.join(
                  URL_DELIMITER,
                  protocol.getName(),
                  clusterIdentification,
                  clusterType,
                  "kafkaFlavor",
                  kafkaFlavor);

      ResponseEntity<ClusterStatus> resultBody =
          getRestTemplate(null).exchange(uri, HttpMethod.GET, getHttpEntity(), ClusterStatus.class);
      return Objects.requireNonNull(resultBody.getBody());
    } catch (Exception e) {
      log.error("Error from getKafkaClusterStatus ", e);
      return ClusterStatus.NOT_KNOWN;
    }
  }

  public List<OffsetDetails> getConsumerOffsets(
      String bootstrapHost,
      KafkaSupportedProtocol protocol,
      String clusterIdentification,
      String topic,
      String consumerGroupId,
      int tenantId)
      throws KlawException {
    log.info("getConsumerOffsets {} {} {} {}", bootstrapHost, protocol, topic, consumerGroupId);
    getClusterApiProperties(tenantId);
    List<OffsetDetails> offsetDetailsList;
    try {
      String url = URI_GET_CONSUMER_OFFSETS;
      url =
          clusterConnUrl
              + url
              + bootstrapHost
              + URL_DELIMITER
              + String.join(
                  URL_DELIMITER, protocol.getName(), clusterIdentification, consumerGroupId, topic);

      ResponseEntity<List<OffsetDetails>> resultBody =
          getRestTemplate(null)
              .exchange(
                  url, HttpMethod.GET, getHttpEntity(), new ParameterizedTypeReference<>() {});

      offsetDetailsList = new ArrayList<>(Objects.requireNonNull(resultBody.getBody()));
    } catch (Exception e) {
      log.error("Error from getConsumerOffsets ", e);
      throw new KlawException(CLUSTER_API_ERR_101);
    }
    return offsetDetailsList;
  }

  public Map<String, String> getTopicEvents(
      String bootstrapHost,
      KafkaSupportedProtocol protocol,
      String clusterIdentification,
      String topic,
      String offsetId,
      Integer selectedPartitionId,
      Integer selectedNumberOfOffsets,
      Integer selectedOffsetRangeStart,
      Integer selectedOffsetRangeEnd,
      String consumerGroupId,
      int tenantId)
      throws KlawException {
    getClusterApiProperties(tenantId);
    Map<String, String> eventsMap;
    try {
      String url = URI_GET_TOPIC_CONTENTS;
      url =
          clusterConnUrl
              + url
              + bootstrapHost
              + URL_DELIMITER
              + String.join(
                  URL_DELIMITER,
                  protocol.getName(),
                  consumerGroupId,
                  topic,
                  offsetId,
                  PARTITION_ID,
                  String.valueOf(selectedPartitionId),
                  SELECTED_NUMBER_OF_OFFSETS,
                  String.valueOf(selectedNumberOfOffsets),
                  clusterIdentification,
                  RANGE_OFFSETS,
                  String.valueOf(selectedOffsetRangeStart),
                  String.valueOf(selectedOffsetRangeEnd));

      ResponseEntity<Map<String, String>> resultBody =
          getRestTemplate(null)
              .exchange(
                  url, HttpMethod.GET, getHttpEntity(), new ParameterizedTypeReference<>() {});

      eventsMap = new TreeMap<>(Objects.requireNonNull(resultBody.getBody()));
    } catch (Exception e) {
      log.error("Error from getTopicEvents {} ", topic, e);
      throw new KlawException(String.format(CLUSTER_API_ERR_102, topic));
    }
    return eventsMap;
  }

  public List<Map<String, String>> getAcls(
      String bootstrapHost, Env envSelected, KafkaSupportedProtocol protocol, int tenantId)
      throws KlawException {
    log.info("getAcls {} {} {}", bootstrapHost, protocol, tenantId);
    getClusterApiProperties(tenantId);

    List<Map<String, String>> aclListOriginal;
    try {
      String uriGetAcls = URI_GET_ACLS;
      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.KAFKA, tenantId)
              .get(envSelected.getClusterId());

      String uri;
      // aiven config
      if (KafkaFlavors.AIVEN_FOR_APACHE_KAFKA.value.equals(kwClusters.getKafkaFlavor())) {
        uri =
            clusterConnUrl
                + uriGetAcls
                + bootstrapHost
                + URL_DELIMITER
                + String.join(
                    URL_DELIMITER,
                    AclsNativeType.AIVEN.name(),
                    protocol.getName(),
                    kwClusters.getClusterName() + kwClusters.getClusterId(),
                    kwClusters.getProjectName(),
                    kwClusters.getServiceName());
      } // confluent cloud config
      else if (KafkaFlavors.CONFLUENT_CLOUD.value.equals(kwClusters.getKafkaFlavor())) {
        uri =
            clusterConnUrl
                + uriGetAcls
                + bootstrapHost
                + URL_DELIMITER
                + String.join(
                    URL_DELIMITER,
                    AclsNativeType.CONFLUENT_CLOUD.name(),
                    protocol.getName(),
                    kwClusters.getClusterName() + kwClusters.getClusterId(),
                    kwClusters.getProjectName(),
                    kwClusters.getServiceName());
      } else {
        uri =
            clusterConnUrl
                + uriGetAcls
                + bootstrapHost
                + URL_DELIMITER
                + String.join(
                    URL_DELIMITER,
                    AclsNativeType.NATIVE.name(),
                    protocol.getName(),
                    kwClusters.getClusterName() + kwClusters.getClusterId(),
                    "na",
                    "na");
      }

      ResponseEntity<Set<Map<String, String>>> resultBody =
          getRestTemplate(null)
              .exchange(
                  uri, HttpMethod.GET, getHttpEntity(), new ParameterizedTypeReference<>() {});
      aclListOriginal = new ArrayList<>(Objects.requireNonNull(resultBody.getBody()));
    } catch (Exception e) {
      log.error("Error from getAcls", e);
      throw new KlawException(CLUSTER_API_ERR_103);
    }
    return aclListOriginal;
  }

  public LoadTopicsResponse getAllTopics(
      String bootstrapHost,
      KafkaSupportedProtocol protocol,
      String clusterIdentification,
      String kafkaFlavors,
      int tenantId,
      boolean resetTopicsCache)
      throws Exception {
    log.info("getAllTopics {} {}", bootstrapHost, protocol);
    getClusterApiProperties(tenantId);

    LoadTopicsResponse loadTopicsResponse;
    String aclsNativeType = AclsNativeType.NATIVE.value;

    if (KafkaFlavors.CONFLUENT_CLOUD.value.equals(kafkaFlavors)) {
      aclsNativeType = AclsNativeType.CONFLUENT_CLOUD.value;
    }
    try {
      String uriGetTopicsFull =
          clusterConnUrl
              + URI_GET_TOPICS
              + bootstrapHost
              + URL_DELIMITER
              + String.join(
                  URL_DELIMITER,
                  protocol.getName(),
                  clusterIdentification,
                  TOPICS_NATIVE_TYPE,
                  aclsNativeType,
                  RESET_CACHE,
                  String.valueOf(resetTopicsCache));

      HttpEntity<String> entity = getHttpEntity();
      ResponseEntity<LoadTopicsResponse> s =
          getRestTemplate(null)
              .exchange(
                  uriGetTopicsFull, HttpMethod.GET, entity, new ParameterizedTypeReference<>() {});
      loadTopicsResponse = Objects.requireNonNull(s.getBody());
    } catch (Exception e) {
      log.error("Error from getAllTopics", e);
      throw new KlawException(CLUSTER_API_ERR_104);
    }

    return loadTopicsResponse;
  }

  public String approveConnectorRequests(
      String connectorName,
      KafkaSupportedProtocol protocol,
      String connectorType,
      String connectorConfig,
      String kafkaConnectHost,
      String clusterIdentification,
      String environemt,
      int tenantId)
      throws KlawException, KlawRestException {
    log.info("approveConnectorRequests {} {}", connectorConfig, kafkaConnectHost);
    getClusterApiProperties(tenantId);
    ResponseEntity<ApiResponse> response;
    try {
      ClusterConnectorRequest clusterConnectorRequest =
          ClusterConnectorRequest.builder()
              .env(kafkaConnectHost)
              .connectorName(connectorName)
              .connectorConfig(connectorConfig)
              .protocol(protocol)
              .clusterIdentification(clusterIdentification)
              .build();

      String uri;

      if (RequestOperationType.CREATE.value.equals(connectorType)
          || RequestOperationType.PROMOTE.value.equals(connectorType)) {
        uri = clusterConnUrl + URI_POST_CONNECTOR;
      } else if (RequestOperationType.UPDATE.value.equals(connectorType)) {
        uri = clusterConnUrl + URI_UPDATE_CONNECTOR;
      } else {
        uri = clusterConnUrl + URI_DELETE_CONNECTOR;
      }

      HttpHeaders headers = createHeaders(clusterApiUser);

      HttpEntity<ClusterConnectorRequest> request =
          new HttpEntity<>(clusterConnectorRequest, headers);
      response =
          getRestTemplate(null)
              .exchange(uri, HttpMethod.POST, request, new ParameterizedTypeReference<>() {});
      updateEnvStatus(response, manageDatabase, tenantId, environemt);
      ApiResponse apiResponse = response.getBody();
      if (apiResponse != null) {
        if (apiResponse.isSuccess()) {
          return ApiResultStatus.SUCCESS.value;
        } else {
          if (apiResponse.getMessage().contains("Connector " + connectorName + " not found")) {
            // if connector not found in cluster, delete from klaw
            return ApiResultStatus.SUCCESS.value;
          }
          return apiResponse.getMessage();
        }
      }

    } catch (HttpServerErrorException | HttpClientErrorException e) {
      log.error("approveConnectorRequests {} {}", connectorName, e.getMessage());
      if (e.getMessage().contains(CLUSTER_API_ERR_120)
          || e.getMessage().contains(CLUSTER_API_ERR_121)) {
        return CLUSTER_API_ERR_118;
      }
      String errorResponse = getRestErrorResponse(e, CLUSTER_API_ERR_118);
      throw new KlawRestException(errorResponse);
    } catch (Exception ex) {
      throw new KlawException(CLUSTER_API_ERR_105);
    }
    return ApiResultStatus.FAILURE.value;
  }

  private String getRestErrorResponse(HttpStatusCodeException e, String defaultErrorMsg) {
    RestErrorResponse errorResponse = null;
    try {
      errorResponse = e.getResponseBodyAs(RestErrorResponse.class);
    } catch (Exception ex) {
      log.error("Exception caught trying to process error message: ", ex);
      return defaultErrorMsg;
    }
    return errorResponse.getMessage();
  }

  public ResponseEntity<ApiResponse> approveTopicRequests(
      String topicName,
      String topicRequestType,
      int topicPartitions,
      String replicationFactor,
      String topicEnvId,
      Map<String, String> advancedTopicConfiguration,
      int tenantId,
      Boolean deleteAssociatedSchema)
      throws KlawException {
    log.info("approveTopicRequests {} {}", topicName, topicEnvId);
    getClusterApiProperties(tenantId);
    ResponseEntity<ApiResponse> response;
    ClusterTopicRequest clusterTopicRequest;
    try {
      Env envSelected = manageDatabase.getHandleDbRequests().getEnvDetails(topicEnvId, tenantId);
      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.KAFKA, tenantId)
              .get(envSelected.getClusterId());
      clusterTopicRequest =
          ClusterTopicRequest.builder()
              .env(kwClusters.getBootstrapServers())
              .protocol(kwClusters.getProtocol())
              .clusterName(kwClusters.getClusterName() + kwClusters.getClusterId())
              .topicName(topicName)
              .aclsNativeType(
                  (Objects.equals(kwClusters.getKafkaFlavor(), KafkaFlavors.CONFLUENT_CLOUD.value))
                      ? AclsNativeType.CONFLUENT_CLOUD
                      : AclsNativeType.NATIVE)
              .build();

      String uri;
      if (RequestOperationType.CREATE.value.equals(topicRequestType)
          || RequestOperationType.PROMOTE.value.equals(topicRequestType)) {
        uri = clusterConnUrl + URI_CREATE_TOPICS;
        clusterTopicRequest =
            clusterTopicRequest.toBuilder()
                .partitions(topicPartitions)
                .replicationFactor(Short.parseShort(replicationFactor))
                .advancedTopicConfiguration(advancedTopicConfiguration)
                .build();
      } else if (RequestOperationType.UPDATE.value.equals(topicRequestType)) {
        uri = clusterConnUrl + URI_UPDATE_TOPICS;
        clusterTopicRequest =
            clusterTopicRequest.toBuilder()
                .partitions(topicPartitions)
                .replicationFactor(Short.parseShort(replicationFactor))
                .advancedTopicConfiguration(advancedTopicConfiguration)
                .build();
      } else {
        uri = clusterConnUrl + URI_DELETE_TOPICS;
        if (deleteAssociatedSchema && envSelected.getAssociatedEnv() != null) {
          // get associated schema env
          Env schemaEnvSelected =
              manageDatabase
                  .getHandleDbRequests()
                  .getEnvDetails(envSelected.getAssociatedEnv().getId(), tenantId);
          KwClusters kwClustersSchemaEnv =
              manageDatabase
                  .getClusters(KafkaClustersType.SCHEMA_REGISTRY, tenantId)
                  .get(schemaEnvSelected.getClusterId());
          clusterTopicRequest =
              clusterTopicRequest.toBuilder()
                  .deleteAssociatedSchema(true)
                  .schemaClusterIdentification(
                      kwClustersSchemaEnv.getClusterName() + kwClustersSchemaEnv.getClusterId())
                  .schemaEnv(kwClustersSchemaEnv.getBootstrapServers())
                  .schemaEnvProtocol(kwClustersSchemaEnv.getProtocol())
                  .build();
        } else {
          clusterTopicRequest =
              clusterTopicRequest.toBuilder().deleteAssociatedSchema(false).build();
        }
      }

      HttpHeaders headers = createHeaders(clusterApiUser);
      HttpEntity<ClusterTopicRequest> request = new HttpEntity<>(clusterTopicRequest, headers);
      response = getRestTemplate(null).postForEntity(uri, request, ApiResponse.class);
    } catch (Exception e) {
      log.error("approveTopicRequests {}", topicName, e);
      return throwCommonErrors(e, CLUSTER_API_ERR_106);
    }
    return response;
  }

  public ResponseEntity<ApiResponse> approveAclRequests(AclRequests aclReq, int tenantId)
      throws KlawException {
    log.info("approveAclRequests {}", aclReq);
    getClusterApiProperties(tenantId);
    ResponseEntity<ApiResponse> response;

    try {
      String env = aclReq.getEnvironment();
      String uri;

      ClusterAclRequest clusterAclRequest;
      Env envSelected = manageDatabase.getHandleDbRequests().getEnvDetails(env, tenantId);
      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.KAFKA, tenantId)
              .get(envSelected.getClusterId());

      // aiven config
      if (Objects.equals(KafkaFlavors.AIVEN_FOR_APACHE_KAFKA.value, kwClusters.getKafkaFlavor())) {
        clusterAclRequest =
            ClusterAclRequest.builder()
                .aclNativeType(AclsNativeType.AIVEN.name())
                .projectName(kwClusters.getProjectName())
                .serviceName(kwClusters.getServiceName())
                .topicName(aclReq.getTopicname())
                .username(aclReq.getAcl_ssl())
                .build();

        if (Objects.equals(aclReq.getAclType(), AclType.PRODUCER.value)) {
          clusterAclRequest = clusterAclRequest.toBuilder().permission("write").build();
        } else {
          clusterAclRequest = clusterAclRequest.toBuilder().permission("read").build();
        }

        if (Objects.equals(RequestOperationType.DELETE.value, aclReq.getRequestOperationType())
            && null != aclReq.getJsonParams()) {
          Map<String, String> jsonObj = aclReq.getJsonParams();
          String aivenAclKey = "aivenaclid";
          if (jsonObj.containsKey(aivenAclKey)) {
            clusterAclRequest =
                clusterAclRequest.toBuilder().aivenAclKey(jsonObj.get(aivenAclKey)).build();
          } else {
            log.error("Error from approveAclRequests : AclId - aivenaclid not found");
            throw new KlawException(CLUSTER_API_ERR_107);
          }
        }
      } else if (Objects.equals(KafkaFlavors.CONFLUENT_CLOUD.value, kwClusters.getKafkaFlavor())) {
        String aclPatternType = aclReq.getAclPatternType();
        clusterAclRequest =
            ClusterAclRequest.builder()
                .aclNativeType(AclsNativeType.CONFLUENT_CLOUD.name())
                .env(kwClusters.getBootstrapServers())
                .protocol(kwClusters.getProtocol())
                .clusterName(kwClusters.getClusterName() + kwClusters.getClusterId())
                .topicName(aclReq.getTopicname())
                .consumerGroup(aclReq.getConsumergroup())
                .aclType(aclReq.getAclType())
                .aclIp(aclReq.getAcl_ip())
                .aclSsl(aclReq.getAcl_ssl())
                .transactionalId(aclReq.getTransactionalId())
                .aclIpPrincipleType(aclReq.getAclIpPrincipleType().name())
                .isPrefixAcl(AclPatternType.PREFIXED.value.equals(aclPatternType))
                .build();
      } else {
        String aclPatternType = aclReq.getAclPatternType();
        clusterAclRequest =
            ClusterAclRequest.builder()
                .aclNativeType(AclsNativeType.NATIVE.name())
                .env(kwClusters.getBootstrapServers())
                .protocol(kwClusters.getProtocol())
                .clusterName(kwClusters.getClusterName() + kwClusters.getClusterId())
                .topicName(aclReq.getTopicname())
                .consumerGroup(aclReq.getConsumergroup())
                .aclType(aclReq.getAclType())
                .aclIp(aclReq.getAcl_ip())
                .aclSsl(aclReq.getAcl_ssl())
                .transactionalId(aclReq.getTransactionalId())
                .aclIpPrincipleType(aclReq.getAclIpPrincipleType().name())
                .isPrefixAcl(AclPatternType.PREFIXED.value.equals(aclPatternType))
                .build();
      }

      if (RequestOperationType.CREATE.value.equals(aclReq.getRequestOperationType())) {
        uri = clusterConnUrl + URI_CREATE_ACLS;
        clusterAclRequest =
            clusterAclRequest.toBuilder().requestOperationType(RequestOperationType.CREATE).build();
      } else {
        uri = clusterConnUrl + URI_DELETE_ACLS;
        clusterAclRequest =
            clusterAclRequest.toBuilder().requestOperationType(RequestOperationType.DELETE).build();
      }

      HttpHeaders headers = createHeaders(clusterApiUser);
      headers.setContentType(MediaType.APPLICATION_JSON);

      HttpEntity<ClusterAclRequest> request = new HttpEntity<>(clusterAclRequest, headers);
      response =
          getRestTemplate(null)
              .exchange(uri, HttpMethod.POST, request, new ParameterizedTypeReference<>() {});
      return response;
    } catch (Exception e) {
      log.error("Error from approveAclRequests", e);
      if (e.getMessage().contains(CLUSTER_API_ERR_120)
          || e.getMessage().contains(CLUSTER_API_ERR_121)) {
        return new ResponseEntity<>(
            ApiResponse.notOk(CLUSTER_API_ERR_118), HttpStatus.INTERNAL_SERVER_ERROR);
      }
      throw new KlawException(CLUSTER_API_ERR_108);
    }
  }

  public ServiceAccountDetails getAivenServiceAccountDetails(
      String projectName, String serviceName, String userName, int tenantId) throws KlawException {
    getClusterApiProperties(tenantId);
    try {
      String uriGetServiceAccountDetails = clusterConnUrl + URI_AIVEN_SERVICE_ACCOUNT_DETAIL;
      uriGetServiceAccountDetails =
          uriGetServiceAccountDetails
              .replace("projectName", projectName)
              .replace("serviceName", serviceName)
              .replace("userName", userName);

      HttpEntity<String> entity = getHttpEntity();
      ResponseEntity<ServiceAccountDetails> apiResponseResponseEntity =
          getRestTemplate(null)
              .exchange(
                  uriGetServiceAccountDetails,
                  HttpMethod.GET,
                  entity,
                  new ParameterizedTypeReference<>() {});
      return apiResponseResponseEntity.getBody();
    } catch (Exception e) {
      log.error("Error from getAivenServiceAccountDetails", e);
      throw new KlawException(CLUSTER_API_ERR_109);
    }
  }

  public ApiResponse getAivenServiceAccounts(String projectName, String serviceName, int tenantId)
      throws KlawException {
    getClusterApiProperties(tenantId);
    try {
      String uriGetServiceAccounts = clusterConnUrl + URI_AIVEN_SERVICE_ACCOUNTS;
      uriGetServiceAccounts =
          uriGetServiceAccounts
              .replace("projectName", projectName)
              .replace("serviceName", serviceName);

      HttpEntity<String> entity = getHttpEntity();
      ResponseEntity<ApiResponse> apiResponseResponseEntity =
          getRestTemplate(null)
              .exchange(
                  uriGetServiceAccounts,
                  HttpMethod.GET,
                  entity,
                  new ParameterizedTypeReference<>() {});
      return apiResponseResponseEntity.getBody();
    } catch (Exception e) {
      log.error("Error from getAivenServiceAccounts", e);
      throw new KlawException(CLUSTER_API_ERR_110);
    }
  }

  ResponseEntity<ApiResponse> deleteSchema(String topicName, String kafkaEnvId, int tenantId)
      throws KlawException {
    log.info("delete schema subject on cluster {} {}", topicName, kafkaEnvId);
    getClusterApiProperties(tenantId);
    ResponseEntity<ApiResponse> response;
    ClusterTopicRequest clusterTopicRequest;
    try {
      Env envSelected = manageDatabase.getHandleDbRequests().getEnvDetails(kafkaEnvId, tenantId);
      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.KAFKA, tenantId)
              .get(envSelected.getClusterId());
      clusterTopicRequest =
          ClusterTopicRequest.builder()
              .env(kwClusters.getBootstrapServers())
              .protocol(kwClusters.getProtocol())
              .clusterName(kwClusters.getClusterName() + kwClusters.getClusterId())
              .topicName(topicName)
              .build();

      String uri;

      uri = clusterConnUrl + URI_DELETE_SCHEMAS;
      if (envSelected.getAssociatedEnv() != null) {
        // get associated schema env
        Env schemaEnvSelected =
            manageDatabase
                .getHandleDbRequests()
                .getEnvDetails(envSelected.getAssociatedEnv().getId(), tenantId);
        KwClusters kwClustersSchemaEnv =
            manageDatabase
                .getClusters(KafkaClustersType.SCHEMA_REGISTRY, tenantId)
                .get(schemaEnvSelected.getClusterId());
        clusterTopicRequest =
            clusterTopicRequest.toBuilder()
                .deleteAssociatedSchema(true)
                .schemaClusterIdentification(
                    kwClustersSchemaEnv.getClusterName() + kwClustersSchemaEnv.getClusterId())
                .schemaEnv(kwClustersSchemaEnv.getBootstrapServers())
                .schemaEnvProtocol(kwClustersSchemaEnv.getProtocol())
                .build();
      }

      HttpHeaders headers = createHeaders(clusterApiUser);
      HttpEntity<ClusterTopicRequest> request = new HttpEntity<>(clusterTopicRequest, headers);
      response = getRestTemplate(null).postForEntity(uri, request, ApiResponse.class);
    } catch (Exception e) {
      log.error("deleteSchema {}", topicName, e);
      return throwCommonErrors(e, CLUSTER_API_ERR_123);
    }
    return response;
  }

  private ResponseEntity<ApiResponse> throwCommonErrors(Exception e, String clusterApiErr123)
      throws KlawException {
    if (e.getMessage().contains(CLUSTER_API_ERR_120)
        || e.getMessage().contains(CLUSTER_API_ERR_121)) {
      return new ResponseEntity<>(
          ApiResponse.notOk(CLUSTER_API_ERR_118), HttpStatus.INTERNAL_SERVER_ERROR);
    } else if (e.getMessage().contains("Cannot connect to cluster.")) {
      return new ResponseEntity<>(
          ApiResponse.notOk(CLUSTER_API_ERR_119), HttpStatus.INTERNAL_SERVER_ERROR);
    }
    throw new KlawException(clusterApiErr123);
  }

  public ResponseEntity<ApiResponse> postSchema(
      SchemaRequest schemaRequest, String env, String topicName, int tenantId)
      throws KlawException {
    log.info("postSchema {} {}", topicName, env);
    getClusterApiProperties(tenantId);
    ResponseEntity<ApiResponse> response;
    try {
      boolean forceReg = Objects.requireNonNullElse(schemaRequest.getForceRegister(), false);
      String uri = clusterConnUrl + URI_POST_SCHEMA;

      Env envSelected = manageDatabase.getHandleDbRequests().getEnvDetails(env, tenantId);
      log.debug("forceRegister set to : {}", forceReg);
      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.SCHEMA_REGISTRY, tenantId)
              .get(envSelected.getClusterId());
      ClusterSchemaRequest clusterSchemaRequest =
          ClusterSchemaRequest.builder()
              .protocol(kwClusters.getProtocol())
              .env(kwClusters.getBootstrapServers())
              .topicName(topicName)
              .fullSchema(schemaRequest.getSchemafull())
              .clusterIdentification(kwClusters.getClusterName() + kwClusters.getClusterId())
              .forceRegister(forceReg)
              .schemaType(schemaRequest.getSchemaType())
              .build();

      HttpHeaders headers = createHeaders(clusterApiUser);
      HttpEntity<ClusterSchemaRequest> request = new HttpEntity<>(clusterSchemaRequest, headers);
      response = getRestTemplate(null).postForEntity(uri, request, ApiResponse.class);
    } catch (Exception e) {
      log.error("Error from postSchema ", e);
      if (e.getMessage().contains(CLUSTER_API_ERR_120)
          || e.getMessage().contains(CLUSTER_API_ERR_121)) {
        return new ResponseEntity<>(
            ApiResponse.notOk(CLUSTER_API_ERR_118), HttpStatus.INTERNAL_SERVER_ERROR);
      }
      throw new KlawException(CLUSTER_API_ERR_111);
    }
    return response;
  }

  public ResponseEntity<ApiResponse> resetSchemaInfoCache(String kafkaEnvId, int tenantId)
      throws KlawException {
    log.info("resetSchemaInfoCache {}", kafkaEnvId);
    getClusterApiProperties(tenantId);
    ResponseEntity<ApiResponse> response =
        new ResponseEntity<>(
            ApiResponse.notOk(CLUSTER_API_ERR_118), HttpStatus.INTERNAL_SERVER_ERROR);

    try {
      String uri = clusterConnUrl + URI_SCHEMA_RESET_CACHE;
      Env envSelected = manageDatabase.getHandleDbRequests().getEnvDetails(kafkaEnvId, tenantId);
      if (envSelected.getAssociatedEnv() != null) {
        // get associated schema env
        Env schemaEnvSelected =
            manageDatabase
                .getHandleDbRequests()
                .getEnvDetails(envSelected.getAssociatedEnv().getId(), tenantId);

        KwClusters kwClusters =
            manageDatabase
                .getClusters(KafkaClustersType.SCHEMA_REGISTRY, tenantId)
                .get(schemaEnvSelected.getClusterId());
        ClusterSchemaRequest clusterSchemaRequest =
            ClusterSchemaRequest.builder()
                .protocol(kwClusters.getProtocol())
                .env(kwClusters.getBootstrapServers())
                .clusterIdentification(kwClusters.getClusterName() + kwClusters.getClusterId())
                .build();

        HttpHeaders headers = createHeaders(clusterApiUser);
        HttpEntity<ClusterSchemaRequest> request = new HttpEntity<>(clusterSchemaRequest, headers);
        response = getRestTemplate(null).postForEntity(uri, request, ApiResponse.class);
      }
    } catch (Exception e) {
      log.error("Error from resetCache ", e);
      if (e.getMessage().contains(CLUSTER_API_ERR_120)
          || e.getMessage().contains(CLUSTER_API_ERR_121)) {
        return new ResponseEntity<>(
            ApiResponse.notOk(CLUSTER_API_ERR_118), HttpStatus.INTERNAL_SERVER_ERROR);
      }
      throw new KlawException(CLUSTER_API_ERR_111);
    }

    return response;
  }

  public ResponseEntity<ApiResponse> validateSchema(
      String fullSchema, String env, String topicName, int tenantId, SchemaType schemaType)
      throws KlawException {
    log.info("postSchema {} {}", topicName, env);
    getClusterApiProperties(tenantId);
    try {
      String uri = clusterConnUrl + URI_VALIDATE_SCHEMA;
      Env envSelected = manageDatabase.getHandleDbRequests().getEnvDetails(env, tenantId);

      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.SCHEMA_REGISTRY, tenantId)
              .get(envSelected.getClusterId());
      ClusterSchemaRequest clusterSchemaRequest =
          ClusterSchemaRequest.builder()
              .protocol(kwClusters.getProtocol())
              .env(kwClusters.getBootstrapServers())
              .topicName(topicName)
              .fullSchema(fullSchema)
              .clusterIdentification(kwClusters.getClusterName() + kwClusters.getClusterId())
              .schemaType(schemaType)
              .build();

      HttpHeaders headers = createHeaders(clusterApiUser);
      headers.setContentType(MediaType.APPLICATION_JSON);

      HttpEntity<ClusterSchemaRequest> request = new HttpEntity<>(clusterSchemaRequest, headers);
      return getRestTemplate(null).postForEntity(uri, request, ApiResponse.class);
    } catch (Exception e) {
      log.error("Error from Validating Schema. ", e);
      throw new KlawException(CLUSTER_API_ERR_112);
    }
  }

  public TreeMap<Integer, Map<String, Object>> getAvroSchema(
      String schemaRegistryHost,
      KafkaSupportedProtocol protocol,
      String clusterIdentification,
      String topicName,
      int tenantId)
      throws Exception {
    log.info("getAvroSchema {} {}", schemaRegistryHost, topicName);
    getClusterApiProperties(tenantId);
    TreeMap<Integer, Map<String, Object>> allVersionSchemas =
        new TreeMap<>(Collections.reverseOrder());
    try {
      String uriGetTopicsFull =
          clusterConnUrl
              + URI_GET_SCHEMA
              + schemaRegistryHost
              + URL_DELIMITER
              + String.join(URL_DELIMITER, protocol.getName(), clusterIdentification, topicName);

      ResponseEntity<TreeMap<String, Map<String, Object>>> treeMapResponseEntity =
          getRestTemplate(null)
              .exchange(
                  uriGetTopicsFull,
                  HttpMethod.GET,
                  getHttpEntity(),
                  new ParameterizedTypeReference<>() {});

      for (String schemaVersion :
          Objects.requireNonNull(treeMapResponseEntity.getBody()).keySet()) {
        allVersionSchemas.put(
            Integer.parseInt(schemaVersion), treeMapResponseEntity.getBody().get(schemaVersion));
      }

      return allVersionSchemas;
    } catch (Exception e) {
      log.error("Error from getAvroSchema ", e);
      throw new KlawException(CLUSTER_API_ERR_113);
    }
  }

  public SchemasInfoOfClusterResponse getSchemasFromCluster(
      String schemaRegistryHost,
      KafkaSupportedProtocol protocol,
      String clusterIdentification,
      int tenantId)
      throws Exception {
    log.info("getAvroSchemas {}", schemaRegistryHost);
    getClusterApiProperties(tenantId);

    try {
      String uriGetTopicsFull =
          clusterConnUrl
              + String.join(
                  URL_DELIMITER,
                  URI_SCHEMA,
                  "bootstrapServers",
                  schemaRegistryHost,
                  "protocol",
                  protocol.getName(),
                  "clusterIdentification",
                  clusterIdentification);

      ResponseEntity<SchemasInfoOfClusterResponse> responseEntity =
          getRestTemplate(null)
              .exchange(
                  uriGetTopicsFull,
                  HttpMethod.GET,
                  getHttpEntity(),
                  new ParameterizedTypeReference<>() {});

      return responseEntity.getBody();
    } catch (Exception e) {
      log.error("Error from getSchemasFromCluster ", e);
      throw new KlawException(CLUSTER_API_ERR_113);
    }
  }

  public Map<String, Object> getConnectorDetails(
      String connectorName,
      String kafkaConnectHost,
      KafkaSupportedProtocol protocol,
      String clusterIdentification,
      int tenantId)
      throws KlawException {
    log.info("getConnectorDetails {} {}", connectorName, kafkaConnectHost);
    getClusterApiProperties(tenantId);
    try {
      String uriGetTopics =
          String.join(
              URL_DELIMITER,
              URI_CONNECTOR_DETAILS,
              connectorName,
              kafkaConnectHost,
              protocol.getName(),
              clusterIdentification);
      String uriGetConnectorsFull = clusterConnUrl + uriGetTopics;

      ResponseEntity<Map<String, Object>> s =
          getRestTemplate(null)
              .exchange(
                  uriGetConnectorsFull,
                  HttpMethod.GET,
                  getHttpEntity(),
                  new ParameterizedTypeReference<>() {});

      return s.getBody();
    } catch (Exception e) {
      log.error("Error from getConnectorDetails ", e);
      throw new KlawException(String.format(CLUSTER_API_ERR_114, connectorName));
    }
  }

  public ConnectorsStatus getAllKafkaConnectors(
      String kafkaConnectHost,
      String protocol,
      String clusterIdentification,
      int tenantId,
      boolean getConnectorsStatuses)
      throws KlawException {
    log.info("getAllKafkaConnectors {}", kafkaConnectHost);
    getClusterApiProperties(tenantId);
    try {
      String uriGetTopics =
          URI_GET_ALL_CONNECTORS
              + kafkaConnectHost
              + "/"
              + protocol
              + "/"
              + clusterIdentification
              + URI_CONNECTOR_STATUS
              + getConnectorsStatuses;
      String uriGetConnectorsFull = clusterConnUrl + uriGetTopics;

      ResponseEntity<ConnectorsStatus> responseEntity =
          getRestTemplate(null)
              .exchange(
                  uriGetConnectorsFull,
                  HttpMethod.GET,
                  getHttpEntity(),
                  new ParameterizedTypeReference<>() {});

      return responseEntity.getBody();
    } catch (Exception e) {
      log.error("Error from getAllKafkaConnectors ", e);
      throw new KlawException(CLUSTER_API_ERR_115);
    }
  }

  public ApiResponse restartConnector(
      KafkaConnectorRestartModel kafkaConnectorRestartModel, int tenantId) throws KlawException {
    log.info("restartConnector {}", kafkaConnectorRestartModel.getConnectorName());
    getClusterApiProperties(tenantId);
    try {
      Env envSelected =
          manageDatabase
              .getHandleDbRequests()
              .getEnvDetails(kafkaConnectorRestartModel.getEnvId(), tenantId);
      ResponseEntity<ApiResponse> response;

      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.KAFKA_CONNECT, tenantId)
              .get(envSelected.getClusterId());

      String uriPostConnectorsFull = clusterConnUrl + URI_POST_RESTART_CONNECTOR;
      ClusterConnectorRequest clusterConnectorRequest =
          ClusterConnectorRequest.builder()
              .env(kwClusters.getBootstrapServers())
              .connectorName(kafkaConnectorRestartModel.getConnectorName())
              .connectorConfig("")
              .protocol(kwClusters.getProtocol())
              .clusterIdentification(kwClusters.getClusterName() + kwClusters.getClusterId())
              .includeFailedTasksOnly(kafkaConnectorRestartModel.isIncludeOnlyFailedTasks())
              .build();

      HttpHeaders headers = createHeaders(clusterApiUser);
      HttpEntity<ClusterConnectorRequest> request =
          new HttpEntity<>(clusterConnectorRequest, headers);
      response =
          getRestTemplate(null)
              .exchange(
                  uriPostConnectorsFull,
                  HttpMethod.POST,
                  request,
                  new ParameterizedTypeReference<>() {});

      return response.getBody();

    } catch (Exception e) {
      log.error("Error from getAllKafkaConnectors ", e);
      throw new KlawException(CLUSTER_API_ERR_115);
    }
  }

  public Map<String, String> retrieveMetrics(String jmxUrl, String objectName, int tenantId)
      throws KlawException {
    log.info("retrieveMetrics {} {}", jmxUrl, objectName);
    getClusterApiProperties(tenantId);
    try {
      MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
      params.add("jmxUrl", jmxUrl);
      params.add("objectName", objectName);

      String uriGetTopicsFull = clusterConnUrl + URI_GET_METRICS;
      RestTemplate restTemplate = getRestTemplate(null);

      HttpHeaders headers = createHeaders(clusterApiUser);
      headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
      HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(params, headers);

      ResponseEntity<HashMap<String, String>> s =
          restTemplate.exchange(
              uriGetTopicsFull, HttpMethod.POST, entity, new ParameterizedTypeReference<>() {});

      return Objects.requireNonNull(s.getBody());

    } catch (Exception e) {
      log.error("Error from  retrieveMetrics {} ", jmxUrl, e);
      throw new KlawException(CLUSTER_API_ERR_116);
    }
  }

  public ApiResponse resetConsumerOffsets(
      ResetConsumerGroupOffsetsRequest resetConsumerGroupOffsetsRequest,
      String environmentId,
      int tenantId)
      throws KlawException {
    log.info("ResetConsumerGroupOffsetsRequest {}", resetConsumerGroupOffsetsRequest);
    getClusterApiProperties(tenantId);
    try {
      Env envSelected = manageDatabase.getHandleDbRequests().getEnvDetails(environmentId, tenantId);
      ResponseEntity<ApiResponse> response;

      KwClusters kwClusters =
          manageDatabase
              .getClusters(KafkaClustersType.KAFKA, tenantId)
              .get(envSelected.getClusterId());

      String uriResetConsumerOffsets =
          clusterConnUrl
              + URI_CONSUMER_OFFSETS_RESET
              + kwClusters.getBootstrapServers()
              + "/"
              + kwClusters.getProtocol()
              + "/"
              + kwClusters.getClusterName()
              + kwClusters.getClusterId();

      HttpHeaders headers = createHeaders(clusterApiUser);
      HttpEntity<ResetConsumerGroupOffsetsRequest> request =
          new HttpEntity<>(resetConsumerGroupOffsetsRequest, headers);
      response =
          getRestTemplate(null)
              .exchange(
                  uriResetConsumerOffsets,
                  HttpMethod.POST,
                  request,
                  new ParameterizedTypeReference<>() {});
      updateEnvStatus(response, manageDatabase, tenantId, environmentId);
      return response.getBody();

    } catch (Exception e) {
      log.error("Error from resetConsumerOffsets ", e);
      if (e.getMessage().contains(CLUSTER_API_ERR_120)
          || e.getMessage().contains(CLUSTER_API_ERR_121)) {
        return ApiResponse.notOk(CLUSTER_API_ERR_118);
      }
      throw new KlawException(CLUSTER_API_ERR_124);
    }
  }

  // to connect to cluster api and other Klaw instances over https
  @PostConstruct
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

  private HttpHeaders createHeaders(String username) throws KlawException {
    HttpHeaders httpHeaders = new HttpHeaders();
    String authHeader = "Bearer " + generateToken(username);
    httpHeaders.set("Authorization", authHeader);
    httpHeaders.setContentType(MediaType.APPLICATION_JSON);

    return httpHeaders;
  }

  private String generateToken(String username) throws KlawException {
    if (clusterApiAccessBase64Secret.isBlank()) {
      log.error(CLUSTER_API_ERR_117);
      throw new KlawException(CLUSTER_API_ERR_117);
    }

    Key hmacKey =
        new SecretKeySpec(
            Base64.decodeBase64(clusterApiAccessBase64Secret),
            SignatureAlgorithm.HS256.getJcaName());
    Instant now = Instant.now();

    return Jwts.builder()
        .claim("name", username)
        .subject(username)
        .id(UUID.randomUUID().toString())
        .issuedAt(Date.from(now))
        .expiration(Date.from(now.plus(3L, ChronoUnit.MINUTES))) // expiry in 3 minutes
        .signWith(hmacKey)
        .compact();
  }

  private HttpEntity<String> getHttpEntity() throws KlawException {
    HttpHeaders headers = createHeaders(clusterApiUser);

    headers.add("Accept", MediaType.APPLICATION_JSON_VALUE);
    headers.add("User-Agent", "klaw-core");
    return new HttpEntity<>(headers);
  }
}
