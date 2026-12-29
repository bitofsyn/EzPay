package com.example.ezpay.repository.user;

import com.example.ezpay.model.user.Accounts;
import com.example.ezpay.model.user.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.QueryHints;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Accounts, Long> {
    boolean existsByAccountNumber(String accountNumber);
    // 대시보드가 Accounts 엔티티를 그대로 직렬화하며 ownerName(user.name)을 읽으므로 소유자를 함께 조회한다.
    // 정렬 기준이 없으면 PostgreSQL 은 잔액이 바뀐 계좌를 뒤로 돌려준다. 대표 계좌 먼저, 나머지는 만든 순서로 고정한다.
    @EntityGraph(attributePaths = "user")
    @Query("select a from Accounts a where a.user.userId = :userId order by a.isMain desc, a.accountId asc")
    List<Accounts> findByUserUserId(@Param("userId") Long userId); // 특정 사용자의 계좌 조회
    Optional<Accounts> findByAccountNumber(String accountNumber);

    @Query("select a from Accounts a where a.user = :user order by a.isMain desc, a.accountId asc")
    List<Accounts> findByUser(@Param("user") User user);

    // 관리자 대시보드 통계용: 소유자 이메일이 패턴(체험 계정 도메인)에 맞는 계좌는 세지 않는다.
    @Query("select count(a) from Accounts a where lower(a.user.email) not like :emailPattern")
    long countExcludingOwnerEmail(@Param("emailPattern") String emailPattern);

    // 트랜잭션 밖(컨트롤러)에서도 지연 로딩 없이 계좌 소유자를 확인할 수 있게 이메일만 조회한다.
    @Query("select u.email from Accounts a join a.user u where a.accountId = :accountId")
    Optional<String> findOwnerEmailByAccountId(@Param("accountId") Long accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select a from Accounts a where a.accountId = :accountId")
    Optional<Accounts> findByIdForUpdate(@Param("accountId") Long accountId);
}
