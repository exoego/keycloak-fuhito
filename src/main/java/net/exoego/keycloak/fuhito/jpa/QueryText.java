package net.exoego.keycloak.fuhito.jpa;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.stream.Collectors;

import com.google.errorprone.annotations.CompileTimeConstant;

/**
 * The text of a query in HQL or SQL, or a part of one.
 * Only a constant of the code becomes one, and Error Prone fails the build on any other text.
 * So no value of a request gets into the text of a query. Such a value goes in as a parameter.
 */
final class QueryText {

    static final QueryText EMPTY = new QueryText("");

    private final String text;

    private QueryText(String text) {
        this.text = text;
    }

    static QueryText ofConstant(@CompileTimeConstant final String text) {
        return new QueryText(text);
    }

    /**
     * Fills a template with parts.
     *
     * @param template the template, with the format specifier {@code %s} for each part
     * @param parts the parts
     * @return the text
     */
    static QueryText ofTemplate(@CompileTimeConstant final String template, QueryText... parts) {
        return new QueryText(template).filledWith(parts);
    }

    static QueryText ofNumber(int number) {
        return new QueryText(Integer.toString(number));
    }

    static QueryText entityName(Class<?> entity) {
        return new QueryText(entity.getSimpleName());
    }

    static QueryText enumName(Enum<?> constant) {
        return new QueryText(constant.name());
    }

    static QueryText fieldName(Field field) {
        return new QueryText(field.getName());
    }

    static QueryText joinedBy(@CompileTimeConstant final String separator, Collection<QueryText> parts) {
        return new QueryText(parts.stream().map(part -> part.text).collect(Collectors.joining(separator)));
    }

    QueryText followedBy(QueryText next) {
        return new QueryText(text + next.text);
    }

    QueryText followedBy(@CompileTimeConstant final String next) {
        return new QueryText(text + next);
    }

    /**
     * Fills this text, as a template, with parts.
     *
     * @param parts the parts, one for each format specifier {@code %s} of this text
     * @return the text
     */
    QueryText filledWith(QueryText... parts) {
        Object[] texts = new Object[parts.length];
        for (int i = 0; i < parts.length; i++) {
            texts[i] = parts[i].text;
        }
        return new QueryText(text.formatted(texts));
    }

    String toQueryString() {
        return text;
    }
}
