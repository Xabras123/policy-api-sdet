package dev.sdet.policy.error;

/** Base de los errores 409: la petición es válida pero choca con el estado actual. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
