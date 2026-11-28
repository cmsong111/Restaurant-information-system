package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.account.UserSession.Role;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MemberAdminRepository {
    enum Filter { ALL, STORE_ADMIN, USER, WITHDRAWN }

    record Member(long id, String login, String name, Role role, String status, Instant joined, long assignments) {
        public boolean active() { return "ACTIVE".equals(status); }
    }

    record Counts(long total, long active, long withdrawn, long users, long storeAdmins,
                  long systemAdmins, long assignments) { }

    record Store(long id, String name, String address, String category, String assignmentRole, boolean available) { }

    Counts counts();
    PageResult<Member> search(String query, Filter filter, PageRequest page);
    Optional<Member> find(long id);
    List<Store> assignments(long memberId);
    PageResult<Store> searchStores(String query, PageRequest page);
    boolean isAvailableStore(long storeId);
    void assign(long memberId, long storeId, long actor, Instant when);
    void unassign(long memberId, long storeId);
    void changeRole(long memberId, Role role, Instant when);
}
