package net.exoego.keycloak.fuhito.service;

/**
 * The checks of a write that do not depend on its kind of resource.
 *
 * @param sources tells whether the caller may write for a system
 * @param masked tells whose data is masked
 * @param removed tells which IDs of people a mask or an erase removed
 * @param erased tells which users had the data of their person erased
 */
public record Guards(SourceAccess sources, MaskedPeople masked, RemovedIds removed, ErasedUsers erased) {

    /**
     * Lets every write pass.
     */
    public static final Guards NONE = new Guards(SourceAccess.ANY, MaskedPeople.NONE, RemovedIds.NONE,
            ErasedUsers.NONE);

    /**
     * Returns the same checks for another caller.
     *
     * @param caller tells whether the caller may write for a system
     * @return the checks
     */
    public Guards withCaller(SourceAccess caller) {
        return new Guards(caller, masked, removed, erased);
    }
}
