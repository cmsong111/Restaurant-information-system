package org.example.rsis.application.security;

import org.example.rsis.application.security.ApiCredentialResolver.Origin;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_EXEMPLARY;
import static org.example.rsis.domain.sync.PublicDataSource.BUSAN_FOOD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ApiCredentialResolverTest {

    private final Map<String, String> env = new HashMap<>();
    private final Map<String, String> local = new HashMap<>();
    private final ApiCredentialResolver resolver = new ApiCredentialResolver(env::get, local::get);

    @Test
    void sourceKeyBeatsCommonKeyAndEnvironmentBeatsLocalWithinEach() {
        local.put("admin.data.api.datago.token", "common-local");
        assertResolved(Origin.COMMON_LOCAL, "common-local");

        env.put("ODCLOUD_API_KEY", "common-env");
        assertResolved(Origin.COMMON_ENVIRONMENT, "common-env");

        local.put("admin.data.api.busan-food.token", "food-local");
        assertResolved(Origin.SOURCE_LOCAL, "food-local");

        env.put("RSIS_DATAGO_BUSAN_FOOD_KEY", " food-env ");
        assertResolved(Origin.SOURCE_ENVIRONMENT, "food-env");
    }

    @Test
    void otherSourcesStillUseTheCommonKey() {
        env.put("RSIS_DATAGO_BUSAN_FOOD_KEY", "food-env");
        env.put("ODCLOUD_API_KEY", "common-env");

        var exemplary = resolver.resolve(BUSAN_EXEMPLARY);

        assertEquals(Origin.COMMON_ENVIRONMENT, exemplary.origin());
        assertEquals(Optional.of("common-env"), exemplary.value());
    }

    @Test
    void blankValuesFallThroughAndMissingKeysGiveNone() {
        env.put("RSIS_DATAGO_BUSAN_FOOD_KEY", "  ");
        local.put("admin.data.api.busan-food.token", "");

        assertEquals(ApiCredentialResolver.Resolved.NONE, resolver.resolve(BUSAN_FOOD));
    }

    @Test
    void resolvedKeyIsNotPrinted() {
        env.put("ODCLOUD_API_KEY", "secret-value");

        assertFalse(resolver.resolve(BUSAN_FOOD).toString().contains("secret-value"));
    }

    @Test
    void originFromFlagsMatchesResolutionOrder() {
        assertEquals(Origin.SOURCE_ENVIRONMENT, ApiCredentialResolver.originOf(true, true, true, true));
        assertEquals(Origin.SOURCE_LOCAL, ApiCredentialResolver.originOf(false, true, true, true));
        assertEquals(Origin.COMMON_ENVIRONMENT, ApiCredentialResolver.originOf(false, false, true, true));
        assertEquals(Origin.COMMON_LOCAL, ApiCredentialResolver.originOf(false, false, false, true));
        assertEquals(Origin.NONE, ApiCredentialResolver.originOf(false, false, false, false));
    }

    private void assertResolved(Origin origin, String value) {
        var resolved = resolver.resolve(BUSAN_FOOD);
        assertEquals(origin, resolved.origin());
        assertEquals(Optional.of(value), resolved.value());
    }
}
