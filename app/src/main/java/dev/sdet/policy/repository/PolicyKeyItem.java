package dev.sdet.policy.repository;

import dev.sdet.policy.model.Policy;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

/**
 * Ítem de unicidad: su partition key ES la clave de negocio. DynamoDB no tiene índices únicos,
 * así que se escribe en la misma transacción que la póliza con attribute_not_exists.
 */
@DynamoDbBean
public class PolicyKeyItem {
    private String businessKey;
    private String policyId;

    static PolicyKeyItem of(Policy policy) {
        PolicyKeyItem item = new PolicyKeyItem();
        item.businessKey = policy.businessKey();
        item.policyId = policy.policyId();
        return item;
    }

    @DynamoDbPartitionKey
    public String getBusinessKey() { return businessKey; }
    public void setBusinessKey(String v) { businessKey = v; }
    public String getPolicyId() { return policyId; }
    public void setPolicyId(String v) { policyId = v; }
}
