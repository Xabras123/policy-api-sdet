package dev.sdet.policy.api.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;

/** Meta-anotación: cualquier clase con @ApiTest recibe el entorno ya resuelto. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ExtendWith(ApiEnvironment.class)
public @interface ApiTest {
}
