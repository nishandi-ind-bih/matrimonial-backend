package com.platform.common.exception;

import org.springframework.http.HttpStatus;

public class PlatformException extends RuntimeException {

    private final HttpStatus status;

    public PlatformException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }

    public static PlatformException notFound(String message) {
        return new PlatformException(message, HttpStatus.NOT_FOUND);
    }

    public static PlatformException badRequest(String message) {
        return new PlatformException(message, HttpStatus.BAD_REQUEST);
    }

    public static PlatformException forbidden(String message) {
        return new PlatformException(message, HttpStatus.FORBIDDEN);
    }

    public static PlatformException conflict(String message) {
        return new PlatformException(message, HttpStatus.CONFLICT);
    }

    public static PlatformException tooManyRequests(String message) {
        return new PlatformException(message, HttpStatus.TOO_MANY_REQUESTS);
    }

    public HttpStatus getStatus() {
        return status;
    }
}
