package dev.sdet.policy.error;

public class DuplicatePolicyException extends ConflictException {
    public DuplicatePolicyException() {
        super("A policy already exists for this holderName, type and startDate");
    }
}
