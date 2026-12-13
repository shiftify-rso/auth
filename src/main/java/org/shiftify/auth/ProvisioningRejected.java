package org.shiftify.auth;

/** Keycloak refused to provision the employee in a way a retry won't fix. */
class ProvisioningRejected extends RuntimeException {
    ProvisioningRejected(String message) {
        super(message);
    }
}
