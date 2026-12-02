package edu.ncu.systemdesign.common;

import org.springframework.http.HttpStatusCode;

public class AppException extends RuntimeException {
    private final HttpStatusCode status;

    public AppException(HttpStatusCode status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatusCode getStatus() { return status; }
}
