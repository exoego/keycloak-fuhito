package net.exoego.keycloak.fuhito.keycloak;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.deser.std.DelegatingDeserializer;
import net.exoego.keycloak.fuhito.domain.ExtensionId;

/**
 * Reads an {@link ExtensionId} only from a text that {@link ExtensionId#hasForm(String)} takes. Jackson would pass any
 * text to the constructor of the ID, and its error would name no field. Another text fails with an
 * {@code InvalidFormatException} that names the type of the ID, and another JSON type fails as a value of the wrong
 * type does.
 */
final class StrictIdDeserializer extends DelegatingDeserializer {

    private static final long serialVersionUID = 1L;

    StrictIdDeserializer(JsonDeserializer<?> deserializer) {
        super(deserializer);
    }

    @Override
    protected JsonDeserializer<?> newDelegatingInstance(JsonDeserializer<?> deserializer) {
        return new StrictIdDeserializer(deserializer);
    }

    @Override
    public Object deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        if (!p.hasToken(JsonToken.VALUE_STRING)) {
            throw ctxt.wrongTokenException(p, handledType(), JsonToken.VALUE_STRING, "An ID is a text.");
        }
        String text = p.getText();
        if (!ExtensionId.hasForm(text)) {
            throw ctxt.weirdStringException(text, handledType(), "Not the text of a UUID in lower case.");
        }
        return super.deserialize(p, ctxt);
    }
}
