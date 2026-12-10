package com.nhom5.canteen.service;

import java.util.Map;

/** A business rule refused the request. The servlet turns it into the error JSON of the API contract. */
public class ServiceException extends Exception {
    private final int status;
    private final String code;
    private final Map<String, String> fields;

    public ServiceException(int status, String code, String message) {
        this(status, code, message, Map.of());
    }

    public ServiceException(int status, String code, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = fields;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Map<String, String> fields() {
        return fields;
    }
}
