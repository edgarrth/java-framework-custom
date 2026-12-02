package pe.axiz.payments.beneficiaries.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import pe.axiz.core.api.Page;
import pe.axiz.core.crypto.AesGcm;
import pe.axiz.core.crypto.CryptoException;
import pe.axiz.core.crypto.FieldEncryptor;
import pe.axiz.core.crypto.StaticKeyProvider;
import pe.axiz.core.errors.BusinessException;
import pe.axiz.kit.dynamodb.CursorCodec;
import pe.axiz.payments.beneficiaries.model.Beneficiary;
import pe.axiz.payments.beneficiaries.model.BeneficiaryErrors;
import pe.axiz.payments.beneficiaries.model.NewBeneficiary;
import pe.axiz.spring.dynamodb.DynamoRepositories;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemResponse;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsResponse;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

/**
 * El repositorio DynamoDB sobre el Enhanced Client real y un cliente de bajo nivel guionado: las
 * solicitudes que envía (tabla, clave, filtro de elementos eliminados, límite, clave de inicio) y
 * cómo se rechaza el cursor de otro cliente sin realizar ninguna lectura.
 */
class DynamoBeneficiaryRepositoryTest {

  static final Instant NOW = Instant.parse("2026-10-12T15:00:00Z");

  /** Cliente de bajo nivel que registra las solicitudes y responde según un guion. */
  static final class Scripted implements DynamoDbClient {
    final List<Object> requests = new ArrayList<>();
    final Deque<QueryResponse> pages = new ArrayDeque<>();
    Map<String, AttributeValue> item = Map.of();
    Map<String, AttributeValue> directory = Map.of();

    @Override
    public GetItemResponse getItem(GetItemRequest r) {
      requests.add(r);
      var found = DirectoryVersion.KEY.equals(r.key().get("beneficiaryId").s()) ? directory : item;
      return GetItemResponse.builder().item(found).build();
    }

    @Override
    public TransactWriteItemsResponse transactWriteItems(TransactWriteItemsRequest request) {
      requests.add(request);
      directory = request.transactItems().getFirst().put().item();
      item = request.transactItems().get(1).put().item();
      return TransactWriteItemsResponse.builder().build();
    }

    @Override
    public PutItemResponse putItem(PutItemRequest r) {
      requests.add(r);
      return PutItemResponse.builder().build();
    }

    @Override
    public UpdateItemResponse updateItem(UpdateItemRequest r) {
      requests.add(r);
      return UpdateItemResponse.builder().attributes(item).build();
    }

    @Override
    public QueryResponse query(QueryRequest r) {
      requests.add(r);
      QueryResponse page = pages.poll();
      return page != null ? page : QueryResponse.builder().items(List.of()).build();
    }

    @Override
    public String serviceName() {
      return "dynamodb";
    }

    @Override
    public void close() {}

    List<QueryRequest> queries() {
      return requests.stream()
          .filter(QueryRequest.class::isInstance)
          .map(QueryRequest.class::cast)
          .toList();
    }

    <R> R last(Class<R> type) {
      for (int i = requests.size() - 1; i >= 0; i--) {
        if (type.isInstance(requests.get(i))) {
          return type.cast(requests.get(i));
        }
      }
      throw new AssertionError("no " + type.getSimpleName() + " in " + requests);
    }
  }

  final CursorCodec cursors =
      new CursorCodec(
          new pe.axiz.core.crypto.StaticKeyProvider(
              "test", Map.of("test", pe.axiz.core.crypto.AesGcm.newKey())),
          false);
  final Scripted dynamo = new Scripted();
  final FieldEncryptor encryptor =
      new FieldEncryptor(new StaticKeyProvider("test", Map.of("test", AesGcm.newKey())));
  final DynamoBeneficiaryRepository repository =
      new DynamoBeneficiaryRepository(
          new DynamoRepositories(
              DynamoDbEnhancedClient.builder().dynamoDbClient(dynamo).build(),
              "local-",
              () -> cursors),
          encryptor);

  Map<String, AttributeValue> row(String customer, String id, boolean removed) {
    Map<String, AttributeValue> row = new HashMap<>();
    row.put("customerId", AttributeValue.fromS(customer));
    row.put("beneficiaryId", AttributeValue.fromS(id));
    row.put("alias", AttributeValue.fromS("Landlord"));
    row.put("holderName", AttributeValue.fromS("Ana Torres"));
    row.put(
        "cci",
        AttributeValue.fromS(
            encryptor.encrypt(
                "00219100123456789053",
                "beneficiaries.cci",
                DynamoBeneficiaryRepository.accountBinding(customer, id))));
    row.put("currency", AttributeValue.fromS("PEN"));
    row.put("createdAt", AttributeValue.fromS(NOW.toString()));
    row.put("updatedAt", AttributeValue.fromS(NOW.toString()));
    row.put("version", AttributeValue.fromN("1"));
    if (removed) {
      row.put("deletedAt", AttributeValue.fromS(NOW.toString()));
    }
    return row;
  }

  static Map<String, AttributeValue> key(String customer, String id) {
    return Map.of(
        "customerId", AttributeValue.fromS(customer), "beneficiaryId", AttributeValue.fromS(id));
  }

  static QueryResponse page(
      Map<String, AttributeValue> last, List<Map<String, AttributeValue>> rows) {
    QueryResponse.Builder b = QueryResponse.builder().items(rows);
    if (!last.isEmpty()) {
      b.lastEvaluatedKey(last);
    }
    return b.build();
  }

  @Test
  void findsOnlyActiveBeneficiariesByTheirFullKey() {
    assertThat(repository.findActive("C-1", "B-1")).isEmpty();
    GetItemRequest get = dynamo.last(GetItemRequest.class);
    assertThat(get.tableName()).isEqualTo("local-beneficiaries");
    assertThat(get.key()).isEqualTo(key("C-1", "B-1"));
    assertThat(get.consistentRead()).isTrue();

    dynamo.item = row("C-1", "B-1", false);
    Beneficiary found = repository.findActive("C-1", "B-1").orElseThrow();
    assertThat(found.getAlias()).isEqualTo("Landlord");
    assertThat(found.getHolderName()).isEqualTo("Ana Torres");
    assertThat(found.getCurrency()).isEqualTo("PEN");
    assertThat(found.getUpdatedAt()).isEqualTo(NOW);
    assertThat(found.getDeletedAt()).isNull();
    assertThat(found.getCreatedAt()).isEqualTo(NOW);
    assertThat(found.getVersion()).isEqualTo(1L);

    dynamo.item = row("C-1", "B-1", true);
    assertThat(repository.findActive("C-1", "B-1")).isEmpty();
  }

  @Test
  void listsOnePageWithoutRemovedItemsAndAnOpaqueCursor(TestReporter evidence) {
    dynamo.pages.add(page(key("C-1", "B-1"), List.of(row("C-1", "B-1", false))));

    Page<Beneficiary> first = repository.listActive("C-1", 1, null);

    QueryRequest q = dynamo.last(QueryRequest.class);
    assertThat(q.tableName()).isEqualTo("local-beneficiaries");
    assertThat(q.limit()).isEqualTo(1);
    assertThat(q.filterExpression())
        .isEqualTo("attribute_not_exists(deletedAt) AND attribute_exists(cci)");
    assertThat(q.exclusiveStartKey()).isEmpty();
    assertThat(q.expressionAttributeValues()).containsValue(AttributeValue.fromS("C-1"));
    assertThat(first.content()).extracting(Beneficiary::getBeneficiaryId).containsExactly("B-1");
    assertThat(
            cursors.decode(first.nextCursor(), "local-beneficiaries/primary/active/customer=C-1"))
        .isEqualTo(key("C-1", "B-1"));

    dynamo.pages.add(page(Map.of(), List.of(row("C-1", "B-2", false))));
    Page<Beneficiary> second = repository.listActive("C-1", 1, first.nextCursor());

    assertThat(dynamo.last(QueryRequest.class).exclusiveStartKey()).isEqualTo(key("C-1", "B-1"));
    assertThat(second.content()).extracting(Beneficiary::getBeneficiaryId).containsExactly("B-2");
    assertThat(second.nextCursor()).isNull();

    evidence.publishEntry("axiz.capability.dynamodb", "default");
    evidence.publishEntry("axiz.capability.dynamodb-cursor", "default");
  }

  @Test
  void aPageIsFilledAcrossRoundsAndNeverReadsTheDirectoryBarrier() {
    // Primera ronda: DynamoDB evaluó una fila eliminada y la filtró; aún hay más claves.
    dynamo.pages.add(page(key("C-1", "B-0"), List.of()));
    dynamo.pages.add(page(key("C-1", "B-1"), List.of(row("C-1", "B-1", false))));

    Page<Beneficiary> first = repository.listActive("C-1", 1, null);

    assertThat(first.content()).extracting(Beneficiary::getBeneficiaryId).containsExactly("B-1");
    assertThat(dynamo.queries()).hasSize(2);
    QueryRequest second = dynamo.last(QueryRequest.class);
    assertThat(second.exclusiveStartKey()).isEqualTo(key("C-1", "B-0"));
    assertThat(second.limit()).isEqualTo(1);
    assertThat(second.keyConditionExpression()).contains(">");
    assertThat(second.expressionAttributeValues())
        .containsValue(AttributeValue.fromS(DirectoryVersion.KEY));
    assertThat(
            cursors.decode(first.nextCursor(), "local-beneficiaries/primary/active/customer=C-1"))
        .isEqualTo(key("C-1", "B-1"));
  }

  @Test
  void aCursorOfAnotherCustomerOrMalformedIsRefusedBeforeReading() {
    String foreign =
        cursors.encode(key("C-2", "B-9"), "local-beneficiaries/primary/active/customer=C-1");
    String withoutSortKey =
        cursors.encode(
            Map.of("customerId", AttributeValue.fromS("C-1")),
            "local-beneficiaries/primary/active/customer=C-1");
    String withoutOwner =
        cursors.encode(
            Map.of("beneficiaryId", AttributeValue.fromS("B-1")),
            "local-beneficiaries/primary/active/customer=C-1");

    for (String cursor : new String[] {foreign, withoutSortKey, withoutOwner, "%%not-base64%%"}) {
      assertThatThrownBy(() -> repository.listActive("C-1", 10, cursor))
          .as(cursor)
          .isInstanceOfSatisfying(
              BusinessException.class,
              e -> assertThat(e.definition()).isEqualTo(BeneficiaryErrors.INVALID_CURSOR));
    }
    assertThat(dynamo.queries()).isEmpty();
  }

  @Test
  void allActiveFollowsEveryPage() {
    dynamo.pages.add(page(key("C-1", "B-1"), List.of(row("C-1", "B-1", false))));
    dynamo.pages.add(page(Map.of(), List.of(row("C-1", "B-2", false))));

    assertThat(repository.allActive("C-1"))
        .extracting(Beneficiary::getBeneficiaryId)
        .containsExactly("B-1", "B-2");
    assertThat(dynamo.queries()).hasSize(2);
    assertThat(dynamo.queries().getFirst().filterExpression())
        .isEqualTo("attribute_not_exists(deletedAt) AND attribute_exists(cci)");
    assertThat(dynamo.queries().get(1).exclusiveStartKey()).isEqualTo(key("C-1", "B-1"));
  }

  @Test
  void insertsOnlyNewKeysAndUpdatesWithTheStoredVersion() {
    Beneficiary b =
        Beneficiary.register(
            "C-1",
            "B-1",
            new NewBeneficiary("Landlord", "Ana Torres", "00219100123456789053", "PEN"),
            NOW);

    repository.insert(b, 50);
    var transaction = dynamo.last(TransactWriteItemsRequest.class);
    assertThat(transaction.transactItems()).hasSize(2);
    assertThat(transaction.transactItems().getFirst().put().conditionExpression())
        .contains("attribute_not_exists");
    var put = transaction.transactItems().get(1).put();
    assertThat(put.tableName()).isEqualTo("local-beneficiaries");
    assertThat(put.conditionExpression()).contains("attribute_not_exists(#pk)");
    assertThat(put.expressionAttributeNames()).containsEntry("#pk", "customerId");
    assertThat(put.item())
        .containsEntry("alias", AttributeValue.fromS("Landlord"))
        .containsEntry("holderName", AttributeValue.fromS("Ana Torres"))
        .containsEntry("currency", AttributeValue.fromS("PEN"))
        .containsEntry("createdAt", AttributeValue.fromS(NOW.toString()))
        .containsEntry("updatedAt", AttributeValue.fromS(NOW.toString()));
    String stored = put.item().get("cci").s();
    assertThat(stored).startsWith("axz1:").doesNotContain("00219100123456789053");
    assertThat(
            encryptor.decrypt(
                stored,
                "beneficiaries.cci",
                DynamoBeneficiaryRepository.accountBinding("C-1", "B-1")))
        .isEqualTo("00219100123456789053");

    dynamo.item = row("C-1", "B-1", false);
    b.setVersion(1L);
    b.rename("Rent", NOW);
    Beneficiary saved = repository.update(b);
    var update = dynamo.last(TransactWriteItemsRequest.class).transactItems().get(1).put();
    assertThat(update.tableName()).isEqualTo("local-beneficiaries");
    assertThat(update.item()).containsAllEntriesOf(key("C-1", "B-1"));
    assertThat(update.conditionExpression()).isNotBlank();
    assertThat(saved.getBeneficiaryId()).isEqualTo("B-1");
    assertThat(saved.getVersion()).isEqualTo(2L);
    assertThat(repository.findActive("C-1", "B-1").orElseThrow().getAlias()).isEqualTo("Rent");
  }

  @Test
  void plaintextAndCiphertextsCopiedAcrossRecordsAreRejected() {
    var original = row("C-1", "B-1", false);
    for (var destination : List.of(key("C-2", "B-1"), key("C-1", "B-2"))) {
      var changed = new HashMap<>(original);
      changed.putAll(destination);
      dynamo.item = changed;
      assertThatThrownBy(
              () ->
                  repository.findActive(
                      destination.get("customerId").s(), destination.get("beneficiaryId").s()))
          .isInstanceOf(CryptoException.class);
    }
    var plaintext = new HashMap<>(original);
    plaintext.put("cci", AttributeValue.fromS("00219100123456789053"));
    dynamo.item = plaintext;
    assertThatThrownBy(() -> repository.findActive("C-1", "B-1"))
        .isInstanceOf(CryptoException.class);
  }
}
