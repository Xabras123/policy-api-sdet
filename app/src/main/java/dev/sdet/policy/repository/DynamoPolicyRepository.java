package dev.sdet.policy.repository;

import dev.sdet.policy.error.ConcurrentUpdateException;
import dev.sdet.policy.error.DuplicatePolicyException;
import dev.sdet.policy.model.Policy;
import java.util.List;
import java.util.Optional;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.ScanEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.TransactDeleteItemEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.TransactPutItemEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.TransactWriteItemsEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

/**
 * Persistencia en dos tablas: pólizas y claves de negocio. Toda escritura que toca ambas va en
 * una transacción, así la unicidad (regla 2) no tiene ventanas de carrera.
 */
public class DynamoPolicyRepository implements PolicyRepository {

    static final TableSchema<PolicyItem> POLICY_SCHEMA = TableSchema.fromBean(PolicyItem.class);
    static final TableSchema<PolicyKeyItem> KEY_SCHEMA = TableSchema.fromBean(PolicyKeyItem.class);
    public static final int DEFAULT_SCAN_PAGE_SIZE = 100;

    private final DynamoDbEnhancedClient client;
    private final DynamoDbTable<PolicyItem> policies;
    private final DynamoDbTable<PolicyKeyItem> keys;
    private final int scanPageSize;

    public DynamoPolicyRepository(DynamoDbEnhancedClient client, String policiesTable, String keysTable,
                                  int scanPageSize) {
        if (scanPageSize < 1) {
            throw new IllegalArgumentException("scanPageSize must be >= 1");
        }
        this.client = client;
        this.policies = client.table(policiesTable, POLICY_SCHEMA);
        this.keys = client.table(keysTable, KEY_SCHEMA);
        this.scanPageSize = scanPageSize;
    }

    @Override
    public void create(Policy policy) {
        var request = TransactWriteItemsEnhancedRequest.builder()
                .addPutItem(policies, putIfAbsent(PolicyItem.class, PolicyItem.from(policy), "policyId"))
                .addPutItem(keys, putIfAbsent(PolicyKeyItem.class, PolicyKeyItem.of(policy), "businessKey"))
                .build();
        try {
            client.transactWriteItems(request);
        } catch (TransactionCanceledException e) {
            if (conditionFailed(e, 1)) {
                throw new DuplicatePolicyException();
            }
            throw e;
        }
    }

    @Override
    public void update(Policy previous, Policy updated) {
        // Bloqueo optimista: el PUT solo aplica si updatedAt sigue siendo el que leyó el service
        Expression sameVersion = Expression.builder()
                .expression("#updatedAt = :expected")
                .putExpressionName("#updatedAt", "updatedAt")
                .putExpressionValue(":expected", POLICY_SCHEMA.attributeValue(PolicyItem.from(previous), "updatedAt"))
                .build();
        var request = TransactWriteItemsEnhancedRequest.builder()
                .addPutItem(policies, TransactPutItemEnhancedRequest.builder(PolicyItem.class)
                        .item(PolicyItem.from(updated)).conditionExpression(sameVersion).build());

        boolean keyChanged = !previous.businessKey().equals(updated.businessKey());
        if (keyChanged) {
            // Libera la clave vieja y reserva la nueva en la misma transacción
            request.addDeleteItem(keys, TransactDeleteItemEnhancedRequest.builder()
                    .key(keyOf(previous.businessKey())).build());
            request.addPutItem(keys, putIfAbsent(PolicyKeyItem.class, PolicyKeyItem.of(updated), "businessKey"));
        }
        try {
            client.transactWriteItems(request.build());
        } catch (TransactionCanceledException e) {
            if (conditionFailed(e, 0)) {
                throw new ConcurrentUpdateException(updated.policyId());
            }
            if (keyChanged && conditionFailed(e, 2)) {
                throw new DuplicatePolicyException();
            }
            throw e;
        }
    }

    @Override
    public Optional<Policy> findById(String policyId) {
        return Optional.ofNullable(policies.getItem(keyOf(policyId))).map(PolicyItem::toDomain);
    }

    /**
     * Scan paginado: cada página trae como máximo {@code scanPageSize} ítems (y nunca más de 1 MB),
     * y el iterable del SDK pide la siguiente con LastEvaluatedKey hasta agotar la tabla.
     * Aceptable a esta escala; con volumen real se expondría paginación en la API o se usaría un GSI.
     */
    @Override
    public List<Policy> findAll() {
        return policies.scan(ScanEnhancedRequest.builder().limit(scanPageSize).build())
                .items().stream().map(PolicyItem::toDomain).toList();
    }

    @Override
    public boolean deleteById(String policyId) {
        Optional<Policy> existing = findById(policyId);
        if (existing.isEmpty()) {
            return false;
        }
        Expression exists = Expression.builder()
                .expression("attribute_exists(#id)").putExpressionName("#id", "policyId").build();
        var request = TransactWriteItemsEnhancedRequest.builder()
                .addDeleteItem(policies, TransactDeleteItemEnhancedRequest.builder()
                        .key(keyOf(policyId)).conditionExpression(exists).build())
                .addDeleteItem(keys, TransactDeleteItemEnhancedRequest.builder()
                        .key(keyOf(existing.get().businessKey())).build())
                .build();
        try {
            client.transactWriteItems(request);
            return true;
        } catch (TransactionCanceledException e) {
            if (conditionFailed(e, 0)) {
                return false; // otra petición la borró entre el get y la transacción
            }
            throw e;
        }
    }

    private static <T> TransactPutItemEnhancedRequest<T> putIfAbsent(Class<T> type, T item, String keyAttribute) {
        return TransactPutItemEnhancedRequest.builder(type)
                .item(item)
                .conditionExpression(Expression.builder()
                        .expression("attribute_not_exists(#k)")
                        .putExpressionName("#k", keyAttribute)
                        .build())
                .build();
    }

    /** DynamoDB devuelve una razón por operación, en el mismo orden en que se agregaron. */
    private static boolean conditionFailed(TransactionCanceledException e, int operationIndex) {
        return e.hasCancellationReasons()
                && operationIndex < e.cancellationReasons().size()
                && "ConditionalCheckFailed".equals(e.cancellationReasons().get(operationIndex).code());
    }

    private static Key keyOf(String partitionValue) {
        return Key.builder().partitionValue(partitionValue).build();
    }
}
