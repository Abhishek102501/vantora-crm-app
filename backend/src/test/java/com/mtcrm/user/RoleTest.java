package com.mtcrm.user;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RoleTest {
    @Test
    void legacyRolesHaveCrmDisplayLabels() {
        assertThat(Role.HR.displayName()).isEqualTo("Sales Manager");
        assertThat(Role.RECRUITER.displayName()).isEqualTo("Sales Representative");
        // Persisted/API values stay stable.
        assertThat(Role.valueOf("HR")).isEqualTo(Role.HR);
    }
}
