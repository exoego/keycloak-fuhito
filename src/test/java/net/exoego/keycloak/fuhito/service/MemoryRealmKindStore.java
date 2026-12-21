package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.store.RealmKindStore;

/**
 * The kinds of reference data of one realm, in memory.
 */
final class MemoryRealmKindStore implements RealmKindStore {

    private final List<RealmKind> rows = new ArrayList<>();

    @Override
    public List<RealmKind> listAll() {
        return rows.stream().sorted(Comparator.comparing((RealmKind kind) -> kind.code().value())).toList();
    }

    @Override
    public Optional<RealmKind> findByCode(RefKindCode code) {
        return rows.stream().filter(kind -> kind.code().equals(code)).findFirst();
    }

    @Override
    public Optional<RefKindCode> codeOf(RefKindId id) {
        return rows.stream().filter(kind -> kind.id().equals(id)).map(RealmKind::code).findFirst();
    }

    @Override
    public void insertNew(RealmKind kind) {
        rows.add(kind);
    }

    @Override
    public void updateExisting(RealmKind kind) {
        rows.replaceAll(stored -> stored.id().equals(kind.id()) ? kind : stored);
    }

    @Override
    public void deleteById(RefKindId id) {
        rows.removeIf(kind -> kind.id().equals(id));
    }
}
