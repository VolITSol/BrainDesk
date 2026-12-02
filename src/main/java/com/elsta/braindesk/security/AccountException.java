package com.elsta.braindesk.security;

import jakarta.ws.rs.ForbiddenException;

/**
 * The Entra ID login itself worked, but there is no usable BrainDesk account (deactivated, or not registered while
 * auto-provisioning is off). Rendered on a page without navbar, because there is no current user to show.
 */
public class AccountException extends ForbiddenException {

    public AccountException(String message) {
        super(message);
    }
}
