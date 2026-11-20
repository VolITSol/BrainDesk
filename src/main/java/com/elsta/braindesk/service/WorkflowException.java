package com.elsta.braindesk.service;

/** Thrown when a workflow transition or business rule is violated. Rendered as a friendly message. */
public class WorkflowException extends RuntimeException {

    public WorkflowException(String message) {
        super(message);
    }
}
