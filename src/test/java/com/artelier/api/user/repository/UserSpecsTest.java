package com.artelier.api.user.repository;

import com.artelier.api.auth.bootstrap.OwnerBootstrap;
import com.artelier.api.config.PostgresTestConfig;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link UserSpecs} against a real PostgreSQL.
 */
@SpringBootTest(properties = {
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.listener.auto-startup=false"
})
@Import(PostgresTestConfig.class)
@Transactional
@DisplayName("UserSpecs")
class UserSpecsTest {

    /** Replaced by a mock so that starting the context never sends the OWNER email. */
    @MockitoBean
    private OwnerBootstrap ownerBootstrap;

    @Autowired
    private UserRepository userRepository;

    private User save() {
        User user = User.builder()
                .username("qzx_ana")
                .firstName("Qzxána")
                .lastName("Pérez")
                .role(Role.BUYER)
                .status(UserStatus.ACTIVE)
                .build();
        user.getEmails().add(UserEmail.builder().user(user).email("qzx.uno@example.com").build());
        user.getEmails().add(UserEmail.builder().user(user).email("qzx.dos@example.com").build());
        return userRepository.saveAndFlush(user);
    }

    @Test
    @DisplayName("matches username, full name or email, without duplicates")
    void search() {
        User user = save();

        for (String term : new String[]{"QZX_ANA", "qzxana perez", "qzx.dos@", "@example.com"}) {
            assertThat(userRepository.findAll(UserSpecs.matches(term)))
                    .filteredOn(found -> found.getId().equals(user.getId()))
                    .hasSize(1);
        }
        assertThat(userRepository.findAll(UserSpecs.matches("qzx-nada"))).isEmpty();
    }

    @Test
    @DisplayName("filters by role and status")
    void filters() {
        save();
        var base = UserSpecs.matches("qzx_ana");

        assertThat(userRepository.findAll(base.and(UserSpecs.hasRole(Role.BUYER)))).hasSize(1);
        assertThat(userRepository.findAll(base.and(UserSpecs.hasRole(Role.ADMIN)))).isEmpty();
        assertThat(userRepository.findAll(base.and(UserSpecs.hasStatus(UserStatus.ACTIVE)))).hasSize(1);
        assertThat(userRepository.findAll(base.and(UserSpecs.hasStatus(UserStatus.SUSPENDED)))).isEmpty();
    }
}
