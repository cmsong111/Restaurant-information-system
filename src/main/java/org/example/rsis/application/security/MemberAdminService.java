package org.example.rsis.application.security;

import org.example.rsis.application.port.persistence.AccountRepository;
import org.example.rsis.application.port.persistence.MemberAdminRepository;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Counts;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Filter;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Member;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Store;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.account.UserSession.Role;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class MemberAdminService {
    public record Directory(Counts counts, PageResult<Member> members) { }
    public record Details(Member member, List<Store> assignments) {
        public Details {
            assignments = List.copyOf(assignments);
        }

        public Set<Long> storeIds() {
            return assignments.stream().map(Store::id).collect(Collectors.toUnmodifiableSet());
        }
    }

    public enum SaveResult { SAVED, MEMBER_UNAVAILABLE, STALE, LAST_SYSTEM_ADMIN, STORE_UNAVAILABLE, ROLE_REQUIRES_NO_STORES }

    private final TransactionRunner tx;
    private final AccessGuard access;
    private final MemberAdminRepository members;
    private final AccountRepository accounts;
    private final Clock clock;

    public MemberAdminService(TransactionRunner tx, AccessGuard access, MemberAdminRepository members,
                              AccountRepository accounts, Clock clock) {
        this.tx = tx;
        this.access = access;
        this.members = members;
        this.accounts = accounts;
        this.clock = clock;
    }

    public Directory list(Optional<UserSession> actor, String query, Filter filter, PageRequest page) {
        return tx.readOnly(() -> {
            access.requireSystemAdmin(actor);
            var found = members.search(query, filter, page);
            if (page.page() > found.totalPages()) {
                found = members.search(query, filter, new PageRequest(found.totalPages(), page.size()));
            }
            return new Directory(members.counts(), found);
        });
    }

    public Optional<Details> load(Optional<UserSession> actor, long id) {
        return tx.readOnly(() -> {
            access.requireSystemAdmin(actor);
            return members.find(id).map(member -> new Details(member, members.assignments(id)));
        });
    }

    public PageResult<Store> searchStores(Optional<UserSession> actor, String query, PageRequest page) {
        return tx.readOnly(() -> {
            access.requireSystemAdmin(actor);
            return members.searchStores(query, page);
        });
    }

    /** 역할과 담당 매장의 변경을 한 트랜잭션에서 반영한다. 기존 배정의 담당 유형과 감사 기록을 보존한다. */
    public SaveResult save(Optional<UserSession> actor, Details original, Role role, Set<Long> desiredStores) {
        Set<Long> desired = Set.copyOf(desiredStores);
        long target = original.member().id();
        return tx.writeTx(() -> {
            access.requireSystemAdmin(actor);
            var member = members.find(target).filter(Member::active);
            if (member.isEmpty()) {
                return SaveResult.MEMBER_UNAVAILABLE;
            }
            var current = new Details(member.orElseThrow(), members.assignments(target));
            Set<Long> before = current.storeIds();
            if (current.member().role() != original.member().role() || !before.equals(original.storeIds())) {
                return SaveResult.STALE;
            }
            if (role == Role.USER && !desired.isEmpty()) {
                return SaveResult.ROLE_REQUIRES_NO_STORES;
            }
            if (current.member().role() == Role.SYSTEM_ADMIN && role != Role.SYSTEM_ADMIN
                    && accounts.countActiveSystemAdmins() <= 1) {
                return SaveResult.LAST_SYSTEM_ADMIN;
            }
            var additions = desired.stream().filter(id -> !before.contains(id)).sorted().toList();
            if (additions.stream().anyMatch(id -> !members.isAvailableStore(id))) {
                return SaveResult.STORE_UNAVAILABLE;
            }
            var now = clock.instant();
            if (role != current.member().role()) {
                members.changeRole(target, role, now);
            }
            before.stream().filter(id -> !desired.contains(id)).sorted().forEach(id -> members.unassign(target, id));
            long actorId = actor.orElseThrow().userId();
            additions.forEach(id -> members.assign(target, id, actorId, now));
            return SaveResult.SAVED;
        });
    }
}
