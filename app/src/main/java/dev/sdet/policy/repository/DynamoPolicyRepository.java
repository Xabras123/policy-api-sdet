package dev.sdet.policy.repository;

import dev.sdet.policy.model.Policy;
import java.util.List;
import java.util.Optional;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

public class DynamoPolicyRepository implements PolicyRepository {

    static final TableSchema<PolicyItem> SCHEMA = TableSchema.fromBean(PolicyItem.class);

    private final DynamoDbTable<PolicyItem> table;

    public DynamoPolicyRepository(DynamoDbEnhancedClient client, String tableName) {
        this.table = client.table(tableName, SCHEMA);
    }

    @Override
    public Policy save(Policy policy) {
        table.putItem(PolicyItem.from(policy));
        return policy;
    }

    @Override
    public Optional<Policy> findById(String policyId) {
        return Optional.ofNullable(table.getItem(key(policyId))).map(PolicyItem::toDomain);
    }

    /** Scan: aceptable para el volumen de este proyecto; en producción se paginaría o usaría un GSI. */
    @Override
    public List<Policy> findAll() {
        return table.scan().items().stream().map(PolicyItem::toDomain).toList();
    }

    /** Un solo round-trip: el Enhanced Client devuelve el ítem borrado (ALL_OLD), o null si no existía. */
    @Override
    public boolean deleteById(String policyId) {
        return table.deleteItem(key(policyId)) != null;
    }

    private static Key key(String policyId) {
        return Key.builder().partitionValue(policyId).build();
    }
}
