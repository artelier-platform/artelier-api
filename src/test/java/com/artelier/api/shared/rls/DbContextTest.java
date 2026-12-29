package com.artelier.api.shared.rls;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class DbContextTest {

    @AfterEach
    void cleanUp() {
        // Asegura que no quede estado en el hilo de test
        DbContext.runAsSystem(() -> {});
    }

    @Test
    void isSystem_returnsFalseByDefault() {
        assertThat(DbContext.isSystem()).isFalse();
    }

    @Test
    void runAsSystem_enablesSystemModeInsideTask() {
        AtomicBoolean inside = new AtomicBoolean();
        DbContext.runAsSystem(() -> inside.set(DbContext.isSystem()));
        assertThat(inside).isTrue();
        assertThat(DbContext.isSystem()).isFalse(); // restaurado
    }

    @Test
    void runAsSystem_nested_restoresPreviousTrueState() {
        DbContext.runAsSystem(() -> {
            // previous = true en la llamada anidada -> NO debe hacer remove()
            DbContext.runAsSystem(() -> assertThat(DbContext.isSystem()).isTrue());
            // sigue en true porque previous era true
            assertThat(DbContext.isSystem()).isTrue();
        });
        assertThat(DbContext.isSystem()).isFalse();
    }

    @Test
    void runAsSystem_restoresPreviousState_whenTaskThrows() {
        assertThat(DbContext.isSystem()).isFalse();
        try {
            DbContext.runAsSystem(() -> { throw new IllegalStateException("boom"); });
        } catch (IllegalStateException ignored) {
        }
        assertThat(DbContext.isSystem()).isFalse(); // finally ejecutó remove()
    }
}