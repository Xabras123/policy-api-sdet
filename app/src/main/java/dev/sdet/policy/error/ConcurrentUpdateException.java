package dev.sdet.policy.error;

public class ConcurrentUpdateException extends ConflictException {
    public ConcurrentUpdateException(String policyId) {
        super("Policy " + policyId + " was modified concurrently; reload it and retry");
    }
}
