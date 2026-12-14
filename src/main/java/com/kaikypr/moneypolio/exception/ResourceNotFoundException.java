package com.kaikypr.moneypolio.exception;

/**
 * Thrown when a category or transaction does not exist OR belongs to another user.
 * Both cases use the same message on purpose: the caller must not learn that another user's id exists.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String resource, Long id) {
        super(resource + " " + id + " not found");
    }
}
