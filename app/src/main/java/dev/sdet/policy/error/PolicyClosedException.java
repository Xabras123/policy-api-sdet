package dev.sdet.policy.error;

import dev.sdet.policy.model.PolicyStatus;

public class PolicyClosedException extends ConflictException {
    public PolicyClosedException(String policyId, PolicyStatus status) {
        super("Policy " + policyId + " is " + status + " and cannot be updated");
    }
}
