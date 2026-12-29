package io.aiven.klaw.service;

import static io.aiven.klaw.error.KlawErrorMessages.TOPICS_VLD_ERR_121;
import static io.aiven.klaw.helpers.KwConstants.KLAW_OPTIONAL_PERMISSION_NEW_TOPIC_CREATION_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.aiven.klaw.UtilMethods;
import io.aiven.klaw.config.ManageDatabase;
import io.aiven.klaw.dao.CRUDResponse;
import io.aiven.klaw.dao.Env;
import io.aiven.klaw.dao.KwClusters;
import io.aiven.klaw.dao.MessageSchema;
import io.aiven.klaw.dao.Topic;
import io.aiven.klaw.dao.TopicRequest;
import io.aiven.klaw.dao.UserInfo;
import io.aiven.klaw.error.KlawException;
import io.aiven.klaw.error.KlawNotAuthorizedException;
import io.aiven.klaw.helpers.KwConstants;
import io.aiven.klaw.helpers.db.rdbms.HandleDbRequestsJdbc;
import io.aiven.klaw.model.ApiResponse;
import io.aiven.klaw.model.KwTenantConfigModel;
import io.aiven.klaw.model.TopicConfigEntry;
import io.aiven.klaw.model.TopicInfo;
import io.aiven.klaw.model.enums.AclPatternType;
import io.aiven.klaw.model.enums.AclType;
import io.aiven.klaw.model.enums.ApiResultStatus;
import io.aiven.klaw.model.enums.PermissionType;
import io.aiven.klaw.model.enums.RequestOperationType;
import io.aiven.klaw.model.enums.RequestStatus;
import io.aiven.klaw.model.requests.TopicRequestModel;
import io.aiven.klaw.model.response.TopicDetailsPerEnv;
import io.aiven.klaw.model.response.TopicRequestsResponseModel;
import io.aiven.klaw.model.response.TopicTeamResponse;
import java.sql.SQLDataException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(SpringExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class TopicControllerServiceTest {

  public static final String TOPIC_1 = "topic1";
  public static final String EXPECTED_SUCCESS_RESPONSE =
      "Topic Status: success, TopicSchemaStatus: success";
  @Mock private ClusterApiService clusterApiService;

  @Mock private UserDetails userDetails;

  @Mock private UserInfo userInfo;

  @Mock private ManageDatabase manageDatabase;

  @Mock private HandleDbRequestsJdbc handleDbRequests;

  @Mock CommonUtilsService commonUtilsService;

  @Mock private MailUtils mailService;

  private TopicControllerService topicControllerService;

  @Mock RolesPermissionsControllerService rolesPermissionsControllerService;

  @Mock Map<Integer, KwTenantConfigModel> tenantConfig;

  @Mock KwTenantConfigModel tenantConfigModel;

  @Captor ArgumentCaptor<TopicRequest> topicRequestCaptor;
  private Env env;

  private UtilMethods utilMethods;

  @BeforeEach
  public void setUp() throws Exception {
    this.topicControllerService = new TopicControllerService(clusterApiService, mailService);
    utilMethods = new UtilMethods();
    this.env = new Env();
    env.setId("1");
    env.setName("DEV");
    ReflectionTestUtils.setField(topicControllerService, "manageDatabase", manageDatabase);
    ReflectionTestUtils.setField(topicControllerService, "mailService", mailService);
    ReflectionTestUtils.setField(topicControllerService, "commonUtilsService", commonUtilsService);
    ReflectionTestUtils.setField(
        topicControllerService,
        "rolesPermissionsControllerService",
        rolesPermissionsControllerService);

    when(manageDatabase.getHandleDbRequests()).thenReturn(handleDbRequests);
    when(commonUtilsService.getPrincipal()).thenReturn(userDetails);
    when(commonUtilsService.isNotAuthorizedUser(any(), any(PermissionType.class))).thenReturn(true);
  }

  @Test
  @Order(1)
  public void createTopicsSuccessAdvancedTopicConfigs()
      throws KlawException, KlawNotAuthorizedException {
    Map<String, String> resultMap = new HashMap<>();
    resultMap.put("result", ApiResultStatus.SUCCESS.value);

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(handleDbRequests.requestForTopic(any())).thenReturn(resultMap);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    ApiResponse apiResponse =
        topicControllerService.createTopicsCreateRequest(getTopicWithAdvancedConfigs());
    assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);
  }

  @Test
  @Order(2)
  public void createTopicsSuccessDefaultValues() throws KlawException, KlawNotAuthorizedException {
    Map<String, String> resultMap = new HashMap<>();
    resultMap.put("result", ApiResultStatus.SUCCESS.value);

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(handleDbRequests.requestForTopic(any())).thenReturn(resultMap);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    ApiResponse apiResponse =
        topicControllerService.createTopicsCreateRequest(getTopicWithDefaultConfigs());
    assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);
  }

  // invalid partitions
  @Test
  @Order(3)
  public void createTopicsFailureInvalidPartitions()
      throws KlawException, KlawNotAuthorizedException {
    Map<String, String> resultMap = new HashMap<>();
    resultMap.put("result", "failure");

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(handleDbRequests.requestForTopic(any())).thenReturn(resultMap);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    ApiResponse apiResponse = topicControllerService.createTopicsCreateRequest(getFailureTopic1());
    assertThat(apiResponse.getMessage()).contains("failure");
  }

  @Test
  @Order(4)
  public void createTopicsFailureInvalidClusterTenantIds()
      throws KlawException, KlawNotAuthorizedException {

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvListsIncorrect1());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    Map<String, String> res = new HashMap<>();
    res.put("result", ApiResultStatus.FAILURE.value);
    when(handleDbRequests.requestForTopic(any())).thenReturn(res);

    ApiResponse apiResponse = topicControllerService.createTopicsCreateRequest(getFailureTopic1());
    assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.FAILURE.value);
  }

  @Test
  @Order(5)
  public void createTopicsFailureInvalidTopicDescriptionLength()
      throws KlawException, KlawNotAuthorizedException {

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvListsIncorrect1());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    SQLDataException causeException =
        new SQLDataException(
            "Seed size for the object exceeds the\n"
                + "column size in the database. Value too long for column...");
    DataIntegrityViolationException exception =
        new DataIntegrityViolationException("Error message", causeException);
    when(handleDbRequests.requestForTopic(any())).thenThrow(exception);

    ApiResponse apiResponse =
        topicControllerService.createTopicsCreateRequest(getFailureTopicWithLongDescription());
    assertThat(apiResponse.getMessage())
        .isEqualTo("Failure. Topic description exceeds allowed length.");
  }

  @Test
  @Order(6)
  public void createTopicDeleteRequestFailureTopicAlreadyExists() {
    String topicName = "testtopic1";
    String envId = "1";
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(getListTopicRequests());
    when(handleDbRequests.existsTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(true);
    try {
      ApiResponse apiResponse =
          topicControllerService.createTopicDeleteRequest(topicName, envId, false);
      assertThat(apiResponse.getMessage())
          .isEqualTo("Failure. A delete topic request already exists.");
    } catch (KlawException | KlawNotAuthorizedException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  @Order(7)
  public void createTopicDeleteRequestFailureNotOwnerTeamOfTopic() {
    String topicName = "testtopic1";
    String envId = "1";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    when(handleDbRequests.existsTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(false);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    try {
      ApiResponse apiResponse =
          topicControllerService.createTopicDeleteRequest(topicName, envId, false);
      assertThat(apiResponse.getMessage())
          .isEqualTo(
              "Failure. Sorry, you cannot delete this topic, as you are not part of this team.");
    } catch (KlawException | KlawNotAuthorizedException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  @Order(8)
  public void createTopicDeleteRequestFailureTopicWithSubscriptions() {
    String topicName = "testtopic1";
    String envId = "1";
    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(1);
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    when(handleDbRequests.getSyncAcls(anyString(), anyString(), anyInt()))
        .thenReturn(utilMethods.getAcls());
    try {
      ApiResponse apiResponse =
          topicControllerService.createTopicDeleteRequest(topicName, envId, false);
      assertThat(apiResponse.getMessage())
          .isEqualTo(
              "Failure. There are existing subscriptions for topic. Please get them deleted before.");
    } catch (KlawException | KlawNotAuthorizedException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  @Order(9)
  public void createTopicDeleteRequestFailureTopicNotInCluster() {
    String topicName = "testtopic1";
    String envId = "2";
    stubUserInfo();
    when(userInfo.getTeamId()).thenReturn(1);
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(commonUtilsService.getTeamId(anyString())).thenReturn(1);
    try {
      ApiResponse apiResponse =
          topicControllerService.createTopicDeleteRequest(topicName, envId, false);
      assertThat(apiResponse.getMessage())
          .isEqualTo("Failure. Topic not found on cluster: " + topicName);
    } catch (KlawException | KlawNotAuthorizedException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  @Order(10)
  public void createTopicDeleteRequestSuccessDefaultValues() {
    String topicName = "testtopic1";
    String envId = "1";
    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(1);
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    when(handleDbRequests.getSyncAcls(anyString(), anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    Map<String, String> deleteReqResult = new HashMap<>();
    deleteReqResult.put("result", ApiResultStatus.SUCCESS.value);
    when(handleDbRequests.requestForTopic(any())).thenReturn(deleteReqResult);
    try {
      ApiResponse apiResponse =
          topicControllerService.createTopicDeleteRequest(topicName, envId, false);
      assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);
    } catch (KlawException e) {
      throw new RuntimeException(e);
    } catch (KlawNotAuthorizedException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  @Order(11)
  public void createClaimTopicRequestFailureRequestAlreadyExists() {
    String topicName = "testtopic1";
    String envId = "1";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(getListTopicRequests());
    when(handleDbRequests.existsTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(true);
    try {
      ApiResponse apiResponse = topicControllerService.createClaimTopicRequest(topicName, envId);
      assertThat(apiResponse.getMessage())
          .isEqualTo("Failure. A request already exists for this topic.");
    } catch (KlawException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  @Order(12)
  public void createClaimTopicRequestSuccessDefaultValues() {
    String topicName = "testtopic1";
    String envId = "1";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    List<UserInfo> userList = utilMethods.getUserInfoList("testuser", "");
    userList.get(0).setTeamId(1);
    when(handleDbRequests.getAllUsersInfo(anyInt())).thenReturn(userList);
    Map<String, String> claimReqResult = new HashMap<>();
    claimReqResult.put("result", ApiResultStatus.SUCCESS.value);
    when(handleDbRequests.requestForTopic(any())).thenReturn(claimReqResult);
    try {
      ApiResponse apiResponse = topicControllerService.createClaimTopicRequest(topicName, envId);
      assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);
    } catch (KlawException e) {
      throw new RuntimeException(e);
    }
  }

  @Test
  @Order(13)
  public void getTopicRequests() {
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(handleDbRequests.getAllTopicRequests(
            anyString(), anyString(), eq(null), eq(null), eq(null), eq(false), anyInt()))
        .thenReturn(getListTopicRequests());
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFRATEAM");

    List<TopicRequestsResponseModel> listTopicRqs =
        topicControllerService.getTopicRequests(
            "1",
            "",
            null,
            "all",
            null,
            null,
            io.aiven.klaw.model.enums.Order.ASC_REQUESTED_TIME,
            false);
    assertThat(listTopicRqs).hasSize(2);
  }

  @Test
  @Order(14)
  public void getTopicRequestsClaimType() {
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    List<TopicRequest> topicRequests = getListTopicRequests();
    topicRequests.get(0).setRequestOperationType(RequestOperationType.CLAIM.value);
    when(handleDbRequests.getAllTopicRequests(
            anyString(), anyString(), eq(null), eq(null), eq(null), eq(false), anyInt()))
        .thenReturn(topicRequests);
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFRATEAM");
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(utilMethods.getTopics());

    List<TopicRequestsResponseModel> listTopicRqs =
        topicControllerService.getTopicRequests(
            "1",
            "",
            null,
            "all",
            null,
            null,
            io.aiven.klaw.model.enums.Order.ASC_REQUESTED_TIME,
            false);
    assertThat(listTopicRqs).hasSize(2);
  }

  @Test
  @Order(15)
  public void getTopicRequestsOtherType() {
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    List<TopicRequest> topicRequests = getListTopicRequests();
    topicRequests.get(0).setRequestOperationType(RequestOperationType.CLAIM.value);
    when(handleDbRequests.getAllTopicRequests(
            anyString(), anyString(), eq(null), eq(null), eq(null), eq(false), anyInt()))
        .thenReturn(topicRequests);
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFRATEAM");
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(utilMethods.getTopics());

    List<TopicRequestsResponseModel> listTopicRqs =
        topicControllerService.getTopicRequests(
            "1",
            "",
            null,
            "created",
            null,
            null,
            io.aiven.klaw.model.enums.Order.ASC_REQUESTED_TIME,
            false);
    assertThat(listTopicRqs).hasSize(2);
  }

  @Test
  @Order(16)
  public void getTopicTeamOnlyFailureNoTopicsFound() {
    String topicName = "testtopic";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    TopicTeamResponse topicTeamMap =
        topicControllerService.getTopicTeamOnly(topicName, AclPatternType.PREFIXED);
    assertThat(topicTeamMap.getError()).contains("There are no topics found with this prefix.");
  }

  @Test
  @Order(17)
  public void getTopicTeamOnlyFailurePrefixInMultipleTeams() {
    String topicName = "testtopic";
    List<Topic> topicList = utilMethods.getTopics();
    Topic topic = new Topic();
    topic.setTopicname("testtopic2");
    topic.setEnvironment("1");
    topicList.add(topic);

    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getAllTopics(anyInt())).thenReturn(topicList);
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    TopicTeamResponse topicTeamMap =
        topicControllerService.getTopicTeamOnly(topicName, AclPatternType.PREFIXED);
    assertThat(topicTeamMap.getError())
        .contains("There are at least two topics with same prefix owned by different teams.");
  }

  @Test
  @Order(18)
  public void getTopicTeamOnlySuccessPatternPrefixed() {
    String topicName = "testtopic";
    String teamName = "TestTeam";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getAllTopics(anyInt())).thenReturn(utilMethods.getTopics());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn(teamName);
    TopicTeamResponse topicTeamMap =
        topicControllerService.getTopicTeamOnly(topicName, AclPatternType.PREFIXED);
    assertThat(topicTeamMap.getTeam()).isEqualTo(teamName);
  }

  @Test
  @Order(19)
  public void getTopicTeamOnlySuccessPatternLiteral() {
    String topicName = "testtopic";
    String teamName = "TestTeam";
    stubUserInfo();
    List<Topic> topicList = utilMethods.getTopics();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt())).thenReturn(topicList);
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn(teamName);
    TopicTeamResponse topicTeamMap =
        topicControllerService.getTopicTeamOnly(topicName, AclPatternType.LITERAL);
    assertThat(topicTeamMap.getTeam()).isEqualTo(teamName);
  }

  @Test
  @Order(20)
  public void getCreatedTopicRequests() {
    List<TopicRequest> listTopicReqs = new ArrayList<>();
    listTopicReqs.add(getCorrectTopicDao());
    listTopicReqs.add(getCorrectTopicDao());

    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(handleDbRequests.getCreatedTopicRequests(
            anyString(),
            anyString(),
            anyBoolean(),
            anyInt(),
            eq(null),
            eq(null),
            eq(null),
            eq(null)))
        .thenReturn(listTopicReqs);
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFTATEAM");

    List<TopicRequestsResponseModel> topicList =
        topicControllerService.getTopicRequestsForApprover(
            "1",
            "",
            "all",
            null,
            null,
            null,
            null,
            io.aiven.klaw.model.enums.Order.ASC_REQUESTED_TIME);

    assertThat(topicList).hasSize(2);
  }

  @Test
  @Order(21)
  public void getCreatedTopicRequestsWithMoreElements() {
    List<TopicRequest> listTopicReqs = new ArrayList<>();
    listTopicReqs.add(getTopicRequest(TOPIC_1));
    listTopicReqs.add(getTopicRequest("topic2"));
    listTopicReqs.add(getTopicRequest("topic3"));
    listTopicReqs.add(getTopicRequest("topic4"));
    listTopicReqs.add(getTopicRequest("topic5"));

    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(handleDbRequests.getCreatedTopicRequests(
            anyString(),
            anyString(),
            anyBoolean(),
            anyInt(),
            eq(null),
            eq(null),
            eq(null),
            eq(null)))
        .thenReturn(listTopicReqs);
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFTATEAM");

    List<TopicRequestsResponseModel> topicList =
        topicControllerService.getTopicRequestsForApprover(
            "1",
            "",
            "all",
            null,
            null,
            null,
            null,
            io.aiven.klaw.model.enums.Order.ASC_REQUESTED_TIME);

    assertThat(topicList).hasSize(5);
    assertThat(topicList.get(0).getTopicpartitions()).isEqualTo(2);
    assertThat(topicList.get(0).getTopicname()).isEqualTo(TOPIC_1);
    assertThat(topicList.get(1).getTopicname()).isEqualTo("topic2");
  }

  @Test
  @Order(22)
  public void deleteTopicRequests() throws KlawException {
    when(handleDbRequests.deleteTopicRequest(anyInt(), anyString(), anyInt()))
        .thenReturn(ApiResultStatus.SUCCESS.value);
    when(mailService.getUserName(any())).thenReturn("uiuser1");
    ApiResponse resultResp = topicControllerService.deleteTopicRequests("1001");
    assertThat(resultResp.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);
  }

  @Test
  @Order(23)
  public void approveTopicRequests() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    ApiResponse apiResponse = ApiResponse.SUCCESS;

    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(101);
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(handleDbRequests.updateTopicRequest(any(), anyString()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(clusterApiService.approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean()))
        .thenReturn(new ResponseEntity<>(apiResponse, HttpStatus.OK));
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests(topicId + "");
    assertThat(apiResponse1.getMessage()).isEqualTo("Topic Status: success");
  }

  @Test
  @Order(24)
  public void approveTopicClaimRequests() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    topicRequest.setRequestOperationType(RequestOperationType.CLAIM.value);
    topicRequest.setApprovingTeamId("101");
    ApiResponse apiResponse = ApiResponse.SUCCESS;

    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(handleDbRequests.updateTopicRequest(any(), anyString()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(clusterApiService.approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean()))
        .thenReturn(new ResponseEntity<>(apiResponse, HttpStatus.OK));
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(handleDbRequests.addToSynctopics(any()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(handleDbRequests.updateTopicRequestStatus(any(), anyString()))
        .thenReturn(ApiResultStatus.SUCCESS.value);

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests(topicId + "");
    assertThat(apiResponse1.getMessage()).isEqualTo("Topic Status: success");
  }

  @Test
  @Order(25)
  public void approveTopicUpdateRequests() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    topicRequest.setRequestOperationType(RequestOperationType.UPDATE.value);
    ApiResponse apiResponse = ApiResponse.SUCCESS;

    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(handleDbRequests.updateTopicRequest(any(), anyString()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(clusterApiService.approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean()))
        .thenReturn(new ResponseEntity<>(apiResponse, HttpStatus.OK));
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFRATEAM");
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests(topicId + "");
    assertThat(apiResponse1.getMessage()).isEqualTo("Topic Status: success");
  }

  @Test
  @Order(26)
  public void approveTopicRequestsFailureResponseFromCluster() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    ApiResponse apiResponse = ApiResponse.FAILURE;

    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(handleDbRequests.updateTopicRequest(any(), anyString()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(clusterApiService.approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean()))
        .thenReturn(new ResponseEntity<>(apiResponse, HttpStatus.OK));
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests("" + topicId);
    assertThat(apiResponse1.getMessage()).isEqualTo("Topic Status: failure");
  }

  @Test
  @Order(27)
  public void approveTopicRequestsFailureNotAllowed() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    topicRequest.setRequestor("kwusera");

    stubUserInfo();
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests("" + topicId);
    assertThat(apiResponse1.getMessage())
        .isEqualTo("You are not allowed to approve your own topic requests.");
  }

  @Test
  @Order(28)
  public void getAllTopics() {
    stubUserInfo();

    when(commonUtilsService.getTopics(any(), any(), anyInt())).thenReturn(utilMethods.getTopics());

    List<String> result = topicControllerService.getAllTopics(false, "DEV");
    assertThat(result).hasSize(1);
    assertThat(result.get(0)).isEqualTo("testtopic");
  }

  @Test
  @Order(29)
  public void getAllTopicsForMyTeam() {
    stubUserInfo();
    when(commonUtilsService.getTopics(any(), any(), anyInt())).thenReturn(utilMethods.getTopics());
    when(commonUtilsService.getTeamId(anyString())).thenReturn(3);

    List<String> result = topicControllerService.getAllTopics(true, "DEV");
    assertThat(result).hasSize(1);
    assertThat(result.get(0)).isEqualTo("testtopic");
  }

  @Test
  @Order(30)
  public void saveTopicDocumentation() throws KlawException {
    stubUserInfo();
    TopicInfo topicInfo = utilMethods.getTopicInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(utilMethods.getTopics());
    when(commonUtilsService.getTeamId(anyString())).thenReturn(3);

    when(handleDbRequests.updateTopicDocumentation(any()))
        .thenReturn(ApiResultStatus.SUCCESS.value);

    ApiResponse apiResponse = topicControllerService.saveTopicDocumentation(topicInfo);
    assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);
  }

  @Test
  @Order(31)
  public void saveTopicDocumentationFailureInDbUpdate() throws KlawException {
    stubUserInfo();
    TopicInfo topicInfo = utilMethods.getTopicInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic("testtopic")));
    when(commonUtilsService.getTeamId(anyString())).thenReturn(1);

    when(handleDbRequests.updateTopicDocumentation(any()))
        .thenReturn(ApiResultStatus.FAILURE.value);

    ApiResponse apiResponse = topicControllerService.saveTopicDocumentation(topicInfo);
    assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.FAILURE.value);
  }

  @Test
  @Order(32)
  public void saveTopicDocumentationWithXSSAttack() throws KlawException {
    stubUserInfo();
    TopicInfo topicInfo = utilMethods.getTopicInfo();
    // Include malicious XSS content with safe HTML
    topicInfo.setDocumentation("<script>alert('XSS')</script><p>Safe content</p>");

    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(utilMethods.getTopics());
    when(commonUtilsService.getTeamId(anyString())).thenReturn(3);

    // Capture the Topic object passed to updateTopicDocumentation
    ArgumentCaptor<Topic> topicCaptor = ArgumentCaptor.forClass(Topic.class);
    when(handleDbRequests.updateTopicDocumentation(topicCaptor.capture()))
        .thenReturn(ApiResultStatus.SUCCESS.value);

    ApiResponse apiResponse = topicControllerService.saveTopicDocumentation(topicInfo);

    // Verify success
    assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);

    // Verify that dangerous content was sanitized
    Topic savedTopic = topicCaptor.getValue();
    assertThat(savedTopic.getDocumentation())
        .doesNotContain("<script>")
        .doesNotContain("alert('XSS')")
        .contains("<p>Safe content</p>"); // Safe HTML should be preserved
  }

  @Test
  @Order(33)
  public void getTopicDetailsPerEnvFailureTopicDoesNotExist() {
    stubUserInfo();
    String envId = "1", topicName = "testtopic";
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));

    TopicDetailsPerEnv topicDetailsPerEnvResponse =
        topicControllerService.getTopicDetailsPerEnv(envId, topicName);
    assertThat(topicDetailsPerEnvResponse.getError()).isEqualTo("Topic does not exist.");
  }

  @Test
  @Order(34)
  public void getTopicDetailsPerEnvFailureNotOwnerTeamOfTopic() {
    stubUserInfo();
    String envId = "1", topicName = "testtopic";
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(utilMethods.getTopics());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    TopicDetailsPerEnv topicDetailsPerEnvResponse =
        topicControllerService.getTopicDetailsPerEnv(envId, topicName);
    assertThat(topicDetailsPerEnvResponse.getError())
        .isEqualTo("Sorry, your team does not own the topic !!");
  }

  @Test
  @Order(35)
  public void getTopicDetailsPerEnv() {
    stubUserInfo();
    String envId = "1", topicName = "testtopic";
    List<Topic> topic = utilMethods.getTopics();
    topic.get(0).setJsonParams("{\"advancedTopicConfiguration\":{\"retention.ms\":\"404800000\"}}");

    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt())).thenReturn(topic);
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getTeamId(anyString())).thenReturn(3);

    TopicDetailsPerEnv topicDetailsPerEnvResponse =
        topicControllerService.getTopicDetailsPerEnv(envId, topicName);
    assertThat(topicDetailsPerEnvResponse.isTopicExists()).isTrue();
    assertThat(topicDetailsPerEnvResponse.getTopicContents()).isNotNull();
    assertThat(topicDetailsPerEnvResponse.getTopicContents().getAdvancedTopicConfiguration())
        .containsEntry("retention.ms", "404800000");
  }

  @Test
  @Order(36)
  public void getTopics() throws KlawNotAuthorizedException {
    String envSel = "1", pageNo = "1", topicNameSearch = "top";

    stubUserInfo();
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTopics(any(), any(), anyInt()))
        .thenReturn(getSyncTopics("topic", 4));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt()))
        .thenReturn(
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    when(commonUtilsService.groupTopicsByEnv(any())).thenReturn(getSyncTopics("topic", 4));

    List<List<TopicInfo>> topicsList =
        topicControllerService.getTopics(envSel, pageNo, "", topicNameSearch, 0, null);

    assertThat(topicsList).hasSize(2);
  }

  @Test
  @Order(36)
  public void getTopicsWithProducerFilterAndEnvNoResults() throws KlawNotAuthorizedException {
    String envSel = "2", pageNo = "1", topicNameSearch = "top";

    stubUserInfo();
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTopics(any(), any(), anyInt()))
        .thenReturn(getSyncTopics("topic", 4));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt()))
        .thenReturn(
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM);
    when(handleDbRequests.getAllTopicsByTopictypeAndTeamnameAndEnv(
            anyString(), anyInt(), anyInt(), any()))
        .thenReturn(getSyncTopics("topic", 0));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    when(commonUtilsService.groupTopicsByEnv(any())).thenReturn(getSyncTopics("topic", 4));

    List<List<TopicInfo>> topicsList =
        topicControllerService.getTopics(
            envSel, pageNo, "", topicNameSearch, 1001, AclType.PRODUCER.value);

    assertThat(topicsList).isNull(); // for this filter criteria, there are no topics.
  }

  @Test
  @Order(37)
  public void getTopicsWithPatternFilter() throws KlawNotAuthorizedException {
    String envSel = "1", pageNo = "1", topicNameSearch = "toppic";

    stubUserInfo();
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTopics(any(), any(), anyInt()))
        .thenReturn(getSyncTopics("topic", 4));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt()))
        .thenReturn(
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM);
    List<Topic> syncTopics = getSyncTopics("topic", 4);
    syncTopics.get(0).setEnvironmentsSet(Set.of("1", "2"));
    syncTopics.get(0).setTopicname("testtopic");
    when(handleDbRequests.getAllTopicsByTopictypeAndTeamnameAndEnv(
            anyString(), anyInt(), anyInt(), any()))
        .thenReturn(getSyncTopics("topic", 4));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    when(commonUtilsService.groupTopicsByEnv(any())).thenReturn(getSyncTopics("topic", 4));
    List<Topic> topicList = utilMethods.getTopics();
    topicList.get(0).setTopicname("testtopic" + "--" + AclPatternType.PREFIXED + "--");

    List<List<TopicInfo>> topicsList =
        topicControllerService.getTopics(
            envSel, pageNo, "", topicNameSearch, 1001, AclType.PRODUCER.value);

    assertThat(topicsList).isNull(); // for this filter criteria, there are no topics.
  }

  // topicSearch does not exist in topic names
  @Test
  @Order(38)
  public void getTopicsSearchFailureNotExistingSearch() throws KlawNotAuthorizedException {
    String envSel = "1", pageNo = "1", topicNameSearch = "demo";
    stubUserInfo();
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(commonUtilsService.getTopics(envSel, null, 1)).thenReturn(getSyncTopics("topic", 4));

    List<List<TopicInfo>> topicsList =
        topicControllerService.getTopics(envSel, pageNo, "", topicNameSearch, 0, null);

    assertThat(topicsList).isNull();
  }

  @Test
  @Order(39)
  public void declineTopicRequests() throws KlawException {
    String topicName = "testtopic";
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);

    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(handleDbRequests.declineTopicRequest(any(), anyString()))
        .thenReturn(ApiResultStatus.SUCCESS.value);
    ApiResponse resultResp = topicControllerService.declineTopicRequests(topicId + "", "Reason");

    assertThat(resultResp.getMessage()).isEqualTo(ApiResultStatus.SUCCESS.value);
  }

  @Test
  @Order(40)
  public void declineTopicRequestsFailureRequestDoesNotExist() throws KlawException {
    String topicName = "testtopic";
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    topicRequest.setRequestStatus(RequestStatus.APPROVED.value);

    stubUserInfo();
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(handleDbRequests.declineTopicRequest(any(), anyString()))
        .thenReturn(ApiResultStatus.SUCCESS.value);
    ApiResponse resultResp = topicControllerService.declineTopicRequests(topicId + "", "Reason");

    assertThat(resultResp.getMessage()).isEqualTo("This request does not exist anymore.");
  }

  @Test
  @Order(42)
  public void getTopicEvents() throws KlawException {
    String envId = "1", consumerGroupId = "consuemrgroup", topicName = "testtopic", offsetId = "5";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);

    Map<Integer, KwClusters> kwClustersMap = new HashMap<>();
    kwClustersMap.put(1, utilMethods.getKwClusters());
    when(manageDatabase.getClusters(any(), anyInt())).thenReturn(kwClustersMap);
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    Map<String, String> eventsMap = new HashMap<>();
    eventsMap.put("1", "hello world1"); // offsetid, content
    eventsMap.put("2", "hello world2"); // offsetid, content
    when(clusterApiService.getTopicEvents(
            anyString(),
            any(),
            anyString(),
            anyString(),
            anyString(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyString(),
            anyInt()))
        .thenReturn(eventsMap);

    Map<String, String> topicEventsMap =
        topicControllerService.getTopicEvents(
            envId, consumerGroupId, topicName, offsetId, 0, 0, 0, 0);
    assertThat(topicEventsMap).hasSize(2);
  }

  @Test
  @Order(43)
  public void getExistingTopicRequests() {
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(utilMethods.getTopicRequests());
    List<TopicRequest> topicReqResponse =
        topicControllerService.getExistingTopicRequests(
            utilMethods.getTopicCreateRequestModel(101), 1);
    assertThat(topicReqResponse).hasSize(1);
  }

  @Test
  @Order(44)
  public void updateTopicsSuccessAdvancedTopicConfigs()
      throws KlawException, KlawNotAuthorizedException {
    Map<String, String> resultMap = new HashMap<>();
    resultMap.put("result", EXPECTED_SUCCESS_RESPONSE);

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(handleDbRequests.requestForTopic(any())).thenReturn(resultMap);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    ApiResponse apiResponse =
        topicControllerService.createTopicsUpdateRequest(getTopicWithAdvancedConfigs());
    assertThat(apiResponse.getMessage()).isEqualTo(EXPECTED_SUCCESS_RESPONSE);
  }

  @Test
  @Order(45)
  public void updateTopicsSuccessDefaultValues() throws KlawException, KlawNotAuthorizedException {
    Map<String, String> resultMap = new HashMap<>();
    resultMap.put("result", EXPECTED_SUCCESS_RESPONSE);

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(handleDbRequests.requestForTopic(any())).thenReturn(resultMap);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    ApiResponse apiResponse =
        topicControllerService.createTopicsUpdateRequest(getTopicWithDefaultConfigs());
    assertThat(apiResponse.getMessage()).isEqualTo(EXPECTED_SUCCESS_RESPONSE);
  }

  // invalid partitions
  @Test
  @Order(46)
  public void updateTopicsFailureInvalidPartitions()
      throws KlawException, KlawNotAuthorizedException {
    Map<String, String> resultMap = new HashMap<>();
    resultMap.put("result", "failure");

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(handleDbRequests.requestForTopic(any())).thenReturn(resultMap);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    ApiResponse apiResponse = topicControllerService.createTopicsUpdateRequest(getFailureTopic1());
    assertThat(apiResponse.getMessage()).contains("failure");
  }

  @Test
  @Order(47)
  public void updateTopicsFailureInvalidClusterTenantIds()
      throws KlawException, KlawNotAuthorizedException {

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvListsIncorrect1());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    Map<String, String> res = new HashMap<>();
    res.put("result", ApiResultStatus.FAILURE.value);
    when(handleDbRequests.requestForTopic(any())).thenReturn(res);

    ApiResponse apiResponse = topicControllerService.createTopicsUpdateRequest(getFailureTopic1());
    assertThat(apiResponse.getMessage()).isEqualTo(ApiResultStatus.FAILURE.value);
  }

  @Test
  @Order(49)
  public void createClaimTopicRequestCheckCorrectTeamAssigned() throws KlawException {
    String topicName = "testtopic1";
    String envId = "1";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequests(anyString(), anyString(), anyString(), anyInt()))
        .thenReturn(Collections.emptyList());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    List<UserInfo> userList = utilMethods.getUserInfoList("testuser", "");
    userList.get(0).setTeamId(1);
    when(handleDbRequests.getAllUsersInfo(anyInt())).thenReturn(userList);
    Map<String, String> claimReqResult = new HashMap<>();
    claimReqResult.put("result", EXPECTED_SUCCESS_RESPONSE);
    when(handleDbRequests.requestForTopic(any())).thenReturn(claimReqResult);

    ApiResponse apiResponse = topicControllerService.createClaimTopicRequest(topicName, envId);
    assertThat(apiResponse.getMessage()).isEqualTo(EXPECTED_SUCCESS_RESPONSE);

    verify(handleDbRequests, times(1)).requestForTopic(topicRequestCaptor.capture());
    TopicRequest req = topicRequestCaptor.getValue();
    assertThat(req.getDescription()).isNull();
    assertThat(req.getApprovingTeamId()).isEqualTo("1");
  }

  @Test
  @Order(50)
  public void getTopicRequests_ORDERBy_NEWEST_FIRST() {
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getAllTopicRequests(
            anyString(), eq(null), eq(null), eq(null), eq(null), eq(false), anyInt()))
        .thenReturn(generateRequests(50));
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFRATEAM");

    List<TopicRequestsResponseModel> ordered_response =
        topicControllerService.getTopicRequests(
            "1",
            "1",
            null,
            null,
            null,
            null,
            io.aiven.klaw.model.enums.Order.DESC_REQUESTED_TIME,
            false);

    assertThat(ordered_response).hasSize(10);
    Timestamp origReqTime = ordered_response.get(0).getRequesttime();

    for (TopicRequestsResponseModel req : ordered_response) {

      // assert That each new Request time is older than or equal to the previous request
      assertThat(origReqTime.compareTo(req.getRequesttime()) >= 0).isTrue();
      origReqTime = req.getRequesttime();
    }
  }

  @Test
  @Order(51)
  public void getTopicRequests_ORDERBy_OLDEST_FIRST() {
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);
    when(handleDbRequests.getAllTopicRequests(
            anyString(), eq(null), eq(null), eq(null), eq(null), eq(false), anyInt()))
        .thenReturn(generateRequests(50));
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt())).thenReturn("INFRATEAM");

    List<TopicRequestsResponseModel> ordered_response =
        topicControllerService.getTopicRequests(
            "1",
            "1",
            null,
            null,
            null,
            null,
            io.aiven.klaw.model.enums.Order.ASC_REQUESTED_TIME,
            false);

    assertThat(ordered_response).hasSize(10);
    Timestamp origReqTime = ordered_response.get(0).getRequesttime();

    for (TopicRequestsResponseModel req : ordered_response) {

      // assert That each new Request time is newer than or equal to the previous request
      assertThat(origReqTime.compareTo(req.getRequesttime()) <= 0).isTrue();
      origReqTime = req.getRequesttime();
    }
  }

  @Test
  @Order(52)
  public void getClaimRequests_WhereTopicIsDeleted() {
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    Set<String> envListIds = new HashSet<>();
    envListIds.add("DEV");
    stubUserInfo();
    when(commonUtilsService.getTenantId(any())).thenReturn(101);
    List<TopicRequest> topicRequests = generateRequests(9);
    topicRequests.addAll(generateRequests(1, 7, RequestOperationType.CLAIM));
    when(handleDbRequests.getAllTopicRequests(
            anyString(), eq(null), eq(null), eq(null), eq(null), eq(false), anyInt()))
        .thenReturn(topicRequests);
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    List<TopicRequestsResponseModel> ordered_response =
        topicControllerService.getTopicRequests(
            "1",
            "1",
            null,
            null,
            null,
            null,
            io.aiven.klaw.model.enums.Order.DESC_REQUESTED_TIME,
            false);

    assertThat(ordered_response).hasSize(10);

    Timestamp origReqTime = ordered_response.get(0).getRequesttime();

    for (TopicRequestsResponseModel req : ordered_response) {
      if (req.getRequestOperationType().equals(RequestOperationType.CLAIM)) {
        assertThat(req.getRemarks())
            .isEqualTo("This topic is not found in Klaw. Please contact your Administrator.");
      }
      // assert That each new Request time is older than or equal to the previous request
      assertThat(origReqTime.compareTo(req.getRequesttime()) >= 0).isTrue();
      origReqTime = req.getRequesttime();
    }
  }

  @Test
  @Order(53)
  public void getClaimRequests_WhereTopicIsNotDeleted() {
    stubUserInfo();
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    Set<String> envListIds = new HashSet<>();
    envListIds.add("DEV");
    stubUserInfo();
    when(commonUtilsService.getTenantId(any())).thenReturn(101);
    List<TopicRequest> topicRequests = generateRequests(9);
    topicRequests.addAll(generateRequests(1, 7, RequestOperationType.CLAIM));
    when(handleDbRequests.getAllTopicRequests(
            anyString(), eq(null), eq(null), eq(null), eq(null), eq(false), anyInt()))
        .thenReturn(topicRequests);
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTopicsForTopicName(eq("Topic0"), eq(101)))
        .thenReturn(List.of(getTopic("Topic0")));
    List<TopicRequestsResponseModel> ordered_response =
        topicControllerService.getTopicRequests(
            "1",
            "1",
            null,
            null,
            null,
            null,
            io.aiven.klaw.model.enums.Order.DESC_REQUESTED_TIME,
            false);

    assertThat(ordered_response).hasSize(10);

    Timestamp origReqTime = ordered_response.get(0).getRequesttime();

    for (TopicRequestsResponseModel req : ordered_response) {
      if (req.getRequestOperationType().equals(RequestOperationType.CLAIM)) {
        assertThat(req.getRemarks())
            .isNotEqualTo("This topic is not found in Klaw. Please contact your Administrator.");
      }
      // assert That each new Request time is older than or equal to the previous request
      assertThat(origReqTime.compareTo(req.getRequesttime()) >= 0).isTrue();
      origReqTime = req.getRequesttime();
    }
  }

  @Test
  @Order(54)
  public void approveTopicClaimRequests_withAssocSchema_success() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    topicRequest.setRequestOperationType(RequestOperationType.CLAIM.value);
    topicRequest.setApprovingTeamId("101");
    ApiResponse apiResponse = ApiResponse.SUCCESS;

    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(handleDbRequests.updateTopicRequest(any(), anyString()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    when(clusterApiService.approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean()))
        .thenReturn(new ResponseEntity<>(apiResponse, HttpStatus.OK));
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(handleDbRequests.addToSynctopics(any()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(handleDbRequests.updateTopicRequestStatus(any(), anyString()))
        .thenReturn(ApiResultStatus.SUCCESS.value);
    when(manageDatabase.getSchemaRegEnvList(eq(0))).thenReturn(List.of(env));
    when(manageDatabase.getHandleDbRequests().insertIntoMessageSchemaSOT(any()))
        .thenReturn(ApiResultStatus.SUCCESS.value);
    when(handleDbRequests.getSchemaForTenantAndEnvAndTopic(
            eq(0), eq("1"), eq(topicRequest.getTopicname())))
        .thenReturn(getSchemas(2));

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests(topicId + "");
    assertThat(apiResponse1.getMessage()).isEqualTo(EXPECTED_SUCCESS_RESPONSE);
  }

  @Test
  @Order(55)
  public void approveTopicClaimRequests_withAssocSchema_failure() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    topicRequest.setRequestOperationType(RequestOperationType.CLAIM.value);
    topicRequest.setApprovingTeamId("101");
    ApiResponse apiResponse = ApiResponse.SUCCESS;

    stubUserInfo();
    when(commonUtilsService.getTeamId(anyString())).thenReturn(101);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(handleDbRequests.updateTopicRequest(any(), anyString()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(commonUtilsService.getTopicsForTopicName(anyString(), anyInt()))
        .thenReturn(List.of(getTopic(topicName)));
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(clusterApiService.approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean()))
        .thenReturn(new ResponseEntity<>(apiResponse, HttpStatus.OK));
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(handleDbRequests.addToSynctopics(any()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(handleDbRequests.updateTopicRequestStatus(any(), anyString()))
        .thenReturn(ApiResultStatus.SUCCESS.value);
    when(manageDatabase.getSchemaRegEnvList(eq(0))).thenReturn(List.of(env));
    when(manageDatabase.getHandleDbRequests().insertIntoMessageSchemaSOT(any()))
        .thenReturn(ApiResultStatus.FAILURE.value);
    when(handleDbRequests.getSchemaForTenantAndEnvAndTopic(
            eq(0), eq("1"), eq(topicRequest.getTopicname())))
        .thenReturn(getSchemas(2));

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests(topicId + "");
    assertThat(apiResponse1.getMessage())
        .isEqualTo("Topic Status: success, TopicSchemaStatus: failure");
  }

  @Test
  @Order(56)
  public void editTopicRequestFailureRequestNotOwned()
      throws KlawException, KlawNotAuthorizedException {
    Map<String, String> resultMap = new HashMap<>();
    resultMap.put("result", ApiResultStatus.SUCCESS.value);

    when(manageDatabase.getTenantConfig()).thenReturn(tenantConfig);
    when(tenantConfig.get(anyInt())).thenReturn(tenantConfigModel);
    when(tenantConfigModel.getBaseSyncEnvironment()).thenReturn("1");
    stubUserInfo();
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamsAndAllowedEnvs(anyInt(), anyInt()))
        .thenReturn(Collections.singletonList("1"));
    when(handleDbRequests.requestForTopic(any())).thenReturn(resultMap);
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");

    TopicRequest editTopicRequest = utilMethods.getTopicRequest(1001);
    editTopicRequest.setTopicid(1001);
    editTopicRequest.setTopicpartitions(2);
    editTopicRequest.setRequestor("user");

    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt()))
        .thenReturn(editTopicRequest);

    TopicRequestModel topicRequestModel = getTopicWithDefaultConfigs();
    topicRequestModel.setRequestId(101);
    ApiResponse apiResponse = topicControllerService.createTopicsCreateRequest(topicRequestModel);
    assertThat(apiResponse.getMessage()).isEqualTo(TOPICS_VLD_ERR_121);
    assertThat(apiResponse.isSuccess()).isFalse();
  }

  @Test
  @Order(57)
  public void getTopicEventsForCustomOffset() throws KlawException {
    String envId = "1",
        consumerGroupId = "consuemrgroup",
        topicName = "testtopic",
        offsetId = "custom";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);

    Map<Integer, KwClusters> kwClustersMap = new HashMap<>();
    kwClustersMap.put(1, utilMethods.getKwClusters());
    when(manageDatabase.getClusters(any(), anyInt())).thenReturn(kwClustersMap);
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    Map<String, String> eventsMap = new HashMap<>();
    eventsMap.put("1", "hello world1"); // offsetid, content
    eventsMap.put("2", "hello world2"); // offsetid, content
    eventsMap.put("3", "hello world3"); // offsetid, content
    when(clusterApiService.getTopicEvents(
            anyString(),
            any(),
            anyString(),
            anyString(),
            anyString(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyString(),
            anyInt()))
        .thenReturn(eventsMap);

    Map<String, String> topicEventsMap =
        topicControllerService.getTopicEvents(
            envId, consumerGroupId, topicName, offsetId, 0, 3, 0, 0);
    assertThat(topicEventsMap).hasSize(3);
  }

  @Test
  @Order(58)
  public void getTopicEventsForCustomOffsetFailureForZeroOffsets() throws KlawException {
    String envId = "1",
        consumerGroupId = "consuemrgroup",
        topicName = "testtopic",
        offsetId = "custom";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);

    Map<Integer, KwClusters> kwClustersMap = new HashMap<>();
    kwClustersMap.put(1, utilMethods.getKwClusters());
    when(manageDatabase.getClusters(any(), anyInt())).thenReturn(kwClustersMap);
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    Map<String, String> eventsMap = new HashMap<>();
    eventsMap.put("1", "hello world1"); // offsetid, content
    eventsMap.put("2", "hello world2"); // offsetid, content
    eventsMap.put("3", "hello world3"); // offsetid, content
    when(clusterApiService.getTopicEvents(
            anyString(),
            any(),
            anyString(),
            anyString(),
            anyString(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyString(),
            anyInt()))
        .thenReturn(eventsMap);

    Map<String, String> topicEventsMap =
        topicControllerService.getTopicEvents(
            envId, consumerGroupId, topicName, offsetId, 0, 0, 0, 0);
    assertThat(topicEventsMap.get("status")).isEqualTo("false");
  }

  @ParameterizedTest
  @MethodSource("getTopicEventsForCustomRange")
  @Order(59)
  public void getTopicEventsForCustomRange(
      Integer partitionId, Integer start, Integer end, boolean success) throws KlawException {
    String envId = "1",
        consumerGroupId = "consuemrgroup",
        topicName = "testtopic",
        offsetId = "range";
    stubUserInfo();
    when(commonUtilsService.getTenantId(anyString())).thenReturn(101);

    Map<Integer, KwClusters> kwClustersMap = new HashMap<>();
    kwClustersMap.put(1, utilMethods.getKwClusters());
    when(manageDatabase.getClusters(any(), anyInt())).thenReturn(kwClustersMap);
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    Map<String, String> eventsMap = new HashMap<>();
    eventsMap.put("1", "hello world1");
    when(clusterApiService.getTopicEvents(
            anyString(),
            any(),
            anyString(),
            anyString(),
            anyString(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyInt(),
            anyString(),
            anyInt()))
        .thenReturn(eventsMap);

    Map<String, String> topicEventsMap =
        topicControllerService.getTopicEvents(
            envId, consumerGroupId, topicName, offsetId, partitionId, -1, start, end);

    assertThat(topicEventsMap.size()).isEqualTo(1);
    if (success) {
      assertThat(topicEventsMap.get("1")).isEqualTo("hello world1");
    } else {
      assertThat(topicEventsMap.get("status")).isEqualTo("false");
    }
  }

  private static Stream<Arguments> getTopicEventsForCustomRange() {
    return Stream.of(
        Arguments.of(0, 1, 3, true), // standard
        Arguments.of(0, 1, 1, true), // start and end equal
        Arguments.of(0, 2, 1, false), // end greater than start
        Arguments.of(0, 0, 1, true), // start is 0
        Arguments.of(0, 0, 0, true), // end is o
        Arguments.of(0, -1, 1, false), // start is negative
        Arguments.of(0, -2, -1, false), // end is negative
        Arguments.of(0, null, 3, false), // start is null
        Arguments.of(0, 1, null, false), // end is null
        Arguments.of(-1, 1, 3, false), // partition ID less than 0
        Arguments.of(null, 1, 3, false) // partition null
        );
  }

  @Test
  @Order(61)
  public void getTopicsWithProducerFilterAndEnv() throws KlawNotAuthorizedException {
    String envSel = "1", pageNo = "1";

    stubUserInfo();
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTopics(any(), any(), anyInt()))
        .thenReturn(getSyncTopics("topic", 4));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt()))
        .thenReturn(
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM);
    when(handleDbRequests.getAllTopicsByTopictypeAndTeamnameAndEnv(
            anyString(), anyInt(), anyInt(), any()))
        .thenReturn(getSyncTopics("topic", 4));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    when(commonUtilsService.groupTopicsByEnv(any())).thenReturn(getSyncTopics("topic", 4));

    List<List<TopicInfo>> topicsList =
        topicControllerService.getTopics(envSel, pageNo, "", null, 1001, AclType.PRODUCER.value);

    assertThat(topicsList.get(0)).hasSize(3);
    assertThat(topicsList.get(1)).hasSize(1);
  }

  @Test
  @Order(62)
  public void getTopicsWithConsumerFilterNoResults() throws KlawNotAuthorizedException {
    String envSel = "1", pageNo = "1", topicNameSearch = "top";

    stubUserInfo();
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTopics(any(), any(), anyInt()))
        .thenReturn(getSyncTopics("topic", 4));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt()))
        .thenReturn(
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM);
    when(handleDbRequests.getAllTopicsByTopictypeAndTeamnameAndEnv(
            anyString(), anyInt(), anyInt(), any()))
        .thenReturn(getSyncTopics("topic", 0));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    when(commonUtilsService.groupTopicsByEnv(any())).thenReturn(getSyncTopics("topic", 4));

    List<List<TopicInfo>> topicsList =
        topicControllerService.getTopics(
            envSel, pageNo, "", topicNameSearch, 1001, AclType.CONSUMER.value);

    assertThat(topicsList).isNull();
  }

  @Test
  @Order(63)
  public void getTopicsWithPatternFilterOneResult() throws KlawNotAuthorizedException {
    String envSel = "1", pageNo = "1", topicNameSearch = "2";

    stubUserInfo();
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTopics(any(), any(), anyInt()))
        .thenReturn(getSyncTopics("topic", 4));
    when(manageDatabase.getKafkaEnvList(anyInt())).thenReturn(utilMethods.getEnvLists());
    when(manageDatabase.getTeamNameFromTeamId(anyInt(), anyInt()))
        .thenReturn(
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM,
            KwConstants.INFRATEAM);
    List<Topic> syncTopics = getSyncTopics("topic", 4);
    syncTopics.get(0).setEnvironmentsSet(Set.of("1", "2"));
    syncTopics.get(0).setTopicname("testtopic");
    when(handleDbRequests.getAllTopicsByTopictypeAndTeamnameAndEnv(
            anyString(), anyInt(), anyInt(), any()))
        .thenReturn(getSyncTopics("topic", 4));
    when(commonUtilsService.getEnvProperty(anyInt(), anyString())).thenReturn("1");
    when(commonUtilsService.groupTopicsByEnv(any())).thenReturn(getSyncTopics("topic", 4));
    List<Topic> topicList = utilMethods.getTopics();
    topicList.get(0).setTopicname("testtopic" + "--" + AclPatternType.PREFIXED + "--");

    List<List<TopicInfo>> topicsList =
        topicControllerService.getTopics(
            envSel, pageNo, "", topicNameSearch, 1001, AclType.PRODUCER.value);

    assertThat(topicsList.get(0)).hasSize(1);
  }

  @Test
  @Order(64)
  public void approvePromoteTopicRequests() throws KlawException {
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(TOPIC_1);
    topicRequest.setRequestOperationType(RequestOperationType.CREATE.value);

    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS_CREATE))
        .thenReturn(true);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(manageDatabase.getKwPropertyValue(KLAW_OPTIONAL_PERMISSION_NEW_TOPIC_CREATION_KEY, 0))
        .thenReturn("true");

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests(topicId + "");
    assertThat(apiResponse1.getMessage()).contains(ApiResponse.NOT_AUTHORIZED.getMessage());
  }

  private List<MessageSchema> getSchemas(int number) {
    List<MessageSchema> schemas = new ArrayList<>();
    for (int i = 0; i < number; i++) {
      MessageSchema schema = new MessageSchema();
      schema.setSchemaId(i + 1);
      schema.setTenantId(101);
      schema.setTopicname(TOPIC_1);
      schemas.add(schema);
    }
    return schemas;
  }

  private List<TopicRequest> generateRequests(int number) {
    return generateRequests(number, 101);
  }

  private List<TopicRequest> generateRequests(int number, int teamId) {

    return generateRequests(number, teamId, RequestOperationType.CREATE);
  }

  private List<TopicRequest> generateRequests(int number, int teamId, RequestOperationType type) {
    ArrayList<TopicRequest> topicList = new ArrayList<>();
    for (int i = 0; i < number; i++) {
      TopicRequest topicRequest = new TopicRequest();
      topicRequest.setTopicname("Topic" + i);
      topicRequest.setEnvironment(env.getId());
      topicRequest.setTopicpartitions(2);
      topicRequest.setRequesttime(new Timestamp(System.currentTimeMillis() - (3600000 * i)));
      topicRequest.setTeamId(teamId);
      topicRequest.setRequestor("Jackie");
      topicRequest.setRequestStatus(type.value);
      topicRequest.setRequestOperationType(type.value);
      topicList.add(topicRequest);
    }
    return topicList;
  }

  private TopicRequestModel getTopicWithAdvancedConfigs() {
    TopicRequestModel topicRequest = new TopicRequestModel();
    topicRequest.setTopicname("newtopicname");
    topicRequest.setEnvironment(env.getId());
    topicRequest.setTopicpartitions(2);
    topicRequest.setRequestOperationType(RequestOperationType.CREATE);
    List<TopicConfigEntry> topicConfigEntryList = new ArrayList<>();
    TopicConfigEntry topicConfigEntry1 = new TopicConfigEntry("compression.type", "snappy");
    TopicConfigEntry topicConfigEntry2 = new TopicConfigEntry("flush.ms", "12345");
    topicConfigEntryList.add(topicConfigEntry1);
    topicConfigEntryList.add(topicConfigEntry2);
    topicRequest.setAdvancedTopicConfigEntries(topicConfigEntryList);
    return topicRequest;
  }

  private TopicRequestModel getTopicWithDefaultConfigs() {
    TopicRequestModel topicRequest = new TopicRequestModel();
    topicRequest.setTopicname("newtopicname");
    topicRequest.setEnvironment(env.getId());
    topicRequest.setTopicpartitions(2);
    topicRequest.setRequestOperationType(RequestOperationType.CREATE);
    return topicRequest;
  }

  private TopicRequest getCorrectTopicDao() {
    TopicRequest topicRequest = new TopicRequest();
    topicRequest.setEnvironment(env.getId());
    topicRequest.setTopicpartitions(2);
    topicRequest.setRequesttime(new Timestamp(System.currentTimeMillis()));
    topicRequest.setTeamId(101);
    topicRequest.setRequestor("Jackie");
    topicRequest.setRequestStatus(RequestStatus.CREATED.value);
    return topicRequest;
  }

  private TopicRequestModel getFailureTopic1() {
    TopicRequestModel topicRequest = new TopicRequestModel();
    topicRequest.setTopicname("newtopicname");
    topicRequest.setEnvironment(env.getId());
    topicRequest.setTopicpartitions(-1);
    topicRequest.setRequestOperationType(RequestOperationType.CREATE);
    return topicRequest;
  }

  private TopicRequestModel getFailureTopicWithLongDescription() {
    TopicRequestModel topicRequest = new TopicRequestModel();
    topicRequest.setTopicname("newtopicname");
    int DESCRIPTION_COLUMN_LENGTH = 100; // VARCHAR(100) but can be other length.
    topicRequest.setDescription("x".repeat(DESCRIPTION_COLUMN_LENGTH + 1));
    topicRequest.setEnvironment(env.getId());
    topicRequest.setTopicpartitions(2);
    topicRequest.setRequestOperationType(RequestOperationType.CREATE);
    return topicRequest;
  }

  @Test
  @Order(300)
  public void approveTopicRequestsFromOtherTeamDenied() throws KlawException {
    String topicName = TOPIC_1;
    int topicId = 1001;
    TopicRequest topicRequest = getTopicRequest(topicName);
    ApiResponse apiResponse = ApiResponse.SUCCESS;

    stubUserInfo();
    when(commonUtilsService.isNotAuthorizedUser(userDetails, PermissionType.APPROVE_TOPICS))
        .thenReturn(false);
    when(handleDbRequests.getTopicRequestsForTopic(anyInt(), anyInt())).thenReturn(topicRequest);
    when(handleDbRequests.updateTopicRequest(any(), anyString()))
        .thenReturn(
            CRUDResponse.<Topic>builder().resultStatus(ApiResultStatus.SUCCESS.value).build());
    when(clusterApiService.approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean()))
        .thenReturn(new ResponseEntity<>(apiResponse, HttpStatus.OK));
    when(commonUtilsService.getEnvsFromUserId(anyString()))
        .thenReturn(new HashSet<>(Collections.singletonList("1")));
    when(commonUtilsService.getTeamId(anyString())).thenReturn(999);

    ApiResponse apiResponse1 = topicControllerService.approveTopicRequests(topicId + "");
    assertThat(apiResponse1.isSuccess()).isFalse();
    verify(clusterApiService, times(0))
        .approveTopicRequests(
            anyString(),
            anyString(),
            anyInt(),
            anyString(),
            anyString(),
            any(),
            anyInt(),
            anyBoolean());
  }

  private TopicRequest getTopicRequest(String name) {
    TopicRequest topicRequest = new TopicRequest();
    topicRequest.setTopicname(name);
    topicRequest.setEnvironment(env.getId());
    topicRequest.setTopicpartitions(2);
    topicRequest.setReplicationfactor("1");
    topicRequest.setRequesttime(new Timestamp(System.currentTimeMillis()));
    topicRequest.setTeamId(101);
    topicRequest.setRequestStatus(RequestStatus.CREATED.value);
    topicRequest.setRequestor("kwuserb");
    topicRequest.setJsonParams(
        "{\"advancedTopicConfiguration\":{\"compression.type\":\"snappy\",\"cleanup.policy\":\"compact\"}}");
    topicRequest.setRequestOperationType(RequestOperationType.CREATE.value);
    topicRequest.setTenantId(101);
    topicRequest.setDeleteAssociatedSchema(false);
    return topicRequest;
  }

  private List<TopicRequest> getListTopicRequests() {
    TopicRequest topicRequest = new TopicRequest();
    topicRequest.setTopicname("testtopic1");
    topicRequest.setEnvironment(env.getId());
    topicRequest.setTopicpartitions(2);
    topicRequest.setTeamId(101);
    topicRequest.setRequestStatus(RequestStatus.CREATED.value);
    topicRequest.setRequesttime(new Timestamp(System.currentTimeMillis()));

    List<TopicRequest> listReqs = new ArrayList<>();
    listReqs.add(topicRequest);

    TopicRequest topicRequest1 = new TopicRequest();
    topicRequest1.setTopicname("testtopic12");
    topicRequest1.setEnvironment(env.getId());
    topicRequest1.setTopicpartitions(2);
    topicRequest1.setTeamId(101);
    topicRequest1.setRequestStatus(RequestStatus.CREATED.value);
    topicRequest1.setRequesttime(new Timestamp(System.currentTimeMillis()));
    topicRequest1.setJsonParams(
        "{\"advancedTopicConfiguration\":{\"compression.type\":\"snappy\",\"cleanup.policy\":\"compact\"}}");

    listReqs.add(topicRequest1);

    return listReqs;
  }

  private Topic getTopic(String topicName) {
    Topic t = new Topic();
    t.setTeamId(1);
    t.setTopicname(topicName);
    t.setTopicid(1);
    t.setTenantId(0);
    t.setEnvironment("1");
    t.setHistory(
        "[{\"environmentName\":\"DEV\",\"teamName\":\"Team\",\"requestedBy\":\"user\","
            + "\"requestedTime\":\"2022-Sep-23 13:38:22\",\"approvedBy\":\"user\","
            + "\"approvedTime\":\"2022-Sep-23 13:38:52\",\"remarks\":\"Create\"}]");

    return t;
  }

  private List<Topic> getSyncTopics(String topicPrefix, int size) {
    List<Topic> listTopics = new ArrayList<>();
    Topic t;

    for (int i = 0; i < size; i++) {
      t = new Topic();

      if (i % 2 == 0) t.setTeamId(1);
      else t.setTeamId(2);

      t.setTopicname(topicPrefix + i);
      t.setTopicid(i);
      t.setEnvironment("1");
      t.setTeamId(101);
      Set<String> envSet = new HashSet<>();
      envSet.add(t.getEnvironment());
      t.setEnvironmentsSet(envSet);

      listTopics.add(t);
    }
    return listTopics;
  }

  private void stubUserInfo() {
    when(handleDbRequests.getUsersInfo(anyString())).thenReturn(userInfo);
    when(userInfo.getTeamId()).thenReturn(101);
    when(mailService.getUserName(any())).thenReturn("kwusera");
  }
}
