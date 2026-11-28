package com.procurex.testsupport;

import com.procurex.entity.Role;
import com.procurex.entity.User;
import com.procurex.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Deterministic accounts for integration tests running against the isolated test database. */
public final class IntegrationTestUserFixtures {

    public static final String BIDDER_EMAIL = "freshbidder@example.com";
    public static final String BIDDER_PASSWORD = "FreshBidder123!";
    public static final String OFFICER_EMAIL = "debugbidder@example.com";
    public static final String OTHER_BIDDER_EMAIL = "ownershiptest@example.com";

    private IntegrationTestUserFixtures() {
    }

    public static User ensureBidder(UserRepository repository, PasswordEncoder encoder) {
        return ensureUser(repository, encoder, BIDDER_EMAIL,
                "Integration Test Bidder", BIDDER_PASSWORD, Role.BIDDER);
    }

    public static User ensureOfficer(UserRepository repository, PasswordEncoder encoder) {
        return ensureUser(repository, encoder, OFFICER_EMAIL,
                "Integration Test Officer", "TestOfficer123!", Role.OFFICER);
    }

    public static User ensureOtherBidder(UserRepository repository, PasswordEncoder encoder) {
        return ensureUser(repository, encoder, OTHER_BIDDER_EMAIL,
                "Integration Test Other Bidder", "OtherBidder123!", Role.BIDDER);
    }

    private static User ensureUser(
            UserRepository repository,
            PasswordEncoder encoder,
            String email,
            String name,
            String rawPassword,
            Role role) {

        User user = repository.findByEmail(email).orElseGet(User::new);
        user.setName(name);
        user.setEmail(email);
        user.setPassword(encoder.encode(rawPassword));
        user.setRole(role);
        return repository.saveAndFlush(user);
    }
}
