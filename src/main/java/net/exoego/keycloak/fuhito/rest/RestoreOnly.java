package net.exoego.keycloak.fuhito.rest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an endpoint with a body that only the role of a restore may call. Every other endpoint with a body needs the
 * role of a write. The role is checked before the body is read, and the endpoint checks it again.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RestoreOnly {
}
