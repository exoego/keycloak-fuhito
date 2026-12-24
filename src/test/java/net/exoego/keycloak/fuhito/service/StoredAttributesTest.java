package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StoredAttributesTest {

    private static Map<String, Object> withNull(String name, Map<String, Object> others) {
        Map<String, Object> attributes = new LinkedHashMap<>(others);
        attributes.put(name, null);
        return attributes;
    }

    @Test
    void aNameWithNullIsLeftOut() {
        Map<String, Object> given = new LinkedHashMap<>();
        given.put("b", 1);
        given.put("note", null);
        given.put("a", "x");

        Map<String, Object> stored = StoredAttributes.asStored(given);

        assertEquals(Map.of("b", 1, "a", "x"), stored);
        assertEquals(List.of("b", "a"), new ArrayList<>(stored.keySet()));
        assertEquals(Map.of(), StoredAttributes.asStored(withNull("note", Map.of())));
        assertEquals(Map.of(), StoredAttributes.asStored(null));
        assertEquals(Map.of("a", "x"), StoredAttributes.asStored(Map.of("a", "x")));
    }

    // Only a name has no value with null. A list with null is a value, and its definition checks it.
    @Test
    void aListWithNullKeepsIt() {
        List<Object> list = Arrays.asList("a", null);

        assertEquals(Map.of("tags", list), StoredAttributes.asStored(Map.of("tags", list)));
    }

    @Test
    void everyCheckOfAWriteGivesTheStoredForm() {
        AttributeDefinitionService defined = FixedKindDefinitions.newService(new MemoryAttributeDefinitionStore(),
                new MemoryAttributeValueStore(), new MemoryRefItemStore());
        defined.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.PERSON, "note", AttributeDefinition.Type.STRING));
        defined.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.PERSON, "badge", AttributeDefinition.Type.STRING)
                .withRequired(true));
        Map<String, Object> given = withNull("note", Map.of("badge", "a"));

        Map<String, Object> free = withNull("free", Map.of("badge", "a"));

        for (AttributeRules rules : List.of(AttributeRules.NONE, defined, defined.rememberingReads(),
                AttributeDefinitionService.ofDefinitions(defined.listDefinitions(null), (kind, code) -> false))) {
            assertEquals(Map.of("badge", "a"), rules.checkAttributes(Target.PERSON, given));
        }
        assertEquals(Map.of("badge", "a"), AttributeRules.NONE.checkAttributes(Target.PERSON, free));
        AttributeRules.NONE.requireDefined(Target.PERSON, free);
        for (AttributeRules rules : List.of(defined, defined.rememberingReads(),
                AttributeDefinitionService.ofDefinitions(defined.listDefinitions(null), (kind, code) -> false))) {
            assertEquals("attribute.required", assertThrows(FuhitoException.class,
                    () -> rules.checkAttributes(Target.PERSON, withNull("badge", new HashMap<>()))).errorCode());
            // A name with null has no value, but it still needs a definition.
            FuhitoException unknown = assertThrows(FuhitoException.class,
                    () -> rules.checkAttributes(Target.PERSON, free));
            assertEquals("attribute.unknown", unknown.errorCode());
            assertEquals(Map.of("target", "PERSON", "name", "free"), unknown.messageParams());
            assertEquals("attribute.unknown", assertThrows(FuhitoException.class,
                    () -> rules.requireDefined(Target.PERSON, withNull("free", Map.of()))).errorCode());
            rules.requireDefined(Target.PERSON, given);
            rules.requireDefined(Target.PERSON, null);
        }
    }
}
