package dev.sdet.policy.api.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Tag;

/**
 * Pruebas que solo tienen sentido contra AWS real (p. ej. latencia: LocalStack no es representativo).
 * Surefire excluye el tag por defecto; se incluyen con {@code -Dapi.excludedGroups=}.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Tag(AwsOnly.TAG)
public @interface AwsOnly {
    String TAG = "aws-only";
}
