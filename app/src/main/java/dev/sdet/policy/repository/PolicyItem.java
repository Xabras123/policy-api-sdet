package dev.sdet.policy.repository;

import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.model.PolicyType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

/**
 * Representación de persistencia. Se separa del record de dominio para que el modelo
 * no dependa de anotaciones de AWS; los enums se guardan como String legible.
 */
@DynamoDbBean
public class PolicyItem {
    private String policyId;
    private String holderName;
    private String type;
    private BigDecimal premium;
    private LocalDate startDate;
    private LocalDate endDate;
    private String status;
    private Instant createdAt;
    private Instant updatedAt;

    public static PolicyItem from(Policy p) {
        PolicyItem i = new PolicyItem();
        i.policyId = p.policyId();
        i.holderName = p.holderName();
        i.type = p.type().name();
        i.premium = p.premium();
        i.startDate = p.startDate();
        i.endDate = p.endDate();
        i.status = p.status().name();
        i.createdAt = p.createdAt();
        i.updatedAt = p.updatedAt();
        return i;
    }

    public Policy toDomain() {
        return new Policy(policyId, holderName, PolicyType.valueOf(type), premium, startDate, endDate,
                PolicyStatus.valueOf(status), createdAt, updatedAt);
    }

    @DynamoDbPartitionKey
    public String getPolicyId() { return policyId; }
    public void setPolicyId(String v) { policyId = v; }
    public String getHolderName() { return holderName; }
    public void setHolderName(String v) { holderName = v; }
    public String getType() { return type; }
    public void setType(String v) { type = v; }
    public BigDecimal getPremium() { return premium; }
    public void setPremium(BigDecimal v) { premium = v; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate v) { startDate = v; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate v) { endDate = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant v) { createdAt = v; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant v) { updatedAt = v; }
}
