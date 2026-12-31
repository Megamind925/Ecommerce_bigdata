package com.example.ecommerce.service;

/** Lỗi nghiệp vụ gắn với một ô nhập, trả về trong fieldErrors giống lỗi @Valid. */
public class InvalidFieldException extends RuntimeException {

    private final String field;

    public InvalidFieldException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
