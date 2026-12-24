package com.thali.support;

import org.springframework.test.util.ReflectionTestUtils;

/** Unit-test helper: entities get their id from the database, so tests set it by hand. */
public final class TestEntities {

    private TestEntities() {
    }

    public static <T> T withId(T entity, long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }
}
