package net.exoego.keycloak.fuhito.jpa;

import java.util.Arrays;
import java.util.List;

import net.exoego.keycloak.fuhito.domain.UnitCategory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QueryTextTest {

    @Test
    void aTemplateTakesItsPartsInOrder() {
        QueryText text = QueryText.ofTemplate("select %s from %s x", QueryText.ofConstant("x.id"),
                QueryText.entityName(PersonEntity.class));

        assertEquals("select x.id from PersonEntity x", text.toQueryString());
    }

    @Test
    void aTemplateTakesAPartTwiceByItsNumber() {
        QueryText text = QueryText.ofTemplate("%1$s.validFrom <= :date and %1$s.validTo > :date",
                QueryText.ofConstant("v"));

        assertEquals("v.validFrom <= :date and v.validTo > :date", text.toQueryString());
    }

    @Test
    void aStoredTemplateIsFilledLater() {
        QueryText template = QueryText.ofTemplate("select %%s from %s x%%s", QueryText.entityName(PersonEntity.class));

        assertEquals("select count(x) from PersonEntity x",
                template.filledWith(QueryText.ofConstant("count(x)"), QueryText.EMPTY).toQueryString());
        assertEquals("select x from PersonEntity x order by x.id",
                template.filledWith(QueryText.ofConstant("x"), QueryText.ofConstant(" order by x.id"))
                        .toQueryString());
    }

    @Test
    void aTextIsFollowedByATextOrAConstant() {
        QueryText text = QueryText.ofConstant("fetch first ").followedBy(QueryText.ofNumber(200))
                .followedBy(" rows only");

        assertEquals("fetch first 200 rows only", text.toQueryString());
    }

    @Test
    void partsAreJoinedByASeparator() {
        List<QueryText> parts = List.of(QueryText.ofConstant("a"), QueryText.ofConstant("b"));

        assertEquals("a, b", QueryText.joinedBy(", ", parts).toQueryString());
        assertEquals("", QueryText.joinedBy(", ", List.of()).toQueryString());
    }

    @Test
    void theNameOfAnEnumConstantOrAFieldIsAText() {
        assertEquals("ROLLUP_UNIT", QueryText.enumName(UnitCategory.ROLLUP_UNIT).toQueryString());
        assertEquals(List.of("realmId"), Arrays.stream(PersonEntity.class.getDeclaredFields())
                .filter(field -> field.getName().startsWith("realm"))
                .map(field -> QueryText.fieldName(field).toQueryString())
                .toList());
    }
}
