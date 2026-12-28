package com.example.productmanagement.domain.exception;

public class DuplicateProductNameException extends RuntimeException {

    public DuplicateProductNameException(String name) {
        super("Ya existe un producto con el nombre: " + name);
    }
}
