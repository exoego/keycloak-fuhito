package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.SourceSystem;

/**
 * Tells whether the caller of a write may write for a system. A write asks for each system that its request uses.
 * It uses a system when it finds a resource by an ID of the system, when it gives, changes, or removes such an ID,
 * and when it creates a resource of the system. A write that only gives what is stored uses none.
 */
@FunctionalInterface
public interface SourceAccess {

    /**
     * Lets every system pass. It is for a write whose request names no system, such as the sync from user
     * attributes.
     */
    SourceAccess ANY = source -> {
    };

    /**
     * Requires that the caller may write for a system.
     *
     * @param source the name of the system
     * @throws RuntimeException when the caller may not
     */
    void requireAllowed(SourceSystem source);
}
