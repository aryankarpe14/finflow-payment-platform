package com.finflow.common.error;

public class FinFlowException extends RuntimeException {

    private final int httpStatus;
    private final ErrorCode errorCode;

    public FinFlowException(int httpStatus, ErrorCode errorCode, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.errorCode = errorCode;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
